package ch.rosenweg4303.cloud

/**
 * Entfernt Geheimnisse und Adressen aus Logzeilen und Beschreibung, bevor ein [Problembericht]
 * das Handy verlaesst (Plan "Problem melden" 3): Bearer-Tokens, OAuth-Parameter (code, state,
 * code_verifier, refresh_token, access_token, id_token), Rosenweg-App-Tokens (rw_app_…),
 * Passwoerter (password, passwort, app_passwort) und alle E-Mail-Adressen. Ohne Android (JVM-Tests).
 */
object ProblemFilter {
    private const val WEG = "***"

    /** Schluessel, deren Wert nie mitgehen darf (Query, Formular, JSON, "schluessel: wert"). */
    private const val SCHLUESSEL =
        "code|state|code_verifier|refresh_token|access_token|id_token|token|zugang|app_passwort|app_password|password|passwort|pw|secret"

    private val MUSTER: List<Pair<Regex, String>> = listOf(
        // Authorization: Bearer eyJ…
        Regex("(?i)\\bBearer\\s+[A-Za-z0-9._~+/=-]+") to "Bearer $WEG",
        // Rosenweg-App-Token, auch ohne Schluessel davor
        Regex("\\brw_app_[A-Za-z0-9._~+/=-]*") to "rw_app_$WEG",
        // JSON: "refresh_token": "…"  /  "password":"…"
        Regex("(?i)(\"(?:$SCHLUESSEL)\"\\s*:\\s*)\"(?:[^\"\\\\]|\\\\.)*\"") to "$1\"$WEG\"",
        // Query/Formular/Text: code=… , passwort: … (bis &, Leerzeichen, Komma, Anfuehrungszeichen)
        Regex("(?i)(?<![A-Za-z0-9_])((?:$SCHLUESSEL))(\\s*[=:]\\s*)(?!\\*\\*\\*|\")[^\\s&,;\"'<>)}\\]]+") to "$1$2$WEG",
        // E-Mail-Adressen (auch die eigene; die Technik sieht die Person am Token)
        Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(?:\\.[A-Za-z0-9-]+)*\\.[A-Za-z]{2,}") to "<e-mail>",
    )

    @JvmStatic
    fun saeubern(text: String): String = MUSTER.fold(text) { t, (re, ersatz) -> re.replace(t, ersatz) }
}
