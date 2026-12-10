// detekt: Netz und Broker scheitern auf viele Arten - der Dienst verbindet neu, statt abzubrechen;
// Zahlen sind Fristen.
@file:Suppress("TooGenericExceptionCaught", "SwallowedException", "MagicNumber")

package ch.rosenweg4303.zustellung

import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat

/**
 * Vordergrund-Dienst der eigenen Verbindung: laeuft nur, solange [Zustellung] die eigene
 * Verbindung gewaehlt hat, und zeigt die ganze Zeit eine (leise) Benachrichtigung. Haelt eine MQTT-Verbindung
 * (WebSocket ueber TLS, [RwMqttClient]) zum Rosenweg-Broker, abonniert die Themen aus dem Zugang
 * und sys/crisis und reicht Nachrichten an [Zustellung.Anbindung.nachricht] weiter.
 *
 * Typ: aus dem Manifest (Standard specialUse, siehe Modul-Manifest und docs/play-richtlinien.md der
 * App). Erneuert den Zugang vor Ablauf, verbindet nach Fehlern mit wachsender Pause (5 s bis 5 min)
 * und sofort, wenn ein Netz kommt.
 */
class ZustellungDienst : Service() {
    companion object {
        @Volatile var laeuft = false
            private set
        private const val TAG = Zustellung.TAG
        private const val PAUSE_START_MS = 5_000L
        private const val PAUSE_MAX_MS = 5 * 60_000L
        private const val LEBENSZEICHEN_MS = 60_000L
        private const val ANTWORT_FRIST_MS = 30_000L
        private const val ERNEUERN_VORHER_MS = 5 * 60_000L
    }

