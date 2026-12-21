<p align="center"><img src="docs/logo.png" width="96" alt="Logo"></p>
<h1 align="center">Rosenweg Commons</h1>
<p align="center">Gemeinsame Bibliothek der Rosenweg-Android-Apps – keine App, wird nicht installiert.</p>
<p align="center"><a href="docs/entwickeln.md">Doku</a> · <a href="https://www.rosenweg4303.ch/apps">Die Apps</a></p>

## Inhalt

- [Überblick](#überblick)
- [Was drin ist](#was-drin-ist)
- [Läuft auf](#läuft-auf)
- [Anmeldeschirm (eigenes Handy)](#anmeldeschirm-eigenes-handy)
- [Rosenweg Updater](#rosenweg-updater)
- [Kennung „ist Rosenweg-App“](#kennung-ist-rosenweg-app-ab-cloud-0153)
- [Über und Einstellungen](#über-und-einstellungen)
- [Aufbau](#aufbau)
- [Bauen und verwenden](#bauen-und-verwenden)
- [CI und Pakete](#ci-und-pakete)
- [Konfiguration](#konfiguration)
- [Herkunft und Lizenz](#herkunft-und-lizenz)

## Überblick

Rosenweg Commons ist der Fork der Fossify Commons, gegen den alle Rosenweg-Fossify-Apps bauen (Kamera, Telefon, Messenger …), dazu eigene Module für die Rosenweg-Infrastruktur: Nextcloud, gemeinsamer Anmeldeschirm und Updater. Was hier einmal gelöst ist, muss keine App nachbauen.

## Was drin ist

| Modul | Koordinate (Version) | Inhalt |
|---|---|---|
| `commons` | `org.fossify:commons` (`7.1.3-rosenweg.1`) | Fossify Commons ohne Spenden- und Social-Kanäle, für eigene Paketnamen `ch.rosenweg4303.*` |
| `cloud` | `ch.rosenweg4303:cloud` (0.19.1) | Rosenweg-Nextcloud über WebDAV; Anmeldung (Anmeldeschirm mit Karte, Konto oder QR-Code, Rosenweg-Konto mit PKCE, Nextcloud-Login, Nextcloud-Zugang gleich nach der Anmeldung); Upload-Warteschlange (lokal gelöscht erst nach Bestätigung); eigene Dateien auflisten und streamen; Einstellungen pro Person in `Persönlich/.rosenweg/`; CalDAV und CardDAV ohne DAVx⁵ (ab 0.13.0 vollständig: WebDAV-Sync, Serien/Ausnahmen, Erinnerungen, Teilnehmer, Fotos, Gruppen, Hintergrund-Abgleich mit WorkManager, Konflikt-Protokoll); zentrale Anmeldung über die Begleit-App „Rosenweg Anmeldung“ (ab 0.18.0, `BegleitApp`, Rangfolge Gerät > Begleit-App > eigene Anmeldung); Einstellungsseite „Rosenweg-Nextcloud“ mit dem tatsächlichen Stand (`CloudStatus`); Rosenweg-Design für native Seiten (`RosenwegStil`, ab 0.18.1: Farben und Formen wie rosenweg_basis `rosenwegThema`, hell/dunkel; ab 0.18.2 Logo-Rot statt Altrosa); Kennung „ist Rosenweg-App“ (`ch.rosenweg4303.IST_ROSENWEG_APP`, ab 0.15.3, siehe unten). „Problem melden“ mit kleiner Logdatei (`Problembericht`, `Protokoll`, ab 0.19.0; ab 0.19.1 flach wie die Haupt-API ihn erwartet, [docs/problem-melden.md](docs/problem-melden.md)). Bindet `updater` ein (ab 0.15.2 optional, Play-Builds lassen ihn weg). |
| `anmeldeschirm` | `ch.rosenweg4303:anmeldeschirm` (0.3.0) | Aussehen, Texte, Schritt-Zeilen, Farben je Gruppe (`AnmeldeFarben`) und Kartenleser des Rosenweg-Anmeldeschirms – derselbe wie der Sperrbildschirm von Rosenweg Gerät. Ohne Netz, minSdk 21. |
| `updater` | `ch.rosenweg4303:updater` (0.2.1) | Rosenweg Updater: hält auf eigenen Handys alle Rosenweg-Apps aktuell |
| `zustellung` | `ch.rosenweg4303:zustellung` (0.2.0) | Zustellung: FCM, sonst von selbst eigene MQTT-Verbindung zum Rosenweg-Broker (Vordergrund-Dienst), Regeln wie rosenweg-basis `Zustellweg`; Baustein „Zustellung“ in den Einstellungen. [zustellung/README.md](zustellung/README.md) |

Ab Cloud 0.17.0, Anmeldeschirm 0.3.0, Updater 0.2.0, Zustellung 0.2.0 und dem nächsten Commons-Tag sind alle Module mit **Java 25** (JVM-Target 25) gebaut. Apps, die sie nutzen, brauchen ebenfalls JVM-Target 25 (Kotlin-Inline-Funktionen lassen sich nicht in älteres Bytecode-Ziel einbetten), Kotlin ≥ 2.5, AGP ≥ 9.5 und compileSdk 37.2; die CI braucht JDK 25.

Auf geteilten Telefonen hat der Zugang von Rosenweg Gerät immer Vorrang.

## Läuft auf

| Wo | Stand |
|---|---|
| Android 8 und neuer (API 26–36) | `commons`, `cloud`, `updater` |
| Android 5 und neuer (API 21) | `anmeldeschirm` (auch in Rosenweg Gerät) |
| Flutter-Apps | nutzen den Anmeldeschirm über `rosenweg_basis` |

## Anmeldeschirm (eigenes Handy)

Auf Handys ohne Rosenweg Gerät zeigt jede Rosenweg-App mit Backend beim Öffnen den gemeinsamen Anmeldeschirm `ch.rosenweg4303.cloud.RosenwegAnmeldeSchirm`. Er sieht aus wie der Sperrbildschirm der geteilten Telefone. Ohne Anmeldung ist die App nicht nutzbar.

| Weg | So geht’s |
|---|---|
| Rosenweg-Karte | hinten ans Telefon halten (NFC). Die Karte allein meldet an, ohne PIN – die PIN gibt es nur auf geteilten Telefonen. Die App erhält eine eigene Karten-Sitzung, gebunden ans Gerät (Schlüssel im Android-Keystore, `KartenSitzung`). |
| Rosenweg-Konto | „Mit Rosenweg-Konto anmelden“ im Browser |
| QR-Code (ab Cloud 0.12.0) | „QR-Code scannen“: auf einem anderen Gerät, an dem die Person angemeldet ist (z.B. am Computer), `rosenweg4303.ch/smartphones` → „App auf eigenem Handy“ öffnen und die Kamera auf den Code halten. Der Code (`RWAPP1:…`) gilt einmal und 90 s; die App bekommt dieselbe gerätegebundene Sitzung wie mit der Karte (`KartenSitzung.anmeldenMitQr`). Kamera-Recht erst beim Tippen, Kamera höchstens 60 s, solange ist der Kartenleser aus. Der QR der geteilten Telefone (`RWTEL1:…`) gilt hier nicht. |

| Regel | Inhalt |
|---|---|
| je App | Jede App meldet sich selbst an; Abmelden betrifft nur diese App. |
| Sitzungen | höchstens 20 aktive App-Sitzungen (Karte oder QR) pro Person; eine neue löst die am längsten unbenutzte ab. Laufzeit 30 Tage. |
| Karte entzogen | Die Karte wird bei jedem Erneuern live in UniFi Access geprüft; entzogen = Sitzung weg. |
| Technik | sieht und widerruft jede Sitzung einzeln. |
| Geteilte Telefone | dort gilt die Anmeldung von Rosenweg Gerät, kein eigener Schirm. |

### Farbe je Gruppe (ab Cloud 0.13.6)

Der Schirm erscheint in der Farbe des Logo-Grundes der App (`baukasten.py --gruppe` in rosenweg-basis). Nur die Farben wechseln; Logo, Texte, Knöpfe und Aufbau bleiben gleich.

| Gruppe | Grund | Apps |
|---|---|---|
| `bewohner` | Rosenweg-Rot `#D62828` | alle Kotlin-Apps, VM, Salz, Profil … |
| `verwaltung` | Rosenweg-Blau `#1E3A8A` | Ausschuss, Hausverwaltung; **Standard ohne Angabe** |
| `technik` | Dunkelgrün `#2E6B4F` | Technik, Admin (z.B. Karten) |

Die App setzt die Gruppe in `app/src/main/res/values/rosenweg_gruppe.xml`:

```xml
<resources>
    <string name="rosenweg_gruppe" translatable="false">bewohner</string>
</resources>
```

Flutter-Apps setzen `gruppe:` in `RosenwegApp`; rosenweg_basis reicht sie als Extra `RosenwegAnmeldeSchirm.EXTRA_GRUPPE` durch (geht der Ressource vor). Ohne Angabe bleibt der Schirm blau, ebenso der Sperrbildschirm von Rosenweg Gerät. Auf Rot und Grün sind helle Texte, Meldungen und die weisse Schrift der (dort dunkleren) Knöpfe mindestens 4.5:1 (WCAG AA); geprüft in `AnmeldeFarbenTest`.

### Gruppenfarbe nach der angemeldeten Person (ab Commons 7.1.3-rosenweg.11)

Entscheid Stefan 28.11.2026, gleich wie rosenweg-basis `docs/gruppenfarbe.md`: Technik/Präsident grün, Ausschuss/Verwaltung blau, sonst rot. Das gilt nur, wo die App für diese Gruppe etwas freischaltet. `RosenwegGruppenFarbe` (Modul commons) schaltet das Startsymbol über die vorhandenen Fossify-Aliasse um (bewohner `.Green`, verwaltung `.Blue`, technik `.Teal`; nur bei echtem Wechsel) und setzt die Haupt- und Akzentfarbe, solange die Person keine eigene gewählt hat. Fossifys eigene Symbolumstellung ist für Rosenweg-Apps aus.

```xml
<string name="rosenweg_farb_gruppen" translatable="false">verwaltung,technik</string>
```

```kotlin
RosenwegGruppenFarbe.setzen(context, gruppen)   // nach der Anmeldung / jedem Personenwechsel
RosenwegGruppenFarbe.abgemeldet(context)        // zurück auf rosenweg_gruppe
```

Die Symbole je Farbe erzeugt `android-apps.sh` von rosenweg-basis (Spalte 7 in `android-apps.txt`). Im Manifest zeigen `.Blue`/`.Teal` auf `@mipmap/ic_launcher_verwaltung`/`_technik`. Ohne `rosenweg_farb_gruppen` passiert nichts.

So bindet eine App den Schirm ein:

```kotlin
override fun onResume() {
    super.onResume()
    if (RosenwegAnmeldeSchirm.zeigenFallsNoetig(this)) return
    // ab hier angemeldet: RosenwegAnmeldung.zugangsToken(this) gilt für beide Wege
}
```

Apps mit der Rosenweg-Nextcloud rufen `RosenwegAnmeldeSchirm.zeigenFallsNoetig(this, nextcloud = true)` auf (ab Cloud 0.10.0):

| Fall | Was passiert |
|---|---|
| nach der Anmeldung | Der Schirm holt gleich den Nextcloud-Zugang von der Anlage (Schritt „Nextcloud verbinden“, `NextcloudZugang.holenUndSpeichern`). Niemand muss danach noch „Anmelden“ in den Einstellungen antippen. |
| schon angemeldet, Zugang fehlt | Der Zugang wird im Hintergrund nachgeholt. |
| Anlage nicht erreichbar | „Rosenweg-Nextcloud“ in den Einstellungen zeigt den Fehler; „Nextcloud neu verbinden“ holt den Zugang nochmals (ab 0.13.0 ohne Login-Flow-Nebenweg). |
| Abmelden | Auf dem eigenen Handy meldet „Abmelden“ dort auch die App ab. |

`RosenwegAnmeldung.angemeldet`, `name`, `zugangsToken`, `zugangUngueltig` und `abmelden` decken beide Wege ab. Server: Rosenweg/Website, `api/routes/app-karte.js`.

## Rosenweg Updater

Auf Handys ohne Rosenweg Gerät prüft genau eine installierte Rosenweg-App den App-Katalog der Telefonanlage und aktualisiert alle installierten Rosenweg-Apps.

| Prüfung vor der Installation | muss stimmen |
|---|---|
| Grösse und SHA-256 | wie im Katalog |
| Paketname und Version | passend, neuer als installiert |
| Signatur | gleich der eigenen (Rosenweg-Schlüssel) |

Android lässt jede Installation bestätigen. Auf geteilten Telefonen übernimmt Rosenweg Gerät.

Push (0.1.9): Apps mit FCM rufen bei einer Meldung des Servers (Thema `apps-katalog`) `RosenwegUpdater.katalogGemeldet(context, apps)` auf; ist eine installierte Rosenweg-App älter als im Katalog, prüft und meldet der Updater sofort (Arbeit `Sofort`, ohne Zuständigkeit). Erste App mit Push: Rosenweg Uhr.

Welche App prüft: die erste installierte aus `RosenwegUpdater.ZUSTAENDIG` (mit Updater und Rosenweg-Signatur). Seit 0.1.8 findet der Updater jede App mit dem Modul selbst (Empfänger `RosenwegAppKennung` mit der Aktion `ch.rosenweg4303.ROSENWEG_APP`, im Manifest per `<queries><intent>`); neue Apps müssen in keine Liste mehr. Diese Kennung heisst „hat den Updater“; Play-Fassungen ohne Updater tragen sie nicht. `ZUSTAENDIG` bleibt die feste Reihenfolge (auch für ältere Apps), gefundene weitere Apps folgen alphabetisch. Ist keine App der Liste installiert, prüft eine App ausserhalb der Liste selbst. Die Flutter-Apps bekommen den Updater auf Android über `rosenweg_basis`; auf den Computern hat `rosenweg_basis` einen eigenen (Linux, macOS, Windows).

Aus ist der Updater nur, wo andere aktualisieren: auf geteilten Telefonen (Rosenweg Gerät installiert aus dem Katalog) und – bei den Flutter-Apps – auf Rosenweg-Stationen (os-stationen).

Seit 0.1.6:

| | |
|---|---|
| „Nach Updates suchen“ | `RosenwegUpdater.jetztPruefen(context)` – für den Knopf in den Einstellungen jeder App (bei „Abmelden“ bzw. im Konto-Menü). Prüft sofort und zeigt „Aktuell“, „Neue Fassung X – Installieren“ oder den Fehler im Klartext (`RosenwegUpdater.klartext`). Geht aus jeder App, nicht nur aus der zuständigen. Auf geteilten Telefonen: Hinweis „Rosenweg Gerät hält die Apps aktuell“. |
| Meldung | eigene Nummer (`NOTIF_ID`, nicht mehr 4303 – die nimmt der Vordergrunddienst von Rosenweg Messages), Kanal `rosenweg_updates` |
| Versionsstand ans NOC | Bei jeder Prüfung meldet die zuständige App `POST https://pbx.rosenweg4303.ch/api/apps/stand`: `{"geraet": sha256("rosenweg-geraet:"+ANDROID_ID), "plattform": "android", "geteilt": bool, "system": "Android SDK n", "apps": [{"paket", "version", "version_code"}]}` – keine Personendaten. Auf geteilten Telefonen läuft die tägliche Prüfung nur dafür. |

## Kennung „ist Rosenweg-App“ (ab Cloud 0.15.3)

Jede App mit `cloud` bietet die Aktion `ch.rosenweg4303.IST_ROSENWEG_APP` an (Empfänger `ch.rosenweg4303.cloud.RosenwegAppKennung`), auch die Play-Fassungen ohne Updater. Rosenweg Anmeldung listet damit „Apps auf diesem Handy“; `RosenwegApp.installierte(context)` gibt die Paketnamen. Die Kennung löst nichts aus (kein Update, keine Installation), der Empfänger ist nur für das System aufrufbar.

| Kennung | Modul | heisst | genutzt von |
|---|---|---|---|
| `ch.rosenweg4303.IST_ROSENWEG_APP` | `cloud` (ab 0.15.3) | ist eine Rosenweg-App | Rosenweg Anmeldung (Liste) |
| `ch.rosenweg4303.ROSENWEG_APP` | `updater` (ab 0.1.8) | hat den Rosenweg Updater | Updater (wer prüft für alle), Anmeldung als Rückfall für Apps mit älterem cloud |

## Über und Einstellungen

Ab Commons `7.1.3-rosenweg.14` (Cloud 0.15.0, Updater 0.1.10; Entscheid Stefan 09.12.2026) tragen Über-Seite und Einstellungen das Rosenweg-Design:

| | |
|---|---|
| Farben | Rosenweg-Palette statt Fossify-Grün: Grundfarbe Rosenweg-Rot, Flächen wie rosenweg_basis, Gruppenfarbe als Akzent. Das System-Thema ist bei Rosenweg-Apps „Rosenweg (hell/dunkel nach System)“; Material You bleibt wählbar. |
| Rosenweg-Abschnitt | oben in den Einstellungen: Konto und Nextcloud (Modul cloud), Nach Updates suchen (Modul updater), Über diese App. XML: `RosenwegEinstellungen.einbinden(this, binding.settingsHolder) { launchAbout() }`, Compose: `RosenwegAbschnitt(onUeber = …)`. Die Module melden sich per Manifest (Aktion `ch.rosenweg4303.EINSTELLUNG`), Commons hängt nicht von ihnen ab. |
| Über | neue Seite: Logo in der Gruppenfarbe, Name, Version, Updates, Lizenzen, Quelltext, Datenschutz. Aufruf `startAboutActivity(...)` unverändert. |
| App-Einstellungen | bleiben alle, im neuen Stil |

Umzug einer App (XML und Compose): [docs/ueber-und-einstellungen.md](docs/ueber-und-einstellungen.md).

## Aufbau

| Teil | Inhalt |
|---|---|
| `commons/` | Fossify Commons (Rosenweg-Fassung) |
| `commons/…/RosenwegEinstellungen.kt`, `views/RosenwegAbschnitt.kt`, `compose/settings/RosenwegAbschnitt.kt` | Rosenweg-Abschnitt der Einstellungen (XML und Compose) |
| `commons/…/AboutActivity.kt`, `compose/screens/RosenwegUeberScreen.kt`, `RosenwegUeber.kt`, `RosenwegPalette.kt` | Über-Seite und Rosenweg-Palette |
| `cloud/…/RosenwegAnmeldeSchirm.kt`, `RosenwegAnmeldung.kt`, `KartenSitzung.kt` | Anmeldeschirm, Anmeldung mit Karte oder Konto |
| `cloud/…/AnmeldenActivity.kt`, `NextcloudZugang.kt`, `LoginFlow.kt`, `Konto.kt` | Nextcloud-Zugang: App-Passwort von der Anlage; Einstellungsseite mit Stand (`CloudStatus.kt`) |
| `cloud/…/Hochladen.kt`, `Ablage.kt`, `Einstellungen.kt`, `Hinweis.kt`, `WebDav.kt` | Warteschlange, Dateien, Einstellungen pro Person |
| `cloud/…/dav/` | CalDAV/CardDAV-Abgleich (`KalenderAbgleich`, `KontakteAbgleich`) |
| `anmeldeschirm/` | `AnmeldeOberflaeche`, Kartenleser, Logo |
| `updater/` | `RosenwegUpdater`, `UpdateActivity` |
| `zustellung/` | `Zustellung`, `Entscheidung`, `ZustellungDienst`, `RwMqttClient` |
| `samples/` | Beispiel-App aus Fossify |

## Bauen und verwenden

Lokal ins Maven-Repository veröffentlichen (`mavenLocal()`):

```bash
./gradlew -PVERSION=7.1.3-rosenweg.1 publishToMavenLocal
```

Das veröffentlicht `org.fossify:commons:7.1.3-rosenweg.1` sowie `cloud`, `anmeldeschirm`, `updater` und `zustellung` mit den Versionen aus ihren `build.gradle.kts` (überschreibbar mit `-PCLOUD_VERSION=…`, `-PANMELDESCHIRM_VERSION=…`, `-PUPDATER_VERSION=…`, `-PZUSTELLUNG_VERSION=…`). Danach die Apps bauen, z. B. `./gradlew assembleFossRelease`.

Mehr: [docs/entwickeln.md](docs/entwickeln.md).

## CI und Pakete

| Workflow | Auslöser | Ergebnis |
|---|---|---|
| `pakete.yml` (Rosenweg) | Tag `v*` oder von Hand | alle Module nach GitHub Packages (`maven.pkg.github.com/Rosenweg/commons-rosenweg`); `commons` bekommt den Tag ohne `v` als Version, die anderen ihre Versionen aus `build.gradle.kts`; vorhandene Versionen werden übersprungen |
| `pr.yml`, `release.yml` u. a. | aus Fossify übernommen | Prüfungen des Originals |

Die Apps selbst stehen auf [rosenweg4303.ch/apps](https://www.rosenweg4303.ch/apps).

## Konfiguration

| Wo | Name | Wozu |
|---|---|---|
| `~/.gradle/gradle.properties` | `gpr.user`, `gpr.key` | Pakete lokal lesen; `gpr.key` = Token mit `read:packages` (z. B. `gh auth token`) |
| GitHub Actions | `GPR_TOKEN` (Org-Secret) oder `GITHUB_TOKEN` | Pakete in der CI der Apps lesen bzw. hier veröffentlichen |
| Gradle-Eigenschaften | `VERSION`, `CLOUD_VERSION`, `ANMELDESCHIRM_VERSION`, `UPDATER_VERSION` | Versionen beim Veröffentlichen |
| Server (Rosenweg/Website) | `APP_KARTE_MAX_SITZUNGEN`, `APP_KARTE_TAGE` | Karten-Sitzungen je Person (Vorgabe 20) und Laufzeit (30 Tage) |

`mavenLocal()` bleibt als Rückfall.

## Herkunft und Lizenz

Fork von [Fossify Commons](https://github.com/FossifyOrg/commons). Die Rosenweg-Anpassungen und die eigenen Module sind in `main` gemergt; `main` ist der Hauptzweig. Herzlichen Dank an das Fossify-Team und alle Mitwirkenden für die solide Grundlage.

Lizenz: GNU General Public License v3.0, siehe [LICENSE](LICENSE).
