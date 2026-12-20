<div align="center">

<img src="https://cdn.jsdelivr.net/gh/twitter/twemoji@14.0.2/assets/svg/1f1e9-1f1ea.svg" width="18" alt="DE"> <b>Deutsch</b> &nbsp;·&nbsp; <img src="https://cdn.jsdelivr.net/gh/twitter/twemoji@14.0.2/assets/svg/1f1ec-1f1e7.svg" width="18" alt="GB"> <a href="CHANGELOG.en.md">English</a>

<img src="docs/store/icon-rounded-512.png" width="72" alt="Gimbo Kalender">

# Änderungen

**Alle Neuerungen im Gimbo Kalender, die neueste Version zuerst.**

[Download](../../releases/latest) · [README](README.md)

</div>

## 2.28.0

- Gesten frei einstellbar: Tippen, Doppeltippen und langes Drücken auf einen Tag, Wischen bei Aufgaben, Blättern und Zoomen abschaltbar
- Update-Datei auf Wunsch in Downloads/Gimbo behalten, Fehlerbehebungen im Neuerungen-Text aufklappbar
- Neue, saubere Symbole für Einstellungen mit Update-Punkt und für Heute
- Schichtplan robuster: Tagesänderungen, Startpunkt und Sonderphasen bleiben beim Bearbeiten erhalten
- ICS-Austausch behält Geburtstage, Kalender und lange Beschreibungen
- Importierte Feiertagsserien werden jedes Jahr neu berechnet
- Sicherungen bis 64 MB
- Datenschutzerklärung vollständig: Update-Prüfung bei GitHub und alle Berechtigungen

<details>
<summary><picture><img align="absmiddle" src="https://cdn.jsdelivr.net/gh/Hiarni/Gimbo-Calendar@main/docs/badges/fix-de-26.svg" alt="26 Fehlerbehebungen – Liste anzeigen"></picture></summary>

<br>

| Bereich | Was jetzt besser ist |
|:--|:--|
| <picture><img src="https://img.shields.io/badge/Schichtplan-D946EF?style=flat-square" alt="Schichtplan"></picture> | Ein offener Schichtplan-Editor überschreibt beim Speichern keine Urlaubs- oder Kranktage mehr, die inzwischen im Kalender eingetragen wurden |
| <picture><img src="https://img.shields.io/badge/Schichtplan-D946EF?style=flat-square" alt="Schichtplan"></picture> | Ein neuer Startpunkt ändert vergangene Monate und das „Danach weiter mit …“ der Sonderphase nicht mehr |
| <picture><img src="https://img.shields.io/badge/Schichtplan-D946EF?style=flat-square" alt="Schichtplan"></picture> | Unlesbare Schichtpläne gehen beim nächsten Speichern nicht mehr verloren |
| <picture><img src="https://img.shields.io/badge/Schichtplan-D946EF?style=flat-square" alt="Schichtplan"></picture> | „Nächste Sonderphase“ erscheint nicht mehr nach dem Planende |
| <picture><img src="https://img.shields.io/badge/Erinnerungen-F59E0B?style=flat-square" alt="Erinnerungen"></picture> | Schicht-Erinnerung kommt nach einem Zeitzonenwechsel nicht mehr doppelt |
| <picture><img src="https://img.shields.io/badge/Erinnerungen-F59E0B?style=flat-square" alt="Erinnerungen"></picture> | Erinnerungen werden auch neu geplant, wenn die App gleich nach dem Öffnen geschlossen wird |
| <picture><img src="https://img.shields.io/badge/Ansichten-E5A00D?style=flat-square" alt="Ansichten"></picture> | Kein Absturz mehr beim Blättern in Jahre nach 2100 oder vor 1900 mit Schichtplan |
| <picture><img src="https://img.shields.io/badge/Ansichten-E5A00D?style=flat-square" alt="Ansichten"></picture> | Wochenansicht zeigt bei Wochenbeginn Sonntag die richtige Kalenderwoche |
| <picture><img src="https://img.shields.io/badge/Ansichten-E5A00D?style=flat-square" alt="Ansichten"></picture> | Zoom bleibt gleich, auch beim Wechsel zwischen Woche und Tag |
| <picture><img src="https://img.shields.io/badge/Ansichten-E5A00D?style=flat-square" alt="Ansichten"></picture> | „Heute“ wechselt auch am Tag der Zeitumstellung pünktlich um Mitternacht |
| <picture><img src="https://img.shields.io/badge/Ansichten-E5A00D?style=flat-square" alt="Ansichten"></picture> | Feiertage werden nach einem Länderwechsel sofort geladen |
| <picture><img src="https://img.shields.io/badge/Bedienung-EF4444?style=flat-square" alt="Bedienung"></picture> | Zoomen und Einstellungen ändern rechnen nicht mehr alle Termine neu |
| <picture><img src="https://img.shields.io/badge/Aufgaben_%26_Notizen-10B981?style=flat-square" alt="Aufgaben & Notizen"></picture> | „Mein Tag“: Antippen des Titels erledigt keine Aufgabe mehr, abgehakt wird über das Kästchen mit Rückgängig |
| <picture><img src="https://img.shields.io/badge/Aufgaben_%26_Notizen-10B981?style=flat-square" alt="Aufgaben & Notizen"></picture> | „Einplanen“ schlägt keine belegte Zeit mehr vor und folgt der 12- oder 24-Stunden-Uhr |
| <picture><img src="https://img.shields.io/badge/Aufgaben_%26_Notizen-10B981?style=flat-square" alt="Aufgaben & Notizen"></picture> | „Abbrechen“ bei Aufgaben und Kategorien fragt vor dem Verwerfen nach |
| <picture><img src="https://img.shields.io/badge/Aufgaben_%26_Notizen-10B981?style=flat-square" alt="Aufgaben & Notizen"></picture> | Schnelleingabe „29.2.“ landet im nächsten Schaltjahr statt am 28. Februar |
| <picture><img src="https://img.shields.io/badge/Import_%26_Export-3B82F6?style=flat-square" alt="Import & Export"></picture> | ICS-Export behält Geburtstage samt Geburtsjahr und den passenden Kalender |
| <picture><img src="https://img.shields.io/badge/Import_%26_Export-3B82F6?style=flat-square" alt="Import & Export"></picture> | Eine sehr lange Beschreibung bricht den ICS-Import nicht mehr ab |
| <picture><img src="https://img.shields.io/badge/Import_%26_Export-3B82F6?style=flat-square" alt="Import & Export"></picture> | Aufgaben-Import meldet nicht bei jedem Mal eine Änderung, „Ersetzen“ übernimmt Stern und Notiz wirklich |
| <picture><img src="https://img.shields.io/badge/Import_%26_Export-3B82F6?style=flat-square" alt="Import & Export"></picture> | Aufgaben ohne Titel aus anderen Apps werden importiert, statt die ganze Datei abzulehnen |
| <picture><img src="https://img.shields.io/badge/Import_%26_Export-3B82F6?style=flat-square" alt="Import & Export"></picture> | Umgefärbte Standardkalender werden beim Import wiedererkannt |
| <picture><img src="https://img.shields.io/badge/Import_%26_Export-3B82F6?style=flat-square" alt="Import & Export"></picture> | Importierte Feiertagsserien laufen nicht mehr nach 5 Jahren aus und enthalten das Vorjahr |
| <picture><img src="https://img.shields.io/badge/Sicherung-14B8A6?style=flat-square" alt="Sicherung"></picture> | Sicherungen bis 64 MB statt 32 MB |
| <picture><img src="https://img.shields.io/badge/Updates-0EA5E9?style=flat-square" alt="Updates"></picture> | Eine behaltene Update-Datei ist nie unvollständig |
| <picture><img src="https://img.shields.io/badge/Bedienung-EF4444?style=flat-square" alt="Bedienung"></picture> | TalkBack nennt in der Woche die Uhrzeit jedes Stundenfelds |
| <picture><img src="https://img.shields.io/badge/Kleinigkeiten-64748B?style=flat-square" alt="Kleinigkeiten"></picture> | Datenschutzerklärung nennt die Update-Prüfung bei GitHub und alle Berechtigungen |

