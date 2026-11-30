<div align="center">

<img src="https://cdn.jsdelivr.net/gh/twitter/twemoji@14.0.2/assets/svg/1f1e9-1f1ea.svg" width="18" alt="DE"> <b>Deutsch</b> &nbsp;·&nbsp; <img src="https://cdn.jsdelivr.net/gh/twitter/twemoji@14.0.2/assets/svg/1f1ec-1f1e7.svg" width="18" alt="GB"> <a href="CHANGELOG.en.md">English</a>

<img src="docs/store/icon-rounded-512.png" width="72" alt="Gimbo Kalender">

# Änderungen

**Alle Neuerungen im Gimbo Kalender, die neueste Version zuerst.**

[Download](../../releases/latest) · [README](README.md)

</div>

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
