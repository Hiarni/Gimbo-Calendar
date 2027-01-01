<div align="center">

<img src="https://cdn.jsdelivr.net/gh/twitter/twemoji@14.0.2/assets/svg/1f1e9-1f1ea.svg" width="18" alt="DE"> <b>Deutsch</b> &nbsp;·&nbsp; <img src="https://cdn.jsdelivr.net/gh/twitter/twemoji@14.0.2/assets/svg/1f1ec-1f1e7.svg" width="18" alt="GB"> <a href="README.en.md">English</a>

<img src="docs/icon.png" width="112" alt="Gimbo Kalender">

# Gimbo Kalender

**Termine, Schichten, Aufgaben und Notizen an einem Ort.**

![Version](https://img.shields.io/github/v/release/Hiarni/Gimbo-Calendar?label=Version&color=5b6cff)
![Android](https://img.shields.io/badge/Android-10%2B-3ddc84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack_Compose-7f52ff?logo=kotlin&logoColor=white)
![Lizenz](https://img.shields.io/badge/Lizenz-GPL--3.0-f5a623)

[**APK herunterladen**](../../releases/latest) · [**Alle Versionen**](../../releases) · [**Änderungen**](CHANGELOG.md)

<sub>Warnt Play Protect beim Installieren: <i>Trotzdem installieren</i></sub>

</div>

---

Kalender für Android mit Schichtplan, Aufgaben und Notizen. Alles bleibt auf dem Gerät, kein Konto nötig.

## Schnellstart

1. [APK](../../releases/latest) laden und installieren.
2. Beim ersten Start Benachrichtigungen und genaue Wecker erlauben, damit Erinnerungen pünktlich kommen.
3. Updates kommen in der App, ab Android 12 ohne Rückfrage.

## Highlights

- **Schichtplan, der sitzt:** der ganze Monat auf einen Blick, Änderungen per Tipp auf den Tag, alle gängigen Schichtsysteme, Sonderphasen wie „alle 3 Monate 3 Wochen Regie“, Urlaub und Krank über mehrere Tage, Stundenkonto, Export als CSV oder PDF, Plan der Partnerin oder des Partners daneben
- **Brutto und Netto:** aus den Schichten wird der Lohn samt Steuern und Abgaben für Österreich und Deutschland, mit Weihnachtsgeld, Zulagen und Überstunden; das Land erkennt die App selbst, jeder Abzug steht einzeln da, die Lohnsteuer mit Rechenweg, und alles lässt sich mit dem Lohnzettel vergleichen
- **Gemeinsame Kalender:** Google-, Microsoft- und CalDAV-Kalender vom Gerät einbinden und zusammen planen, mit Anleitung auch für iPhones, Kalender von Schule, Verein oder Müllabfuhr per Link abonnieren
- **Mein Tag:** Schicht, Termine und fällige Aufgaben auf einen Blick, Aufgaben in die nächste freie Zeit einplanen
- **Neun Widgets nach Wunsch:** vom Monat bis zur einzelnen Notiz, bis zu vier Bereiche mit dem Finger anordnen, Listen durchwischen, eigene Farben und Schriftfarben, Aufgaben, Unteraufgaben und Checklisten direkt abhaken, Knöpfe der Kopfzeile frei wählbar
- **Notizen als farbige Karten:** Text, Checkliste und Bilder, mit Erinnerung, per Fingerabdruck sperrbar, per Finger sortiert, auch im Widget, Kacheln in vier Größen
- **Nichts geht verloren:** Gelöschtes holst du mit „Rückgängig“ zurück oder aus dem Papierkorb, dessen Frist du selbst einstellst

<p align="center">
  <img src="docs/screenshots/de/01-month.png" width="13%" alt="Monat">
  <img src="docs/screenshots/de/07-year.png" width="13%" alt="Jahr">
  <img src="docs/screenshots/de/02-week.png" width="13%" alt="Woche">
  <img src="docs/screenshots/de/08-shifts.png" width="13%" alt="Schichtplan">
  <img src="docs/screenshots/de/09-pay.png" width="13%" alt="Stunden und Lohn">
  <img src="docs/screenshots/de/15-widgets.png" width="13%" alt="Widgets">
  <img src="docs/screenshots/de/05-notes.png" width="13%" alt="Notizen">
</p>

## Funktionen

| Bereich | Was es tut |
| :--- | :--- |
| **Ansichten** | Heute, Jahr, Monat, Woche, Tag, Agenda und Suche, Blättern per Wischen, Zoom mit zwei Fingern; Jahresübersicht mit Terminfarben und Schichtstrichen |
| **Termine** | Schnelleingabe („Zahnarzt morgen 10 Uhr“, „Yoga jeden Montag 18 Uhr“, „Urlaub 18.10.-20.10.“, „Messe 9-17 Uhr“), Vorlagen, Serien (alle paar Tage, mehrere Wochentage, „2. Sonntag im Monat“), Kategorien zum Sortieren und Zusammenführen, Geburtstage mit Alter, bis zu fünf Erinnerungen, direkt in der Benachrichtigung verschieben |
| **Notizen & Aufgaben** | Farbige Karten mit Text, Checkliste und bis zu zehn Bildern, Erinnerung, Etiketten, Archiv, Sperre, in Aufgabe oder Termin umwandelbar; Aufgaben mit Unteraufgaben, Fälligkeit, Serie, Stern und Notiz, Suche, Wischen zum Erledigen; zwei eigene Seiten, beides mit dem Finger verschieben |
| **Widgets** | Monat mit durchgehenden Balken für mehrtägige Termine, Woche, Agenda, Planer, Aufgaben, Notizen, einzelne Notiz, Nächster Termin und Countdown; Unteraufgaben aufklappen, Aufgaben über das Punktmenü bearbeiten, Notizen in bis zu drei Spalten; vier Bereiche samt Seitenspalte in voller Höhe, freie Farben samt Deckkraft, Schriftgröße und Schriftfarbe je Bereich |
| **Schichten** | Monatsansicht mit einstellbarer Darstellung, zum Bearbeiten eine Übersicht mit eigenen Seiten für Rhythmus, Schichtarten, Sonderphasen und mehr; fertige Schichtsysteme und eigene Vorlagen; Stundenkonto mit Soll und Saldo, Pausen, tatsächliche Zeiten und Notizen je Tag, Zusatzschichten als Mehrarbeit oder Ersatzruhe; Knopf in der unteren Leiste zuschaltbar; Export als CSV oder PDF, auf Wunsch mit Lohn |
| **Lohn & Netto** | „Stunden & Lohn“ mit Übersicht, Stunden, Lohn und Jahr; Stundenlohn oder Monatsgehalt in wählbarer Währung, Lohnänderungen, Zulagen und Zuschläge für Nacht, Samstag, Sonntag, Feiertag und Überstunden, mit Hilfe beim Ausfüllen; Lohnsteuer und Sozialversicherung für Österreich und Deutschland nach den Werten 2026 und 2027, etwa mit Steuerklasse, Kindern oder Pendlerpauschale, Schweiz mit Sozialabgaben und eigenen Sätzen, andere Länder mit eigenem Prozentsatz; Urlaubs- und Weihnachtsgeld, Prämien, Spesen, Sachbezug und Abzüge; Überstunden auszahlen oder als Zeitausgleich ansparen; Vergleich mit dem Lohnzettel und „Was wäre, wenn“ für Zusatzschicht, mehr Lohn und Teilzeit |
| **Extras** | Feiertage für 205 Länder und Gebiete, Schulferien, Wetter, Anhänge und Reiseplanung, jeweils optional |
| **Daten** | Sicherung als JSON oder ZIP, auf Wunsch mit Passwort verschlüsselt und wöchentlich automatisch, Papierkorb mit einstellbarer Frist (ab Werk 30 Tage), Austausch per ICS und VTODO, Abos per Link |
| **Bedienung** | Mehrere Einträge durch langes Tippen markieren und zusammen löschen, verschieben oder ändern, mit „Rückgängig“; Gesten frei einstellbar, Schnellkachel „Neuer Termin“, hell (Standard), dunkel oder Tiefschwarz, Akzentfarbe, Anzeigegröße, Tablet und Querformat (auch mit Notch), Einstellungen nach Themen mit Suche; Deutsch und Englisch |

<details>
<summary><b>Alle Funktionen im Detail</b></summary>

<br>

**Ansichten und Suche**

- Start mit Heute, Monat, Woche, Tag, Agenda oder Jahr. Die Woche zeigt sieben Tage, Montag bis Freitag oder drei Tage.
- Im Monat stehen zwei bis vier Termine pro Tag, auf Wunsch mit Uhrzeit oder nur als Markierung.
- Mehrtägige Termine laufen im Monat als ein Balken über alle Tage, der Titel nutzt die ganze Länge.
- Die Tage der Nachbarmonate treten zurück, ohne Kachel und mit blassen Zahlen und Einträgen, in der App und im Widget.
- Termine im Zeitraster lange halten und auf eine andere Uhrzeit oder einen anderen Tag ziehen.
- Tippen auf den Titel springt zu jedem Datum von 1900 bis 2100.
- Die Suche findet Titel, Ort, Notiz, Kalender und Kategorie, wahlweise nur Kommendes oder Vergangenes.

**Termine und Serien**

- 14 fertige Vorlagen, dazu eigene. Text, Bild oder PDF aus einer anderen App teilen legt einen Termin an.
- Eigene Zeitzone je Termin, Besprechungslinks direkt öffnen, Ort in der Karten-App zeigen.
- Anhänge (Bilder, PDF, Text): bis zu 20 je Termin, je 10 MB.
- Abfahrtserinnerung mit eigener Fahrzeit und Puffer, Wetter am Terminort auf Abruf.
- Serien enden nie, an einem Datum oder nach einer Anzahl. Ändern lässt sich ein Termin, alles ab einem Termin oder die ganze Serie, Einzeländerungen lassen sich zurücksetzen.

**Aufgaben und Notizen**

- Aufgaben wiederholen sich nach Fälligkeit oder ab dem Erledigen. Was Wischen nach links und rechts tut, stellst du ein.
- Bis zu 50 Unteraufgaben. Ob sie auf- oder zugeklappt sind, merkt sich die App.
- Notizen mit bis zu 200 Checklistenpunkten, fünf Sortierungen, als Liste oder in Spalten.

**Schichten und Lohn**

- Elf fertige Schichtsysteme oder ein eigener Rhythmus bis 366 Tage, bis zu 20 Pläne.
- Den Rhythmus tippst du in drei Schritten ein: Schicht wählen, Tage antippen, sagen, wo du heute stehst.
- „Ansicht einstellen“: Monat oder zwei Wochen, Kürzel, Uhrzeit oder nur Farbe, Kalenderwochen, Feiertage, Legende, vergangene Tage blasser.
- „Gemeinsam frei“ zeigt die freien Tage mit der zweiten Person, der Plan lässt sich als ICS teilen.
- Erinnerung an die Schicht am Vorabend, Abrechnung ab jedem Tag von 1 bis 28.
- Fehlen Feiertage oder Angaben für den Lohn, sagt die App, was fehlt.

**Widgets**

- Einrichten mit Vorschau: 13 Aufteilungen, 7 Stile, elf Knöpfe für die Kopfzeile, Kalender und Zeitraum je Widget.
- Im Monat laufen mehrtägige Termine als durchgehender Balken. „Titel im Kalender“ zeigt sie in einer oder zwei Zeilen.
- Im Widget blättern, Einstellungen von einem anderen Widget übernehmen, Aufgaben auf morgen schieben.

**Kalender, Verbindungen und Daten**

- Bis zu zehn Kalender vom Gerät live anzeigen, eigene Gruppen für Partner, Familie und Team, Abgleich im Hintergrund auf Wunsch.
- Abos aktualisieren sich etwa alle sechs Stunden. Geburtstage lassen sich aus den Kontakten übernehmen.
- Feiertage und Schulferien für dein Land mit Region, erkannt über SIM-Karte und Netz, oder aus einer eigenen ICS-Datei. Ferien sind eigens beschriftet und zählen im Schichtplan nicht als Feiertag.
- [Gimbo Home](https://github.com/Hiarni/Gimbo-Home) findet deine Termine in seiner Suche, nur Titel, Ort und Zeit, nie Notizen. Andere Apps haben keinen Zugriff.
- Die automatische Sicherung behält vier Stände, eine unvollständige ersetzt nie die letzte vollständige. Einstellungen und Papierkorb sind nicht enthalten.

**Bedienung**

- Lange auf das App-Symbol drücken: Neuer Termin, Neue Notiz, Heute, Schichtplan.
- Die Update-Datei bleibt auf Wunsch unter Downloads liegen.
- Die App startet hell. Unter „Design & Farben“ wählst du „Dunkel“ oder „System“, dann richtet sie sich nach dem Handy.
- Schriftfarben je Bereich, Farben aus dem Hintergrundbild (ab Android 12).
- Erinnerungen um zehn Minuten oder eine Stunde verschieben, Aufgaben direkt aus der Benachrichtigung abhaken.

</details>

<details>
<summary><b>Mehr Bilder</b></summary>

<br>

<table>
<tr>
<td width="25%" align="center"><img src="docs/screenshots/de/04-overview.png" alt="Heute"><br><sub>Heute</sub></td>
<td width="25%" align="center"><img src="docs/screenshots/de/03-agenda.png" alt="Agenda"><br><sub>Agenda</sub></td>
<td width="25%" align="center"><img src="docs/screenshots/de/06-tasks.png" alt="Aufgaben"><br><sub>Aufgaben</sub></td>
<td width="25%" align="center"><img src="docs/screenshots/de/14-note-transfer.png" alt="Notiz umwandeln"><br><sub>Notiz umwandeln</sub></td>
</tr>
<tr>
<td width="25%" align="center"><img src="docs/screenshots/de/10-shift-edit.png" alt="Schichtplan bearbeiten"><br><sub>Schichtplan bearbeiten</sub></td>
<td width="25%" align="center"><img src="docs/screenshots/de/11-shift-rhythm.png" alt="Rhythmus eintippen"><br><sub>Rhythmus eintippen</sub></td>
<td width="25%" align="center"><img src="docs/screenshots/de/12-shift-view.png" alt="Ansicht einstellen"><br><sub>Ansicht einstellen</sub></td>
<td width="25%" align="center"><img src="docs/screenshots/de/13-shift-export.png" alt="Schichten exportieren"><br><sub>Schichten exportieren</sub></td>
</tr>
<tr>
<td width="25%" align="center"><img src="docs/screenshots/de/15-widgets.png" alt="Widgets für Monat und Aufgaben"><br><sub>Widgets für Monat und Aufgaben</sub></td>
<td width="25%" align="center"><img src="docs/screenshots/de/16-widget-setup.png" alt="Widget einrichten"><br><sub>Widget einrichten</sub></td>
<td width="25%" align="center"><img src="docs/screenshots/de/17-widget-task.png" alt="Aufgabe im Widget bearbeiten"><br><sub>Aufgabe im Widget bearbeiten</sub></td>
</tr>
</table>

</details>

## Was geht, was nicht

- **Android 10 oder neuer**, Handy und Tablet.
- Bis zu 100 Kalender und 2.000 Notizen, Sicherungen bis 64 MB; Bilder und Anhänge (zusammen bis 100 MB) sichert nur die ZIP-Datei.
- Die Sperre schützt Notizen vor Blicken in der App und im Widget, sie verschlüsselt sie nicht. Sicherungen enthalten auch gesperrte Notizen, Lohnangaben und Abo-Links und sind nur mit Passwort verschlüsselt.
- Lohn und Netto sind eine Orientierung aus deinen Schichten und Angaben, keine Lohnabrechnung. Steuern und Abgaben rechnet die App nur für Österreich, Deutschland und (ohne Quellensteuer-Tabellen) die Schweiz. Für die deutsche Lohnsteuer 2027 gelten in der App vorerst die Regeln von 2026.
- Kontokalender gleicht Android selbst ab; die App hat keinen eigenen Cloud-Dienst.
- Hersteller mit strengem Energiesparen (etwa Samsung) können Erinnerungen bremsen, bis „Akku nicht einschränken“ erlaubt ist.

## Darauf ist Verlass

- Erinnerungen kommen auch im Tiefschlaf, nach Neustart, Zeitumstellung und Zeitzonenwechsel.
- Braucht etwas Aufmerksamkeit (Update, fehlgeschlagene Sicherung, gestörtes Abo, abgeschaltete genaue Alarme), zeigt ein Punkt am Zahnrad und an der Einstellung, wo, auf Wunsch auch als leise Benachrichtigung.
- Unlesbare oder fremde Daten werden beim Import abgelehnt oder als Kopie aufbewahrt, nie still verworfen.
- Updates sind mit dem Gimbo-Schlüssel signiert: Die App installiert nur Versionen mit gültiger Gimbo-Signatur, Android prüft zusätzlich vor der Installation. Über 1.000 automatische Tests laufen bei jeder Änderung.
- Kein Konto, keine Werbung, keine Telemetrie. Die App spricht nur mit GitHub (Updates) und, wenn eingeschaltet, mit Nager.Date (Feiertage), OpenHolidays (Schulferien), OpenStreetMap Nominatim (Ortssuche), MET Norway (Wetter) und den Adressen abonnierter Kalender.

<p align="center"><img src="docs/banner.png" width="760" alt="Gimbo Kalender"></p>

## Lizenz

[GPL-3.0](LICENSE), ohne Gewähr. Veränderte Fassungen dürfen nur mit offenem Quellcode unter derselben Lizenz weitergegeben werden. Enthält AndroidX, Jetpack Compose, Room, WorkManager und weitere Bibliotheken (Apache-2.0) sowie die Schrift Inter (OFL-1.1), deren Bedingungen gelten; Liste in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md). Nur mit eigenen Daten oder mit Erlaubnis verwenden. [Datenschutz](PRIVACY.md). Android ist eine Marke von Google LLC.

## Bauen

JDK 21, Android SDK 36, SDK-Pfad über `ANDROID_HOME` oder `local.properties`:

```sh
./gradlew assembleDebug testDebugUnitTest lintDebug
./gradlew testDebugUnitTest -Pscreenshots --tests '*StoreScreenshots*'
```

<div align="center">

© 2026 Hiarni

</div>