</details>

## 2.27.0

- Schichtplan überarbeitet: Startpunkt per Tipp, Live-Vorschau, Urlaub und Krank über mehrere Tage, angerechnete Stunden, Zwei-Wochen-Übersicht
- „Mein Tag“ auf Heute: Schicht, Termine und fällige Aufgaben, Aufgaben mit Dauer in die nächste freie Zeit einplanen
- Aufgaben: Schnelleingabe mit Datum und „!“ für wichtig, Gruppen Überfällig, Heute, Morgen, Später, Notiz je Aufgabe, Wischen zum Erledigen oder Verschieben
- Notizen: Checklisten direkt auf der Karte abhaken, Punkte umsortieren, Text und Checkliste umwandeln
- Widgets: Aufgaben abhaken, Schichten als Kürzel oder Tagesfarbe, Feiertage farbig, deutlich sparsamer beim Akku
- Einstellungen mit Suche, alle Gruppen beim Öffnen zugeklappt, Anzeigegröße Kompakt, Normal oder Groß, Tiefschwarz für OLED
- Aufgeräumte Kopfzeile: Filter neben der Ansichtsauswahl, Blättern per Wischen
- Weniger Akku: kein Dauerabgleich mehr im Vordergrund, gemeinsamer Abgleich nur mit Netz und genug Akku
- Jetzt Freie Software unter der MIT-Lizenz

<details>
<summary><picture><img align="absmiddle" src="https://cdn.jsdelivr.net/gh/Hiarni/Gimbo-Calendar@main/docs/badges/fix-de-20.svg" alt="20 Fehlerbehebungen – Liste anzeigen"></picture></summary>

<br>

| Bereich | Was jetzt besser ist |
|:--|:--|
| <picture><img src="https://img.shields.io/badge/Wochenansicht-3B82F6?style=flat-square" alt="Wochenansicht"></picture> | Die oberste Stunde der Woche ist nicht mehr halb abgeschnitten |
| <picture><img src="https://img.shields.io/badge/Wochenansicht-3B82F6?style=flat-square" alt="Wochenansicht"></picture> | Schmale Termine in der Woche zeigen wieder ihren Titel |
| <picture><img src="https://img.shields.io/badge/Schichtplan-F59E0B?style=flat-square" alt="Schichtplan"></picture> | Sonderphasen, die vor Planbeginn starten, werden richtig berechnet |
| <picture><img src="https://img.shields.io/badge/Schichtplan-F59E0B?style=flat-square" alt="Schichtplan"></picture> | Startpunkt nach einer Sonderphase sitzt am richtigen Tag |
| <picture><img src="https://img.shields.io/badge/Schichtplan-F59E0B?style=flat-square" alt="Schichtplan"></picture> | Plan mit Startdatum in der Zukunft rechnet ab dem richtigen Tag |
| <picture><img src="https://img.shields.io/badge/Schichtplan-F59E0B?style=flat-square" alt="Schichtplan"></picture> | Ein beschädigter Plan löscht nicht mehr alle anderen Pläne |
| <picture><img src="https://img.shields.io/badge/Schichtplan-F59E0B?style=flat-square" alt="Schichtplan"></picture> | Lange Schichtkürzel werden nicht mehr abgeschnitten |
| <picture><img src="https://img.shields.io/badge/Schichtplan-F59E0B?style=flat-square" alt="Schichtplan"></picture> | „Pro Woche“ beim Stundenkonto passt auch auf schmale Handys |
| <picture><img src="https://img.shields.io/badge/Widgets-8B5CF6?style=flat-square" alt="Widgets"></picture> | Ein fehlerhaftes Widget hält die anderen nicht mehr an |
| <picture><img src="https://img.shields.io/badge/Widgets-8B5CF6?style=flat-square" alt="Widgets"></picture> | Widgets folgen dem hellen und dunklen Design des Systems |
| <picture><img src="https://img.shields.io/badge/Aufgaben_%26_Notizen-10B981?style=flat-square" alt="Aufgaben & Notizen"></picture> | Umwandeln zwischen Text und Checkliste kürzt keinen Text mehr |
| <picture><img src="https://img.shields.io/badge/Aufgaben_%26_Notizen-10B981?style=flat-square" alt="Aufgaben & Notizen"></picture> | Wichtig und Notiz einer Aufgabe kommen beim ICS-Import an |
| <picture><img src="https://img.shields.io/badge/Aufgaben_%26_Notizen-10B981?style=flat-square" alt="Aufgaben & Notizen"></picture> | Einplanen schlägt eine freie Zeit passend zur gewählten Dauer vor |
| <picture><img src="https://img.shields.io/badge/Aufgaben_%26_Notizen-10B981?style=flat-square" alt="Aufgaben & Notizen"></picture> | Schnelleingabe behält den Text, wenn er nicht gespeichert werden kann |
| <picture><img src="https://img.shields.io/badge/Aufgaben_%26_Notizen-10B981?style=flat-square" alt="Aufgaben & Notizen"></picture> | „Nächste Woche“ ist am Sonntag nicht mehr dasselbe wie „Morgen“ |
| <picture><img src="https://img.shields.io/badge/Bedienung-EF4444?style=flat-square" alt="Bedienung"></picture> | Vorheriger und nächster Zeitraum sind mit TalkBack erreichbar |
| <picture><img src="https://img.shields.io/badge/Bedienung-EF4444?style=flat-square" alt="Bedienung"></picture> | Suche und offene Gruppe bleiben beim Drehen erhalten |
| <picture><img src="https://img.shields.io/badge/Bedienung-EF4444?style=flat-square" alt="Bedienung"></picture> | Einplanen-Dialog lässt sich im Querformat scrollen |
| <picture><img src="https://img.shields.io/badge/Daten-64748B?style=flat-square" alt="Daten"></picture> | Schulferien laden auch, wenn gleich danach eine andere Einstellung geändert wird |
| <picture><img src="https://img.shields.io/badge/Daten-64748B?style=flat-square" alt="Daten"></picture> | Gemeinsamer Abgleich übernimmt die neuen Akku-Regeln auch nach dem Update |

