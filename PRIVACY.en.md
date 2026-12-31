<div align="center">

<img src="https://cdn.jsdelivr.net/gh/twitter/twemoji@14.0.2/assets/svg/1f1e9-1f1ea.svg" width="18" alt="DE"> <a href="PRIVACY.md">Deutsch</a> &nbsp;·&nbsp; <img src="https://cdn.jsdelivr.net/gh/twitter/twemoji@14.0.2/assets/svg/1f1ec-1f1e7.svg" width="18" alt="GB"> <b>English</b>

</div>

# Privacy policy

Last updated: December 2026 · Applies to the Gimbo Kalender app

## In short

Gimbo Kalender stores your data only on your device. There is no account, no own server, no ads, no tracking and no analytics. The developer receives no data from you.

## Controller

Hiarni · Contact via [github.com/Hiarni](https://github.com/Hiarni)

## Data on your device

- Events, calendars, categories, tasks, notes with their pictures, shift plans, templates and attachment copies are stored in the app on your device.
- Pay details in the shift plan are optional: wage, allowances and deductions, details for taxes and contributions (such as tax class, children, commute, church tax) and values from your payslip. The app uses them only on your device and never transmits them. They are part of every backup; pay and deductions are also in the shift plan export (CSV, PDF) unless you deselect them there.
- You choose pictures for notes one by one in the Android picture picker; the app gets no access to your gallery. It stores a smaller copy without the place where it was taken. Attachments to events, however, are unchanged copies; a photo there may contain the place where it was taken.
- Deleted events, notes and tasks stay in the trash on your device, 30 days by default. You choose the period yourself, including delete immediately or never.
- Locked notes are hidden in the app and in widgets but not encrypted. Backups contain them as plain text if you do not set a password.
- Android app backup is disabled. Uninstalling the app deletes the data.
- Backups (JSON, ZIP) and exports (ICS, VTODO, CSV, PDF) are created when you start them or turn on automatic backups. They are saved where you choose; only backups with a password are encrypted. Backups also contain the links of your subscribed calendars; anyone who knows a private link can read that calendar.

## Permissions

All permissions are optional and only needed for the respective feature:

| Permission | Purpose |
|---|---|
| Notifications, exact alarms, device start | Reminders for events and tasks, also after a restart |
| Calendar, sync settings | Show, edit and synchronise account calendars |
| Contacts | One-time birthday import |
| Approximate location | Determine the place for weather |
| Fingerprint, screen lock | Open locked notes; Android does the check, the app only learns the result |
| Internet | Optional online services and update check (see below) |
| Install apps | Install updates from GitHub directly in the app |
| Unrestricted battery | Deliver reminders on time, even when the manufacturer restricts apps heavily |

## Optional online services

These services are only contacted when you explicitly use the feature. The exception is the update check on GitHub: it runs by default when you open the app and once a day in the background, and can be turned off in settings under "Update & info". The providers see your IP address and technical request data.

| Service | Data sent |
|---|---|
| Nager.Date (public holidays) | Country and year; with public holidays on, automatically for this and next year (can be turned off) |
| OpenHolidays API (school holidays) | Country, year, region and school group; with school holidays on, automatically for this and next year, reloaded at most every 30 days (can be turned off) |
| OpenStreetMap Nominatim (place search) | Search term and language |
| MET Norway (weather) | Coordinates |
| Calendar subscriptions (link you entered) | Download of the link you entered when subscribing and then about every 6 hours; the operator of that address sees your IP address and technical request data |
| GitHub (update check) | Only the request for the latest version; when updating, the download of the app file |

Contacts, attachments, pay details and full event texts are never sent automatically.

## Account calendars and other apps

Account calendars (for example Google, Microsoft, CalDAV) are synchronised by the calendar provider on your Android device. Maps, meeting links and sharing open other apps with the selected content. The privacy policies of the respective providers apply.

Only apps with the Gimbo key, such as Gimbo Home, may read the title, place and time of your events for their search. This happens on your device only. Notes are never included, shifts only if they also appear in Agenda and Search.

## Your rights

As the developer does not process any personal data about you, all data stays in your hands: you can change, export or delete it in the app at any time. For data held by the online services listed above, contact the respective provider. You also have the right to lodge a complaint with a data protection authority.

## Changes

This policy will be updated when the app changes. The current version in this repository applies.
