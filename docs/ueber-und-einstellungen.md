# Über und Einstellungen im Rosenweg-Design

Entscheid Stefan, 09.12.2026: Über-Seite und Einstellungen der 14 Fossify-Apps werden „ganz umgestellt“.

| Punkt | Entscheid |
|---|---|
| Farben | Rosenweg-Palette statt Fossify-Grün; die Gruppenfarbe bleibt der Akzent |
| Über | neue Über-Seite im Rosenweg-Stil |
| Einstellungen | gemeinsamer Rosenweg-Abschnitt (Konto/Nextcloud, Updates, Über) statt der je App kopierten Zeilen |
| Reihenfolge | Rosenweg-Abschnitt **oben**, die App-Einstellungen darunter |
| Umfang | **keine** Einstellung fällt weg; die App-Einstellungen bleiben, nur im neuen Stil |

Diese Stufe ändert nur commons-rosenweg (ab Commons `7.1.3-rosenweg.14`, Cloud `0.15.0`, Updater `0.1.10`). Die Apps ziehen danach je mit einem eigenen PR um.

## Inhalt

- [Was sich ohne App-Änderung ändert](#was-sich-ohne-app-änderung-ändert)
- [Der Rosenweg-Abschnitt](#der-rosenweg-abschnitt)
- [Umzug einer XML-App](#umzug-einer-xml-app)
- [Umzug einer Compose-App](#umzug-einer-compose-app)
- [Neue Über-Seite](#neue-über-seite)
- [Eigene Bausteine](#eigene-bausteine)
- [Prüfen](#prüfen)

## Was sich ohne App-Änderung ändert

Sobald eine App gegen die neue Commons baut:

| Was | Vorher | Jetzt |
|---|---|---|
| Grundfarbe | Fossify-Grün `md_green_900` | Rosenweg-Rot `#D62828` (`@color/rosenweg_rot`); die Gruppenfarbe setzt weiter `RosenwegGruppenFarbe` |
| System-Thema ab Android 12 | Material You (Farben vom Hintergrundbild) | **Rosenweg (hell/dunkel nach System)**: Rosenweg-Palette, hell oder dunkel wie das System |
| Material You | Standard | bleibt wählbar unter „Farben anpassen“ › Thema › „Material You (Farben vom Hintergrundbild)“ |
| Hell/Dunkel-Flächen | Weiss bzw. `#161616` | Rosenweg-Grund `#FFF8F7` bzw. `#1A1112`, Schrift `#22191A` bzw. `#F0DEDF` (wie rosenweg_basis und die Update-Seite) |
| Compose-Apps | unbekannte Hauptfarben wurden Grün | jede Hauptfarbe bleibt, wie sie ist |
| Abschnittstitel der Einstellungen | normal, 14sp | fett, 15sp, mehr Luft darüber (`SettingsSectionLabelStyle`, `SettingsTitleTextComponent`) |
| Zeilen der Einstellungen | ohne Mindesthöhe | mindestens 56dp (`SettingsHolder*Style`) |
| Über-Seite | Fossify-Liste | Rosenweg-Über-Seite (unten) – Aufruf `startAboutActivity(...)` bleibt gleich |

Wer unter „Farben anpassen“ eigene Farben gewählt hat, behält sie. Neu: Das Rosenweg-Thema lässt bei Android 12+ die Hauptfarbe wählen (wie „Auto hell/dunkel“ vor Android 12).

## Der Rosenweg-Abschnitt

```
Rosenweg
┌───────────────────────────────────────┐
│ [Logo] Rosenweg Notizen               │  ← Kopf in der Gruppenfarbe
│        Version 1.4.0                  │
├───────────────────────────────────────┤
│ Konto und Nextcloud                   │  ← nur mit Modul cloud
│ Angemeldet als Erika (Rosenweg-Karte) │     Stand = CloudStatus.kurz
├───────────────────────────────────────┤
│ Nach Updates suchen                   │  ← nur mit Modul updater
│ Rosenweg-Apps auf diesem Gerät prüfen │
├───────────────────────────────────────┤
│ Über diese App                        │  ← immer
│ Version, Lizenzen, Quelltext, …       │
└───────────────────────────────────────┘
Farben anpassen …                          ← App-Einstellungen wie bisher
```

Commons hängt **nicht** von `cloud` oder `updater` ab (die beiden laufen auch ohne Commons, z. B. in rosenweg_basis). Die Module melden sich darum selbst im Manifest als **Baustein** (Aktion `ch.rosenweg4303.EINSTELLUNG`, siehe [Eigene Bausteine](#eigene-bausteine)); Commons liest die Bausteine der eigenen App (`RosenwegEinstellungen.bausteine`). Fehlt ein Modul, fehlt seine Zeile. Der Stand wird jedes Mal neu gelesen, wenn die Einstellungsseite wieder sichtbar wird (z. B. nach dem Anmelden).

| API | Wozu |
|---|---|
| `RosenwegEinstellungen.einbinden(activity, container, ueber)` | XML: Abschnitt ganz oben in `container` einsetzen; gibt die View zurück; doppelter Aufruf setzt ihn nicht zweimal ein |
| `org.fossify.commons.views.RosenwegAbschnitt` | XML: dieselbe View direkt im Layout |
| `org.fossify.commons.compose.settings.RosenwegAbschnitt(onUeber, modifier)` | Compose |
| `RosenwegKarte`, `RosenwegKopf`, `RosenwegZeile`, `RosenwegTrenner` | Compose-Bausteine im selben Stil (Karte mit Rahmen, Kopf in Gruppenfarbe, Zeile mit Stand) |
| `RosenwegUeber.oeffnen(activity)` | Rosenweg-Über-Seite mit Name und Version aus dem Paket |
| `RosenwegPalette` | Karten-, Rahmen-, Schrift- und Gruppenfarbe für selbst gemalte Flächen |
| `RosenwegEinstellungen.bausteine(c)`, `stand(c, b)`, `oeffnen(a, b)` | für eigene Darstellungen |

`ueber`/`onUeber`: Die App gibt ihre bisherige Über-Funktion mit (meist `launchAbout()` aus der `MainActivity` bzw. `SettingsActivity`, die `startAboutActivity(...)` mit Lizenzmaske und FAQ aufruft). Ohne `ueber` (nur XML) öffnet sich die Rosenweg-Über-Seite mit Name und Version aus dem Paket, ohne FAQ und mit Grundlizenzen.

## Umzug einer XML-App

Betrifft die 12 Apps mit `activity_settings.xml` (Notizen, Kontakte, Kalender, Telefon, Messenger, Galerie, Kamera, Dateien, Diktiergerät, Paint, Uhr, Tastatur, Startbildschirm – je nach Stand).

1. **Commons/Cloud/Updater anheben** (`gradle/libs.versions.toml`): Commons `7.1.3-rosenweg.14` (oder neuer), Cloud `0.15.0`, Updater `0.1.10`.
2. **Kopierte Rosenweg-Zeilen aus `activity_settings.xml` entfernen** – nur diese:
   - `settings_nextcloud_holder` (Rosenweg-Nextcloud / Konto),
   - `settings_rw_updates_holder` („Nach Updates suchen“),
   - eine eigene „Über“-Zeile, falls vorhanden.
   Alle anderen Zeilen bleiben, ebenso ihre IDs und Stile.
3. **In der `SettingsActivity`** die zugehörigen Funktionen entfernen (`setupNextcloud()`, der Klick auf `settingsRwUpdatesHolder` …) und in `onCreate` den Abschnitt einsetzen:

   ```kotlin
   override fun onCreate(savedInstanceState: Bundle?) {
       super.onCreate(savedInstanceState)
       setContentView(binding.root)
       // … wie bisher (setupEdgeToEdge, setupMaterialScrollListener …)
       RosenwegEinstellungen.einbinden(this, binding.settingsHolder) { launchAbout() }
   }
   ```

   `binding.settingsHolder` ist das `LinearLayout` in der `NestedScrollView`. `launchAbout()` ist die bisherige Über-Funktion der App (oft in der `MainActivity`; dann in die `SettingsActivity` übernehmen oder `startAboutActivity(...)` direkt aufrufen). Alternativ im Layout ganz oben in `settings_holder`:

   ```xml
   <org.fossify.commons.views.RosenwegAbschnitt
       android:id="@+id/settings_rosenweg"
       android:layout_width="match_parent"
       android:layout_height="wrap_content" />
   ```
   und in `onCreate` `binding.settingsRosenweg.ueber = { launchAbout() }`.
4. **Menü „Über“** in der Hauptansicht darf bleiben (öffnet dieselbe neue Seite).
5. **Strings** wie `rw_nextcloud`, `rw_nextcloud_an`, `rw_nextcloud_aus` entfernen, wenn sie sonst nirgends gebraucht werden (Lint `UnusedResources`).
6. **Nicht** entfernen: Farben anpassen, Sprache, Sicherungen, Sperre, Widgets und alle übrigen App-Einstellungen.

`updateTextColors(binding.settingsNestedScrollview)` darf bleiben; der Abschnitt färbt sich selbst.

## Umzug einer Compose-App

Betrifft Rechner (`calculator-rosenweg`, `compose/SettingsScreen.kt`) und Dokumente (`documents-rosenweg`, `ui/screens/SettingsScreen.kt`).

1. Versionen anheben wie oben.
2. Im `SettingsScreen` den Abschnitt als **erstes** Element in den `SimpleColumnScaffold` setzen und die kopierte Zeile „Nach Updates suchen“ (und eine allfällige Nextcloud-Zeile) entfernen:

   ```kotlin
   SimpleColumnScaffold(title = stringResource(id = R.string.settings), goBack = goBack) {
       RosenwegAbschnitt(onUeber = ueber)
       SettingsGroup(title = { SettingsTitleTextComponent(text = stringResource(id = R.string.color_customization)) }) {
           // … alle bisherigen Einträge
       }
       // … alle bisherigen Gruppen
   }
   ```

   Parameter `nachUpdatesSuchen` des Screens durch `ueber: () -> Unit` ersetzen.
3. In der `SettingsActivity`: `ueber = { launchAbout() }` (oder `startAboutActivity(...)`), den bisherigen Aufruf `RosenwegUpdater.jetztPruefen(this)` entfernen – das macht jetzt der Baustein.
4. Keine weiteren Einträge entfernen.

## Neue Über-Seite

`org.fossify.commons.activities.AboutActivity` hat denselben Namen und dieselben Extras wie bisher; `startAboutActivity(appNameId, licenseMask, versionName, faqItems, showFAQBeforeMail)` muss in den Apps nicht angepasst werden.

| Teil | Inhalt |
|---|---|
| Kopf | Logo der App auf weissem Grund in der Gruppenfarbe, App-Name, Version |
| Herkunft | „Eine App der Rosenweg-Familie“, Rosenweg-Anpassung der Fossify-App mit Dank |
| Updates | Bausteine mit `einstellung.ueber` (Updater: „Nach Updates suchen“), nur falls vorhanden |
| Häufige Fragen | nur wenn die App FAQ mitgibt |
| Lizenzen | `LicenseActivity` mit der Lizenzmaske der App |
| Quelltext | `github.com/Rosenweg/<app>-rosenweg` (Rechner `calculator`, Startbildschirm `launcher`, Diktiergerät `voice-recorder`, Dateien `file-manager`) |
| Datenschutz | lokaler Hinweis; Apps mit Internet-Recht bekommen den Text mit den Rosenweg-Diensten |
| Alle Rosenweg-Apps | rosenweg4303.ch/apps |

Weiterhin ohne Spenden, Bewertung, Einladen, Social-Kanäle und E-Mail.

## Eigene Bausteine

Ein Modul (oder eine App) meldet eine Zeile im Rosenweg-Abschnitt so an:

```xml
<activity android:name=".MeineSeite" android:exported="false">
    <intent-filter>
        <action android:name="ch.rosenweg4303.EINSTELLUNG" />
    </intent-filter>
    <meta-data android:name="ch.rosenweg4303.einstellung.titel" android:resource="@string/titel" />
    <meta-data android:name="ch.rosenweg4303.einstellung.text" android:resource="@string/text" />
    <meta-data android:name="ch.rosenweg4303.einstellung.reihenfolge" android:value="30" />
    <!-- optional: Stand aus einer Klasse mit @JvmStatic fun stand(Context): String? -->
    <meta-data android:name="ch.rosenweg4303.einstellung.stand" android:value="paket.Klasse" />
    <!-- optional: auch auf der Über-Seite zeigen -->
    <meta-data android:name="ch.rosenweg4303.einstellung.ueber" android:value="true" />
</activity>
```

| Baustein | Modul | Reihenfolge | Stand |
|---|---|---|---|
| Konto und Nextcloud → `AnmeldenActivity` | cloud | 10 | `CloudStatus.stand` (= `kurz`) |
| Nach Updates suchen → `UpdateActivity` | updater | 20 | – (auch auf der Über-Seite) |
| Problem melden → `ProblemMeldenActivity` (Dialog `Problembericht.dialog`) | cloud | 30 | – |
| Über diese App | commons | immer zuletzt | – |

Eine Stand-Klasse braucht eine Keep-Regel im Modul (`consumer-rules.pro`), sonst entfernt R8 sie in Apps, die sie sonst nicht aufrufen; Cloud hat sie für `CloudStatus.stand`.

## Prüfen

Ohne Android-SDK lokal: Gebaut, getestet, gelintet und mit detekt geprüft wird in der CI dieses Repos (`CI / ci-gate`). Auf dem Gerät nach dem App-Umzug:

- Einstellungen öffnen: Rosenweg-Abschnitt oben, Kopf in der Gruppenfarbe, Zeilen je nach Modulen.
- „Konto und Nextcloud“ öffnet die Nextcloud-Seite; zurück zeigt der Abschnitt den neuen Stand.
- „Nach Updates suchen“ öffnet die Update-Seite.
- „Über diese App“: neue Seite mit Version, Lizenzen, Quelltext, Datenschutz.
- Alle bisherigen App-Einstellungen sind noch da.
- Hell/dunkel im System umschalten: die App folgt (Rosenweg-Thema); „Farben anpassen“ › Thema bietet zusätzlich Material You.