</details>

## 2.26.0

- Update-Hinweis: Punkt am Zahnrad, in den Einstellungen steht „Update & Info“ dann aufgeklappt ganz oben
- Einmalige Einrichtung beim ersten Start: Benachrichtigungen und genaue Alarme mit einem Tipp erlauben
- Updates ab Android 12 ohne erneute Rückfrage installieren
- Erinnerungen auch im Tiefschlaf: Akku-Einschränkung mit einem Tipp aufheben (Einrichtung und Einstellungen)
- Schichten einheitlich Früh, Spät, Nacht: „Mittag“ heißt jetzt „Spät“, bestehende Pläne werden angepasst

<details>
<summary><picture><img align="absmiddle" src="https://cdn.jsdelivr.net/gh/Hiarni/Gimbo-Calendar@main/docs/badges/fix-de-1.svg" alt="1 Fehlerbehebung – Liste anzeigen"></picture></summary>

<br>

| Bereich | Was jetzt besser ist |
|:--|:--|
| <picture><img src="https://img.shields.io/badge/Bedienung-EF4444?style=flat-square" alt="Bedienung"></picture> | „Update & Info“ klappt bei einem Update auch auf, wenn die Einstellungen vorher schon offen waren |

</details>

## 2.25.0

- Mehr Darstellung: Woche mit 7 Tagen, Arbeitswoche oder 3 Tagen, einstellbarer Tagesbeginn, Tagesansicht als Zeitraster
- Monat mit 2 bis 4 Terminen pro Tag und auf Wunsch mit Uhrzeit, vergangene Termine abblenden
- Zoom der Woche bleibt gespeichert
- Wischen in Woche und Agenda, Zurück-Taste führt in die vorige Ansicht

<details>
<summary><picture><img align="absmiddle" src="https://cdn.jsdelivr.net/gh/Hiarni/Gimbo-Calendar@main/docs/badges/fix-de-12.svg" alt="12 Fehlerbehebungen – Liste anzeigen"></picture></summary>

<br>

| Bereich | Was jetzt besser ist |
|:--|:--|
| <picture><img src="https://img.shields.io/badge/Bedienung-EF4444?style=flat-square" alt="Bedienung"></picture> | Wischen in der Woche blättert jetzt zur nächsten und vorherigen Woche |
| <picture><img src="https://img.shields.io/badge/Bedienung-EF4444?style=flat-square" alt="Bedienung"></picture> | Zurück führt aus Tag oder Monat wieder in Woche oder Jahr, statt die App zu schließen |
| <picture><img src="https://img.shields.io/badge/Bedienung-EF4444?style=flat-square" alt="Bedienung"></picture> | Agenda: Pfeile und Wischen springen auf den Monatsersten, nichts wird übersprungen |
| <picture><img src="https://img.shields.io/badge/Bedienung-EF4444?style=flat-square" alt="Bedienung"></picture> | Wischen klappt auch auf der Terminliste unter dem Monat |
| <picture><img src="https://img.shields.io/badge/Ansichten-E5A00D?style=flat-square" alt="Ansichten"></picture> | Jahresansicht wirkt mit Schichtplan nicht mehr komplett belegt |
| <picture><img src="https://img.shields.io/badge/Ansichten-E5A00D?style=flat-square" alt="Ansichten"></picture> | Heute und Tageswechsel scrollen Woche und Tag zur aktuellen Uhrzeit |
| <picture><img src="https://img.shields.io/badge/Ansichten-E5A00D?style=flat-square" alt="Ansichten"></picture> | Zoomen in der Woche behält die Uhrzeit im Blick |
| <picture><img src="https://img.shields.io/badge/Ansichten-E5A00D?style=flat-square" alt="Ansichten"></picture> | Ganztägige Termine in der Woche lassen sich öffnen und haben die Kategorie-Farbe |
| <picture><img src="https://img.shields.io/badge/Ansichten-E5A00D?style=flat-square" alt="Ansichten"></picture> | Woche zeigt Kalenderwoche, Wochenenden und Feiertage wie der Monat |
| <picture><img src="https://img.shields.io/badge/Ansichten-E5A00D?style=flat-square" alt="Ansichten"></picture> | Jahresansicht mit Wochentag-Zeile, Wochenenden und Feiertagen |
| <picture><img src="https://img.shields.io/badge/Bedienung-EF4444?style=flat-square" alt="Bedienung"></picture> | Monat aus der Jahresansicht öffnet auf heute, Blättern im Monat verschiebt den Tag nicht mehr |
| <picture><img src="https://img.shields.io/badge/Kleinigkeiten-64748B?style=flat-square" alt="Kleinigkeiten"></picture> | Querformat: Einstellungen nur noch einmal in der Seitenleiste |

</details>

## 2.1.1

- Korrekturen aus drei gründlichen Prüfungen des ganzen Programms: Termine aus Konto-Kalendern, Nachtschichten in der Tagesansicht, Wischen und Rückgängig bei Aufgaben, Widgets und große Sicherungen
- Schneller bei großen Kalendern und eine Berechtigung weniger

<details>
<summary><picture><img align="absmiddle" src="https://cdn.jsdelivr.net/gh/Hiarni/Gimbo-Calendar@main/docs/badges/fix-de-27.svg" alt="27 Fehlerbehebungen – Liste anzeigen"></picture></summary>

<br>

