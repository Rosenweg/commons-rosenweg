# Rosenweg Zustellung (`ch.rosenweg4303:zustellung`)

Stand 10.12.2026, Entscheid Stefan 09.12.2026: Meldungen („geändert, jetzt holen“) kommen
normal über Google (**FCM**). Kann FCM nicht zustellen, schaltet die App **von selbst** auf eine
**eigene MQTT-Verbindung** zum Rosenweg-Broker um und wieder zurück, sobald FCM geht.

Das Modul entscheidet **und** baut die Verbindung (Vordergrund-Dienst `ZustellungDienst`). Die
Regeln sind dieselben wie in rosenweg-basis `Zustellweg` (Flutter, README „Zustellweg“); dort
stehen sie verbindlich, hier in `Entscheidung.kt` mit denselben Kennungen und Texten. Änderungen
immer in beiden.

## Regeln

1. Nichts, solange die App `Zustellung.einrichten` nicht aufgerufen hat oder niemand angemeldet
   ist (`Anbindung.angemeldet`).
2. Eigene Verbindung = **Krise** ODER **automatisch** ODER **Wunsch** (Einstellung „Immer eigene
   Verbindung“, Standard aus). Angezeigter Grund in dieser Reihenfolge.
3. **Automatisch**, erster Treffer gilt:
   1. keine Google-Play-Dienste (`GoogleApiAvailability`, wenn die App sie mitbringt, sonst Paket
      `com.google.android.gms` vorhanden und an) → `keine-play-dienste`
   2. die App meldet FCM kaputt (Token nicht zu bekommen oder am Server nicht anzumelden;
      `Zustellung.fcm(c, false)`, gilt bis `fcm(c, true)`) → `fcm-fehlt`
   3. aktives Netz hat `NET_CAPABILITY_INTERNET`, aber **nicht** `NET_CAPABILITY_VALIDATED`, **und**
      der Broker (Standard `mqtt.rosenweg4303.ch:443`, sonst Host aus dem letzten Zugang) nimmt in
      diesem Netz innert 3 s eine TCP-Verbindung an → `ohne-internet`
   4. sonst FCM.
4. **Entprellen:** ein neues Ergebnis von 3. gilt erst, wenn es zweimal gesehen wurde, mindestens
   **30 s** auseinander (zur eigenen Verbindung) bzw. **3 min** (zurück zu FCM). Wunsch, Krise und
   Abmelden wirken sofort.
5. **Wann geprüft wird:** beim Einrichten (jeder Prozessstart), Netz verfügbar
   (`registerNetworkCallback` mit PendingIntent – kommt auch ohne laufenden Prozess), Wechsel von
   INTERNET/VALIDATED am Standardnetz (solange ein Prozess läuft), alle 15 min (ungenauer Wecker),
   nach jeder Meldung der App (`fcm`, `krise`, `wunsch`), nach Neustart und Update. Sonst nie.
6. **Dienst:** soll die eigene Verbindung laufen und läuft der Dienst nicht → `startForegroundService`;
   umgekehrt `stopService`. Verbietet Android den Start aus dem Hintergrund (ab 12), kommt eine
   Meldung „Eigene Verbindung nötig“; Tippen startet den Dienst. Beim Öffnen der App
   (`Zustellung.pruefen`) und nach dem Neustart startet er ohne Tippen.
7. **Stand:** `Zustellung.stand(c)` = „Zustellung: FCM“ bzw. „Zustellung: eigene Verbindung
   (<Grund>)“, z. B. „(offline)“. Erscheint von selbst im Rosenweg-Abschnitt der Einstellungen
   (Baustein „Zustellung“, Commons `RosenwegEinstellungen`).

**Krise:** retained `sys/crisis` `{"active": true}`. Der Dienst liest es, solange er verbunden ist;
andere Quellen (z. B. der Messenger) melden es mit `Zustellung.krise(c, aktiv)`.

## Server

| | |
|---|---|
| Zugang | `POST /api/me/zustellung {app}` → `{url, username, password, themen, expires_in}` (Broker-Benutzer `rwzu-…`, 12 h, Karte/Anlage 30 min) |
| Thema | `zustellung/<user_id>/<paket>`, retained, QoS 1 |
| Inhalt | `{"art":"app-daten","app":"<paket>","version":<n>}` – wie die FCM-Datennachricht |
| Rechte | `rwzu-…` liest nur das eigene Thema und `sys/crisis`; schreibt nie |

Website `api/lib/zustellung.js`, `docs/push-fcm.md`. Die App vergleicht die Version mit ihrer
eigenen: ihre eigene Änderung und alte retained Stände lösen nichts aus.

## Einbinden

```kotlin
// build.gradle.kts der App
implementation("ch.rosenweg4303:zustellung:0.1.0")

// Application.onCreate
Zustellung.einrichten(this, object : Zustellung.Anbindung {
    override fun angemeldet(c: Context) = ...                 // Konto bzw. Person am geteilten Telefon
    override fun zugang(c: Context) = ...                      // POST /api/me/zustellung -> Zugang.ausJson(json)
    override fun nachricht(c: Context, thema: String, inhalt: ByteArray) = ... // wie die FCM-Nachricht
})

// nach jedem Versuch, das FCM-Token zu holen und anzumelden
Zustellung.fcm(context, ok)

// Activity.onResume der Hauptseite: Dienst darf jetzt starten
Zustellung.pruefen(this)
```

Das Modul bringt mit: `INTERNET`, `ACCESS_NETWORK_STATE`, `FOREGROUND_SERVICE`,
`FOREGROUND_SERVICE_SPECIAL_USE`, `RECEIVE_BOOT_COMPLETED`, `POST_NOTIFICATIONS`; den Dienst mit
Typ `specialUse` und `PROPERTY_SPECIAL_USE_FGS_SUBTYPE` (Text für die Play-Prüfung im Manifest).
`remoteMessaging` passt für die Uhr nicht (Google: „Transfer text messages from one device to
another“), `dataSync` hat ab Android 15 ein 6-h-Limit und darf nicht nach dem Neustart starten.
Der Messenger kann den Typ in seinem Manifest per `tools:replace="android:foregroundServiceType"`
auf `remoteMessaging` setzen; der Dienst nimmt den Typ aus dem Manifest.

Jede App braucht eine Play-Console-Erklärung für den Typ (Video, Beschreibung, Folgen bei
Unterbrechung) – Vorlage: clock-rosenweg `docs/play-richtlinien.md`.

## Grenzen

- Der Zugang (Broker-Passwort) liegt nur im Speicher, nie auf der Platte und nie im Log.
- Lebenszeichen alle 60 s; im Doze-Schlaf kann es sich verzögern, der Broker trennt dann und der
  Dienst verbindet beim nächsten Wachwerden neu (retained Stand: nichts geht verloren).
- Ohne Rosenweg-Anmeldung, die die API erreicht, gibt es keinen Zugang: in einem Netz ohne
  Internet muss die API (`rosenweg4303.ch`) dort erreichbar sein, sonst wartet der Dienst.
