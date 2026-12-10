package ch.rosenweg4303.zustellung

/**
 * Warum die eigene Verbindung gilt. Kennungen und Texte wie rosenweg-basis `ZustellGrund`
 * (lib/src/zustellweg.dart) - die Regeln sind dort im README "Zustellweg" festgehalten und gelten
 * hier unveraendert.
 */
enum class Grund(val kennung: String, val text: String) {
    /** Die Person will sie (Einstellung). */
    WUNSCH("wunsch", "eingeschaltet"),

    /** Krisenmodus der Anlage (retained `sys/crisis`). */
    KRISE("krise", "Krisenmodus"),

    /** Keine Google-Play-Dienste auf dem Geraet. */
    KEINE_PLAY_DIENSTE("keine-play-dienste", "keine Google-Dienste auf dem Gerät"),

    /** FCM-Token nicht zu bekommen oder am Server nicht anzumelden. */
    FCM_FEHLT("fcm-fehlt", "Google-Meldungen gehen nicht"),

    /** Netz ohne bestaetigtes Internet, aber der Broker antwortet (WLAN Rosenweg in der Krise). */
    OHNE_INTERNET("ohne-internet", "offline");

    companion object {
        fun aus(kennung: String?): Grund? = entries.firstOrNull { it.kennung == kennung }
    }
}

/** Die Regeln als reine Funktionen (Tests: EntscheidungTest; Dart: zustellGrundAutomatisch/zustellGrund). */
object Entscheidung {
    /** Haltezeiten der Entprellung (Regel 4): zur eigenen Verbindung 30 s, zurueck zu FCM 3 min. */
    const val HALTEN_EIGEN_MS = 30_000L
    const val HALTEN_FCM_MS = 180_000L

    /**
     * Regel 3, erster Treffer gilt. [netzOhneInternet]: aktives Netz hat INTERNET, aber nicht
     * VALIDATED; [brokerErreichbar]: der Broker nimmt in diesem Netz innert 3 s eine TCP-Verbindung an.
     */
    fun automatisch(playDienste: Boolean, fcmOk: Boolean, netzOhneInternet: Boolean, brokerErreichbar: Boolean): Grund? =
        when {
            !playDienste -> Grund.KEINE_PLAY_DIENSTE
            !fcmOk -> Grund.FCM_FEHLT
            netzOhneInternet && brokerErreichbar -> Grund.OHNE_INTERNET
            else -> null
        }

    /** Regeln 1 und 2: Krise und Wunsch sofort, sonst der (entprellte) automatische Grund. null = FCM. */
    fun grund(angemeldet: Boolean, wunsch: Boolean, krise: Boolean, automatisch: Grund?): Grund? = when {
        !angemeldet -> null
        krise -> Grund.KRISE
        automatisch != null -> automatisch
        wunsch -> Grund.WUNSCH
        else -> null
    }

    /**
     * Stand der Entprellung: [auto] gilt; [kandidat] (Kennung, "-" = FCM) wurde seit [seit] gesehen.
     */
    data class Prellen(val auto: Grund? = null, val kandidat: String? = null, val seit: Long = 0)

    /**
     * Regel 4: ein neues automatisches Ergebnis gilt erst, wenn es zweimal gesehen wurde, mindestens
     * [HALTEN_EIGEN_MS] bzw. [HALTEN_FCM_MS] auseinander. -> neuer Stand und, wenn noch offen, nach
     * wie vielen ms erneut zu pruefen ist.
     */
    fun entprellen(z: Prellen, gesehen: Grund?, jetzt: Long): Pair<Prellen, Long?> {
        if (gesehen == z.auto) return Prellen(z.auto) to null
        val k = gesehen?.kennung ?: KEIN_GRUND
        val halten = if (gesehen != null) HALTEN_EIGEN_MS else HALTEN_FCM_MS
        if (z.kandidat == k && z.seit > 0 && jetzt - z.seit >= halten) return Prellen(gesehen) to null
        val neu = if (z.kandidat == k) z else Prellen(z.auto, k, jetzt)
        return neu to halten
    }

    private const val KEIN_GRUND = "-"
}