| Bereich | Was jetzt besser ist |
|:--|:--|
| <picture><img src="https://img.shields.io/badge/Bearbeiten-8B5CF6?style=flat-square" alt="Bearbeiten"></picture> | Ein ganztägiger Termin aus einem Konto-Kalender, auf eine Uhrzeit umgestellt, landet nicht mehr ein bis zwei Stunden zu spät |
| <picture><img src="https://img.shields.io/badge/Bearbeiten-8B5CF6?style=flat-square" alt="Bearbeiten"></picture> | Ein früheres Serienende fragt jetzt nach, bevor spätere Einzeländerungen und ausgelassene Termine entfernt werden |
| <picture><img src="https://img.shields.io/badge/Ansichten-E5A00D?style=flat-square" alt="Ansichten"></picture> | Die Tagesansicht zeigt eine Nachtschicht nur noch an ihrem Starttag statt zweimal |
| <picture><img src="https://img.shields.io/badge/Ansichten-E5A00D?style=flat-square" alt="Ansichten"></picture> | Die Jahresansicht weist wie alle anderen Ansichten auf die Grenze von 10.000 Terminen hin |
| <picture><img src="https://img.shields.io/badge/Bedienung-EF4444?style=flat-square" alt="Bedienung"></picture> | Rückgängig und andere Aktionen gehen nicht mehr verloren, wenn gerade noch etwas gespeichert wird, sie laufen der Reihe nach |
| <picture><img src="https://img.shields.io/badge/Sicherung-10B981?style=flat-square" alt="Sicherung"></picture> | Sicherungen sind kompakter und dürfen bis 32 MB groß sein, große Kalender mit vielen Notizen lassen sich wieder sichern |
| <picture><img src="https://img.shields.io/badge/Sicherung-10B981?style=flat-square" alt="Sicherung"></picture> | Die automatische Sicherung überschreibt die Datei vom selben Tag erst nach Erfolg und läuft beim Einschalten nur einmal |
| <picture><img src="https://img.shields.io/badge/Schichtplan-D946EF?style=flat-square" alt="Schichtplan"></picture> | Stunden auf der Plankarte und im Stundenkonto stimmen auch in der Nacht der Zeitumstellung überein und folgen der App-Sprache |
| <picture><img src="https://img.shields.io/badge/Import-EC4899?style=flat-square" alt="Import"></picture> | ICS-Dateien in Windows-Kodierung (etwa aus älterem Outlook) werden gelesen statt abgelehnt, auch beim Feiertagsimport |
| <picture><img src="https://img.shields.io/badge/Leistung-3B82F6?style=flat-square" alt="Leistung"></picture> | Schneller bei großen Kalendern: weniger Neuladen der Datenbank und der Widgets, weniger Systemaufrufe beim Planen der Erinnerungen, schnellerer Start im Hintergrund |
| <picture><img src="https://img.shields.io/badge/Kleinigkeiten-64748B?style=flat-square" alt="Kleinigkeiten"></picture> | Eine nicht benötigte Berechtigung (Synchronisierungseinstellungen schreiben) ist entfernt |
| <picture><img src="https://img.shields.io/badge/Bedienung-EF4444?style=flat-square" alt="Bedienung"></picture> | Aufgaben lassen sich wieder mehrfach per Wischen abhaken, auch wiederkehrende und gerade umbenannte |
| <picture><img src="https://img.shields.io/badge/Bedienung-EF4444?style=flat-square" alt="Bedienung"></picture> | Rückgängig nach dem Löschen einer Aufgabe stellt sie unverändert wieder her, ein erneuter ICS-Import legt sie nicht doppelt an |
| <picture><img src="https://img.shields.io/badge/Bedienung-EF4444?style=flat-square" alt="Bedienung"></picture> | Importierte Feiertage werden erst nach einer Rückfrage entfernt |
| <picture><img src="https://img.shields.io/badge/Bedienung-EF4444?style=flat-square" alt="Bedienung"></picture> | Eine geleerte Zeile in einer Checkliste verhindert das Speichern der Notiz nicht mehr |
| <picture><img src="https://img.shields.io/badge/Sicherung-10B981?style=flat-square" alt="Sicherung"></picture> | Eine zu große Sicherung meldet beim Wiederherstellen „zu groß“, statt die App zu beenden |
| <picture><img src="https://img.shields.io/badge/Widgets-0EA5E9?style=flat-square" alt="Widgets"></picture> | Widgets, die nur einen Kalender zeigen, folgen ihm, wenn er entfernt und in einen anderen verschoben wird |
| <picture><img src="https://img.shields.io/badge/Import-EC4899?style=flat-square" alt="Import"></picture> | Kontakt-Geburtstage mit unlesbarem Datum werden beim Import als übersprungen gemeldet |
| <picture><img src="https://img.shields.io/badge/Barrierefreiheit-14B8A6?style=flat-square" alt="Barrierefreiheit"></picture> | TalkBack liest Checklisten-Kästchen, die Kalenderwahl beim Entfernen und Einstellungszeilen jetzt richtig vor |
| <picture><img src="https://img.shields.io/badge/Kleinigkeiten-64748B?style=flat-square" alt="Kleinigkeiten"></picture> | Bei wiederkehrenden Aufgaben nennt die Fehlermeldung ein falsches Intervall statt eines fehlenden Datums |
| <picture><img src="https://img.shields.io/badge/Bearbeiten-8B5CF6?style=flat-square" alt="Bearbeiten"></picture> | Ein Geburtstag, der beim Entfernen eines Kalenders verschoben wurde, behält beim Bearbeiten Kategorie und Geburtsjahr |
| <picture><img src="https://img.shields.io/badge/Ansichten-E5A00D?style=flat-square" alt="Ansichten"></picture> | Ein Termin lässt sich nach dem Zoomen in der Woche wieder genau um die gezogene Zeit verschieben |
| <picture><img src="https://img.shields.io/badge/Ansichten-E5A00D?style=flat-square" alt="Ansichten"></picture> | Der Schicht-Dialog bleibt offen, während verbundene Kalender neu geladen werden |
| <picture><img src="https://img.shields.io/badge/Leistung-3B82F6?style=flat-square" alt="Leistung"></picture> | Verbundene Gerätekalender werden nur noch beim Monatswechsel neu gelesen statt bei jedem Tipp auf einen Tag |
| <picture><img src="https://img.shields.io/badge/Ger%C3%A4tekalender-F97316?style=flat-square" alt="Gerätekalender"></picture> | Ein großer verbundener Kalender wird oberhalb von 10.000 Vorkommen gekürzt statt ganz als Fehler ausgeblendet |
| <picture><img src="https://img.shields.io/badge/Ger%C3%A4tekalender-F97316?style=flat-square" alt="Gerätekalender"></picture> | Termine ohne Titel oder mit gleichem Beginn und Ende lassen sich aus dem Gerätekalender entfernen, ein fehlender Titel bleibt beim Speichern leer |
| <picture><img src="https://img.shields.io/badge/Widgets-0EA5E9?style=flat-square" alt="Widgets"></picture> | Monats- und Countdown-Widgets springen nach einem Zeitzonenwechsel sofort auf den richtigen Tag |

