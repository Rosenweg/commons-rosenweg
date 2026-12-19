package ch.rosenweg4303.cloud

import android.content.Context
import android.os.Build
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Nextcloud-Zugang auf dem eigenen Handy ueber die Rosenweg-Anmeldung (Stefan 26.11.2026): wer in
 * der App angemeldet ist (gemeinsamer Anmeldeschirm: Rosenweg-Karte oder Rosenweg-Konto), bekommt
 * das App-Passwort von der Anlage - auf demselben Weg wie die geteilten Telefone (pbx-api,
 * Nextcloud-Token-Dienst), nur mit dem Zugang der App statt der Sitzung am Telefon.
 * POST /api/telefon/privat/nextcloud -> {server, benutzer, app_passwort}. Abmelden widerruft das
 * App-Passwort wie bisher ueber WebDav.appPasswortWiderrufen.
 *
 * Welle 4: ist die App ueber die Begleit-App Rosenweg Anmeldung angemeldet, kommt das App-Passwort
 * von dort ([BegleitApp.nextcloudKonto]) und wird nicht in der App gespeichert.
 */
object NextcloudZugang {
    private const val ANLAGE = "https://pbx.rosenweg4303.ch"
    private val http = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(70, TimeUnit.SECONDS).build()

    class Fehler(meldung: String, val status: Int) : Exception(meldung)

    @Volatile private var nachgeholt = false

    /** Name des App-Passworts in der Nextcloud, z.B. "Rosenweg Galerie (Android)". */
    fun appName(c: Context) = "${c.applicationInfo.loadLabel(c.packageManager)} (Android)"

    /**
     * Blockierend: Zugang holen und wie nach dem Login-Flow weiter (speichern, Hochladen und
     * Einstellungen anstossen). Wirft wie [holen].
     */
    fun holenUndSpeichern(c: Context, appName: String = appName(c)): Konto {
        val ctx = c.applicationContext
        val konto = holen(ctx, appName)
        KontoSpeicher(ctx).speichern(konto)
        Hochladen.anstossen(ctx)
        Einstellungen.abgleichen(ctx)
        return konto
    }

    /**
     * Eigenes Handy, in der App angemeldet, aber (noch) kein Nextcloud-Zugang - z.B. mit einer
     * aelteren Version angemeldet oder das App-Passwort wurde ungueltig: im Hintergrund holen,
     * hoechstens einmal pro Prozess. Fehler bleiben still ("Rosenweg-Nextcloud" in den Einstellungen
     * geht weiterhin von Hand).
     *
     * [fertig] (0.14.0, auf dem UI-Thread): null = Zugang da, sonst der Text fuer die Person. So
     * laedt die App gleich nach (Galerie, Dateien) statt "nicht angemeldet" stehen zu lassen. Mit
     * [fertig] wird auch ein zweites Mal geholt (z.B. Knopf "Nochmal versuchen").
     */
    @JvmStatic
    @JvmOverloads
    fun nachholenFallsNoetig(c: Context, fertig: ((String?) -> Unit)? = null) {
        val ctx = c.applicationContext
        val ui = android.os.Handler(android.os.Looper.getMainLooper())
        if (RosenwegAnmeldung.geraetDa(ctx) || !RosenwegAnmeldung.angemeldet(ctx)) {
            fertig?.let { f -> ui.post { f("Bitte zuerst anmelden") } }
            return
        }
        if (KontoSpeicher(ctx).laden() != null) {
            fertig?.let { f -> ui.post { f(null) } }
            return
        }
        if (fertig == null && nachgeholt) return
        nachgeholt = true
        Thread {
            val fehler = try {
                holenUndSpeichern(ctx)
                null
            } catch (e: Fehler) {
                android.util.Log.w("NextcloudZugang", "nachholen: ${e.status}")
                e.message ?: "Nextcloud-Zugang nicht möglich"
            } catch (e: Exception) {
                android.util.Log.w("NextcloudZugang", "nachholen: ${e.javaClass.simpleName}")
                "Keine Verbindung zum Rosenweg"
            }
            fertig?.let { f -> ui.post { f(fehler) } }
        }.start()
    }

    /** Blockierend. Wirft [Fehler] (Text fuer die Person) oder IOException (Netz). Stand -> [CloudStatus]. */
    fun holen(c: Context, appName: String): Konto = try {
        holenOhneStatus(c, appName).also { CloudStatus.nextcloud(c, null) }
    } catch (e: Fehler) {
        CloudStatus.nextcloud(c, e.message); throw e
    } catch (e: java.io.IOException) {
        CloudStatus.nextcloud(c, "keine Verbindung zum Rosenweg"); throw e
    }

    private fun holenOhneStatus(c: Context, appName: String): Konto {
        // Welle 4: ueber die Begleit-App angemeldet -> sie haelt das App-Passwort dieser App
        if (RosenwegAnmeldung.ueberBegleitApp(c)) {
            try {
                return BegleitApp.nextcloudKonto(c)
            } catch (e: BegleitApp.Fehler) {
                if (e.grund == "netz" || e.grund == "zeit") throw java.io.IOException(e.message)
                throw Fehler(e.message ?: "Nextcloud-Zugang nicht möglich", if (e.grund == "nicht_angemeldet") 401 else 502)
            }
        }
        val token = RosenwegAnmeldung.zugangsToken(c) ?: throw Fehler("Bitte zuerst anmelden", 401)
        val geraet = listOf(Build.MANUFACTURER, Build.MODEL).filter { it.isNotBlank() }.distinct().joinToString(" ")
        val body = JSONObject().put("app", c.packageName).put("app_name", appName).put("geraet", geraet)
        val rq = Request.Builder().url("$ANLAGE/api/telefon/privat/nextcloud")
            .header("Authorization", "Bearer $token").header("Accept", "application/json")
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        http.newCall(rq).execute().use { r ->
            val j = try { JSONObject(r.body?.string().orEmpty()) } catch (e: Exception) { JSONObject() }
            if (r.code == 401) RosenwegAnmeldung.zugangUngueltig()
            if (r.code != 200) throw Fehler(j.optString("error").ifEmpty { "Nextcloud-Zugang nicht möglich (${r.code})" }, r.code)
            val server = j.optString("server").trimEnd('/')
            val benutzer = j.optString("benutzer")
            val pw = j.optString("app_passwort")
            if (server != ROSENWEG_NEXTCLOUD || benutzer.isEmpty() || pw.isEmpty()) throw Fehler("Antwort der Anlage unvollständig", 502)
            return Konto(server, benutzer, pw)
        }
    }
}
