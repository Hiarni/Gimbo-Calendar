<div align="center">

<img src="https://cdn.jsdelivr.net/gh/twitter/twemoji@14.0.2/assets/svg/1f1e9-1f1ea.svg" width="18" alt="DE"> <a href="CHANGELOG.md">Deutsch</a> &nbsp;·&nbsp; <img src="https://cdn.jsdelivr.net/gh/twitter/twemoji@14.0.2/assets/svg/1f1ec-1f1e7.svg" width="18" alt="GB"> <b>English</b>

<img src="docs/store/icon-rounded-512.png" width="72" alt="Gimbo Kalender">

# Changelog

**Everything new in Gimbo Kalender, latest version first.**

[Download](../../releases/latest) · [README](README.en.md)

</div>

## 0.9.1-alpha

- Reminders arrive on time and are no longer lost after a restart or a late alarm
- Calendar files from Google, Outlook and Apple import reliably

<details>
<summary><picture><img align="absmiddle" src="https://cdn.jsdelivr.net/gh/Hiarni/Gimbo-Calendar@main/docs/badges/fix-en-26.svg" alt="26 bug fixes – Show list"></picture></summary>

<br>

| Area | What is better now |
|:--|:--|
| <picture><img src="https://img.shields.io/badge/Reminders-F59E0B?style=flat-square" alt="Reminders"></picture> | Missed reminders, e.g. after a restart or a late alarm, are delivered up to 6 hours later |
| <picture><img src="https://img.shields.io/badge/Reminders-F59E0B?style=flat-square" alt="Reminders"></picture> | On Android 14 reminders arrive on time again instead of up to an hour late |
| <picture><img src="https://img.shields.io/badge/Reminders-F59E0B?style=flat-square" alt="Reminders"></picture> | A very large number of reminders and tasks no longer crashes the app |
| <picture><img src="https://img.shields.io/badge/Reminders-F59E0B?style=flat-square" alt="Reminders"></picture> | “Allow notifications” opens the settings when permission was permanently denied |
| <picture><img src="https://img.shields.io/badge/Widget-14B8A6?style=flat-square" alt="Widget"></picture> | From Android 12 widgets can be configured and made smaller again |
| <picture><img src="https://img.shields.io/badge/Widget-14B8A6?style=flat-square" alt="Widget"></picture> | The widget switches to the new day at midnight and follows dark mode and language right away |
| <picture><img src="https://img.shields.io/badge/Widget-14B8A6?style=flat-square" alt="Widget"></picture> | Sharp background and correct height in portrait |
| <picture><img src="https://img.shields.io/badge/Editing-8B5CF6?style=flat-square" alt="Editing"></picture> | Dragging in week view uses the current event data and keeps events across midnight in the right place |
| <picture><img src="https://img.shields.io/badge/Editing-8B5CF6?style=flat-square" alt="Editing"></picture> | Changing a series end keeps single-occurrence changes; moving a series takes changed occurrences to the new calendar |
| <picture><img src="https://img.shields.io/badge/Editing-8B5CF6?style=flat-square" alt="Editing"></picture> | “This and following” can no longer cut a series by accident or create duplicate occurrences |
| <picture><img src="https://img.shields.io/badge/Editing-8B5CF6?style=flat-square" alt="Editing"></picture> | Turning all-day off again restores the previous times |
| <picture><img src="https://img.shields.io/badge/Editing-8B5CF6?style=flat-square" alt="Editing"></picture> | Input is kept when rotating and after the app is restarted by the system |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | ICS files with attendees, durations, Windows time zones or week reminders import; broken single events are skipped |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | Umlauts at line folds and duplicate or stale exceptions no longer stop the import |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | Exports use stable event IDs; your own task exports are recognised when imported again |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | Recurring tasks show the right duration in other apps |
| <picture><img src="https://img.shields.io/badge/Device_calendars-0EA5E9?style=flat-square" alt="Device calendars"></picture> | One broken event no longer takes a whole connected calendar offline; more than 100 device calendars are supported |
| <picture><img src="https://img.shields.io/badge/Device_calendars-0EA5E9?style=flat-square" alt="Device calendars"></picture> | Google events without other guests can be edited in the device calendar again |
| <picture><img src="https://img.shields.io/badge/Contacts-E5A00D?style=flat-square" alt="Contacts"></picture> | Birthdays on 29 February show every year; one broken contact no longer stops the import |
| <picture><img src="https://img.shields.io/badge/Backup-10B981?style=flat-square" alt="Backup"></picture> | A failed ZIP backup no longer overwrites an existing backup with a broken file |
| <picture><img src="https://img.shields.io/badge/Backup-10B981?style=flat-square" alt="Backup"></picture> | Events load again by themselves after a brief database error; archives that are too large no longer crash the app |
| <picture><img src="https://img.shields.io/badge/Online_services-EC4899?style=flat-square" alt="Online services"></picture> | Place search works in all 33 languages; without a connection a clear message appears instead of “Please check your entries” |
| <picture><img src="https://img.shields.io/badge/Online_services-EC4899?style=flat-square" alt="Online services"></picture> | Travel weather finds the location without network positioning; school holidays without a region ask for one |
| <picture><img src="https://img.shields.io/badge/Languages-D946EF?style=flat-square" alt="Languages"></picture> | Hebrew and Indonesian are recognised; the region, e.g. Austria or Switzerland, is kept for date formats |
| <picture><img src="https://img.shields.io/badge/Languages-D946EF?style=flat-square" alt="Languages"></picture> | Holidays in Austria and Germany have their correct German names |
| <picture><img src="https://img.shields.io/badge/Minor-64748B?style=flat-square" alt="Minor"></picture> | Notifications and widget open the app without duplicate windows; “Choose region” is translated |

</details>

## 0.9.0-alpha

- Month, week, day, agenda and overview
- Recurring events, categories and up to five reminders
- Notebook with checklists and tasks
- Customisable home screen widgets
- Shared account calendars via Google, Microsoft or CalDAV
- 33 languages selectable in the app, German and English complete
- Completely free, no ads and no account