</details>

## 2.1.0

- Schichtarbeit: Erinnerung am Vorabend, Stundenkonto mit Soll, Saldo, Nacht-, Sonntags- und Feiertagsstunden, Schichtplan als ICS teilen, Feiertage im Schichtplan markiert und gemeinsame freie Tage mehrerer Pläne
- Schichten im Monat wahlweise als Eintrag, Tagesfarbe oder Kürzel, in Woche und Tag als schmaler Streifen oben, Agenda und Suche bleiben frei
- Feiertage laden auf Wunsch automatisch für dieses und nächstes Jahr, jetzt 43 Länder
- Neues Countdown-Widget („Noch 12 Tage“), das Wochen-Widget blättert wie der Monat
- Runde Geburtstage mit 🎉, Geburtstagsvorlage erinnert zusätzlich eine Woche vorher, Lieblingsvorlagen anheften
- Tagesplaner: fällige Aufgaben mit einem Tipp als Termin einplanen

<details>
<summary><picture><img align="absmiddle" src="https://cdn.jsdelivr.net/gh/Hiarni/Gimbo-Calendar@main/docs/badges/fix-de-3.svg" alt="3 Fehlerbehebungen – Liste anzeigen"></picture></summary>

<br>

| Bereich | Was jetzt besser ist |
|:--|:--|
| <picture><img src="https://img.shields.io/badge/Schichtplan-8B5CF6?style=flat-square" alt="Schichtplan"></picture> | Der Schichtplan-Editor stürzt bei sehr vielen Tagesänderungen nicht mehr ab, wenn die App in den Hintergrund geht oder das Gerät gedreht wird |
| <picture><img src="https://img.shields.io/badge/Ansichten-E5A00D?style=flat-square" alt="Ansichten"></picture> | Blättern im Monat bleibt auch mit mehreren Schichtplänen flüssig |
| <picture><img src="https://img.shields.io/badge/Ansichten-E5A00D?style=flat-square" alt="Ansichten"></picture> | Schichten stehen in Woche und Tag nicht mehr als hohe Blöcke zwischen den Terminen |

</details>

## 2.0.0

- Schichtplan: alle gängigen Schichtsysteme oder eigener Rhythmus, Sonderphasen wie Regie mit frei wählbarem Wiedereinstieg, Änderungen pro Tag und Stunden je Monat
- Heute wird zum Tagesplaner mit Schicht von heute und morgen und fälligen Aufgaben zum Abhaken
- Geburtstage mit Geburtsjahr: daneben stehen Alter und 🎈, 14 fertige Vorlagen und Vorschläge für Kategorien
- Widgets neu: Monat mit farbigen Einträgen und Blättern, jedes Element einzeln ein- und ausblendbar, Live-Vorschau und Vorschau in der Widget-Auswahl
- Einstellungen als aufklappbare Gruppen, neue Farben, neues App-Icon, Querformat mit Seitenleiste und zweispaltigem Monat
- Notizen und Aufgaben legt der große Knopf unten rechts an

<details>
<summary><picture><img align="absmiddle" src="https://cdn.jsdelivr.net/gh/Hiarni/Gimbo-Calendar@main/docs/badges/fix-de-6.svg" alt="6 Fehlerbehebungen – Liste anzeigen"></picture></summary>

<br>

| Bereich | Was jetzt besser ist |
|:--|:--|
| <picture><img src="https://img.shields.io/badge/Ansichten-E5A00D?style=flat-square" alt="Ansichten"></picture> | Wischen im Monat blättert beliebig weit und überspringt den aktuellen Monat nicht mehr |
| <picture><img src="https://img.shields.io/badge/Bearbeiten-8B5CF6?style=flat-square" alt="Bearbeiten"></picture> | Termine aus importierten Kalendern behalten beim Bearbeiten ihre Art, Geburtstage bleiben Geburtstage |
| <picture><img src="https://img.shields.io/badge/Sicherung-10B981?style=flat-square" alt="Sicherung"></picture> | Geburtsjahre aus Kontakten und älteren Sicherungen landen nicht mehr in den Notizen |
| <picture><img src="https://img.shields.io/badge/Sicherung-10B981?style=flat-square" alt="Sicherung"></picture> | Das Geburtsjahr bleibt beim Austausch per ICS erhalten |
| <picture><img src="https://img.shields.io/badge/Widget-14B8A6?style=flat-square" alt="Widget"></picture> | Widgets bekommen eine Vorschau in der Widget-Auswahl und zeigen Geburtstage mit Alter |
| <picture><img src="https://img.shields.io/badge/Bedienung-EF4444?style=flat-square" alt="Bedienung"></picture> | Die eigenen Vorlagen stehen in der Vorlagen-Auswahl jetzt oben |

</details>

## 1.2.0

- Neue Jahresansicht: alle zwölf Monate auf einen Blick, Tage mit Terminen markiert, ein Tipp öffnet den Monat
- Suche wahlweise nur in kommenden oder vergangenen Terminen
- Neues Widget „Nächster Termin“ im Format 2×1, das Agenda-Widget lässt sich bis auf eine Zeile verkleinern
- Datenbank und Hintergrundaufgaben auf aktuelle Bibliotheken gebracht

## 1.1.0

- Woche: Titel werden nach Silben getrennt statt mitten im Wort, im Monat laufen lange Titel weich aus
- Lange auf einen Tag im Monat drücken legt dort direkt einen neuen Termin an
- Agenda mit „Heute“ und „Morgen“, der Monat bleibt beim Scrollen oben stehen
- Aufgaben ohne Mülleimer: entfernen per Wischen, langem Drücken oder TalkBack
- Leichtes Vibrieren beim Wechsel der Ansicht und an den Zoom-Grenzen, Seiten blenden sanft ein

<details>
<summary><picture><img align="absmiddle" src="https://cdn.jsdelivr.net/gh/Hiarni/Gimbo-Calendar@main/docs/badges/fix-de-6.svg" alt="6 Fehlerbehebungen – Liste anzeigen"></picture></summary>

<br>

