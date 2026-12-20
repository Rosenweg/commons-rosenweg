package ch.rosenweg4303.cloud

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Looper
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Zweite Quelle der Anmeldung auf privaten Handys (Welle 4, Plan rosenweg-anmeldung-sso 2.2-2.4):
 * die Begleit-App "Rosenweg Anmeldung" (ch.rosenweg4303.anmeldung). Einmal dort angemeldet, sind
 * alle Rosenweg-Apps angemeldet; Abmelden geht nur dort.
 *
 * Rangfolge (ein Ort, [RosenwegAnmeldung.quelle]): Rosenweg Gerät > Rosenweg Anmeldung > eigene
 * Anmeldung der App. Schnittstelle (rosenweg-anmeldung docs/schnittstelle.md):
 *
 *   content://ch.rosenweg4303.anmeldung.zugang, call(methode)
 *   zustand          -> angemeldet, sitzung, name, email, weg, zugang_entzogen | grund
 *   zugang_token     -> token (rw_app_, 5 min, nur fuer dieses Paket), bis, sitzung | fehler, grund
 *   nextcloud_konto  -> server, benutzer, app_passwort, sitzung | fehler, grund
 *   anmeldung_anfordern -> intent (PendingIntent)
 *   Broadcasts ch.rosenweg4303.anmeldung.ANGEMELDET / ABGEMELDET (Absender braucht ANMELDUNG)
 *
 * Ein leeres Bundle heisst: Methode unbekannt, die Begleit-App ist zu alt - dann wie "fehlt".
 * Die Begleit-App selbst baut auf diesem Modul auf und fragt sich nie selbst ([da]).
 */
object BegleitApp {
    private const val TAG = "BegleitApp"
    const val PAKET = "ch.rosenweg4303.anmeldung"
    const val AUTHORITY = "ch.rosenweg4303.anmeldung.zugang"
    const val BERECHTIGUNG = "ch.rosenweg4303.permission.ANMELDUNG"
    const val ANGEMELDET = "ch.rosenweg4303.anmeldung.ANGEMELDET"
    const val ABGEMELDET = "ch.rosenweg4303.anmeldung.ABGEMELDET"

    /** Wo es die Begleit-App gibt (Hinweis im Anmeldeschirm). */
    const val APPS_SEITE = "https://rosenweg4303.ch/apps"

    private val URI: Uri = Uri.parse("content://$AUTHORITY")

    /** Wie lange [zustand] ohne neue Frage gilt (Broadcasts leeren ihn sofort). */
    private const val ZUSTAND_MS = 3_000L

    enum class Art {
        /** Nicht installiert (oder Rosenweg Gerät ist da, dann gilt Gerät). */
        FEHLT,
        /** Installiert, kennt die Methoden aber nicht (leeres Bundle). */
        ZU_ALT,
        /** Installiert, diese App darf sie nicht fragen (Berechtigung fehlt, z.B. andere Signatur). */
        KEIN_RECHT,
        /** Installiert, niemand angemeldet (auch: keine Bildschirmsperre). */
        NICHT_ANGEMELDET,
        /** Angemeldet, aber die Person hat dieser App den Zugang entzogen. */
        ENTZOGEN,
        ANGEMELDET,
    }

    data class Zustand(
        val art: Art,
        val sitzung: String? = null,
        val name: String? = null,
        val email: String? = null,
        /** "mit Karte", "mit QR-Code", "mit Rosenweg-Konto" */
        val weg: String? = null,
        val grund: String? = null,
    ) {
        val angemeldet get() = art == Art.ANGEMELDET
    }

    /** Antwort der Begleit-App mit Fehler: Text fuer die Person und [grund] (netz, nicht_angemeldet, ...). */
    class Fehler(meldung: String, val grund: String) : Exception(meldung)

    @Volatile private var zustandCache: Zustand? = null
    @Volatile private var zustandUm = 0L
    @Volatile private var token: String? = null
    @Volatile private var tokenBis = 0L
    @Volatile private var tokenSitzung: String? = null
    @Volatile private var konto: Konto? = null
    @Volatile private var kontoSitzung: String? = null
    @Volatile private var empfaenger: BroadcastReceiver? = null
    private val beobachter = CopyOnWriteArrayList<(Boolean) -> Unit>()

    /** Begleit-App installiert und erreichbar (nie in der Begleit-App selbst)? */
    fun da(c: Context): Boolean = c.packageName != PAKET && try {
        c.packageManager.resolveContentProvider(AUTHORITY, 0) != null
    } catch (e: Exception) {
        false
    }

