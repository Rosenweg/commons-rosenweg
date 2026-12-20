package ch.rosenweg4303.cloud

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Filter vor dem Senden eines Problemberichts: nichts Geheimes und keine Adressen verlassen das Handy. */
class ProblemFilterTest {
    private fun f(s: String) = ProblemFilter.saeubern(s)

    @Test
    fun bearerToken() {
        val r = f("Authorization: Bearer eyJhbGciOi.JIUzI1NiJ9-abc_def/123+x=")
        assertEquals("Authorization: Bearer ***", r)
        assertEquals("bearer ***", f("bearer abc.def").lowercase())
    }

    @Test
    fun oauthParameterInUrl() {
        val r = f("rueck: ch.rosenweg4303.phone:/anmeldung?code=a1b2c3&state=xyz789&iss=authentik")
        assertFalse(r.contains("a1b2c3"))
        assertFalse(r.contains("xyz789"))
        assertTrue(r.contains("code=***"))
        assertTrue(r.contains("state=***"))
        assertTrue(r.contains("iss=authentik"))
        assertEquals("code_verifier=*** x", f("code_verifier=Zm9vYmFy x"))
    }

    @Test
    fun tokensInFormularUndJson() {
        assertEquals("grant_type=refresh_token&refresh_token=***", f("grant_type=refresh_token&refresh_token=r3fr35h"))
        assertEquals("""{"access_token":"***","expires_in":300}""", f("""{"access_token":"eyJ.abc","expires_in":300}"""))
        assertEquals("""{"refresh_token" : "***"}""", f("""{"refresh_token" : "a\"b"}"""))
        assertEquals("id_token=***", f("id_token=eyJabc"))
    }

    @Test
    fun rosenwegAppToken() {
        assertEquals("zugang rw_app_***, ok", f("zugang rw_app_Abc123-_x, ok"))
        assertEquals("""{"zugang":"***"}""", f("""{"zugang":"rw_app_Abc123"}"""))
    }

    @Test
    fun passwoerter() {
        assertEquals("password=*** weiter", f("password=geheim123 weiter"))
        assertEquals("Passwort: *** ok", f("Passwort: Sonne!2026 ok"))
        assertEquals("passwort=***", f("passwort=x"))
        assertEquals("""{"app_passwort":"***"}""", f("""{"app_passwort":"AbCd-EfGh"}"""))
        assertEquals("""{"password":"***"}""", f("""{"password":"p@ss"}"""))
    }

    @Test
    fun emailAdressen() {
        assertEquals("angemeldet als <e-mail>", f("angemeldet als erika.muster@rosenweg4303.ch"))
        assertEquals("an <e-mail> und <e-mail>", f("an a.b+c@example.org und x_y@sub.domain.co.uk"))
    }

    @Test
    fun harmlosesBleibt() {
        val s = "2026-12-20T10:15:00.123+01:00 I/RosenwegAnmeldung: Rücksprung: error=-, Code da, Zustand passt"
        assertEquals(s, f(s))
        assertEquals("Token-Antwort 400", f("Token-Antwort 400"))
        assertEquals("zugang_token: nicht_angemeldet", f("zugang_token: nicht_angemeldet"))
        assertEquals("Refresh-Token abgelehnt (400) - Anmeldung verworfen", f("Refresh-Token abgelehnt (400) - Anmeldung verworfen"))
        assertEquals("Fehlercode=5", f("Fehlercode=5"))
        assertEquals("", f(""))
    }

    @Test
    fun zweimalFiltern() {
        val einmal = f("Bearer abc code=1 a@b.ch password=x")
        assertEquals(einmal, f(einmal))
    }
}
