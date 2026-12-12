package ch.rosenweg4303.cloud.dav

import android.util.Log
import java.util.UUID

/**
 * Ablage der Nextcloud-Kontakte IN DER APP statt im Android-Adressbuch (Entscheid Stefan 12.12.2026:
 * auf privaten Handys verbindet sich nichts mit dem Telefon, Kontakte tauschen nur die Rosenweg-Apps
 * untereinander). Die App setzt diese Schnittstelle um (Rosenweg Kontakte: Room-Datenbank von Fossify),
 * [SpeicherKontakteAbgleich] gleicht sie mit den CardDAV-Adressbuechern ab.
 *
 * Wer merkt, was lokal geaendert wurde? Der Speicher: er vergleicht den aktuellen Kontakt mit dem
 * Stand nach dem letzten Abgleich (z.B. per Pruefsumme). Geloeschte Kontakte mit Server-Adresse
 * meldet er unter [geloeschte], bis [geloeschtErledigt] kommt.
 */
interface KontakteSpeicher {
    /**
     * Ein Kontakt samt Abgleich-Stand. [href] null = neu in der App angelegt (noch nie hochgeladen),
     * [geaendert] = lokal anders als nach dem letzten Abgleich.
     */
    data class Eintrag(
        val id: Long,
        val href: String?,
        val etag: String,
        val uid: String?,
        val buch: String?,
        val geaendert: Boolean,
    )

    /** In der App geloeschter Kontakt, der auf dem Server noch liegt. */
    data class Geloescht(val href: String, val etag: String)

    fun eintraege(): List<Eintrag>
    fun geloeschte(): List<Geloescht>

    /** Kontakt fuer den Server (mit [uid]); Felder, die die App nicht kennt, aus dem letzten Server-Stand. */
    fun lesen(id: Long, uid: String): VKontakt?

    /** Server-Fassung uebernehmen (neu oder ueber [vorhanden]); gilt danach als nicht geaendert. -> id */
    fun einspielen(k: VKontakt, href: String, etag: String, buch: String, nurLesen: Boolean, vorhanden: Long?): Long

    /** Hochgeladen: neue Adresse/ETag merken; der Kontakt gilt als nicht geaendert. */
    fun hochgeladen(id: Long, href: String, etag: String, uid: String, buch: String)

    /** Lokale Fassung verwerfen: beim naechsten Herunterladen kommt die Server-Fassung (ETag leeren, nicht geaendert). */
    fun zuruecksetzen(id: Long)

    /** Kontakt lokal entfernen (auf dem Server geloescht, Buch weg, nicht speicherbar). */
    fun entfernen(id: Long)

    fun geloeschtErledigt(href: String)

    /** sync-token und ctag je Buch (null = keiner). */
    fun stand(buch: String): Pair<String?, String?>
    fun standSetzen(buch: String, token: String?, ctag: String)
}

/**
 * CardDAV <-> [KontakteSpeicher], gleiche Regeln wie [KontakteAbgleich] (der fuers Android-Adressbuch
 * auf den geteilten Telefonen bleibt):
 * - Zuerst hoch: geloeschte, geaenderte und neue Kontakte per DELETE/PUT mit If-Match. 412: der Server
 *   gewinnt, die lokale Fassung kommt ins Protokoll. Neue Kontakte ins Standardbuch. Nur-Lesen-Buecher:
 *   Aenderungen werden zurueckgesetzt.
 * - Dann herunter, inkrementell: WebDAV-Sync je Buch, sonst ETag-Vergleich. Lokal geaenderte Kontakte
 *   werden nie ueberschrieben.
 * Ohne Android-Laufzeit pruefbar (ausser Log). Blockiert - im Hintergrund aufrufen.
 */
