<div align="center">

<img src="https://cdn.jsdelivr.net/gh/twitter/twemoji@14.0.2/assets/svg/1f1e9-1f1ea.svg" width="18" alt="DE"> <a href="README.md">Deutsch</a> &nbsp;·&nbsp; <img src="https://cdn.jsdelivr.net/gh/twitter/twemoji@14.0.2/assets/svg/1f1ec-1f1e7.svg" width="18" alt="GB"> <b>English</b>

<img src="docs/icon.png" width="112" alt="Gimbo Calendar">

# Gimbo Calendar

**Events, shifts, tasks and notes in one place.**

![Version](https://img.shields.io/github/v/release/Hiarni/Gimbo-Calendar?label=Version&color=5b6cff)
![Android](https://img.shields.io/badge/Android-10%2B-3ddc84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack_Compose-7f52ff?logo=kotlin&logoColor=white)
![License](https://img.shields.io/badge/License-GPL--3.0-f5a623)

[**Download APK**](../../releases/latest) · [**All versions**](../../releases) · [**Changelog**](CHANGELOG.en.md)

<sub>If Play Protect warns during installation: <i>Install anyway</i></sub>

</div>

---

Calendar for Android with shift plans, tasks and notes. Everything stays on the device, no account needed.

## Quick start

1. Download and install the [APK](../../releases/latest).
2. On first start, allow notifications and exact alarms so reminders arrive on time.
3. Updates come inside the app, without asking again on Android 12 and later.

## Highlights

- **Shift plans that fit:** all common shift systems, special phases such as "3 weeks of management duty every 3 months", start point by tap, vacation and sick leave over several days, hours account, CSV or PDF export, your partner's plan alongside
- **Gross and net pay:** your shifts become your pay including taxes and contributions for Austria and Germany, with Christmas bonus, allowances and overtime; the app detects your country, and every deduction is listed, income tax with its calculation, and you can compare it all with your payslip
- **Shared calendars:** add Google, Microsoft and CalDAV calendars from the device and plan together, with a guide for iPhones too, subscribe to school, club or waste collection calendars by link
- **My day:** shift, events and due tasks at a glance, schedule tasks into the next free time
- **Nine widgets your way:** from the month to a single note, arrange up to four areas by dragging, swipe through lists, your own colours and text colours, tick off tasks, subtasks and checklists right away, choose the header buttons
- **Notes as coloured cards:** text, checklist and pictures, with a reminder, lockable by fingerprint, sorted by dragging, in the widget too, tiles in four sizes
- **Nothing gets lost:** bring deleted items back with "Undo" or from the trash, which keeps them as long as you choose

<p align="center">
  <img src="docs/screenshots/en/01-month.png" width="16%" alt="Month">
  <img src="docs/screenshots/en/07-year.png" width="16%" alt="Year">
  <img src="docs/screenshots/en/02-week.png" width="16%" alt="Week">
  <img src="docs/screenshots/en/08-shifts.png" width="16%" alt="Shift plan">
  <img src="docs/screenshots/en/09-pay.png" width="16%" alt="Hours and pay">
  <img src="docs/screenshots/en/05-notes.png" width="16%" alt="Notes">
</p>

## Features

| Area | What it does |
| :--- | :--- |
| **Views** | Today, year, month, week, day, agenda and search, swipe to page, pinch to zoom; year overview with event shading and shift stripes |
| **Events** | Quick entry ("dentist tomorrow 10am", "yoga every Monday 6pm", "call 2-3pm", "brunch 11-1pm"), templates, recurring events (every few days, several weekdays, "2nd Sunday of the month"), categories you can sort and merge, birthdays with age, up to five reminders, snooze right from the notification |
| **Notes & tasks** | Coloured cards with text, checklist and up to ten pictures, reminder, labels, archive, lock, can be turned into a task or event; tasks with subtasks, due date, repeat, star and note, search, swipe to complete; two separate pages, drag both into order |
| **Widgets** | Month, week, agenda, planner, tasks, notes, single note, next event and countdown; unfold subtasks, edit tasks from the dot menu, notes in up to three columns; four areas including a full-height side column, free colours with opacity, font size and text colour per area |
| **Shifts** | Ready-made shift systems and your own templates; hours account with target and balance, breaks, actual times and notes for each day, extra shifts as extra work or time off in lieu; optional button in the bottom bar; export as CSV or PDF, with pay if you like |
| **Pay & net** | Hourly wage or monthly salary in the currency you choose, pay changes, allowances and supplements for night, Saturday, Sunday, holiday and overtime, with help filling it in; income tax and social insurance for Austria and Germany with the 2026 and 2027 values, based on details such as tax class, children or commuter allowance, Switzerland with social contributions and your own rates, other countries with your own percentage; holiday and Christmas bonuses, other bonuses, expenses, benefits in kind and deductions; have overtime paid out or save it as time off in lieu; yearly overview, comparison with your payslip and "What if" for an extra shift, a pay rise and part-time work |
| **Extras** | Public holidays for 205 countries and territories, school holidays, weather, attachments and travel planning, each optional |
| **Data** | Backup as JSON or ZIP, password-encrypted and weekly automatic if you like, trash with a period you choose (30 days by default), exchange via ICS and VTODO, subscriptions by link |
| **Controls** | Press and hold to select several entries and delete, move or change them together, with "Undo"; configurable gestures, "New event" quick settings tile, light, dark or pure black, accent colour, display size, tablet and landscape (notch-aware), settings sorted by topic and searchable; German and English |

## What works, what doesn't

- **Android 10 or newer**, phone and tablet.
- Up to 100 calendars and 2,000 notes, backups up to 64 MB; pictures and attachments (up to 100 MB in total) are saved in the ZIP file only.
- The lock hides notes in the app and in widgets, it does not encrypt them. Backups contain locked notes, pay details and subscription links too and are encrypted only with a password.
- Pay and net pay are a guide based on your shifts and details, not a payslip. The app works out taxes and contributions only for Austria, Germany and (without withholding tax tables) Switzerland. German income tax for 2027 uses the 2026 rules for now.
- Android itself syncs account calendars; the app has no cloud service of its own.
- Makers with strict power saving (such as Samsung) can delay reminders until "Don't restrict battery" is allowed.

## What you can rely on

- Reminders arrive even in deep sleep, after a restart, a clock change or a time zone change.
- When something needs attention (an update, a failed backup, a broken subscription, exact alarms switched off), a dot on the gear and on the setting shows where, and a quiet notification if you like.
- Unreadable or foreign data is rejected on import or kept as a copy, never silently dropped.
- Updates are signed with the Gimbo key: the app only installs versions with a valid Gimbo signature, and Android checks again before installing. More than 1,000 automated tests run on every change.
- No account, no ads, no telemetry. The app only talks to GitHub (updates) and, when turned on, Nager.Date (public holidays), OpenHolidays (school holidays), OpenStreetMap Nominatim (place search), MET Norway (weather) and the addresses of subscribed calendars.

<p align="center"><img src="docs/banner.en.png" width="760" alt="Gimbo Calendar"></p>

## License

[GPL-3.0](LICENSE), without warranty. Modified versions may only be shared with their source code under the same licence. Contains AndroidX, Jetpack Compose, Room, WorkManager and other libraries (Apache-2.0) and the Inter font (OFL-1.1), whose terms apply; list in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md). Use only with your own data or with permission. [Privacy](PRIVACY.en.md). Android is a trademark of Google LLC.

## Building

JDK 21, Android SDK 36, SDK path via `ANDROID_HOME` or `local.properties`:

```sh
./gradlew assembleDebug testDebugUnitTest lintDebug
./gradlew testDebugUnitTest -Pscreenshots --tests '*StoreScreenshots*'
```

<div align="center">

© 2026 Hiarni

</div>
