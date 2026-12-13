package ch.rosenweg4303.cloud.dav

import ch.rosenweg4303.cloud.Konto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * [SpeicherKontakteAbgleich] gegen einen echten CardDAV-Server (wie [DavServerTest] nur mit
 * DAV_TEST_URL, z.B. lokaler Radicale). Der Speicher ist hier eine Liste im Speicher und erkennt
 * Aenderungen wie die App: Vergleich mit dem Stand nach dem letzten Abgleich.
 */
class SpeicherKontakteAbgleichTest {
    private val url = System.getenv("DAV_TEST_URL")
    private val nextcloud = System.getenv("DAV_TEST_NEXTCLOUD") == "1"

    /** Eigener Benutzer je Lauf (Radicale ohne Anmeldung): nur das Test-Adressbuch ist da. */
    private fun dav(): NextcloudDav {
        assumeTrue("DAV_TEST_URL nicht gesetzt", !url.isNullOrEmpty())
        val benutzer = System.getenv("DAV_TEST_BENUTZER") ?: "speicher${System.currentTimeMillis()}"
        val konto = Konto(url!!.trimEnd('/'), benutzer, System.getenv("DAV_TEST_PASSWORT") ?: "egal")
        return NextcloudDav(konto, "Rosenweg Test", if (nextcloud) null else url.trimEnd('/') + "/$benutzer/")
    }

    private class Zeile(var k: VKontakt, var href: String?, var etag: String, var buch: String?, var abgeglichen: VKontakt?)

    /** Speicher wie in der App: geaendert = anders als nach dem letzten Abgleich. */
    private class Liste : KontakteSpeicher {
        val zeilen = linkedMapOf<Long, Zeile>()
        val weg = mutableListOf<KontakteSpeicher.Geloescht>()
        val staende = mutableMapOf<String, Pair<String?, String>>()
        private var naechste = 1L

        fun neu(k: VKontakt): Long = (naechste++).also { zeilen[it] = Zeile(k, null, "", null, null) }
        fun aendern(id: Long, f: (VKontakt) -> VKontakt) { zeilen.getValue(id).let { it.k = f(it.k) } }
        fun loeschen(id: Long) {
            val z = zeilen.remove(id)!!
            z.href?.let { weg.add(KontakteSpeicher.Geloescht(it, z.etag)) }
        }
        fun nachName(n: String) = zeilen.entries.firstOrNull { it.value.k.anzeigename == n }

        override fun eintraege() = zeilen.map { (id, z) ->
            KontakteSpeicher.Eintrag(id, z.href, z.etag, z.abgeglichen?.uid ?: z.k.uid, z.buch, z.abgeglichen != null && z.abgeglichen != z.k)
        }
        override fun geloeschte() = weg.toList()
        override fun lesen(id: Long, uid: String) = zeilen[id]?.k?.copy(uid = uid)
        override fun einspielen(k: VKontakt, href: String, etag: String, buch: String, nurLesen: Boolean, vorhanden: Long?): Long {
            val id = vorhanden ?: naechste++
            zeilen[id] = Zeile(k, href, etag, buch, k)
            return id
        }
        override fun hochgeladen(id: Long, href: String, etag: String, uid: String, buch: String) {
            zeilen.getValue(id).let { it.href = href; it.etag = etag; it.buch = buch; it.k = it.k.copy(uid = uid); it.abgeglichen = it.k }
        }
        override fun zuruecksetzen(id: Long) { zeilen.getValue(id).let { it.etag = ""; it.abgeglichen = it.k } }
        override fun entfernen(id: Long) { zeilen.remove(id) }
        override fun geloeschtErledigt(href: String) { weg.removeAll { it.href == href } }
        override fun stand(buch: String) = staende[buch]?.let { it.first to it.second } ?: (null to null)
        override fun standSetzen(buch: String, token: String?, ctag: String) { staende[buch] = token to ctag }
    }

