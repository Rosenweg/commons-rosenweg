// detekt: Netz, Play-Dienste und Dienststart scheitern auf viele Arten - die Zustellung faengt alles
// ab und bleibt beim letzten Weg; Zahlen sind Fristen und Kennungen.
@file:Suppress("TooGenericExceptionCaught", "SwallowedException", "MagicNumber", "TooManyFunctions")

package ch.rosenweg4303.zustellung

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import org.json.JSONObject
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

/**
 * Rosenweg Zustellung: Meldungen ueber FCM, und wenn FCM nicht zustellen kann, ueber eine eigene
 * MQTT-Verbindung zum Rosenweg-Broker ([ZustellungDienst]). Entscheid 09.12.2026; Regeln wie
 * rosenweg-basis `Zustellweg` (README "Zustellweg"), hier in [Entscheidung]. Ablauf: README.md.
 *
 * Einbinden (Application.onCreate, laeuft auch ohne sichtbare Oberflaeche):
 *
 *     Zustellung.einrichten(this, object : Zustellung.Anbindung { ... })
 *
 * Danach meldet die App nur noch, ob FCM geht ([fcm]), und behandelt [Anbindung.nachricht] wie die
 * FCM-Datennachricht. Beim Oeffnen der App [pruefen] aufrufen: dann darf Android den Dienst starten.
 */
// Haelt nur den Application-Context (lebt so lange wie der Prozess): kein Leck.
@SuppressLint("StaticFieldLeak")
object Zustellung {
    const val TAG = "RosenwegZustellung"
    /** Standard-Broker (WebSocket ueber TLS); der Server nennt im Zugang den gueltigen. */
    const val BROKER = "wss://mqtt.rosenweg4303.ch/mqtt"
    const val KRISE = "sys/crisis"

    internal const val AKTION_PRUEFEN = "ch.rosenweg4303.zustellung.PRUEFEN"
    internal const val AKTION_NETZ = "ch.rosenweg4303.zustellung.NETZ"
    internal const val KANAL = "rosenweg_zustellung"
    internal const val MELDUNG_DIENST = 0x7A57
    private const val MELDUNG_STARTEN = 0x7A58
    private const val PREFS = "rosenweg_zustellung"
    private const val BROKER_WARTEN_MS = 3_000
    private const val ZUGANG_RESERVE_MS = 5 * 60_000L
    private const val NETZ_RUHE_MS = 5_000L
    private const val KEIN = "-"

    /** Was die App beitraegt. Alle Methoden ausser [oeffnen]/[symbol] laufen im Hintergrund. */
    interface Anbindung {
        /** Ist die App angemeldet (eigenes Handy: Konto, geteiltes Telefon: Person)? */
        fun angemeldet(c: Context): Boolean

        /** Zugang zum Broker holen (bei der API: POST /api/me/zustellung {app}), sonst null. */
        fun zugang(c: Context): Zugang?

        /** Nachricht auf einem der Themen (ohne sys/crisis): wie die FCM-Datennachricht behandeln. */
        fun nachricht(c: Context, thema: String, inhalt: ByteArray)

        /** Was ein Tippen auf die Benachrichtigung oeffnet (meist die App). */
        fun oeffnen(c: Context): Intent? = c.packageManager.getLaunchIntentForPackage(c.packageName)

        /** Kleines Symbol der Benachrichtigungen. */
        fun symbol(c: Context): Int = c.applicationInfo.icon
    }

    /** Antwort von POST /api/me/zustellung. */
    data class Zugang(
        val url: String,
        val benutzer: String,
        val passwort: String,
        val themen: List<String>,
        val bisMs: Long,
    ) {
        override fun toString() = "Zugang($url, ${themen.size} Themen)"   // nie das Passwort ins Log

        companion object {
            /** Aus der JSON-Antwort der API; null, wenn etwas fehlt. */
            fun ausJson(json: String, jetzt: Long = System.currentTimeMillis()): Zugang? = try {
                val o = JSONObject(json)
                val t = o.getJSONArray("themen")
                Zugang(
                    url = o.optString("url").ifBlank { BROKER },
                    benutzer = o.getString("username"),
                    passwort = o.getString("password"),
                    themen = (0 until t.length()).map { t.getString(it) },
                    bisMs = jetzt + o.optLong("expires_in", 3600) * 1000,
                )
            } catch (e: Exception) {
                null
            }
        }
    }

    @Volatile internal var anbindung: Anbindung? = null
        private set
    private var app: Context? = null
    private val faden = Executors.newSingleThreadExecutor { Thread(it, "rosenweg-zustellung") }
    private val haupt = Handler(Looper.getMainLooper())
    private val hoerer = CopyOnWriteArrayList<(Boolean) -> Unit>()
    @Volatile private var zugangCache: Zugang? = null
    @Volatile private var beobachtet = false
    private var letztesNetz: Pair<Boolean, Boolean>? = null   // nur Haupt-Thread
    private var geplant: Runnable? = null                     // nur Haupt-Thread

