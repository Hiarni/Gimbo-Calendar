<div align="center">

<img src="https://cdn.jsdelivr.net/gh/twitter/twemoji@14.0.2/assets/svg/1f1e9-1f1ea.svg" width="18" alt="DE"> <a href="README.md">Deutsch</a> &nbsp;·&nbsp; <img src="https://cdn.jsdelivr.net/gh/twitter/twemoji@14.0.2/assets/svg/1f1ec-1f1e7.svg" width="18" alt="GB"> <b>English</b>

<img src="docs/store/icon-rounded-512.png" width="112" alt="Gimbo Kalender">

# Gimbo Kalender

**Events, shifts, tasks and notes in one place.**

`2.28.0` · Android 10+ · Kotlin & Jetpack Compose · MIT License

[**Download APK**](../../releases/latest) · [Changelog](CHANGELOG.en.md)

<sub>If Play Protect warns while installing: <i>Install anyway</i> · Coming from 0.9.x: save a backup first, then install 1.0 and import the backup</sub>

</div>

<p align="center">
  <img src="docs/screenshots/en/01-month.png" width="19%" alt="Month">
  <img src="docs/screenshots/en/07-year.png" width="19%" alt="Year">
  <img src="docs/screenshots/en/02-week.png" width="19%" alt="Week">
  <img src="docs/screenshots/en/08-shifts.png" width="19%" alt="Shift plan">
  <img src="docs/screenshots/en/05-notes.png" width="19%" alt="Notes">
</p>

## Highlights

- **A shift plan that fits:** all common shift systems, special phases like "3 weeks of standby every 3 months", start point with one tap, holiday and sick leave over several days, hours account, kept apart from the normal event editor
- **Shared calendars:** add Google, Microsoft and CalDAV calendars from the device and plan together
- **My day:** shift, events and due tasks at a glance, plan tasks with a duration into the next free slot
- **Widgets that do things:** tick off tasks right on the home screen, shifts as codes or day colours, no battery wake-ups
- **Private and free:** everything local, no account, no ads, MIT License

## Features

| | |
|---|---|
| **Views** | Today, year, month, week, day, agenda and search (also just upcoming or past events), swipe through all of them, Back returns to the previous view, multi-day events as bars |
| **Display** | Display size compact, normal or large, week with 7 days, work week or 3 days, pinch to zoom (remembered), adjustable day start, day as a list or time grid, 2 to 4 events per day in the month with times, week numbers, highlighted weekends and holidays, dimmed past events, shifts as entry, day colour or code |
| **Events** | Quick add ("Dentist tomorrow 10 am"), 14 ready-made templates, recurring events, single-occurrence edits, categories with suggestions, birthdays with age 🎈 (round ones with 🎉), favourite templates and up to five reminders; day planner: schedule due tasks as events with the clock button |
| **Shift plan** | All common shift systems as presets (3×3, continuous, rotating, 4 on 4 off, 24/48 …) or your own rotation, special phases such as "3 weeks of day duty every 3 months" with a free restart point, swaps, holidays and sick days per day, reminder the evening before, hours account with night, Sunday and holiday hours, share as ICS, shared days off |
| **Notes & tasks** | Text notes and checklists (tick off right on the card, reorder items, text ↔ checklist), labels, archive; tasks via quick add ("Tax Friday !"), mark as important, a note per task, grouped into overdue, today, tomorrow and later, swipe to complete or postpone to tomorrow, all with undo |
| **Widgets** | Month with coloured entries, week numbers and paging, week with paging, day, agenda, next event and countdown; tick off tasks in the widget, shifts and holidays as in the app, every element can be shown or hidden, live preview while customising, preview in the widget picker |
| **Plan together** | Shared account calendars via Google, Microsoft or CalDAV accounts already set up on the device |
| **Extras** | Public holidays for 43 countries (automatic if you like), school holidays, birthdays, attachments, weather and travel planning, all optional |
| **Data** | Local and without an account, backup as JSON/ZIP, weekly automatic if you like, exchange via ICS and VTODO |
| **Battery** | No constant wake-ups: widgets and sync only on changes, day change or event end, reminders still on time even in deep sleep |
| **Look** | Turquoise or your own accent colour with matching tones, system colours (Material You), light, dark and pure black, landscape and tablets with a side rail, searchable settings |
| **Gestures** | Fully configurable: tap, double tap and long press on a day (select day, day view, new event), swipe tasks left or right (complete, postpone, important, remove), paging and zooming can be turned off |
| **Updates** | Right in the app with a hint on the gear and what's new in the new version, without asking again on Android 12 and later, keep the update file in Downloads/Gimbo if you like; or via [Obtainium](https://obtainium.imranr.dev) using this repo's address |
| **Languages** | German and English, fully translated |

Completely free, no ads and no account.

## Development

Requires JDK 21 and Android SDK 36. Set the SDK path via `ANDROID_HOME` or `local.properties`.

| Command | Result |
|---|---|
| `./gradlew assembleDebug` | Debug APK |
| `./gradlew assembleRelease` | Shrunk release APK (gimbo key if set up, otherwise debug key) |
| `./gradlew testDebugUnitTest lintDebug` | Tests and lint |
| `./gradlew bundleRelease` | Release bundle |
| `./gradlew testDebugUnitTest -Pscreenshots --tests '*StoreScreenshots*'` | Screenshots in `docs/screenshots` |

<p align="center"><img src="docs/banner.en.png" width="760" alt="Gimbo Calendar"></p>

## Licence and legal

Free software under the [MIT License](LICENSE) · © 2026 Hiarni

| | |
|---|---|
| [Licence](LICENSE) | MIT License for code and app |
| [Third-party notices](THIRD_PARTY_NOTICES.md) | Open source libraries, data sources and trademarks |
| [Privacy policy](PRIVACY.en.md) | Which data is processed where |

Android is a trademark of Google LLC.

---

<div align="center"><sub>© Hiarni</sub></div>
