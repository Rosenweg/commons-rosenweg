# Problem melden (Modul `cloud`, ab 0.19.0)

Plan: website `docs/plans/problem-melden.md` (Welle 4), Entscheide Stefan 20.12.2026: Senden auch **ohne Anmeldung** (Server begrenzt die Menge), Berichte nur ins **NOC**, Aufbewahrung 90 Tage. Die App sendet **nie automatisch**.

## Was die App bekommt

| Wo | Was |
|---|---|
| Anmeldeschirm (`RosenwegAnmeldeSchirm`) | dezenter Knopf „Problem melden“ ganz unten (auch ohne Anmeldung) |
| Anmeldeschirm, Browser-Anmeldung hängt | nach 2 Minuten ohne Rücksprung: „Die Anmeldung ist nicht zurückgekommen. Problem melden?“ mit Knopf (beim Zurückkehren in den Schirm oder wenn er die 2 Minuten offen bleibt) |
| Einstellungen, Rosenweg-Abschnitt | Baustein „Problem melden“ (`ProblemMeldenActivity`, Reihenfolge 30), kommt mit dem Modul von selbst |
| eigener Ort in der App | `Problembericht.dialog(activity)` |

## API

```kotlin
Problembericht.dialog(activity)                    // Dialog: Text (freiwillig), „Was wird gesendet?“, Senden/Abbrechen
Problembericht.dialog(activity) { /* alles zu */ }   // Rückruf, wenn der Dialog (und die Bestätigung) zu ist

Protokoll.i("MeineApp", "Abgleich fertig")         // auch w(tag, text, fehler?) und e(...)
Protokoll.einrichten(context)                      // optional früh (Application.onCreate); die Module tun es selbst
```

Weitere, meist nicht nötig: `Problembericht.senden(context, beschreibung)` (blockierend, gibt `Ergebnis.Gesendet(id)`, `ZuViele` oder `Fehler` mit Text), `bericht(context, beschreibung)` (JSON wie gesendet), `anmeldungGestartet(context, weg)` / `anmeldungZurueck(context, fehler)` für eigene Anmeldewege, `anmeldungHaengt(context)`.

## Logdatei

`Protokoll` schreibt jede Zeile ins Logcat und nach `filesDir/rosenweg/app.log` (ab 512 KB wird sie zu `app.log.1`, die alte fällt weg). Nur Zeilen der Rosenweg-Module und der App selbst, kein ganzes Logcat. Die Module `cloud` (Anmeldung, Anmeldeschirm, Karte/QR, Begleit-App) schreiben hinein: Anmeldung gestartet (Weg, Zeit), Rücksprung (nur ob Code/Zustand da und passend, nie Werte), Fehler.

Nie Tokens, Codes, Passwörter oder Inhalte loggen. Zur Sicherheit läuft jede Zeile vor dem Schreiben und der ganze Bericht vor dem Senden durch `ProblemFilter`: entfernt `Bearer …`, `code=`, `state=`, `code_verifier`, `refresh_token`, `access_token`, `id_token`, `rw_app_…`, `password`/`passwort`/`app_passwort` und alle E-Mail-Adressen (Tests: `cloud/src/test/.../ProblemFilterTest.kt`).

## Bericht

`POST https://rosenweg4303.ch/api/apps/problem` (Konstante `Problembericht.ADRESSE`), JSON, Header `X-Rosenweg-App: <paket>`, `Authorization: Bearer <zugangsToken>` nur wenn angemeldet. Antwort `201 {"id": …}` → „Meldung #id ist bei der Technik.“; `429` → „Zu viele Meldungen, bitte später nochmals versuchen.“

```json
{
  "paket": "ch.rosenweg4303.phone", "name": "Rosenweg Telefon", "version": "1.14.0", "version_code": 114,
  "plattform": "android", "os_version": "10", "api": 29, "geraet": "SM-A405FN",
  "sprache": "de-CH", "zeitzone": "Europe/Zurich", "zeit": "2026-12-19T09:36:12+01:00",
  "angemeldet": false, "quelle": "keine",
  "netz": { "tunnel": true, "ipv4": true, "ipv6": false, "verbunden": true },
  "anmeldung": { "weg": "browser", "gestartet_um": "2026-12-19T09:25:03+01:00", "ruecksprung": false },
  "browser": { "paket": "com.android.chrome", "version": "159.0.7462.12" },
  "beschreibung": "Anmeldung geht nicht, mit und ohne Tunnel",
  "log": "… letzte 200 KB aus app.log.1 + app.log …"
}
```

Flach, so wie die Haupt-API ihn prüft (website `api/lib/problemmeldung.js`). 0.19.0 schickte die Kopf-Felder verschachtelt unter `"kopf"`; der Server nimmt das seit 21.12.2026 auch an (Rosenweg Telefon 1.14.0), ab 0.19.1 kommt es flach.

- `quelle`: `geraet`, `begleit_app`, `eigen`, `keine` (Rangfolge wie `RosenwegAnmeldung.quelle`).
- `anmeldung.weg`: `browser`, `karte`, `qr`, `begleit-app`; dazu `ruecksprung_um` und `fehler`, falls vorhanden.
- `browser.paket`: `auswahl`, wenn kein Standardbrowser gewählt ist (Android zeigt die Auswahl). Dafür steht im Manifest des Moduls `<queries>` mit `VIEW https` (Paket-Sichtbarkeit ab Android 11).
- Keine WLAN-Namen, keine IP-Adressen, kein Standort. Beschreibung höchstens 2000 Zeichen.

## Prüfen

- Anmeldeschirm: „Problem melden“ unten öffnet den Dialog, „Was wird gesendet?“ zeigt Liste und Vorschau (Kopf und letzte 40 Zeilen).
- „Mit Rosenweg-Konto anmelden“, im Browser nichts tun, nach über 2 Minuten zurück zur App: Hinweis mit Knopf. Nach erfolgreicher Anmeldung (oder gesendeter Meldung) ist er weg.
- Einstellungen: Zeile „Problem melden“ im Rosenweg-Abschnitt.
- Ohne Netz senden: Text „Keine Verbindung …“ im Dialog, nochmals möglich.