    internal fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ─── Oeffentlich ────────────────────────────────────────────────────────

    /** In Application.onCreate: Netz-Rueckruf, 15-min-Wecker, erste Pruefung (Regel 5). */
    fun einrichten(application: Application, a: Anbindung) {
        val c = application.applicationContext
        app = c
        anbindung = a
        anmeldenBeimSystem(c)
        pruefen(c)
    }

    /** Soll die eigene Verbindung laufen? (auch ohne [einrichten], aus dem Speicher) */
    fun eigen(c: Context): Boolean = grund(c) != null

    /** Warum die eigene Verbindung gilt, null = FCM. */
    fun grund(c: Context): Grund? = Grund.aus(prefs(c).getString("grund", null))

    /** "Zustellung: FCM" / "Zustellung: eigene Verbindung (offline)" - Einstellungen. */
    @JvmStatic
    fun stand(c: Context): String =
        grund(c)?.let { "Zustellung: eigene Verbindung (${it.text})" } ?: "Zustellung: FCM"

    /** Die Person will die eigene Verbindung immer (Einstellung, Standard aus; Regel 2). */
    fun wunsch(c: Context): Boolean = prefs(c).getBoolean("wunsch", false)

    fun wunsch(c: Context, an: Boolean) = setzen(c, "wunsch", an)

    /**
     * FCM-Stand der App nach jedem Versuch, das Token zu holen und beim Server anzumelden: [ok] =
     * beides gelungen. false gilt bis zum naechsten true (Regel 3.2).
     */
    fun fcm(c: Context, ok: Boolean) = setzen(c, "fcm_ok", ok)

    /** Krisenmodus an/aus (retained sys/crisis; der Dienst meldet es selbst, andere Apps auch). */
    fun krise(c: Context, aktiv: Boolean) = setzen(c, "krise", aktiv)

    /** Jetzt pruefen und den Dienst an-/abschalten (App geoeffnet: Start ist dann erlaubt). */
    fun pruefen(c: Context, fertig: (() -> Unit)? = null) {
        val a = c.applicationContext
        if (app == null) app = a
        faden.execute {
            try {
                if (anbindung != null) {
                    val angemeldet = angemeldet(a)
                    prefs(a).edit { putBoolean("angemeldet", angemeldet) }
                    if (angemeldet) entprellen(a, automatischerGrund(a))
                    abgleichen(a)
                }
            } catch (e: Exception) {
                Log.w(TAG, "pruefen: ${e.javaClass.simpleName}")
            } finally {
                fertig?.invoke()
            }
        }
    }

    /** Wechsel beobachten (Haupt-Thread; true = eigene Verbindung). */
    fun beobachten(f: (Boolean) -> Unit) = hoerer.add(f)

    fun nichtMehrBeobachten(f: (Boolean) -> Unit) = hoerer.remove(f)

    // ─── Fuer den Dienst ────────────────────────────────────────────────────

    /** Gueltiger Zugang (nur im Speicher, nie auf Platte), sonst bei der App holen. */
    internal fun zugang(c: Context): Zugang? {
        val z = zugangCache
        if (z != null && z.bisMs - ZUGANG_RESERVE_MS > System.currentTimeMillis()) return z
        val neu = try {
            anbindung?.zugang(c)
        } catch (e: Exception) {
            Log.w(TAG, "Zugang: ${e.javaClass.simpleName}")
            null
        }
        zugangCache = neu
        // Broker fuer die Erreichbarkeits-Pruefung merken (nur Host und Port, kein Geheimnis)
        neu?.let { brokerMerken(c, it.url) }
        return neu
    }

    internal fun zugangVerwerfen() {
        zugangCache = null
    }

    internal fun kriseAktiv(payload: ByteArray): Boolean = try {
        JSONObject(String(payload, Charsets.UTF_8)).optBoolean("active", false)
    } catch (e: Exception) {
        false
    }

    // ─── Regeln ─────────────────────────────────────────────────────────────

    private fun setzen(c: Context, schluessel: String, wert: Boolean) {
        val p = prefs(c)
        if (p.contains(schluessel) && p.getBoolean(schluessel, !wert) == wert) return
        p.edit { putBoolean(schluessel, wert) }
        Log.i(TAG, "$schluessel = $wert")
        pruefen(c)
    }

    private fun angemeldet(c: Context) = try {
        anbindung?.angemeldet(c) == true
    } catch (e: Exception) {
        false
    }

