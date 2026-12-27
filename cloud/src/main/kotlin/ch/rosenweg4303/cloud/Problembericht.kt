package ch.rosenweg4303.cloud

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.Inet4Address
import java.net.Inet6Address
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * "Problem melden" (Plan website docs/plans/problem-melden.md, Welle 4; Entscheide Stefan 20.12.2026):
 * Die Person schreibt optional einen Satz, sieht, was mitgeht, und schickt einen Bericht an die
 * Technik (NOC, Liste "Problemmeldungen"). Geht auch ohne Anmeldung (Server: Mengengrenze je IP).
 * Nie automatisch senden.
 *
 *     Problembericht.dialog(activity)   // Knopf im Anmeldeschirm, Baustein in den Einstellungen
 *
 * Bericht ([bericht]): Kopf ([kopf]: App, Version, Android, Geraet, Sprache, Zeitzone, Zeit,
 * angemeldet, Netz ohne WLAN-Namen und Standort, letzte Anmeldung, Standardbrowser), die letzten
 * 200 KB aus dem [Protokoll] und die Beschreibung (hoechstens 2000 Zeichen). Protokoll und
 * Beschreibung laufen vor dem Senden durch den [ProblemFilter].
 *
 * Anmeldung merken: [anmeldungGestartet] beim Start eines Wegs, [anmeldungZurueck] beim Ruecksprung
 * bzw. Ergebnis. Kommt nach einer Browser-Anmeldung 2 Minuten nichts zurueck ([anmeldungHaengt]),
 * bietet der [RosenwegAnmeldeSchirm] "Problem melden" an.
 */
object Problembericht {
    private const val TAG = "Problembericht"

    /** Endpunkt der Haupt-API (website, Welle 1). */
    const val ADRESSE = "https://rosenweg4303.ch/api/apps/problem"

    /** So viel Protokoll geht mit. */
    const val LOG_BYTES = 200 * 1024

    /** Laengste Beschreibung (Server prueft dasselbe). */
    const val BESCHREIBUNG_MAX = 2000

    /** Ab hier gilt eine Browser-Anmeldung ohne Ruecksprung als haengend. */
    const val HAENGT_MS = 2 * 60_000L

    /** Wege der Anmeldung (Feld anmeldung.weg). */
    const val WEG_BROWSER = "browser"
    const val WEG_KARTE = "karte"
    const val WEG_QR = "qr"
    const val WEG_BEGLEIT_APP = "begleit-app"