    private lateinit var faden: HandlerThread
    private lateinit var hand: Handler
    private var client: RwMqttClient? = null           // nur auf [hand]
    private var pause = PAUSE_START_MS
    private var netzRueckruf: ConnectivityManager.NetworkCallback? = null
    private val verbindenLauf = Runnable { verbinden() }
    private val erneuernLauf = Runnable {
        Zustellung.zugangVerwerfen()
        verbinden()
    }
    private val lebenszeichenLauf = object : Runnable {
        override fun run() = lebenszeichen()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        laeuft = true
        faden = HandlerThread("rosenweg-zustellung-dienst").apply { start() }
        hand = Handler(faden.looper)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!vordergrund()) return START_NOT_STICKY
        if (!Zustellung.eigen(this)) {
            // gestartet (z.B. aus der Benachrichtigung), aber es gilt inzwischen wieder FCM
            stopSelf()
            return START_NOT_STICKY
        }
        if (netzRueckruf == null) netzBeobachten()
        hand.post { if (client == null) verbinden() }
        return START_STICKY
    }

    override fun onDestroy() {
        laeuft = false
        netzRueckruf?.let { r ->
            try {
                getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(r)
            } catch (e: Exception) {
                Log.i(TAG, "Netz-Rueckruf: ${e.javaClass.simpleName}")
            }
        }
        hand.post {
            client?.trenne()
            client = null
            faden.quitSafely()
        }
        super.onDestroy()
    }

    /** startForeground mit dem Typ aus dem Manifest; false, wenn Android es nicht erlaubt. */
    private fun vordergrund(): Boolean {
        Zustellung.kanal(this)
        val a = Zustellung.anbindung
        val oeffnen = a?.oeffnen(this)?.let {
            PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        val n = NotificationCompat.Builder(this, Zustellung.KANAL)
            .setSmallIcon(a?.symbol(this) ?: applicationInfo.icon)
            .setContentTitle(getString(R.string.zustellung_meldung_titel))
            .setContentText(getString(R.string.zustellung_meldung_text))
            .setStyle(NotificationCompat.BigTextStyle().bigText(getString(R.string.zustellung_meldung_text)))
            .setOngoing(true)
            .setSilent(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(oeffnen)
            .build()
        return try {
            ServiceCompat.startForeground(this, Zustellung.MELDUNG_DIENST, n, typ())
            true
        } catch (e: Exception) {
            Log.w(TAG, "startForeground nicht moeglich: ${e.javaClass.simpleName}")
            stopSelf()
            false
        }
    }

    private fun typ(): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return 0
        return try {
            val info = packageManager.getServiceInfo(ComponentName(this, javaClass), PackageManager.GET_META_DATA)
            info.foregroundServiceType
        } catch (e: Exception) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        }
    }

    // ─── Verbindung (alles auf [hand]) ──────────────────────────────────────

    private fun verbinden() {
        hand.removeCallbacks(verbindenLauf)
        hand.removeCallbacks(erneuernLauf)
        client?.abbrechen()
        client = null
        val z = Zustellung.zugang(this)
        if (z == null) {
            Log.i(TAG, "Kein Zugang zum Broker (nicht angemeldet oder API nicht erreichbar)")
            spaeter()
            return
        }
        val m = RwMqttClient(z.url, object : RwMqttClient.Hoerer {
            override fun verbunden() {
                hand.post { nachVerbindung(z) }
            }

            override fun abgelehnt(code: Int) {
                Log.w(TAG, "Broker lehnt ab (CONNACK $code)")
                if (code == 4 || code == 5) Zustellung.zugangVerwerfen()
            }

            override fun nachricht(topic: String, payload: ByteArray, retained: Boolean) {
                if (topic == Zustellung.KRISE) {
                    Zustellung.krise(this@ZustellungDienst, Zustellung.kriseAktiv(payload))
                    return
                }
                try {
                    Zustellung.anbindung?.nachricht(this@ZustellungDienst, topic, payload)
                } catch (e: Exception) {
                    Log.w(TAG, "Nachricht auf $topic: ${e.javaClass.simpleName}")
                }
            }

            override fun getrennt(grund: Throwable?) {
                hand.post {
                    Log.i(TAG, "Verbindung zu: ${grund?.javaClass?.simpleName ?: "sauber"}")
                    client = null
                    spaeter()
                }
            }
        }, log = { t, e -> Log.i(TAG, "$t ${e?.javaClass?.simpleName ?: ""}") })
        client = m
        m.verbinde(RwMqttClient.Optionen(clientId = "rwzu-" + packageName.takeLast(12) + "-" + System.nanoTime() % 100_000, username = z.benutzer, password = z.passwort))
    }

    private fun nachVerbindung(z: Zustellung.Zugang) {
        val m = client ?: return
        Log.i(TAG, "Verbunden mit dem Broker")
        pause = PAUSE_START_MS
        m.subscribe(z.themen.filter { it != Zustellung.KRISE } + Zustellung.KRISE, 1)
        hand.removeCallbacks(lebenszeichenLauf)
        hand.postDelayed(lebenszeichenLauf, LEBENSZEICHEN_MS)
        // vor Ablauf des Zugangs neu verbinden (neuer Zugang von der API)
        val bis = z.bisMs - ERNEUERN_VORHER_MS - System.currentTimeMillis()
        hand.postDelayed(erneuernLauf, maxOf(bis, PAUSE_START_MS))
    }

    private fun lebenszeichen() {
        val m = client ?: return
        if (m.pingAusstehend() && System.currentTimeMillis() - m.letzterPingMs > ANTWORT_FRIST_MS) {
            Log.i(TAG, "Broker antwortet nicht, verbinde neu")
            verbinden()
            return
        }
        m.ping()
        hand.postDelayed(lebenszeichenLauf, LEBENSZEICHEN_MS)
    }

    private fun spaeter() {
        hand.removeCallbacks(verbindenLauf)
        hand.removeCallbacks(lebenszeichenLauf)
        hand.removeCallbacks(erneuernLauf)
        hand.postDelayed(verbindenLauf, pause)
        pause = minOf(pause * 2, PAUSE_MAX_MS)
    }

    private fun netzBeobachten() {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return
        val r = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                hand.post {
                    if (client?.istVerbunden != true) {
                        pause = PAUSE_START_MS
                        verbinden()
                    }
                }
            }
        }
        try {
            cm.registerDefaultNetworkCallback(r, hand)
            netzRueckruf = r
        } catch (e: Exception) {
            Log.i(TAG, "Netz nicht beobachtbar: ${e.javaClass.simpleName}")
        }
    }
}