    /** Regel 3 mit den Messwerten dieses Geraets. */
    private fun automatischerGrund(c: Context): Grund? {
        val play = playDiensteDa(c)
        val fcmOk = prefs(c).getBoolean("fcm_ok", true)
        var ohneInternet = false
        var broker = false
        if (play && fcmOk) {
            val cm = c.getSystemService(ConnectivityManager::class.java)
            val netz = cm?.activeNetwork
            val caps = netz?.let { cm.getNetworkCapabilities(it) }
            if (netz != null && caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            ) {
                ohneInternet = true
                broker = brokerErreichbar(c, netz)
            }
        }
        return Entscheidung.automatisch(play, fcmOk, ohneInternet, broker)
    }

    /** Google-Play-Dienste: ueber GoogleApiAvailability, wenn die App sie mitbringt, sonst ueber das Paket. */
    fun playDiensteDa(c: Context): Boolean {
        try {
            return com.google.android.gms.common.GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(c) ==
                com.google.android.gms.common.ConnectionResult.SUCCESS
        } catch (e: NoClassDefFoundError) {
            // App ohne Play-Dienste-Bibliothek: unten ueber das Paket
        } catch (e: Exception) {
            Log.w(TAG, "GoogleApiAvailability: ${e.javaClass.simpleName}")
        }
        return try {
            c.packageManager.getApplicationInfo("com.google.android.gms", 0).enabled
        } catch (e: PackageManager.NameNotFoundException) {
            false
        }
    }

    private fun brokerMerken(c: Context, url: String) {
        val u = Uri.parse(url)
        val host = u.host ?: return
        val port = if (u.port > 0) u.port else if (u.scheme == "ws" || u.scheme == "mqtt") 80 else 443
        prefs(c).edit { putString("broker", host).putInt("port", port) }
    }

    /** Broker nimmt in [netz] innert 3 s eine TCP-Verbindung an. */
    private fun brokerErreichbar(c: Context, netz: Network): Boolean {
        val p = prefs(c)
        val host = p.getString("broker", null) ?: Uri.parse(BROKER).host ?: return false
        val port = p.getInt("port", 443)
        return try {
            val adresse = netz.getAllByName(host).firstOrNull() ?: return false
            netz.socketFactory.createSocket().use { s -> s.connect(InetSocketAddress(adresse, port), BROKER_WARTEN_MS) }
            true
        } catch (e: Exception) {
            false
        }
    }

    /** Regel 4 mit dem Stand im Speicher (ueberlebt den Prozess). */
    private fun entprellen(c: Context, gesehen: Grund?) {
        val p = prefs(c)
        val alt = Entscheidung.Prellen(
            Grund.aus(p.getString("auto", null)), p.getString("kandidat", null), p.getLong("kandidat_seit", 0)
        )
        val (neu, nochmal) = Entscheidung.entprellen(alt, gesehen, System.currentTimeMillis())
        if (neu != alt) {
            p.edit {
                putString("auto", neu.auto?.kennung).putString("kandidat", neu.kandidat).putLong("kandidat_seit", neu.seit)
            }
            if (neu.auto != alt.auto) Log.i(TAG, "automatisch: ${neu.auto?.kennung ?: "FCM"}")
        }
        if (nochmal != null) {
            // nochmals schauen, wenn die Haltezeit um ist (Prozess: Handler; sonst ungenauer Wecker)
            try {
                c.getSystemService(AlarmManager::class.java)?.set(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + nochmal + 2_000L,
                    absicht(c, AKTION_PRUEFEN, 4393)
                )
            } catch (e: Exception) {
                Log.w(TAG, "Nachpruefen: ${e.javaClass.simpleName}")
            }
            haupt.post { spaeterPruefen(c, nochmal + 1_000L) }
        }
    }

    // ─── Abgleichen: Dienst an/aus (Regel 6) ────────────────────────────────

    private fun abgleichen(c: Context) {
        val p = prefs(c)
        val grund = Entscheidung.grund(
            angemeldet = p.getBoolean("angemeldet", false),
            wunsch = p.getBoolean("wunsch", false),
            krise = p.getBoolean("krise", false),
            automatisch = Grund.aus(p.getString("auto", null)),
        )
        val vorher = grund(c)
        if (grund != vorher) {
            p.edit { putString("grund", grund?.kennung ?: KEIN) }
            Log.i(TAG, stand(c))
            val eigen = grund != null
            if (eigen != (vorher != null)) haupt.post { hoerer.forEach { it(eigen) } }
        }
        if (grund != null && !ZustellungDienst.laeuft) {
            dienstStarten(c)
        } else if (grund == null) {
            NotificationManagerCompat.from(c).cancel(MELDUNG_STARTEN)
            if (ZustellungDienst.laeuft) c.stopService(Intent(c, ZustellungDienst::class.java))
        }
    }