    /** Roher Aufruf; null = fehlt, leeres Bundle = zu alt. Wirft SecurityException ohne Recht. */
    private fun rufen(c: Context, methode: String): Bundle? {
        Protokoll.einrichten(c)
        if (!da(c)) return null
        empfangen(c)
        return c.contentResolver.call(URI, methode, null, null)
    }

    /** Zustand der Begleit-App, kurz zwischengespeichert. Rosenweg Gerät da = [Art.FEHLT]. */
    fun zustand(c: Context): Zustand {
        val jetzt = System.currentTimeMillis()
        zustandCache?.let { if (jetzt - zustandUm < ZUSTAND_MS) return it }
        val z = zustandFragen(c)
        if (zustandCache?.sitzung != z.sitzung) vergessen()
        zustandCache = z
        zustandUm = jetzt
        return z
    }

    private fun zustandFragen(c: Context): Zustand {
        val b = try {
            rufen(c, "zustand") ?: return Zustand(Art.FEHLT)
        } catch (e: SecurityException) {
            Protokoll.w(TAG, "zustand: keine Berechtigung")
            return Zustand(Art.KEIN_RECHT)
        } catch (e: Exception) {   // Begleit-App gerade abgestuerzt/aktualisiert
            Protokoll.w(TAG, "zustand: ${e.javaClass.simpleName}")
            return Zustand(Art.FEHLT)
        }
        if (b.getBoolean("geraet_da", false)) return Zustand(Art.FEHLT, grund = "geraet_da")
        if (!b.containsKey("angemeldet")) return Zustand(Art.ZU_ALT)
        val sitzung = b.getString("sitzung")
        if (!b.getBoolean("angemeldet", false)) return Zustand(Art.NICHT_ANGEMELDET, sitzung, grund = b.getString("grund"))
        return Zustand(
            if (b.getBoolean("zugang_entzogen", false)) Art.ENTZOGEN else Art.ANGEMELDET,
            sitzung,
            b.getString("name")?.takeIf { it.isNotBlank() },
            b.getString("email")?.takeIf { it.isNotBlank() },
            b.getString("weg"),
        )
    }

    /** Angemeldet und diese App darf (Kurzform von [zustand]). Ohne Netz, schnell. */
    fun angemeldet(c: Context) = zustand(c).angemeldet

    /**
     * Kind-Token fuer die Haupt-API (blockierend, nicht im UI-Thread). null = nicht (mehr) angemeldet,
     * entzogen oder kein API-Zugang (Fossify-Forks). Wirft [java.io.IOException] bei Netzfehlern der
     * Begleit-App (die Anmeldung bleibt).
     */
    @Synchronized
    fun zugangsToken(c: Context): String? {
        val z = zustand(c)
        if (!z.angemeldet) return null
        val jetzt = System.currentTimeMillis()
        token?.let { if (tokenSitzung == z.sitzung && jetzt < tokenBis - 60_000) return it }
        val b = try { rufen(c, "zugang_token") } catch (e: SecurityException) { null } ?: return null
        b.getString("token")?.takeIf { it.isNotEmpty() }?.let { t ->
            token = t
            tokenBis = b.getLong("bis", jetzt + 300_000)
            tokenSitzung = b.getString("sitzung") ?: z.sitzung
            return t
        }
        return when (val grund = b.getString("grund")) {
            "netz", "zeit", "server", "gebremst" -> throw java.io.IOException("Rosenweg Anmeldung: $grund")
            else -> {
                if (grund != null) Protokoll.i(TAG, "zugang_token: $grund")
                if (grund == "nicht_angemeldet" || grund == "zugang_entzogen") zustandCache = null
                null
            }
        }
    }

    /**
     * Nextcloud-Zugang dieser App von der Begleit-App (blockierend: beim ersten Mal holt die
     * Begleit-App das App-Passwort am Server). Wirft [Fehler] mit Text und Grund.
     */
    @Synchronized
    fun nextcloudKonto(c: Context): Konto {
        val z = zustand(c)
        if (!z.angemeldet) throw Fehler("Bitte zuerst in der Rosenweg Anmeldung anmelden", "nicht_angemeldet")
        konto?.let { if (kontoSitzung == z.sitzung) return it }
        val b = try { rufen(c, "nextcloud_konto") } catch (e: SecurityException) { null }
            ?: throw Fehler("Rosenweg Anmeldung nicht erreichbar", "fehlt")
        val server = b.getString("server")?.trimEnd('/')
        val benutzer = b.getString("benutzer")
        val pw = b.getString("app_passwort")
        if (server == ROSENWEG_NEXTCLOUD && !benutzer.isNullOrEmpty() && !pw.isNullOrEmpty()) {
            return Konto(server, benutzer, pw, vonBegleitApp = true).also {
                konto = it
                kontoSitzung = b.getString("sitzung") ?: z.sitzung
            }
        }
        if (b.isEmpty) throw Fehler("Rosenweg Anmeldung ist zu alt", "zu_alt")
        throw Fehler(b.getString("fehler") ?: "Nextcloud-Zugang nicht möglich", b.getString("grund") ?: "server")
    }