| Bereich | Was jetzt besser ist |
|:--|:--|
| <picture><img src="https://img.shields.io/badge/Bearbeiten-8B5CF6?style=flat-square" alt="Bearbeiten"></picture> | Schnelleingabe erkennt „18.10 Uhr“ als Uhrzeit statt als 18. Oktober |
| <picture><img src="https://img.shields.io/badge/Bearbeiten-8B5CF6?style=flat-square" alt="Bearbeiten"></picture> | Schnelleingabe: „um 12 am Markt“ ergibt 12 Uhr statt Mitternacht |
| <picture><img src="https://img.shields.io/badge/Updates-3B82F6?style=flat-square" alt="Updates"></picture> | Das Update bleibt nicht mehr beim Installieren hängen, wenn man die App während des Downloads verlässt |
| <picture><img src="https://img.shields.io/badge/Sicherung-10B981?style=flat-square" alt="Sicherung"></picture> | Eine fehlgeschlagene automatische Sicherung steht jetzt in den Einstellungen, mit „Ordner wählen“ |
| <picture><img src="https://img.shields.io/badge/Sicherung-10B981?style=flat-square" alt="Sicherung"></picture> | Mehrmals „Jetzt sichern“ am selben Tag verdrängt keine älteren Wochen mehr |
| <picture><img src="https://img.shields.io/badge/Kontakte-E5A00D?style=flat-square" alt="Kontakte"></picture> | Der Hinweis zu Geburtstagen am 29. Februar stimmt jetzt: sie erscheinen jedes Jahr am 28. |

</details>

## 1.0.0

- Neuer Look: Türkis passend zum Icon, Schrift Inter, auf Wunsch die Systemfarben von Android (Material You)
- Aufgeräumter Kopfbereich: Monat, Ansicht, Heute und Filter auf einen Blick, Monate und Tage per Wischen wechseln
- Neue Leiste unten mit Heute, Kalender und Notizen, dazu ein Plus-Knopf für Termine und Notizen
- Heute-Seite mit Schnelleingabe („Zahnarzt morgen 10 Uhr“) und kurzer Einrichtung beim ersten Start
- Monatsraster klarer, mehrtägige Termine als durchgehender Balken, Woche mit allen sieben Tagen, Jetzt-Linie und Zoom mit zwei Fingern, Agenda mit großen Datumsangaben
- Heute als Startseite wählbar, wöchentliche automatische Sicherung in einen Ordner deiner Wahl
- Aufgaben per Wischen erledigen oder löschen, mit Rückgängig
- Updates direkt in der App, die Neuerungen stehen in den Einstellungen
- App-Verknüpfungen: lange auf das Icon drücken für neuen Termin, neue Notiz oder Heute
- Nur noch Deutsch und Englisch, beide vollständig; die App ist dadurch deutlich kleiner (rund 5 statt 32 MB)
- Neue App-Kennung und eigene Signatur: einmalig Sicherung speichern, 1.0.0 installieren, Sicherung importieren und die alte Version entfernen

## 0.9.3-alpha

- Neues App-Icon: eigene Farbe und großes Motiv, auf dem Startbildschirm neben den anderen Gimbo-Apps klar zu unterscheiden

## 0.9.2-alpha

- Datum, Uhrzeit und Mehrzahl passen in allen 33 Sprachen; Hebräisch und Indonesisch erscheinen jetzt wirklich
- Im Querformat bleiben Wochen- und Tagesansicht nutzbar, die Filter liegen hinter einem eigenen Schalter
- Wochenbeginn und Wochenende richten sich nach der Region, solange nichts anderes gewählt ist

<details>
<summary><picture><img align="absmiddle" src="https://cdn.jsdelivr.net/gh/Hiarni/Gimbo-Calendar@main/docs/badges/fix-de-33.svg" alt="33 Fehlerbehebungen – Liste anzeigen"></picture></summary>

<br>