    @Test
    fun vollerZyklus() {
        val d = dav()
        val b = d.adressbuchAnlegen("TEST Rosenweg-Speicher")
        val meldungen = mutableListOf<Pair<AbgleichProtokoll.Typ, String>>()
        val s = Liste()
        val abgleich = SpeicherKontakteAbgleich(d, s) { typ, titel, _, _, _ -> meldungen.add(typ to titel) }
        try {
            // auf dem Server angelegt, mit einer Zeile, die die App nicht kennt
            val annaHref = d.absolut(b + "anna.vcf")
            assertNotNull(d.schreiben(annaHref, null, VCard.schreiben(VKontakt("anna", "Anna Muster", "Anna", "Muster",
                telefone = listOf(VEintrag(listOf("cell"), "+41 79 111 11 11")), unbekannt = listOf("X-RW-TEST:1"))), "text/vcard"))

            // 1. herunter
            var e = abgleich.abgleichen()
            assertEquals(1, e.herunter)
            val (annaId, anna) = s.nachName("Anna Muster")!!
            assertTrue("X-RW-TEST:1" in anna.k.unbekannt)

            // 2. lokal: Anna aendern, Bruno neu
            s.aendern(annaId) { it.copy(telefone = listOf(VEintrag(listOf("cell"), "+41 79 222 22 22"))) }
            val brunoId = s.neu(VKontakt("", "Bruno Beispiel", "Bruno", "Beispiel", telefone = listOf(VEintrag(listOf("home"), "061 000 00 00"))))
            e = abgleich.abgleichen()
            assertEquals(2, e.hoch)
            val server = d.etags(b).keys.map { VCard.lesen(d.holen(b, NextcloudDav.Art.ADRESSEN, listOf(it)).single().daten)!! }
            assertEquals(setOf("Anna Muster", "Bruno Beispiel"), server.map { it.anzeigename }.toSet())
            val annaServer = server.first { it.anzeigename == "Anna Muster" }
            assertEquals("+41 79 222 22 22", annaServer.telefone.single().wert)
            assertTrue("unbekannte Zeile bleibt", "X-RW-TEST:1" in annaServer.unbekannt)
            assertNotNull(s.zeilen.getValue(brunoId).href)

            // 3. Server aendert Anna, lokal wird Bruno geloescht
            val annaEtag = d.etags(b).getValue(annaHref)
            assertNotNull(d.schreiben(annaHref, annaEtag, VCard.schreiben(annaServer.copy(notiz = "vom Server")), "text/vcard"))
            s.loeschen(brunoId)
            e = abgleich.abgleichen()
            assertEquals("vom Server", s.zeilen.getValue(annaId).k.notiz)
            assertEquals(setOf(annaHref), d.etags(b).keys)
            assertTrue(s.weg.isEmpty())

            // 4. Konflikt: beide aendern Anna -> der Server gewinnt, Eintrag im Protokoll
            val etag2 = d.etags(b).getValue(annaHref)
            val annaJetzt = VCard.lesen(d.holen(b, NextcloudDav.Art.ADRESSEN, listOf(annaHref)).single().daten)!!
            assertNotNull(d.schreiben(annaHref, etag2, VCard.schreiben(annaJetzt.copy(notiz = "Server gewinnt")), "text/vcard"))
            s.aendern(annaId) { it.copy(notiz = "lokal") }
            abgleich.abgleichen()
            assertEquals(AbgleichProtokoll.Typ.KONFLIKT to "Anna Muster", meldungen.last())
            assertEquals("Server gewinnt", s.zeilen.getValue(annaId).k.notiz)
            assertTrue(s.eintraege().none { it.geaendert })

            // 5. auf dem Server geloescht -> lokal weg
            assertTrue(d.loeschen(annaHref, d.etags(b).getValue(annaHref)))
            e = abgleich.abgleichen()
            assertEquals(1, e.geloescht)
            assertTrue(s.zeilen.isEmpty())

            // 6. ohne Aenderungen: nichts zu tun
            e = abgleich.abgleichen()
            assertEquals(0, e.hoch + e.herunter + e.geloescht)
        } finally {
            d.sammlungLoeschen(b)
        }
    }
}