    /** Schon geholtes Nextcloud-Konto der aktuellen Sitzung, ohne Aufruf (fuer den UI-Thread). */
    fun kontoImSpeicher(c: Context): Konto? {
        val z = zustand(c)
        return konto?.takeIf { z.angemeldet && kontoSitzung == z.sitzung }
    }

    /**
     * Nextcloud-Konto fuer [KontoSpeicher.laden]: im UI-Thread nur aus dem Speicher (der erste Abruf
     * kann ueber das Netz gehen) und dann im Hintergrund holen; sonst blockierend. null = keins.
     */
    internal fun kontoFuerLaden(c: Context): Konto? {
        kontoImSpeicher(c)?.let { return it }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            val ctx = c.applicationContext
            Thread {
                try {
                    nextcloudKonto(ctx)
                    Hochladen.anstossen(ctx)
                    Einstellungen.abgleichen(ctx)
                } catch (e: Exception) {
                    Protokoll.w(TAG, "nextcloud_konto: ${e.javaClass.simpleName}")
                }
            }.start()
            return null
        }
        return try {
            nextcloudKonto(c)
        } catch (e: Exception) {
            Protokoll.w(TAG, "nextcloud_konto: ${(e as? Fehler)?.grund ?: e.javaClass.simpleName}")
            null
        }
    }

    /** "Jetzt anmelden" der Begleit-App oeffnen. false = ging nicht (zu alt, fehlt). */
    fun anmeldungOeffnen(a: android.app.Activity): Boolean {
        val b = try { rufen(a, "anmeldung_anfordern") } catch (e: Exception) { null }
        @Suppress("DEPRECATION")
        val pi = b?.let {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) it.getParcelable("intent", PendingIntent::class.java)
            else it.getParcelable("intent") as? PendingIntent
        }
        try {
            if (pi != null) {
                pi.send()
                Problembericht.anmeldungGestartet(a, Problembericht.WEG_BEGLEIT_APP)
                return true
            }
            a.packageManager.getLaunchIntentForPackage(PAKET)?.let {
                a.startActivity(it)
                Problembericht.anmeldungGestartet(a, Problembericht.WEG_BEGLEIT_APP)
                return true
            }
        } catch (e: Exception) {
            Protokoll.w(TAG, "anmeldung_anfordern: ${e.javaClass.simpleName}")
        }
        return false
    }

    /** Zwischengespeichertes verwerfen (Broadcast, Sitzung gewechselt, API lehnt das Token ab). */
    fun vergessen() {
        zustandCache = null
        token = null
        tokenBis = 0
        tokenSitzung = null
        konto = null
        kontoSitzung = null
    }

    /** Nur das Token verwerfen (die Anlage hat es abgelehnt). */
    fun zugangUngueltig() {
        token = null
        tokenBis = 0
        zustandCache = null
    }

    /**
     * An-/Abmelden in der Begleit-App beobachten, solange die App laeuft ([rueckruf] mit dem neuen
     * Stand angemeldet, auf dem Haupt-Thread). Rueckgabe: zum Abmelden des Beobachters.
     */
    fun beobachten(c: Context, rueckruf: (Boolean) -> Unit): () -> Unit {
        empfangen(c)
        beobachter.add(rueckruf)
        return { beobachter.remove(rueckruf) }
    }

    /** Einmal je Prozess: Empfaenger fuer die Broadcasts (nur Absender mit ANMELDUNG). */
    private fun empfangen(c: Context) {
        if (empfaenger != null) return
        synchronized(this) {
            if (empfaenger != null) return
            val r = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context, i: Intent) {
                    vergessen()
                    val an = i.action == ANGEMELDET
                    Protokoll.i(TAG, if (an) "angemeldet" else "abgemeldet")
                    if (an) Problembericht.anmeldungZurueck(ctx, null)
                    if (an) Migration.anstossen(ctx.applicationContext)
                    for (b in beobachter) try { b(an) } catch (e: Exception) { Protokoll.w(TAG, "Beobachter: ${e.javaClass.simpleName}") }
                }
            }
            val f = IntentFilter().apply { addAction(ANGEMELDET); addAction(ABGEMELDET) }
            try {
                val app = c.applicationContext
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    app.registerReceiver(r, f, BERECHTIGUNG, null, Context.RECEIVER_EXPORTED)
                } else {
                    @Suppress("UnspecifiedRegisterReceiverFlag")
                    app.registerReceiver(r, f, BERECHTIGUNG, null)
                }
                empfaenger = r
            } catch (e: Exception) {
                Protokoll.w(TAG, "Empfaenger: ${e.javaClass.simpleName}")
            }
        }
    }
}