class SpeicherKontakteAbgleich(
    private val dav: NextcloudDav,
    private val speicher: KontakteSpeicher,
    private val melden: (typ: AbgleichProtokoll.Typ, titel: String, text: String, href: String?, daten: String?) -> Unit,
) {
    private companion object {
        const val TAG = "RosenwegKontakte"
        const val VCF = "text/vcard; charset=utf-8"
    }

    fun abgleichen(): KontakteAbgleich.Ergebnis {
        val buecher = dav.sammlungen(NextcloudDav.Art.ADRESSEN).filter { KontakteAbbildung.abgleichen(it) }
        val (hoch, nachholen, konflikte) = hochladen(buecher)
        var n = 0
        var weg = 0
        for (b in buecher) {
            try {
                val (a, w) = herunterladen(b, nachholen.filter { it.startsWith(b.url) }.toSet())
                n += a; weg += w
            } catch (e: ch.rosenweg4303.cloud.NextcloudFehler) {
                if (e.anmeldungNoetig) throw e
                log("${b.name}: ${e.message}")
            }
        }
        // Kontakte aus Buechern, die es nicht mehr gibt
        val urls = buecher.map { it.url }.toSet()
        speicher.eintraege().filter { it.href != null && it.buch != null && dav.absolut(it.buch) !in urls }.forEach {
            speicher.entfernen(it.id); weg++
        }
        log("Adressbuecher: ${buecher.size}, hoch $hoch, herunter $n, geloescht $weg, Konflikte $konflikte")
        return KontakteAbgleich.Ergebnis(buecher.size, hoch, n, weg, konflikte)
    }

    /** Verworfene lokale Fassung aus dem Protokoll in die Nextcloud schreiben (ueberschreibt), dann abgleichen. */
    fun wiederherstellen(href: String, daten: String): Boolean {
        dav.schreiben(href, "", daten, VCF) ?: return false
        speicher.eintraege().mapNotNull { it.buch }.toSet().forEach { speicher.standSetzen(it, null, "") }
        abgleichen()
        return true
    }

    private fun log(s: String) = try { Log.i(TAG, s) } catch (e: RuntimeException) { println("$TAG: $s") }

    // ─── hoch ───────────────────────────────────────────────────────────────

    private fun hochladen(buecher: List<NextcloudDav.Sammlung>): Triple<Int, Set<String>, Int> {
        val standard = KontakteAbbildung.standardBuch(buecher)
        val nachholen = mutableSetOf<String>()
        var n = 0
        var konflikte = 0
        for (g in speicher.geloeschte()) {
            val href = buecher.firstNotNullOfOrNull { NextcloudDav.inSammlung(g.href, it.url) }
            try {
                if (href != null && buecher.first { href.startsWith(it.url) }.nurLesen) {
                    melden(AbgleichProtokoll.Typ.NUR_LESEN, "Kontakt", "Das Adressbuch ist nur lesbar – der Kontakt kommt zurück.", href, null)
                    nachholen.add(href)
                } else if (href != null && !dav.loeschen(href, g.etag)) {
                    melden(AbgleichProtokoll.Typ.KONFLIKT, "Kontakt", "Hier gelöscht, in der Nextcloud inzwischen geändert – der Kontakt bleibt.", href, null)
                    nachholen.add(href); konflikte++
                }
                speicher.geloeschtErledigt(g.href); n++
            } catch (e: ch.rosenweg4303.cloud.NextcloudFehler) {
                if (e.anmeldungNoetig) throw e
                log("loeschen: ${e.code}")
                if (e.code in 400..499 && e.code != 408 && e.code != 429) speicher.geloeschtErledigt(g.href)
            }
        }
        for (e in speicher.eintraege().filter { it.geaendert || it.href == null }) {
            val href = buecher.firstNotNullOfOrNull { NextcloudDav.inSammlung(e.href, it.url) }
            val buchUrl = href?.let { h -> buecher.first { h.startsWith(it.url) }.url }
                ?: e.buch?.let { dav.absolut(it) }?.takeIf { u -> buecher.any { it.url == u } } ?: standard?.url
            val buch = buecher.firstOrNull { it.url == buchUrl }
            var name = ""
            try {
                val k = speicher.lesen(e.id, e.uid?.takeIf { it.isNotEmpty() } ?: UUID.randomUUID().toString()) ?: continue
                name = k.anzeigename
                if (buch == null || buch.nurLesen) {
                    melden(AbgleichProtokoll.Typ.NUR_LESEN, name,
                        if (buch == null) "Kein beschreibbares Adressbuch – nicht gespeichert." else "Das Adressbuch \"${buch.name}\" ist nur lesbar – die Änderung wurde zurückgesetzt.",
                        href, VCard.schreiben(k))
                    if (href != null) {
                        speicher.zuruecksetzen(e.id); nachholen.add(href)
                    } else speicher.entfernen(e.id)
                    continue
                }
                val vcf = VCard.schreiben(k)
                val ziel = href ?: dav.absolut(buch.url + NextcloudDav.dateiname(k.uid, ".vcf"))
                val neu = dav.schreiben(ziel, if (href == null) null else e.etag, vcf, VCF)
                if (neu == null) {
                    melden(AbgleichProtokoll.Typ.KONFLIKT, name, "In der Nextcloud inzwischen geändert – die Fassung der Nextcloud gilt.", ziel, vcf)
                    if (href != null) speicher.zuruecksetzen(e.id) else speicher.entfernen(e.id)
                    nachholen.add(ziel); konflikte++
                    continue
                }
                speicher.hochgeladen(e.id, ziel, neu, k.uid, buch.url)
                if (neu.isEmpty()) nachholen.add(ziel)
                n++
            } catch (x: ch.rosenweg4303.cloud.NextcloudFehler) {
                if (x.anmeldungNoetig) throw x
                log("hoch: ${x.code}")
                if (x.code in 400..499 && x.code != 408 && x.code != 429) {
                    melden(AbgleichProtokoll.Typ.FEHLER, name.ifEmpty { "Kontakt" }, "Von der Nextcloud abgelehnt (${x.code}).", href, null)
                    if (href != null) {
                        speicher.zuruecksetzen(e.id); nachholen.add(href)
                    }
                }
            }
        }
        return Triple(n, nachholen, konflikte)
    }

    // ─── herunter ───────────────────────────────────────────────────────────

    private fun herunterladen(b: NextcloudDav.Sammlung, nachholen: Set<String>): Pair<Int, Int> {
        val (altToken, altCtag) = speicher.stand(b.url)
        if (nachholen.isEmpty()) {
            if (b.syncToken.isNotEmpty() && b.syncToken == altToken) return 0 to 0
            if (b.syncToken.isEmpty() && b.ctag.isNotEmpty() && b.ctag == altCtag) return 0 to 0
        }
        val lokal = speicher.eintraege().mapNotNull { e -> NextcloudDav.inSammlung(e.href, b.url)?.let { it to e } }.toMap()
        var token: String?
        var geaendert: Map<String, String>
        var geloescht: Set<String>
        try {
            if (b.syncToken.isEmpty()) throw NextcloudDav.TokenUngueltig(0)
            val a = dav.aenderungen(b.url, altToken.orEmpty())
            geaendert = a.geaendert
            geloescht = if (altToken.isNullOrEmpty()) lokal.keys - a.geaendert.keys else a.geloescht
            token = a.token
        } catch (e: NextcloudDav.TokenUngueltig) {
            val alle = dav.etags(b.url)
            geaendert = alle
            geloescht = lokal.keys - alle.keys
            token = b.syncToken.ifEmpty { null }
        }
        val holen = (geaendert.filter { (h, e) -> lokal[h]?.let { it.etag != e || e.isEmpty() } ?: true }.keys + nachholen)
            .filter { lokal[it]?.geaendert != true }
        var n = 0
        val bekommen = mutableSetOf<String>()
        for (o in dav.holen(b.url, NextcloudDav.Art.ADRESSEN, holen)) {
            bekommen.add(o.href)
            val k = VCard.lesen(o.daten)
            val vorhanden = lokal[o.href]?.id
            if (k == null || k.istGruppe) {
                vorhanden?.let { speicher.entfernen(it) }
                continue
            }
            try {
                speicher.einspielen(k, o.href, o.etag, b.url, b.nurLesen, vorhanden); n++
            } catch (e: Exception) {
                log("Kontakt ${o.href}: ${e.javaClass.simpleName} ${e.message}")
            }
        }
        var w = 0
        for (h in geloescht + nachholen.filter { it !in bekommen }) {
            val z = lokal[h] ?: continue
            if (z.geaendert) continue
            speicher.entfernen(z.id); w++
        }
        speicher.standSetzen(b.url, token, b.ctag)
        return n to w
    }
}