| Bereich | Was jetzt besser ist |
|:--|:--|
| <picture><img src="https://img.shields.io/badge/Erinnerungen-F59E0B?style=flat-square" alt="Erinnerungen"></picture> | Nach dem Speichern eines Termins mit Erinnerung springt die App nicht mehr in die Systemeinstellungen |
| <picture><img src="https://img.shields.io/badge/Erinnerungen-F59E0B?style=flat-square" alt="Erinnerungen"></picture> | Nach Wiederherstellen, Import oder Teilen einer Serie kommen keine Stapel alter Erinnerungen mehr, und keine Erinnerung erscheint doppelt |
| <picture><img src="https://img.shields.io/badge/Erinnerungen-F59E0B?style=flat-square" alt="Erinnerungen"></picture> | Benachrichtigungen zeigen das Datum, wenn der Termin nicht heute ist |
| <picture><img src="https://img.shields.io/badge/Erinnerungen-F59E0B?style=flat-square" alt="Erinnerungen"></picture> | Abfahrtserinnerungen kommen nicht mehr nach Beginn des Termins; Aufgaben- und Abfahrtserinnerungen gehen bei sehr vielen Terminen nicht mehr unter |
| <picture><img src="https://img.shields.io/badge/Erinnerungen-F59E0B?style=flat-square" alt="Erinnerungen"></picture> | Erinnerungen werden deutlich sparsamer berechnet |
| <picture><img src="https://img.shields.io/badge/Widget-14B8A6?style=flat-square" alt="Widget"></picture> | „Widget anpassen“ kehrt nach dem Speichern zum Startbildschirm zurück, und Einstellungen gelten auch dann als gespeichert, wenn das Neuzeichnen kurz scheitert |
| <picture><img src="https://img.shields.io/badge/Widget-14B8A6?style=flat-square" alt="Widget"></picture> | Der Tageswechsel im Widget kommt pünktlicher nach Mitternacht |
| <picture><img src="https://img.shields.io/badge/Bearbeiten-8B5CF6?style=flat-square" alt="Bearbeiten"></picture> | Teilen oder Widget-„+“ fragt nach, bevor ein ungespeicherter Entwurf ersetzt wird |
| <picture><img src="https://img.shields.io/badge/Bearbeiten-8B5CF6?style=flat-square" alt="Bearbeiten"></picture> | Kategorie- und Aufgabendialoge bleiben bei Fehlern offen und fragen vor dem Verwerfen |
| <picture><img src="https://img.shields.io/badge/Bearbeiten-8B5CF6?style=flat-square" alt="Bearbeiten"></picture> | Zu große oder nicht unterstützte geteilte Dateien werden sofort gemeldet, der Termin bleibt speicherbar |
| <picture><img src="https://img.shields.io/badge/Bearbeiten-8B5CF6?style=flat-square" alt="Bearbeiten"></picture> | Erledigte wiederkehrende Aufgaben springen auf den nächsten Termin ab heute |
| <picture><img src="https://img.shields.io/badge/Bearbeiten-8B5CF6?style=flat-square" alt="Bearbeiten"></picture> | „Ab diesem Termin“ funktioniert auch, wenn die Uhrzeit in die Lücke der Zeitumstellung fällt; Speichern während des Drehens legt keinen doppelten Termin an |
| <picture><img src="https://img.shields.io/badge/Ansichten-E5A00D?style=flat-square" alt="Ansichten"></picture> | Ganztägige Termine an Tagen mit Zeitumstellung um Mitternacht erscheinen nicht mehr zusätzlich am Folgetag |
| <picture><img src="https://img.shields.io/badge/Ansichten-E5A00D?style=flat-square" alt="Ansichten"></picture> | „Heute“ springt nach Mitternacht und beim Zurückkehren in die App weiter |
| <picture><img src="https://img.shields.io/badge/Ansichten-E5A00D?style=flat-square" alt="Ansichten"></picture> | Die Suche zeigt kommende Termine zuerst; Suche und Übersicht reagieren flüssiger |
| <picture><img src="https://img.shields.io/badge/Ansichten-E5A00D?style=flat-square" alt="Ansichten"></picture> | Termintext in der Wochenansicht ist auf jeder Farbe gut lesbar |
| <picture><img src="https://img.shields.io/badge/Import_%26_Export-3B82F6?style=flat-square" alt="Import & Export"></picture> | ICS-Dateien mit eigenen Zeitzonen, etwa aus Outlook, werden importiert; die Vorschau nennt übersprungene Einträge |
| <picture><img src="https://img.shields.io/badge/Import_%26_Export-3B82F6?style=flat-square" alt="Import & Export"></picture> | Die Importmeldung nennt Termine, Aufgaben, Notizen und Vorlagen; Feiertage ohne Namen heißen in der App-Sprache „Ohne Titel“ |
| <picture><img src="https://img.shields.io/badge/Ger%C3%A4tekalender-0EA5E9?style=flat-square" alt="Gerätekalender"></picture> | Verbundene Gerätekalender laden nicht mehr alle 30 Sekunden neu, und die Übersicht flackert nicht mehr |
| <picture><img src="https://img.shields.io/badge/Ger%C3%A4tekalender-0EA5E9?style=flat-square" alt="Gerätekalender"></picture> | Abgesagte und abgelehnte Termine werden nicht mehr angezeigt; der Hintergrundabgleich beachtet die automatische Synchronisierung des Kontos |
| <picture><img src="https://img.shields.io/badge/Sicherung-10B981?style=flat-square" alt="Sicherung"></picture> | Sicherungen mit mehr als 10.000 Terminen lassen sich wiederherstellen; ZIP-Sicherungen mit vielen Anhängen werden speicherschonend wiederhergestellt |
| <picture><img src="https://img.shields.io/badge/Sicherung-10B981?style=flat-square" alt="Sicherung"></picture> | Sicherungen enthalten die Herkunft importierter Aufgaben, ein erneuter Aufgaben-Import erzeugt keine Duplikate |
| <picture><img src="https://img.shields.io/badge/Sicherung-10B981?style=flat-square" alt="Sicherung"></picture> | Beschädigte Sicherungsdateien oder ein einzelner ungültiger Eintrag führen nicht mehr zum Absturz |
| <picture><img src="https://img.shields.io/badge/Sicherung-10B981?style=flat-square" alt="Sicherung"></picture> | Import, Aufgabenübernahme und ZIP-Sicherung laufen zu Ende, auch wenn die App geschlossen wird |
| <picture><img src="https://img.shields.io/badge/Online--Dienste-EC4899?style=flat-square" alt="Online-Dienste"></picture> | Für Jahre ohne Feiertagsdaten erscheint eine klare Meldung; Schulferien und Regionen erscheinen in der App-Sprache, wenn verfügbar |
| <picture><img src="https://img.shields.io/badge/Online--Dienste-EC4899?style=flat-square" alt="Online-Dienste"></picture> | Das Wetter wird bis zum Ablauf der Vorhersage aus dem Speicher genommen und nur bei Änderungen neu geladen |
| <picture><img src="https://img.shields.io/badge/Sprachen-D946EF?style=flat-square" alt="Sprachen"></picture> | Monatsnamen stehen in der richtigen Form, etwa „ноябрь 2026“, und Uhrzeiten folgen der 12/24-Stunden-Einstellung |
| <picture><img src="https://img.shields.io/badge/Sprachen-D946EF?style=flat-square" alt="Sprachen"></picture> | Fälligkeitsdaten und Serienende erscheinen im Datumsformat der Sprache; Erinnerungen in Tagen und Stunden statt „1440 Minuten“ |
| <picture><img src="https://img.shields.io/badge/Bedienung-EF4444?style=flat-square" alt="Bedienung"></picture> | Schalter, Kontrollkästchen und Farbfelder werden von TalkBack benannt |
| <picture><img src="https://img.shields.io/badge/Bedienung-EF4444?style=flat-square" alt="Bedienung"></picture> | Bei dauerhaft verweigerter Kalender- oder Kontaktfreigabe öffnet die App die App-Einstellungen; die Schreibfreigabe wird nach dem Drehen nicht doppelt angefragt |
| <picture><img src="https://img.shields.io/badge/Bedienung-EF4444?style=flat-square" alt="Bedienung"></picture> | Offene Auswahlfenster überstehen das Drehen; Meldungen gehen dabei nicht mehr verloren |
| <picture><img src="https://img.shields.io/badge/Kleinigkeiten-64748B?style=flat-square" alt="Kleinigkeiten"></picture> | Zurück springt nicht mehr endlos zwischen Übersicht und Kalender; aus den zuletzt verwendeten Apps wird nichts Altes erneut geöffnet |
| <picture><img src="https://img.shields.io/badge/Kleinigkeiten-64748B?style=flat-square" alt="Kleinigkeiten"></picture> | Geteilte Anhänge tragen ihren echten Dateinamen; Datei- und Speicherfehler werden verständlich gemeldet |

</details>

## 0.9.1-alpha

- Erinnerungen kommen pünktlich und gehen nach Neustart oder verspätetem Alarm nicht mehr verloren
- Kalenderdateien aus Google, Outlook und Apple lassen sich zuverlässig importieren

<details>
<summary><picture><img align="absmiddle" src="https://cdn.jsdelivr.net/gh/Hiarni/Gimbo-Calendar@main/docs/badges/fix-de-26.svg" alt="26 Fehlerbehebungen – Liste anzeigen"></picture></summary>

<br>