    private fun dienstStarten(c: Context) {
        try {
            c.startForegroundService(Intent(c, ZustellungDienst::class.java))
            NotificationManagerCompat.from(c).cancel(MELDUNG_STARTEN)
        } catch (e: Exception) {
            // Android 12+: aus dem Hintergrund oft verboten (ausser die Akku-Optimierung ist aus).
            // Dann fragt eine Meldung; Tippen startet den Dienst (Ausnahme "Nutzer tippt").
            Log.i(TAG, "Dienst nicht gestartet (${e.javaClass.simpleName}) - Meldung zum Tippen")
            startenErfragen(c)
        }
    }

    internal fun kanal(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(KANAL) != null) return
        nm.createNotificationChannel(
            NotificationChannel(KANAL, c.getString(R.string.zustellung_kanal), NotificationManager.IMPORTANCE_LOW).apply {
                description = c.getString(R.string.zustellung_kanal_text)
                setShowBadge(false)
            }
        )
    }

    private fun startenErfragen(c: Context) {
        kanal(c)
        val tippen = PendingIntent.getForegroundService(
            c, 4394, Intent(c, ZustellungDienst::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = NotificationCompat.Builder(c, KANAL)
            .setSmallIcon(anbindung?.symbol(c) ?: c.applicationInfo.icon)
            .setContentTitle(c.getString(R.string.zustellung_starten_titel))
            .setContentText(c.getString(R.string.zustellung_starten_text))
            .setContentIntent(tippen)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .build()
        try {
            NotificationManagerCompat.from(c).notify(MELDUNG_STARTEN, n)
        } catch (e: SecurityException) {
            Log.i(TAG, "Benachrichtigungen nicht erlaubt")
        }
    }

    // ─── Wann geprueft wird (Regel 5) ───────────────────────────────────────

    private fun absicht(c: Context, aktion: String, code: Int, veraenderlich: Boolean = false): PendingIntent =
        PendingIntent.getBroadcast(
            c.applicationContext, code,
            Intent(c.applicationContext, ZustellungStart::class.java).setAction(aktion),
            PendingIntent.FLAG_UPDATE_CURRENT or
                (if (veraenderlich && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else PendingIntent.FLAG_IMMUTABLE)
        )

    /** Netz-Rueckruf als PendingIntent (ueberlebt den Prozess) und Wecker alle 15 min. Mehrfach harmlos. */
    internal fun anmeldenBeimSystem(c: Context) {
        try {
            val cm = c.getSystemService(ConnectivityManager::class.java)
            val anfrage = NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build()
            // FLAG_MUTABLE: das System haengt EXTRA_NETWORK an
            cm?.registerNetworkCallback(anfrage, absicht(c, AKTION_NETZ, 4391, veraenderlich = true))
        } catch (e: Exception) {
            Log.w(TAG, "Netz-Rueckruf: ${e.javaClass.simpleName}")
        }
        try {
            c.getSystemService(AlarmManager::class.java)?.setInexactRepeating(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + AlarmManager.INTERVAL_FIFTEEN_MINUTES,
                AlarmManager.INTERVAL_FIFTEEN_MINUTES,
                absicht(c, AKTION_PRUEFEN, 4392)
            )
        } catch (e: Exception) {
            Log.w(TAG, "Wecker: ${e.javaClass.simpleName}")
        }
        beobachten(c)
    }

    /** Solange ein Prozess laeuft: Wechsel von INTERNET/VALIDATED am Standardnetz sofort sehen. */
    private fun beobachten(c: Context) {
        if (beobachtet) return
        beobachtet = true
        try {
            c.getSystemService(ConnectivityManager::class.java)?.registerDefaultNetworkCallback(
                object : ConnectivityManager.NetworkCallback() {
                    override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                        val jetzt = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) to
                            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                        // Signalstaerke u. a. aendern die Faehigkeiten dauernd: nur echte Wechsel zaehlen
                        if (jetzt == letztesNetz) return
                        letztesNetz = jetzt
                        spaeterPruefen(c, NETZ_RUHE_MS)
                    }

                    override fun onLost(network: Network) {
                        letztesNetz = null
                        spaeterPruefen(c, NETZ_RUHE_MS)
                    }
                },
                haupt
            )
        } catch (e: Exception) {
            beobachtet = false
            Log.w(TAG, "Netz beobachten: ${e.javaClass.simpleName}")
        }
    }

    /** Nur Haupt-Thread. */
    private fun spaeterPruefen(c: Context, ms: Long) {
        geplant?.let { haupt.removeCallbacks(it) }
        val r = Runnable { pruefen(c) }
        geplant = r
        haupt.postDelayed(r, ms)
    }
}