    private const val PREFS = "rosenweg_problembericht"
    private val JSON = "application/json; charset=utf-8".toMediaType()
    private val http = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).writeTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS).build()

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ─── Anmeldung merken ───────────────────────────────────────────────────

    /** Ein Anmeldeweg wurde gestartet ([WEG_BROWSER] usw.). Merkt Weg und Zeit (ohne Inhalte). */
    @JvmStatic
    fun anmeldungGestartet(c: Context, weg: String) {
        prefs(c).edit().putString("weg", weg).putLong("gestartet_um", System.currentTimeMillis())
            .putBoolean("offen", true).remove("ruecksprung_um").remove("fehler").apply()
        Protokoll.i(TAG, "Anmeldung gestartet: Weg $weg")
    }

    /**
     * Ruecksprung bzw. Ergebnis der Anmeldung: [fehler] null = angemeldet. Der Merker "haengt" ist
     * danach weg (es kam ja etwas zurueck); der Fehlertext bleibt fuer den naechsten Bericht.
     */
    @JvmStatic
    fun anmeldungZurueck(c: Context, fehler: String?) {
        prefs(c).edit().putLong("ruecksprung_um", System.currentTimeMillis()).putBoolean("offen", false)
            .putString("fehler", fehler).apply()
        if (fehler == null) Protokoll.i(TAG, "Anmeldung zurück: angemeldet")
        else Protokoll.w(TAG, "Anmeldung zurück mit Fehler: $fehler")
    }

    /** Browser-Anmeldung vor mehr als 2 Minuten gestartet und nichts zurueckgekommen? */
    @JvmStatic
    fun anmeldungHaengt(c: Context): Boolean = haengtIn(c) == 0L

    /**
     * Millisekunden, bis eine offene Browser-Anmeldung als haengend gilt (0 = haengt schon),
     * -1 = keine offene Browser-Anmeldung.
     */
    @JvmStatic
    fun haengtIn(c: Context): Long {
        val p = prefs(c)
        if (!p.getBoolean("offen", false) || p.getString("weg", null) != WEG_BROWSER) return -1
        val seit = System.currentTimeMillis() - p.getLong("gestartet_um", 0)
        if (seit < 0) return -1
        return maxOf(0L, HAENGT_MS - seit)
    }

    /** Hinweis "nicht zurueckgekommen" erledigt (gemeldet), ohne den Rest zu vergessen. */
    @JvmStatic
    fun hinweisErledigt(c: Context) {
        prefs(c).edit().putBoolean("offen", false).apply()
    }

    // ─── Bericht ────────────────────────────────────────────────────────────

    /** Kopf des Berichts. Blockierend (fragt ggf. die Begleit-App), nicht im UI-Thread. */
    @JvmStatic
    fun kopf(c: Context): JSONObject {
        val pm = c.packageManager
        val info = paketInfo(pm, c.packageName)
        @Suppress("DEPRECATION")
        val code = when {
            info == null -> 0L
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.P -> info.longVersionCode
            else -> info.versionCode.toLong()
        }
        val quelle = try { RosenwegAnmeldung.quelle(c) } catch (e: Exception) { RosenwegAnmeldung.Quelle.KEINE }
        return JSONObject()
            .put("paket", c.packageName)
            .put("name", try { pm.getApplicationLabel(c.applicationInfo).toString() } catch (e: Exception) { "" })
            .put("version", info?.versionName.orEmpty())
            .put("version_code", code)
            .put("plattform", "android")
            .put("os_version", Build.VERSION.RELEASE)
            .put("api", Build.VERSION.SDK_INT)
            .put("geraet", Build.MODEL)
            .put("sprache", Locale.getDefault().toLanguageTag())
            .put("zeitzone", TimeZone.getDefault().id)
            .put("zeit", OffsetDateTime.now().truncatedTo(ChronoUnit.SECONDS).toString())
            .put("angemeldet", quelle != RosenwegAnmeldung.Quelle.KEINE)
            .put("quelle", quelle.name.lowercase(Locale.ROOT))
            .put("netz", netz(c))
            .put("anmeldung", anmeldung(c))
            .put("browser", browser(c))
    }

    /** Tunnel (VPN-Transport) aktiv, IPv4/IPv6 vorhanden. Keine WLAN-Namen, keine Adressen. */
    @Suppress("DEPRECATION")   // allNetworks: alle Netze (auch das unter dem Tunnel), ab API 31 veraltet
    private fun netz(c: Context): JSONObject {
        val j = JSONObject().put("tunnel", false).put("ipv4", false).put("ipv6", false)
        try {
            val cm = c.getSystemService(ConnectivityManager::class.java) ?: return j
            var v4 = false
            var v6 = false
            var tunnel = false
            for (n in cm.allNetworks) {
                val caps = cm.getNetworkCapabilities(n) ?: continue
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) tunnel = true
                for (a in cm.getLinkProperties(n)?.linkAddresses.orEmpty()) {
                    val ip = a.address
                    if (ip.isLoopbackAddress || ip.isLinkLocalAddress) continue
                    if (ip is Inet4Address) v4 = true
                    if (ip is Inet6Address) v6 = true
                }
            }
            j.put("tunnel", tunnel).put("ipv4", v4).put("ipv6", v6)
            j.put("verbunden", cm.activeNetwork != null)
        } catch (e: Exception) {
            Protokoll.w(TAG, "Netz", e)
        }
        return j
    }

    private fun anmeldung(c: Context): JSONObject {
        val p = prefs(c)
        val j = JSONObject()
        p.getString("weg", null)?.let { j.put("weg", it) }
        p.getLong("gestartet_um", 0).takeIf { it > 0 }?.let { j.put("gestartet_um", iso(it)) }
        val zurueck = p.getLong("ruecksprung_um", 0)
        j.put("ruecksprung", zurueck > 0)
        if (zurueck > 0) j.put("ruecksprung_um", iso(zurueck))
        p.getString("fehler", null)?.let { j.put("fehler", ProblemFilter.saeubern(it)) }
        return j
    }

    /** Standardbrowser fuer https (Manifest: queries VIEW https, sonst sieht Android 11+ ihn nicht). */
    private fun browser(c: Context): JSONObject {
        val j = JSONObject()
        try {
            val pm = c.packageManager
            val i = Intent(Intent.ACTION_VIEW, Uri.parse("https://rosenweg4303.ch/"))
            val r = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.resolveActivity(i, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
            } else {
                @Suppress("DEPRECATION") pm.resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY)
            }
            val paket = r?.activityInfo?.packageName
            when {
                paket == null -> j.put("paket", JSONObject.NULL)
                // Kein Standard gewaehlt: Android zeigt die Auswahl (ResolverActivity im Paket "android")
                paket == "android" -> j.put("paket", "auswahl")
                else -> j.put("paket", paket).put("version", paketInfo(pm, paket)?.versionName.orEmpty())
            }
        } catch (e: Exception) {
            Protokoll.w(TAG, "Browser", e)
        }
        return j
    }

    private fun paketInfo(pm: PackageManager, paket: String): PackageInfo? = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) pm.getPackageInfo(paket, PackageManager.PackageInfoFlags.of(0))
        else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(paket, 0)
        }
    } catch (e: Exception) {
        null
    }

    private fun iso(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toOffsetDateTime()
        .truncatedTo(ChronoUnit.SECONDS).toString()

    /** Protokoll-Auszug fuer den Bericht (gefiltert). Blockierend. */
    @JvmStatic
    fun protokoll(c: Context): String = ProblemFilter.saeubern(Protokoll.ende(c, LOG_BYTES))

    /**
     * Ganzer Bericht wie gesendet. Blockierend, nicht im UI-Thread. Flach, wie die Haupt-API ihn
     * erwartet (website api/lib/problemmeldung.js): die Felder des [kopf] oben, dazu beschreibung
     * und log. (0.19.0 schickte den Kopf verschachtelt unter "kopf"; der Server nimmt das seit
     * 21.12.2026 auch an, damit Rosenweg Telefon 1.14.0 melden kann.)
     */
    @JvmStatic
    fun bericht(c: Context, beschreibung: String?): JSONObject = kopf(c)
        .put("beschreibung", ProblemFilter.saeubern(beschreibung.orEmpty().trim().take(BESCHREIBUNG_MAX)))
        .put("log", protokoll(c))

    /** Ergebnis von [senden]; [text] ist fuer die Person. */
    sealed class Ergebnis(val text: String) {
        class Gesendet(val id: String) : Ergebnis("Meldung #$id ist bei der Technik.")
        class ZuViele : Ergebnis("Zu viele Meldungen, bitte später nochmals versuchen.")
        class Fehler(text: String) : Ergebnis(text)
    }

    /**
     * Bericht senden (blockierend, nicht im UI-Thread). Angemeldet: mit dem Zugangs-Token der App
     * (Person aus dem Token); sonst ohne (Server: Mengengrenze je IP).
     */
    @JvmStatic
    fun senden(c: Context, beschreibung: String?): Ergebnis {
        val ctx = c.applicationContext
        val body = bericht(ctx, beschreibung).toString()
        val token = try {
            if (RosenwegAnmeldung.angemeldet(ctx)) RosenwegAnmeldung.zugangsToken(ctx) else null
        } catch (e: Exception) {
            null   // Anmeldung gerade nicht erneuerbar: dann eben ohne
        }
        val req = Request.Builder().url(ADRESSE)
            .header("X-Rosenweg-App", ctx.packageName)
            .apply { if (token != null) header("Authorization", "Bearer $token") }
            .post(body.toRequestBody(JSON))
            .build()
        return try {
            http.newCall(req).execute().use { r ->
                val text = r.body.string()
                when (r.code) {
                    200, 201 -> {
                        val id = try { JSONObject(text).opt("id")?.toString() } catch (e: Exception) { null }
                        Protokoll.i(TAG, "gesendet, Meldung #${id ?: "?"}")
                        Ergebnis.Gesendet(id ?: "?")
                    }
                    429 -> {
                        Protokoll.w(TAG, "zu viele Meldungen (429)")
                        Ergebnis.ZuViele()
                    }
                    413 -> Ergebnis.Fehler("Der Bericht ist zu gross für den Server.")
                    else -> {
                        Protokoll.w(TAG, "Senden: HTTP ${r.code}")
                        Ergebnis.Fehler("Senden ging nicht (Fehler ${r.code}). Bitte später nochmals.")
                    }
                }
            }
        } catch (e: java.io.IOException) {
            Protokoll.w(TAG, "Senden", e)
            Ergebnis.Fehler("Keine Verbindung zum Rosenweg. Bitte später nochmals.")
        }
    }

    // ─── Dialog ─────────────────────────────────────────────────────────────

    /** Was mitgeht, in Worten (Liste unter "Was wird gesendet?"). */
    private const val LISTE =
        "• App, Version, Android-Version, Gerätemodell, Sprache, Zeitzone, Zeit\n" +
            "• Angemeldet ja/nein, Tunnel aktiv, IPv4/IPv6 vorhanden – keine WLAN-Namen, kein Standort\n" +
            "• Letzte Anmeldung: Weg, Startzeit, ob ein Rücksprung kam, Fehlertext\n" +
            "• Standardbrowser (Name, Version)\n" +
            "• Die letzten 200 KB aus dem Protokoll dieser App – ohne Tokens, Codes, Passwörter und E-Mail-Adressen\n" +
            "• Ihre Beschreibung"

    /**
     * Dialog "Problem melden" (Rosenweg-Stil): Textfeld (freiwillig), aufklappbar "Was wird
     * gesendet?" mit Liste und Vorschau, Senden/Abbrechen. [fertig] kommt, wenn alles zu ist
     * (abgebrochen oder Ergebnis bestaetigt) - z.B. um eine Activity zu schliessen.
     */
    @JvmStatic
    @JvmOverloads
    fun dialog(a: Activity, fertig: (() -> Unit)? = null): AlertDialog {
        Protokoll.einrichten(a)
        val f = RosenwegStil.farben(a)
        fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), a.resources.displayMetrics).toInt()
        val inhalt = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), dp(4))
        }
        inhalt.addView(RosenwegStil.text(a, "Der Bericht geht an die Rosenweg-Technik. Schreiben Sie kurz, was nicht geht (freiwillig).",
            sp = 14f, leise = true))
        val feld = EditText(a).apply {
            hint = "Was ist passiert?"
            minLines = 3
            maxLines = 6
            gravity = Gravity.TOP or Gravity.START
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            filters = arrayOf(InputFilter.LengthFilter(BESCHREIBUNG_MAX))
            setTextColor(f.onSurface)
            setHintTextColor(f.onSurfaceVariant)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            background = GradientDrawable().apply {
                setColor(f.surfaceContainerLow)
                setStroke(dp(1), f.outline)
                cornerRadius = dp(8).toFloat()
            }
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        inhalt.addView(feld, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        val aufklapp = TextView(a).apply {
            text = "▸ Was wird gesendet?"
            setTextColor(f.primary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setPadding(0, dp(14), 0, dp(10))
            isClickable = true
            isFocusable = true
        }
        inhalt.addView(aufklapp)
        val vorschau = TextView(a).apply {
            text = "Wird zusammengestellt …"
            typeface = Typeface.MONOSPACE
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTextColor(f.onSurface)
            setTextIsSelectable(true)
            background = GradientDrawable().apply {
                setColor(f.surfaceContainer)
                cornerRadius = dp(8).toFloat()
            }
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        val details = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            addView(RosenwegStil.text(a, LISTE, sp = 13f, leise = true))
            addView(vorschau)
        }
        inhalt.addView(details)
        val stand = TextView(a).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(0, dp(10), 0, 0)
            visibility = View.GONE
        }
        inhalt.addView(stand)

        var vorschauGeladen = false
        aufklapp.setOnClickListener {
            val auf = details.visibility != View.VISIBLE
            details.visibility = if (auf) View.VISIBLE else View.GONE
            aufklapp.text = if (auf) "▾ Was wird gesendet?" else "▸ Was wird gesendet?"
            if (auf && !vorschauGeladen) {
                vorschauGeladen = true
                val app = a.applicationContext
                Thread {
                    val text = try { vorschauText(app) } catch (e: Exception) { "Vorschau nicht möglich (${e.javaClass.simpleName})" }
                    a.runOnUiThread { vorschau.text = text }
                }.start()
            }
        }

        var weiter = false   // Ergebnis-Dialog folgt: fertig erst nach diesem
        val d = RosenwegStil.dialog(a)
            .setTitle("Problem melden")
            .setView(ScrollView(a).apply { addView(inhalt) })
            .setPositiveButton("Senden", null)
            .setNegativeButton("Abbrechen", null)
            .create()
        d.setOnDismissListener { if (!weiter) fertig?.invoke() }
        d.setOnShowListener {
            val sendenKnopf = d.getButton(AlertDialog.BUTTON_POSITIVE)
            val abbrechen = d.getButton(AlertDialog.BUTTON_NEGATIVE)
            sendenKnopf.setOnClickListener {
                sendenKnopf.isEnabled = false
                abbrechen.isEnabled = false
                feld.isEnabled = false
                stand.setTextColor(f.onSurfaceVariant)
                stand.text = "Wird gesendet …"
                stand.visibility = View.VISIBLE
                val beschreibung = feld.text?.toString()
                val app = a.applicationContext
                Thread {
                    val e = senden(app, beschreibung)
                    a.runOnUiThread {
                        if (a.isFinishing || a.isDestroyed) return@runOnUiThread
                        if (e is Ergebnis.Gesendet) {
                            hinweisErledigt(app)
                            weiter = true
                            d.dismiss()
                            RosenwegStil.dialog(a).setTitle("Problem melden").setMessage(e.text)
                                .setPositiveButton("OK", null)
                                .setOnDismissListener { fertig?.invoke() }
                                .show()
                        } else {
                            // Fehler oder zu viele: Text im Dialog, nochmals oder abbrechen
                            stand.setTextColor(f.error)
                            stand.text = e.text
                            sendenKnopf.isEnabled = e !is Ergebnis.ZuViele
                            abbrechen.isEnabled = true
                            feld.isEnabled = true
                        }
                    }
                }.start()
            }
        }
        d.show()
        return d
    }

    /** Vorschau: Kopf als JSON, dazu das Ende des Protokolls. */
    private fun vorschauText(c: Context): String {
        val log = protokoll(c)
        val zeilen = log.trimEnd().lines()
        val ende = zeilen.takeLast(40).joinToString("\n")
        val kb = (log.toByteArray(Charsets.UTF_8).size + 1023) / 1024
        return kopf(c).toString(2) +
            "\n\nProtokoll: ${zeilen.size} Zeilen, $kb KB" + (if (zeilen.size > 40) " – die letzten 40:" else ":") +
            "\n" + ende.ifEmpty { "(leer)" }
    }
}

/**
 * Baustein "Problem melden" im Rosenweg-Abschnitt der Einstellungen (Aktion
 * ch.rosenweg4303.EINSTELLUNG im Manifest dieses Moduls): zeigt nur den Dialog.
 */
class ProblemMeldenActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Problembericht.dialog(this) { if (!isFinishing) finish() }
    }
}