| Bereich | Was jetzt besser ist |
|:--|:--|
| <picture><img src="https://img.shields.io/badge/Erinnerungen-F59E0B?style=flat-square" alt="Erinnerungen"></picture> | Verpasste Erinnerungen, etwa nach einem Neustart oder bei verspätetem Alarm, werden bis zu 6 Stunden später nachgeholt |
| <picture><img src="https://img.shields.io/badge/Erinnerungen-F59E0B?style=flat-square" alt="Erinnerungen"></picture> | Unter Android 14 kommen Erinnerungen wieder pünktlich statt bis zu einer Stunde zu spät |
| <picture><img src="https://img.shields.io/badge/Erinnerungen-F59E0B?style=flat-square" alt="Erinnerungen"></picture> | Sehr viele Erinnerungen und Aufgaben bringen die App nicht mehr zum Absturz |
| <picture><img src="https://img.shields.io/badge/Erinnerungen-F59E0B?style=flat-square" alt="Erinnerungen"></picture> | „Benachrichtigungen erlauben“ öffnet die Einstellungen, wenn die Freigabe dauerhaft abgelehnt wurde |
| <picture><img src="https://img.shields.io/badge/Widget-14B8A6?style=flat-square" alt="Widget"></picture> | Ab Android 12 lassen sich Widgets wieder einstellen und kleiner ziehen |
| <picture><img src="https://img.shields.io/badge/Widget-14B8A6?style=flat-square" alt="Widget"></picture> | Das Widget springt um Mitternacht auf den neuen Tag und folgt Dunkelmodus und Sprache sofort |
| <picture><img src="https://img.shields.io/badge/Widget-14B8A6?style=flat-square" alt="Widget"></picture> | Scharfer Hintergrund und richtige Höhe im Hochformat |
| <picture><img src="https://img.shields.io/badge/Bearbeiten-8B5CF6?style=flat-square" alt="Bearbeiten"></picture> | Verschieben in der Wochenansicht verwendet die aktuellen Termindaten und lässt Termine über Mitternacht an der richtigen Stelle |
| <picture><img src="https://img.shields.io/badge/Bearbeiten-8B5CF6?style=flat-square" alt="Bearbeiten"></picture> | Ein geändertes Serienende behält die Einzeländerungen; verschobene Serien nehmen geänderte Termine in den neuen Kalender mit |
| <picture><img src="https://img.shields.io/badge/Bearbeiten-8B5CF6?style=flat-square" alt="Bearbeiten"></picture> | „Ab diesem Termin“ kann eine Serie nicht mehr versehentlich kürzen oder doppelte Termine anlegen |
| <picture><img src="https://img.shields.io/badge/Bearbeiten-8B5CF6?style=flat-square" alt="Bearbeiten"></picture> | Ganztägig aus- und wieder einschalten stellt die vorherigen Zeiten wieder her |
| <picture><img src="https://img.shields.io/badge/Bearbeiten-8B5CF6?style=flat-square" alt="Bearbeiten"></picture> | Eingaben bleiben beim Drehen und nach einem Neustart der App erhalten |
| <picture><img src="https://img.shields.io/badge/Import_%26_Export-3B82F6?style=flat-square" alt="Import & Export"></picture> | ICS-Dateien mit Teilnehmern, Dauer, Windows-Zeitzonen oder Wochen-Erinnerungen werden importiert; fehlerhafte Einzeltermine werden übersprungen |
| <picture><img src="https://img.shields.io/badge/Import_%26_Export-3B82F6?style=flat-square" alt="Import & Export"></picture> | Umlaute an Zeilenumbrüchen sowie doppelte oder veraltete Ausnahmen brechen den Import nicht mehr ab |
| <picture><img src="https://img.shields.io/badge/Import_%26_Export-3B82F6?style=flat-square" alt="Import & Export"></picture> | Exporte haben feste Termin-IDs; eigene Aufgaben-Exporte werden beim erneuten Import erkannt |
| <picture><img src="https://img.shields.io/badge/Import_%26_Export-3B82F6?style=flat-square" alt="Import & Export"></picture> | Wiederkehrende Aufgaben erscheinen in anderen Apps mit der richtigen Dauer |
| <picture><img src="https://img.shields.io/badge/Ger%C3%A4tekalender-0EA5E9?style=flat-square" alt="Gerätekalender"></picture> | Ein fehlerhafter Termin legt nicht mehr den ganzen verbundenen Kalender lahm; mehr als 100 Gerätekalender sind möglich |
| <picture><img src="https://img.shields.io/badge/Ger%C3%A4tekalender-0EA5E9?style=flat-square" alt="Gerätekalender"></picture> | Google-Termine ohne fremde Gäste lassen sich wieder im Gerätekalender bearbeiten |
| <picture><img src="https://img.shields.io/badge/Kontakte-E5A00D?style=flat-square" alt="Kontakte"></picture> | Geburtstage am 29. Februar erscheinen jedes Jahr; ein fehlerhafter Kontakt bricht den Import nicht mehr ab |
| <picture><img src="https://img.shields.io/badge/Sicherung-10B981?style=flat-square" alt="Sicherung"></picture> | Eine fehlgeschlagene ZIP-Sicherung überschreibt keine bestehende Sicherung mehr mit einer kaputten Datei |
| <picture><img src="https://img.shields.io/badge/Sicherung-10B981?style=flat-square" alt="Sicherung"></picture> | Nach einem kurzen Datenbankfehler laden die Termine von selbst wieder; zu große Archive führen nicht mehr zum Absturz |
| <picture><img src="https://img.shields.io/badge/Online--Dienste-EC4899?style=flat-square" alt="Online-Dienste"></picture> | Die Ortssuche funktioniert in allen 33 Sprachen; ohne Netz erscheint eine klare Meldung statt „Bitte Eingaben prüfen“ |
| <picture><img src="https://img.shields.io/badge/Online--Dienste-EC4899?style=flat-square" alt="Online-Dienste"></picture> | Reisewetter findet den Standort auch ohne Netzwerk-Ortung; Schulferien ohne Region fragen nach der Region |
| <picture><img src="https://img.shields.io/badge/Sprachen-D946EF?style=flat-square" alt="Sprachen"></picture> | Hebräisch und Indonesisch werden erkannt; die Region, etwa Österreich oder Schweiz, bleibt für Datumsformate erhalten |
| <picture><img src="https://img.shields.io/badge/Sprachen-D946EF?style=flat-square" alt="Sprachen"></picture> | Feiertage in Österreich und Deutschland tragen die richtigen deutschen Namen |
| <picture><img src="https://img.shields.io/badge/Kleinigkeiten-64748B?style=flat-square" alt="Kleinigkeiten"></picture> | Benachrichtigungen und Widget öffnen die App ohne doppelte Fenster; „Region wählen“ ist übersetzt |

</details>

## 0.9.0-alpha

- Monat, Woche, Tag, Agenda und Übersicht
- Serien, Kategorien und bis zu fünf Erinnerungen
- Notizblock mit Checklisten und Aufgaben
- Anpassbare Widgets für den Startbildschirm
- Gemeinsame Kontokalender über Google, Microsoft oder CalDAV
- 33 Sprachen in der App wählbar, Deutsch und Englisch vollständig
- Komplett kostenlos, ohne Werbung und ohne Konto
