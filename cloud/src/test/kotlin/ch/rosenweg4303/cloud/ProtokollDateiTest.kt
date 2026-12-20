package ch.rosenweg4303.cloud

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Ringpuffer der Logdatei (app.log -> app.log.1) und das Ende fuer den Bericht. */
class ProtokollDateiTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun schreibtUndLiest() {
        val d = ProtokollDatei(tmp.newFolder("rosenweg"), 1024)
        d.anhaengen("eins")
        d.anhaengen("zwei")
        assertEquals("eins\nzwei\n", d.ende(10_000))
    }

    @Test
    fun legtOrdnerAn() {
        val d = ProtokollDatei(java.io.File(tmp.root, "neu/rosenweg"), 1024)
        d.anhaengen("x")
        assertTrue(d.aktuell.isFile)
    }

    @Test
    fun drehtBeiGrenze() {
        val d = ProtokollDatei(tmp.newFolder("r"), 100)
        repeat(30) { d.anhaengen("zeile %02d ........".format(it)) }   // je 20 Byte
        assertTrue(d.alt.isFile)
        assertTrue(d.aktuell.length() <= 100 + 20)
        assertTrue(d.alt.length() <= 100 + 20)
        // Hoechstens zwei Dateien: aelteste Zeilen sind weg, neueste da
        val alles = d.ende(10_000)
        assertFalse(alles.contains("zeile 00"))
        assertTrue(alles.endsWith("zeile 29 ........\n"))
    }

    @Test
    fun endeBeginntMitGanzerZeile() {
        val d = ProtokollDatei(tmp.newFolder("e"), 10_000)
        repeat(10) { d.anhaengen("zeile $it abcdefghij") }
        val ende = d.ende(50)
        assertTrue(ende.length <= 50)
        assertTrue(ende.startsWith("zeile "))
        assertTrue(ende.endsWith("zeile 9 abcdefghij\n"))
    }

    @Test
    fun endeUeberBeideDateien() {
        val d = ProtokollDatei(tmp.newFolder("b"), 60)
        repeat(6) { d.anhaengen("z$it-----------------") }   // je 20 Byte: 3 je Datei
        val ende = d.ende(10_000)
        val zeilen = ende.trimEnd().lines()
        assertEquals(listOf("z3", "z4", "z5"), zeilen.takeLast(3).map { it.take(2) })
        assertTrue(zeilen.size >= 4)   // auch aus app.log.1
    }

    @Test
    fun leer() {
        assertEquals("", ProtokollDatei(tmp.newFolder("l"), 100).ende(100))
    }
}
