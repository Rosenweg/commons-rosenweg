package ch.rosenweg4303.cloud

import ch.rosenweg4303.cloud.RosenwegAnmeldung.Erneuern
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Antworten von Authentik beim Erneuern: wann ist die Anmeldung weg, wann nur spaeter nochmals? */
class ErneuernTest {
    private fun e(code: Int, text: String) = RosenwegAnmeldung.erneuernErgebnis(code, text)

    @Test
    fun neuesToken() = assertEquals(Erneuern.OK, e(200, """{"access_token":"a","refresh_token":"r"}"""))

    @Test
    fun schonBenutztesTokenVerwirft() {
        // Authentik: widerrufenes (rotiertes) Refresh-Token erneut benutzt
        assertEquals(Erneuern.UNGUELTIG, e(400, """{"error": "invalid_grant", "error_description": "The provided authorization grant or refresh token is invalid"}"""))
        assertEquals(Erneuern.UNGUELTIG, e(400, """{"error":"invalid_grant"}"""))
        assertEquals(Erneuern.UNGUELTIG, e(401, """{"error":"invalid_client"}"""))
    }

    @Test
    fun voruebergehendeFehlerBehaltenDieAnmeldung() {
        assertEquals(Erneuern.SPAETER, e(500, """{"error":"invalid_grant"}"""))
        assertEquals(Erneuern.SPAETER, e(502, "<html>Bad Gateway</html>"))
        assertEquals(Erneuern.SPAETER, e(429, ""))
        assertEquals(Erneuern.SPAETER, e(400, """{"error":"invalid_request"}"""))
        assertEquals(Erneuern.SPAETER, e(403, "CrowdSec"))
    }

    @Test
    fun tokenAufrufOhneStillesWiederholen() =
        assertFalse(RosenwegAnmeldung.tokenHttp.retryOnConnectionFailure)
}
