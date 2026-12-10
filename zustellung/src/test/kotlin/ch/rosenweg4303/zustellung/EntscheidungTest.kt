package ch.rosenweg4303.zustellung

import ch.rosenweg4303.zustellung.Entscheidung.Prellen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Dieselben Faelle wie rosenweg-basis test/zustellweg_test.dart. */
class EntscheidungTest {
    private fun auto(play: Boolean = true, fcm: Boolean = true, ohne: Boolean = false, broker: Boolean = false) =
        Entscheidung.automatisch(play, fcm, ohne, broker)

    @Test
    fun automatischErsterTrefferGilt() {
        assertNull(auto())
        assertEquals(Grund.KEINE_PLAY_DIENSTE, auto(play = false, fcm = false, ohne = true, broker = true))
        assertEquals(Grund.FCM_FEHLT, auto(fcm = false, ohne = true, broker = true))
        assertEquals(Grund.OHNE_INTERNET, auto(ohne = true, broker = true))
        // ohne Internet, aber kein Broker: die eigene Verbindung kaeme auch nicht durch
        assertNull(auto(ohne = true, broker = false))
        // Broker allein genuegt nicht, solange das Internet bestaetigt ist
        assertNull(auto(broker = true))
    }

    @Test
    fun gesamtregel() {
        assertNull(Entscheidung.grund(angemeldet = false, wunsch = true, krise = true, automatisch = Grund.FCM_FEHLT))
        assertEquals(Grund.KRISE, Entscheidung.grund(true, wunsch = true, krise = true, automatisch = Grund.FCM_FEHLT))
        assertEquals(Grund.FCM_FEHLT, Entscheidung.grund(true, wunsch = true, krise = false, automatisch = Grund.FCM_FEHLT))
        assertEquals(Grund.WUNSCH, Entscheidung.grund(true, wunsch = true, krise = false, automatisch = null))
        assertNull(Entscheidung.grund(true, wunsch = false, krise = false, automatisch = null))
    }

    @Test
    fun entprellenZurEigenenVerbindung() {
        var z = Prellen()
        val (z1, nochmal) = Entscheidung.entprellen(z, Grund.OHNE_INTERNET, 1_000)
        assertNull(z1.auto)
        assertEquals(Entscheidung.HALTEN_EIGEN_MS, nochmal)
        z = z1
        // zu frueh: gilt noch nicht
        assertNull(Entscheidung.entprellen(z, Grund.OHNE_INTERNET, 20_000).first.auto)
        // zweimal gesehen, 30 s auseinander: gilt
        val (z2, fertig) = Entscheidung.entprellen(z, Grund.OHNE_INTERNET, 31_000)
        assertEquals(Grund.OHNE_INTERNET, z2.auto)
        assertNull(fertig)
    }

    @Test
    fun entprellenZurueckZuFcmDauertDreiMinuten() {
        val z = Prellen(auto = Grund.OHNE_INTERNET)
        val (z1, nochmal) = Entscheidung.entprellen(z, null, 1_000)
        assertEquals(Entscheidung.HALTEN_FCM_MS, nochmal)
        assertEquals(Grund.OHNE_INTERNET, Entscheidung.entprellen(z1, null, 61_000).first.auto)
        assertNull(Entscheidung.entprellen(z1, null, 181_000).first.auto)
        // zwischendurch wieder der alte Grund: Kandidat verworfen
        val zurueck = Entscheidung.entprellen(z1, Grund.OHNE_INTERNET, 90_000).first
        assertEquals(Prellen(Grund.OHNE_INTERNET), zurueck)
    }

    @Test
    fun kennungenWieDart() {
        assertEquals(
            listOf("wunsch", "krise", "keine-play-dienste", "fcm-fehlt", "ohne-internet"),
            Grund.entries.map { it.kennung }
        )
        assertEquals(Grund.OHNE_INTERNET, Grund.aus("ohne-internet"))
        assertEquals("offline", Grund.OHNE_INTERNET.text)
    }
}
