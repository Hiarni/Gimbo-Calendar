<div align="center">

<img src="https://cdn.jsdelivr.net/gh/twitter/twemoji@14.0.2/assets/svg/1f1e9-1f1ea.svg" width="18" alt="DE"> <b>Deutsch</b> &nbsp;·&nbsp; <img src="https://cdn.jsdelivr.net/gh/twitter/twemoji@14.0.2/assets/svg/1f1ec-1f1e7.svg" width="18" alt="GB"> <a href="README.en.md">English</a>

<img src="docs/store/icon-rounded-512.png" width="112" alt="Gimbo Kalender">

# Gimbo Kalender

**Termine, Schichten, Aufgaben und Notizen an einem Ort.**

`2.26.0` · Android 10+ · Kotlin & Jetpack Compose

[**APK herunterladen**](../../releases/latest) · [Änderungen](CHANGELOG.md)

<sub>Warnt Play Protect beim Installieren: <i>Trotzdem installieren</i> · Von 0.9.x kommend: erst Sicherung speichern, dann 1.0 installieren und die Sicherung importieren</sub>

</div>

<p align="center">
  <img src="docs/screenshots/de/01-month.png" width="19%" alt="Monat">
  <img src="docs/screenshots/de/07-year.png" width="19%" alt="Jahr">
  <img src="docs/screenshots/de/02-week.png" width="19%" alt="Woche">
  <img src="docs/screenshots/de/08-shifts.png" width="19%" alt="Schichtplan">
  <img src="docs/screenshots/de/05-notes.png" width="19%" alt="Notizen">
</p>

## Funktionen

| | |
|---|---|
| **Ansichten** | Heute, Jahr, Monat, Woche, Tag, Agenda und Suche (auch nur kommende oder vergangene Termine), alle per Wischen blättern, Zurück-Taste führt in die vorige Ansicht, mehrtägige Termine als Balken |
| **Darstellung** | Woche mit 7 Tagen, Arbeitswoche oder 3 Tagen, mit zwei Fingern zoomen (bleibt gespeichert), Tagesbeginn wählbar, Tag als Liste oder Zeitraster, im Monat 2 bis 4 Termine pro Tag mit Uhrzeit, Kalenderwochen, Wochenenden und Feiertage hervorheben, vergangene Termine abblenden, Schichten als Eintrag, Tagesfarbe oder Kürzel |
| **Termine** | Schnelleingabe („Zahnarzt morgen 10 Uhr“), 14 fertige Vorlagen, Serien, Einzeländerungen, Kategorien mit Vorschlägen, Geburtstage mit Alter 🎈 (runde mit 🎉), Lieblingsvorlagen und bis zu fünf Erinnerungen; Tagesplaner: fällige Aufgaben per Uhr direkt als Termin einplanen |
| **Schichtplan** | Alle gängigen Schichtsysteme als Vorlage (3×3, Vollkonti, Wechselschicht, 4 auf 4 ab, 24/48 …) oder eigener Rhythmus, Sonderphasen wie „alle 3 Monate 3 Wochen Regie“ mit frei wählbarem Wiedereinstieg, Tausch, Urlaub und Krankheit pro Tag, Erinnerung am Vorabend, Stundenkonto mit Nacht-, Sonntags- und Feiertagsstunden, Teilen als ICS, gemeinsame freie Tage |
| **Notizen & Aufgaben** | Textnotizen, Checklisten, Etiketten, Archiv und wiederkehrende Aufgaben, Aufgaben per Wischen erledigen oder entfernen |
| **Widgets** | Monat mit farbigen Einträgen, Kalenderwochen und Blättern, Woche mit Blättern, Tag, Agenda, Nächster Termin und Countdown; jedes Element ein- und ausblendbar, Live-Vorschau beim Anpassen, Vorschau in der Widget-Auswahl |
| **Gemeinsam planen** | Kontokalender über Google, Microsoft oder CalDAV, die schon auf dem Gerät eingerichtet sind |
| **Extras** | Feiertage für 43 Länder (auf Wunsch automatisch), Schulferien, Geburtstage, Anhänge, Wetter und Reiseplanung, jeweils optional |
| **Daten** | Lokal und ohne Konto, Sicherung als JSON/ZIP, auf Wunsch jede Woche automatisch, Austausch per ICS und VTODO |
| **Aussehen** | Türkis oder eigene Akzentfarbe mit abgestimmten Farben, Systemfarben (Material You), hell und dunkel, Querformat und Tablets mit Seitenleiste |
| **Updates** | Direkt in der App mit Hinweis am Zahnrad und den Neuerungen der neuen Version, ab Android 12 ohne Rückfrage; alternativ über [Obtainium](https://obtainium.imranr.dev) mit der Adresse dieses Repos |
| **Sprachen** | Deutsch und Englisch, vollständig übersetzt |

Komplett kostenlos, ohne Werbung und ohne Konto.

## Entwicklung

Benötigt JDK 21 und das Android SDK 36. Den SDK-Pfad über `ANDROID_HOME` oder `local.properties` angeben.

| Befehl | Ergebnis |
|---|---|
| `./gradlew assembleDebug` | Debug-APK |
| `./gradlew assembleRelease` | Verkleinerte Release-APK (mit Gimbo-Schlüssel, sonst Debug-Schlüssel) |
| `./gradlew testDebugUnitTest lintDebug` | Tests und Lint |
| `./gradlew bundleRelease` | Release-Bundle |
| `./gradlew testDebugUnitTest -Pscreenshots --tests '*StoreScreenshots*'` | Screenshots in `docs/screenshots` |

<p align="center"><img src="docs/banner.png" width="760" alt="Gimbo Kalender"></p>

## Lizenz und Rechtliches

© 2026 Hiarni · Alle Rechte vorbehalten. Der Quellcode ist einsehbar, darf aber ohne Zustimmung nicht kopiert, verändert oder weitergegeben werden.

| | |
|---|---|
| [Lizenz](LICENSE) | Nutzungsbedingungen für Code und App |
| [Drittanbieter-Hinweise](THIRD_PARTY_NOTICES.md) | Open-Source-Bibliotheken, Datenquellen und Marken |
| [Datenschutz](PRIVACY.md) | Welche Daten wo verarbeitet werden |

Android ist eine Marke von Google LLC.

---

<div align="center"><sub>© Hiarni</sub></div>
