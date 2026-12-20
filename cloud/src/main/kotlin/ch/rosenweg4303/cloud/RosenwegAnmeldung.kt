package ch.rosenweg4303.cloud

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.widget.Toast
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Anmeldung mit dem Rosenweg-Konto fuer alle Rosenweg-Apps (Stefan 25.11.2026: "gemeinsames
 * Cloud-Modul", Apps muessen auch ohne Rosenweg Geraet benutzbar sein).
 *
 * Authentik, Anwendung "rosenweg-apps" (oeffentlicher Client, PKCE S256). Ruecksprung
 * <Paketname>:/anmeldung -> [RosenwegAnmeldungActivity] (im Manifest dieses Moduls, Schema =
 * applicationId). Gespeichert wird nur das Refresh-Token, verschluesselt mit einem Schluessel
 * aus dem Android-Keystore; das Access-Token liegt nur im Speicher. Nie Tokens loggen.
 *
 * Auf geteilten Telefonen (Rosenweg Geraet installiert) melden sich die Apps NICHT selbst an,
 * dort laeuft alles ueber Geraet und die Sitzung am Telefon.
 *
 * Zweiter Weg (Stefan 26.11.2026): Rosenweg-Karte ans Handy halten, auf dem gemeinsamen
 * Anmeldeschirm [RosenwegAnmeldeSchirm] - dann gilt eine Karten-Sitzung ([KartenSitzung]).
 * Fuer die App ist das gleich: [angemeldet], [zugangsToken], [abmelden] decken beide Wege ab.
 * Jede App meldet sich selbst an - ausser die Begleit-App "Rosenweg Anmeldung" ist installiert und
 * angemeldet (Welle 4, [BegleitApp]): dann gilt deren Anmeldung fuer alle Apps, ohne eigenen Schirm
 * und ohne eigenes Abmelden. Rangfolge ([quelle]): Gerät > Begleit-App > eigene Anmeldung.
 */
object RosenwegAnmeldung {
    private const val TAG = "RosenwegAnmeldung"
    const val AUTHENTIK = "https://authentik.rosenweg4303.ch/application/o"
    private const val CLIENT_ID = "rosenweg-apps"
    private const val SCOPES = "openid email profile offline_access"

    private const val PREFS = "rosenweg_anmeldung_konto"
    private const val ALIAS = "rosenweg_anmeldung"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    private val http = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS).build()

    /**
     * Fuer /token/: OkHttp schickt einen POST nach einem Verbindungsfehler sonst still noch einmal.
     * Hatte Authentik den ersten schon verarbeitet, ist das Refresh-Token damit rotiert, der zweite
     * benutzt das widerrufene ("Revoked refresh token was used") und das neue geht verloren.
     */
    internal val tokenHttp: OkHttpClient = http.newBuilder().retryOnConnectionFailure(false).build()

    @Volatile private var zugang: String? = null
    @Volatile private var zugangBis = 0L

    class Fehler(meldung: String) : Exception(meldung)

    private fun prefs(c: Context): android.content.SharedPreferences {
        Protokoll.einrichten(c)
        return c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    }

    fun rueckSprung(c: Context) = "${c.packageName}:/anmeldung"

    /** Rosenweg Geraet installiert (geteiltes Telefon)? Dann keine eigene Anmeldung. */
    fun geraetDa(c: Context): Boolean = try {
        c.packageManager.resolveContentProvider("ch.rosenweg4303.telefon.anlage", 0) != null
    } catch (e: Exception) {
        false
    }

    /** Woher die Anmeldung dieser App kommt. */
    enum class Quelle { GERAET, BEGLEIT_APP, EIGEN, KEINE }

    /** Rangfolge Gerät > Begleit-App > eigene Anmeldung (Plan 2.4). */
    @JvmStatic
    fun quelle(c: Context): Quelle = when {
        geraetDa(c) -> Quelle.GERAET
        BegleitApp.angemeldet(c) -> Quelle.BEGLEIT_APP
        eigeneAnmeldung(c) -> Quelle.EIGEN
        else -> Quelle.KEINE
    }

    /** Angemeldet ueber die Begleit-App Rosenweg Anmeldung (dann kein eigenes Abmelden)? */
    @JvmStatic
    fun ueberBegleitApp(c: Context) = !geraetDa(c) && BegleitApp.angemeldet(c)

    /** Eigene Anmeldung dieser App (Browser oder Karte/QR), unabhaengig von der Begleit-App. */
    fun eigeneAnmeldung(c: Context) = prefs(c).getString("rt", null) != null || KartenSitzung.angemeldet(c)

    fun angemeldet(c: Context) = ueberBegleitApp(c) || eigeneAnmeldung(c)

    /** Ohne Rosenweg Geraet und ohne Anmeldung: Anmeldeschirm zeigen ([RosenwegAnmeldeSchirm.noetig]). */
    fun anmeldungNoetig(c: Context) = !geraetDa(c) && !angemeldet(c)

    /** Mit der Karte angemeldet (statt im Browser)? */
    fun mitKarte(c: Context) = !ueberBegleitApp(c) && prefs(c).getString("rt", null) == null && KartenSitzung.angemeldet(c)

    /** Zeitpunkt der letzten Browser-Anmeldung (ms), 0 = keine. Fuer "bestaetigen" in Flutter-Apps. */
    fun angemeldetUm(c: Context): Long = prefs(c).getLong("angemeldet_um", 0)

    fun name(c: Context): String? = begleit(c)?.name ?: prefs(c).getString("name", null) ?: KartenSitzung.name(c)
    fun email(c: Context): String? = begleit(c)?.email ?: prefs(c).getString("email", null) ?: KartenSitzung.email(c)

    /** Zustand der Begleit-App, wenn sie die Quelle ist. */
    private fun begleit(c: Context) = if (geraetDa(c)) null else BegleitApp.zustand(c).takeIf { it.angemeldet }

    private fun zufall(n: Int): String {
        val b = ByteArray(n).also { SecureRandom().nextBytes(it) }
        return Base64.encodeToString(b, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    private fun enc(s: String) = Uri.encode(s)

    /**
     * Anmeldeseite im Browser oeffnen. [bestaetigen]: Authentik fragt erneut nach dem Ausweis
     * (prompt=login, max_age=0), fuer heikle Aktionen (API: 403 reauth).
     */
    @JvmStatic
    @JvmOverloads
    fun starten(a: Activity, bestaetigen: Boolean = false) {
        val verifier = zufall(48)
        val state = zufall(24)
        prefs(a).edit().putString("verifier", verifier).putString("state", state).commit()
        val challenge = Base64.encodeToString(
            MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )
        val url = "$AUTHENTIK/authorize/?response_type=code&client_id=$CLIENT_ID" +
            "&redirect_uri=${enc(rueckSprung(a))}&scope=${enc(SCOPES)}" +
            "&state=$state&code_challenge=$challenge&code_challenge_method=S256" +
            (if (bestaetigen) "&prompt=login&max_age=0" else "")
        // Fuer "Problem melden": Weg und Zeit merken; kommt nach 2 min nichts zurueck, bietet der
        // Anmeldeschirm den Bericht an. Nie die URL loggen (state, challenge).
        Problembericht.anmeldungGestartet(a, Problembericht.WEG_BROWSER)
        Protokoll.i(TAG, "Browser-Anmeldung geöffnet" + (if (bestaetigen) " (bestätigen)" else ""))
        try {
            a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: android.content.ActivityNotFoundException) {
            Protokoll.e(TAG, "kein Browser für die Anmeldung", e)
            Problembericht.anmeldungZurueck(a, "kein Browser")
            throw e
        }
    }

    /** Ruecksprung auswerten (blockierend, nicht im UI-Thread). */
    fun abschliessen(c: Context, antwort: Uri) {
        val p = prefs(c)
        val verifier = p.getString("verifier", null)
        val state = p.getString("state", null)
        p.edit().remove("verifier").remove("state").commit()
        // Nur ob etwas da ist, nie Werte (code, state); error ist ein fester Begriff (access_denied ...)
        Protokoll.i(TAG, "Rücksprung: error=${antwort.getQueryParameter("error") ?: "-"}, " +
            "Code ${if (antwort.getQueryParameter("code") != null) "da" else "fehlt"}, " +
            "Zustand ${if (state != null && antwort.getQueryParameter("state") == state) "passt" else "passt nicht"}")
        if (antwort.getQueryParameter("error") != null) throw Fehler("Anmeldung abgebrochen")
        val code = antwort.getQueryParameter("code") ?: throw Fehler("Anmeldung abgebrochen")
        if (verifier == null || state == null || antwort.getQueryParameter("state") != state) {
            throw Fehler("Anmeldung abgelaufen, bitte nochmals")
        }
        val j = token(
            FormBody.Builder().add("grant_type", "authorization_code").add("code", code)
                .add("redirect_uri", rueckSprung(c)).add("client_id", CLIENT_ID).add("code_verifier", verifier).build()
        ) ?: throw Fehler("Rosenweg-Anmeldung fehlgeschlagen")
        uebernehmen(c, j)
        p.edit().putLong("angemeldet_um", System.currentTimeMillis()).apply()
        KartenSitzung.abmelden(c)   // Browser-Anmeldung ersetzt eine Karten-Sitzung dieser App
        // Name und E-Mail fuer die Anzeige
        try {
            http.newCall(Request.Builder().url("$AUTHENTIK/userinfo/").header("Authorization", "Bearer ${j.getString("access_token")}").build())
                .execute().use { r ->
                    if (r.isSuccessful) {
                        val u = JSONObject(r.body?.string().orEmpty())
                        p.edit().putString("name", u.optString("name")).putString("email", u.optString("email")).apply()
                    }
                }
        } catch (e: Exception) {
            Protokoll.w(TAG, "userinfo", e)
        }
        Protokoll.i(TAG, "angemeldet (Browser)")
    }

    /**
     * Gueltiges Access-Token fuer Anfragen an die Anlage (blockierend). Erneuert es mit dem
     * Refresh-Token; null = nicht (mehr) angemeldet. Wirft [java.io.IOException], wenn Authentik
     * gerade nicht antwortet (die Anmeldung bleibt dann).
     *
     * Authentik (rosenweg-apps) gibt bei jedem Erneuern ein neues Refresh-Token aus und widerruft
     * das alte. Darum: Erneuern nur einzeln (@Synchronized; alle Teile einer App laufen in einem
     * Prozess), das neue Token sofort dauerhaft speichern ([uebernehmen], commit) und ein
     * abgelehntes Token (invalid_grant) verwerfen - dann kommt der Anmeldeschirm, statt dass die App
     * mit einem toten Token immer wieder Fehler zeigt (Meldung 09.12.2026).
     */
    fun zugangsToken(c: Context): String? {
        if (ueberBegleitApp(c)) {
            Migration.anstossen(c)
            BegleitApp.zugangsToken(c)?.let { return it }
        }
        return eigenesZugangsToken(c)
    }

    @Synchronized
    private fun eigenesZugangsToken(c: Context): String? {
        if (mitKarte(c)) return KartenSitzung.zugangsToken(c)
        val jetzt = System.currentTimeMillis()
        zugang?.let { if (jetzt < zugangBis - 60_000) return it }
        val rt = entschluesseln(c, prefs(c).getString("rt", null) ?: return null) ?: return null
        val body = FormBody.Builder().add("grant_type", "refresh_token").add("refresh_token", rt).add("client_id", CLIENT_ID).build()
        val (code, text) = tokenHttp.newCall(Request.Builder().url("$AUTHENTIK/token/").post(body).build()).execute().use { r ->
            r.code to r.body?.string().orEmpty()
        }
        return when (erneuernErgebnis(code, text)) {
            Erneuern.OK -> {
                uebernehmen(c, JSONObject(text))
                zugang
            }
            Erneuern.UNGUELTIG -> {
                Protokoll.w(TAG, "Refresh-Token abgelehnt ($code) - Anmeldung verworfen")
                kontoVergessen(c)
                null
            }
            Erneuern.SPAETER -> throw java.io.IOException("Erneuern: $code")
        }
    }

    internal enum class Erneuern { OK, UNGUELTIG, SPAETER }

    /**
     * Antwort von Authentik auf das Erneuern: 200 = neues Token; 400/401 mit invalid_grant (Token
     * abgelaufen, widerrufen oder schon einmal benutzt) bzw. invalid_client = Anmeldung ist weg;
     * alles andere (5xx, 429, Proxy-Fehler) = spaeter nochmals, Anmeldung behalten.
     */
    internal fun erneuernErgebnis(code: Int, text: String): Erneuern = when {
        code == 200 -> Erneuern.OK
        (code == 400 || code == 401) && UNGUELTIG_RE.containsMatchIn(text) -> Erneuern.UNGUELTIG
        else -> Erneuern.SPAETER
    }

    private val UNGUELTIG_RE = Regex("\"error\"\\s*:\\s*\"(invalid_grant|invalid_client)\"")

    /** Browser-Anmeldung dieser App verwerfen (die Karten-Sitzung bleibt unberuehrt). */
    private fun kontoVergessen(c: Context) {
        zugang = null
        zugangBis = 0
        prefs(c).edit().remove("rt").remove("name").remove("email").remove("angemeldet_um").commit()
    }

    /** Die Anlage hat das Token abgelehnt (z.B. Konto gesperrt): im Speicher verwerfen. */
    fun zugangUngueltig() {
        zugang = null
        zugangBis = 0
        KartenSitzung.zugangUngueltig()
        BegleitApp.zugangUngueltig()
    }

    /**
     * Nur diese App abmelden (beide eigenen Wege). Darf im UI-Thread laufen. Die Anmeldung in der
     * Begleit-App bleibt (Abmelden dort); die Apps blenden "Abmelden" dann aus ([ueberBegleitApp]).
     */
    fun abmelden(c: Context) = eigeneAbmelden(c)

    /** Eigene Anmeldung verwerfen (auch: Uebernahme durch die Begleit-App, [Migration]). */
    internal fun eigeneAbmelden(c: Context) {
        zugangUngueltig()
        prefs(c).edit().clear().commit()
        KartenSitzung.abmelden(c)
    }

    /** null bei 400/401 (abgelaufen/widerrufen) - dann ist die Anmeldung weg. Wirft bei Netzfehlern. */
    private fun token(body: FormBody): JSONObject? {
        tokenHttp.newCall(Request.Builder().url("$AUTHENTIK/token/").post(body).build()).execute().use { r ->
            val text = r.body?.string().orEmpty()
            if (r.isSuccessful) return JSONObject(text)
            Protokoll.w(TAG, "Token-Antwort ${r.code}")
            return null
        }
    }

    private fun uebernehmen(c: Context, j: JSONObject) {
        zugang = j.getString("access_token")
        zugangBis = System.currentTimeMillis() + j.optLong("expires_in", 300) * 1000
        j.optString("refresh_token").takeIf { it.isNotEmpty() }?.let {
            // commit statt apply: das alte Token ist ab jetzt widerrufen; ginge das neue verloren
            // (Prozess endet gleich danach), waere die App abgemeldet
            prefs(c).edit().putString("rt", verschluesseln(it)).commit()
        }
    }

    // ─── Keystore ───────────────────────────────────────────────────────────

    private fun schluessel(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build()
            )
        }.generateKey()
    }

    private fun verschluesseln(s: String): String {
        val c = Cipher.getInstance(TRANSFORMATION)
        c.init(Cipher.ENCRYPT_MODE, schluessel())
        return Base64.encodeToString(c.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(c.doFinal(s.toByteArray()), Base64.NO_WRAP)
    }

    private fun entschluesseln(ctx: Context, s: String): String? = try {
        val (iv, daten) = s.split(":", limit = 2)
        val c = Cipher.getInstance(TRANSFORMATION)
        c.init(Cipher.DECRYPT_MODE, schluessel(), GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
        String(c.doFinal(Base64.decode(daten, Base64.NO_WRAP)))
    } catch (e: Exception) {
        Protokoll.w(TAG, "Refresh-Token nicht lesbar", e)
        prefs(ctx).edit().remove("rt").apply()
        null
    }
}

/** Ruecksprung der Anmeldung (<applicationId>:/anmeldung), keine Oberflaeche. */
class RosenwegAnmeldungActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val antwort = intent?.data
        if (antwort == null) {
            finish()
            return
        }
        val app = applicationContext
        Toast.makeText(app, "Anmelden …", Toast.LENGTH_SHORT).show()
        Thread {
            val meldung = try {
                RosenwegAnmeldung.abschliessen(app, antwort)
                Problembericht.anmeldungZurueck(app, null)
                "Angemeldet" + (RosenwegAnmeldung.name(app)?.takeIf { it.isNotEmpty() }?.let { " als $it" } ?: "")
            } catch (e: RosenwegAnmeldung.Fehler) {
                (e.message ?: "Anmeldung fehlgeschlagen").also { Problembericht.anmeldungZurueck(app, it) }
            } catch (e: Exception) {
                Problembericht.anmeldungZurueck(app, "Keine Verbindung zum Rosenweg (${e.javaClass.simpleName})")
                "Keine Verbindung zum Rosenweg"
            }
            runOnUiThread {
                Toast.makeText(app, meldung, Toast.LENGTH_LONG).show()
                packageManager.getLaunchIntentForPackage(packageName)?.let {
                    startActivity(it.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                finish()
            }
        }.start()
    }
}