/**
 * Plan 5.3: bestand schon eine eigene Anmeldung der App, uebernimmt sie die Begleit-App
 * automatisch. Reihenfolge: erst die neue Quelle pruefen (Kind-Token bzw. Nextcloud-Passwort
 * holen), dann die eigene Sitzung am Server abmelden und den eigenen Eintrag loeschen; das alte
 * Nextcloud-App-Passwort erst, wenn die Upload-Warteschlange leer ist (sonst gingen Fotos
 * verloren). Bis dahin laedt [KontoSpeicher] bei einer anderen Person weiter mit dem eigenen Konto.
 * Einmal je Prozess und Sitzung der Begleit-App, im Hintergrund, Fehler bleiben still.
 */
internal object Migration {
    private const val TAG = "BegleitMigration"
    @Volatile private var erledigt: String? = null
    @Volatile private var laeuft = false

    /** Gibt es etwas Eigenes, das die Begleit-App ersetzen kann? */
    fun eigenesDa(c: Context) = RosenwegAnmeldung.eigeneAnmeldung(c) || KontoSpeicher(c).eigenesDa()

    fun anstossen(c: Context) {
        val ctx = c.applicationContext
        if (laeuft || !eigenesDa(ctx)) return
        val z = BegleitApp.zustand(ctx)
        if (!z.angemeldet || erledigt == z.sitzung) return
        laeuft = true
        Thread {
            try {
                if (uebernehmen(ctx)) erledigt = z.sitzung
            } catch (e: Exception) {
                Protokoll.w(TAG, "uebernehmen: ${e.javaClass.simpleName}")
            } finally {
                laeuft = false
            }
        }.start()
    }

    /** true = fertig (nichts Eigenes mehr, oder nur noch das Konto wegen offener Uploads). */
    private fun uebernehmen(c: Context): Boolean {
        val speicher = KontoSpeicher(c)
        // 1. Eigene API-Sitzung: erst ersetzen, wenn die Begleit-App ein Kind-Token gibt
        if (RosenwegAnmeldung.eigeneAnmeldung(c)) {
            val ok = try {
                BegleitApp.zugangsToken(c) != null
            } catch (e: java.io.IOException) {
                return false   // Netz: spaeter nochmals
            }
            // Fossify-Forks bekommen kein Token (kein_api_zugang): dann zaehlt das Nextcloud-Konto
            val ncOk = !ok && try { BegleitApp.nextcloudKonto(c); true } catch (e: Exception) { false }
            if (!ok && !ncOk) return false
            Protokoll.i(TAG, "eigene Anmeldung abgemeldet, ab jetzt über Rosenweg Anmeldung")
            RosenwegAnmeldung.eigeneAbmelden(c)
        }
        // 2. Eigenes Nextcloud-Konto: erst die Begleit-App fragen, dann das alte widerrufen
        val alt = speicher.eigenes() ?: return true
        try {
            BegleitApp.nextcloudKonto(c)
        } catch (e: BegleitApp.Fehler) {
            return e.grund == "kein_api_zugang"   // ohne Nextcloud von der Begleit-App: eigenes behalten
        }
        if (Hochladen.ausstehend(c) + Hochladen.fehlgeschlagen(c) > 0) {
            Protokoll.i(TAG, "eigenes Nextcloud-Passwort bleibt, bis die Warteschlange leer ist")
            Hochladen.anstossen(c)
            return false
        }
        speicher.eigenesLoeschen()
        try {
            WebDav(alt, NextcloudZugang.appName(c)).appPasswortWiderrufen()
        } catch (e: Exception) {
            Protokoll.w(TAG, "altes App-Passwort widerrufen: ${e.javaClass.simpleName}")
        }
        Einstellungen.abgleichen(c)
        return true
    }
}
