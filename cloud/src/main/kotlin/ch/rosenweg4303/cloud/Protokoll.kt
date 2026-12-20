package ch.rosenweg4303.cloud

import android.content.Context
import android.util.Log
import java.io.File
import java.io.RandomAccessFile
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Kleine Logdatei der Rosenweg-Module und der App (Plan "Problem melden", Welle 4): nur eigene
 * Zeilen, kein ganzes Logcat. Jede Zeile geht wie bisher ins Logcat und zusaetzlich nach
 * `filesDir/rosenweg/app.log`; ab [MAX_BYTES] wird sie zu `app.log.1` (die alte .1 faellt weg).
 * [Problembericht] schickt die letzten 200 KB davon mit.
 *
 *     Protokoll.i("MeineApp", "Abgleich fertig: 12 Kontakte")
 *
 * Nie Tokens, Codes, Passwoerter oder Inhalte loggen. Zur Sicherheit laeuft jede Zeile vor dem
 * Schreiben durch [ProblemFilter] (der Bericht filtert vor dem Senden nochmals).
 *
 * Wohin geschrieben wird, weiss das Protokoll erst mit einem Context: die Module rufen
 * [einrichten] selbst (Anmeldung, Anmeldeschirm, Begleit-App); eine App kann es in
 * Application.onCreate tun. Zeilen davor bleiben im Speicher (hoechstens [VORLAUF] Zeilen) und
 * kommen dann in die Datei.
 */
object Protokoll {
    /** Groesse von app.log, bevor sie zu app.log.1 wird (zusammen also hoechstens ~1 MB). */
    const val MAX_BYTES = 512L * 1024
    private const val VORLAUF = 200

    @Volatile private var datei: ProtokollDatei? = null
    private val vorlauf = ArrayDeque<String>()
    private val schreiber = Executors.newSingleThreadExecutor { r ->
        Thread(r, "RosenwegProtokoll").apply { isDaemon = true }
    }
    private val ZEIT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSXXX")

    /** Ordner festlegen (einmal je Prozess wirksam; spaetere Aufrufe kosten fast nichts). */
    @JvmStatic
    fun einrichten(c: Context) {
        if (datei != null) return
        val ordner = File(c.applicationContext.filesDir, "rosenweg")
        synchronized(this) {
            if (datei != null) return
            val d = ProtokollDatei(ordner, MAX_BYTES)
            val alt = vorlauf.toList()
            vorlauf.clear()
            datei = d
            if (alt.isNotEmpty()) schreiber.execute { alt.forEach { d.anhaengen(it) } }
        }
    }

    @JvmStatic
    fun i(tag: String, text: String) = zeile('I', tag, text, null)

    @JvmStatic
    @JvmOverloads
    fun w(tag: String, text: String, fehler: Throwable? = null) = zeile('W', tag, text, fehler)

    @JvmStatic
    @JvmOverloads
    fun e(tag: String, text: String, fehler: Throwable? = null) = zeile('E', tag, text, fehler)

    private fun zeile(stufe: Char, tag: String, text: String, fehler: Throwable?) {
        // Nur die Art des Fehlers, keine Meldung: die kann Adressen oder Antworten enthalten
        val voll = if (fehler != null) "$text (${fehler.javaClass.simpleName})" else text
        try {
            when (stufe) {
                'E' -> Log.e(tag, voll)
                'W' -> Log.w(tag, voll)
                else -> Log.i(tag, voll)
            }
        } catch (e: RuntimeException) {
            // JVM-Tests ohne Android: Log ist dort nicht vorhanden
        }
        val z = "${OffsetDateTime.now().truncatedTo(ChronoUnit.MILLIS).format(ZEIT)} $stufe/$tag: " +
            ProblemFilter.saeubern(voll).replace('\n', ' ')
        val d = datei
        if (d == null) {
            synchronized(this) {
                val d2 = datei
                if (d2 == null) {
                    vorlauf.addLast(z)
                    while (vorlauf.size > VORLAUF) vorlauf.removeFirst()
                    return
                }
                schreiber.execute { d2.anhaengen(z) }
            }
            return
        }
        schreiber.execute { d.anhaengen(z) }
    }

    /**
     * Die letzten [maxBytes] des Protokolls (app.log.1 + app.log), ab einem Zeilenanfang.
     * Blockierend (wartet, bis alles Ausstehende geschrieben ist) - nicht im UI-Thread.
     */
    @JvmStatic
    fun ende(c: Context, maxBytes: Int): String {
        einrichten(c)
        val d = datei ?: return ""
        return try {
            schreiber.submit<String> { d.ende(maxBytes) }.get(5, TimeUnit.SECONDS)
        } catch (e: Exception) {
            ""
        }
    }
}

/** Datei-Teil von [Protokoll], ohne Android (JVM-Tests). Nur aus einem Thread benutzen. */
internal class ProtokollDatei(private val ordner: File, private val max: Long) {
    val aktuell = File(ordner, "app.log")
    val alt = File(ordner, "app.log.1")

    fun anhaengen(zeile: String) {
        try {
            if (!ordner.isDirectory) ordner.mkdirs()
            if (aktuell.length() >= max) {
                alt.delete()
                aktuell.renameTo(alt)
            }
            aktuell.appendText(zeile + "\n", Charsets.UTF_8)
        } catch (e: java.io.IOException) {
            // Protokoll darf die App nie stoeren (Speicher voll o.ae.)
        }
    }

    fun ende(maxBytes: Int): String {
        val teile = ArrayList<ByteArray>()
        var rest = maxBytes.toLong()
        for (f in listOf(aktuell, alt)) {
            if (rest <= 0 || !f.isFile) continue
            val laenge = f.length()
            val n = minOf(laenge, rest)
            val b = ByteArray(n.toInt())
            try {
                RandomAccessFile(f, "r").use { r ->
                    r.seek(laenge - n)
                    r.readFully(b)
                }
            } catch (e: java.io.IOException) {
                continue
            }
            teile.add(0, b)
            rest -= n
        }
        val alles = teile.fold(ByteArray(0)) { a, b -> a + b }
        val text = String(alles, Charsets.UTF_8)
        // Abgeschnitten (mehr als maxBytes vorhanden): erst ab der naechsten ganzen Zeile
        val gesamt = (if (aktuell.isFile) aktuell.length() else 0) + (if (alt.isFile) alt.length() else 0)
        if (gesamt <= maxBytes) return text
        val nl = text.indexOf('\n')
        return if (nl >= 0) text.substring(nl + 1) else text
    }
}
