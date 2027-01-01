<div align="center">

<img src="https://cdn.jsdelivr.net/gh/twitter/twemoji@14.0.2/assets/svg/1f1e9-1f1ea.svg" width="18" alt="DE"> <a href="CHANGELOG.md">Deutsch</a> &nbsp;·&nbsp; <img src="https://cdn.jsdelivr.net/gh/twitter/twemoji@14.0.2/assets/svg/1f1ec-1f1e7.svg" width="18" alt="GB"> <b>English</b>

<img src="docs/icon.png" width="72" alt="Gimbo Calendar">

# Changelog

**Everything new in Gimbo Kalender, latest version first.**

[Download](../../releases/latest) · [README](README.en.md)

</div>

## 2.59.0

- Days of the neighbouring months step back: no tile, pale numbers and entries, in the app and in the widget
- Events over several days run through the month as one bar and keep their line, the title uses the full length

<details>
<summary><picture><img align="absmiddle" src="https://cdn.jsdelivr.net/gh/Hiarni/Gimbo-Calendar@main/docs/badges/fix-en-16.svg" alt="16 bug fixes – Show list"></picture></summary>

<br>

| Area | What is better now |
|:--|:--|
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | Imported school breaks no longer count as public holidays, which made the holiday bonus far too high |
| <picture><img src="https://img.shields.io/badge/Month-0EA5E9?style=flat-square" alt="Month"></picture> | All days of a week are equally tall, shift codes no longer push the content down |
| <picture><img src="https://img.shields.io/badge/Month-0EA5E9?style=flat-square" alt="Month"></picture> | With Hebrew and Arabic the start of titles stays readable and widget bars lie over their days |
| <picture><img src="https://img.shields.io/badge/Holidays-F97316?style=flat-square" alt="Holidays"></picture> | School holidays no longer colour workdays like public holidays, the year view shows them paler |
| <picture><img src="https://img.shields.io/badge/Holidays-F97316?style=flat-square" alt="Holidays"></picture> | Lists and details now call school holidays by their name instead of "public holiday" |
| <picture><img src="https://img.shields.io/badge/Holidays-F97316?style=flat-square" alt="Holidays"></picture> | Tapping the selected country or state again no longer clears the region and school group |
| <picture><img src="https://img.shields.io/badge/Holidays-F97316?style=flat-square" alt="Holidays"></picture> | New school holidays show in the widget at once, arrive on their own after New Year, and corrected dates always win |
| <picture><img src="https://img.shields.io/badge/Holidays-F97316?style=flat-square" alt="Holidays"></picture> | Switching off or changing the country stops running downloads, a missing year stays reported |
| <picture><img src="https://img.shields.io/badge/Subscriptions-14B8A6?style=flat-square" alt="Subscriptions"></picture> | Restoring keeps a subscription even next to your own calendar of the same name |
| <picture><img src="https://img.shields.io/badge/Subscriptions-14B8A6?style=flat-square" alt="Subscriptions"></picture> | Adding and removing no longer wait for every subscription to sync, after a restore each one loads only once |
| <picture><img src="https://img.shields.io/badge/Subscriptions-14B8A6?style=flat-square" alt="Subscriptions"></picture> | Removing one no longer claims that its events were moved |
| <picture><img src="https://img.shields.io/badge/Subscriptions-14B8A6?style=flat-square" alt="Subscriptions"></picture> | A second calendar link tapped while the first loads is no longer lost, addresses with umlauts work |
| <picture><img src="https://img.shields.io/badge/Subscriptions-14B8A6?style=flat-square" alt="Subscriptions"></picture> | A clock set back no longer deletes events when the server briefly returns nothing |
| <picture><img src="https://img.shields.io/badge/Widgets-06B6D4?style=flat-square" alt="Widgets"></picture> | Titles that are too long fade out instead of stopping mid-word |
| <picture><img src="https://img.shields.io/badge/Widgets-06B6D4?style=flat-square" alt="Widgets"></picture> | Dark calendar colours have a light rim in the list |
| <picture><img src="https://img.shields.io/badge/Widgets-06B6D4?style=flat-square" alt="Widgets"></picture> | The countdown to a public holiday continues next year after a language change |

</details>

## 2.58.0

- The app now starts in the light design; if you already have a saved appearance it stays, and you can still choose “Dark” or “System” under “Theme & colours”

## 2.57.0

- The shift plan shows the whole month, tap a day to edit it; the new dot menu sets up the view, such as colours only, week numbers or two weeks
- “Hours & pay” split into overview, hours, pay and year, with a note on what is still missing
- Edit shift plans with an overview and separate pages, and tap in the rotation in three steps
- Month widget: events over several days run as one continuous bar, titles in one or two lines as you like
- Gimbo Home finds your events in its search, title and place only, never notes

<details>
<summary><picture><img align="absmiddle" src="https://cdn.jsdelivr.net/gh/Hiarni/Gimbo-Calendar@main/docs/badges/fix-en-19.svg" alt="19 bug fixes – Show list"></picture></summary>

<br>

| Area | What is better now |
|:--|:--|
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | When you turn an exception outside its series into a monthly or yearly entry, the end shown is right and no month counts twice |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | Adding or removing a day in the rotation no longer shifts today's position |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | If holidays are not loaded, pay, payslip check and export now say so, and earlier years are loaded from the start of the plan |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | When you change the plan or pay, the app points out if past months change as a result |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | A newly imported second person replaces the previous one without their plan becoming yours |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | Shift plans shared twice no longer create duplicate events for the recipient |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | Moving the start earlier keeps the rotation, paid-out hours are explained later, and an ended plan shows its last days in “Two weeks” |
| <picture><img src="https://img.shields.io/badge/Widgets-06B6D4?style=flat-square" alt="Widgets"></picture> | Long titles in the month widget wrap readably or are shortened sensibly instead of showing only the first word |
| <picture><img src="https://img.shields.io/badge/Trash-EF4444?style=flat-square" alt="Trash"></picture> | A wrong clock no longer empties the trash early |
| <picture><img src="https://img.shields.io/badge/Trash-EF4444?style=flat-square" alt="Trash"></picture> | When you delete a calendar, its deleted entries can still be restored |
| <picture><img src="https://img.shields.io/badge/Trash-EF4444?style=flat-square" alt="Trash"></picture> | The app tells you when the trash is full or when a single event of a series does not go there |
| <picture><img src="https://img.shields.io/badge/Backup-10B981?style=flat-square" alt="Backup"></picture> | An incomplete automatic backup never replaces the last complete one |
| <picture><img src="https://img.shields.io/badge/Backup-10B981?style=flat-square" alt="Backup"></picture> | Failed backups leave no empty file behind, and calendar colours are restored |
| <picture><img src="https://img.shields.io/badge/Repeats-6366F1?style=flat-square" alt="Repeats"></picture> | Unselecting a weekday no longer moves “every two weeks” to the other week |
| <picture><img src="https://img.shields.io/badge/Repeats-6366F1?style=flat-square" alt="Repeats"></picture> | When a series ends earlier, the app warns about individual changes that are lost |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | All-day series from other calendars end on the right day and skip the right days |
| <picture><img src="https://img.shields.io/badge/Tasks-84CC16?style=flat-square" alt="Tasks"></picture> | Expanded or collapsed subtasks stay the way you left them |
| <picture><img src="https://img.shields.io/badge/Reminders-F59E0B?style=flat-square" alt="Reminders"></picture> | Reminders arrive reliably after several days off, a clock change, blocked notifications and just before midnight |
| <picture><img src="https://img.shields.io/badge/Connections-14B8A6?style=flat-square" alt="Connections"></picture> | “Plan together” states the right interval for background sync: about every hour, not at night |

</details>

## 2.56.1

- Automatic backups from another device or from before a reinstall stay in the folder
- Extra pay, deductions and bonuses count exactly once, even after you change or move a series
- Reminders arrive reliably, even after a changed clock, a new time zone or a phone that was off

<details>
<summary><picture><img align="absmiddle" src="https://cdn.jsdelivr.net/gh/Hiarni/Gimbo-Calendar@main/docs/badges/fix-en-17.svg" alt="17 bug fixes – Show list"></picture></summary>

<br>

| Area | What is better now |
|:--|:--|
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | When you turn an exception into a series, start and end are right, later exceptions stay and no month counts twice |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | A yearly payment takes its exceptions along when you move it to another month |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | A split series can no longer be moved before the split and so does not count twice |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | Templates no longer skip months that had an exception in the original |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | A long summary in the PDF continues on further pages instead of being cut off |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | The note on time off in lieu explains how to enter the day off without it counting as paid twice |
| <picture><img src="https://img.shields.io/badge/Backup-10B981?style=flat-square" alt="Backup"></picture> | A backup from the same day by another device or from before a reinstall is no longer replaced |
| <picture><img src="https://img.shields.io/badge/Backup-10B981?style=flat-square" alt="Backup"></picture> | Only backups written by this installation are cleaned up |
| <picture><img src="https://img.shields.io/badge/Backup-10B981?style=flat-square" alt="Backup"></picture> | Backups with very large imported tasks can be restored again |
| <picture><img src="https://img.shields.io/badge/Backup-10B981?style=flat-square" alt="Backup"></picture> | Turning automatic backup off and on again keeps encryption on |
| <picture><img src="https://img.shields.io/badge/Backup-10B981?style=flat-square" alt="Backup"></picture> | A backup cut off while being written is replaced next time |
| <picture><img src="https://img.shields.io/badge/Backup-10B981?style=flat-square" alt="Backup"></picture> | The texts correctly say what is backed up: shift plans and subscription links too, but no pictures or attachments in the small file |
| <picture><img src="https://img.shields.io/badge/Reminders-F59E0B?style=flat-square" alt="Reminders"></picture> | Reminders still arrive after the clock was briefly set wrong |
| <picture><img src="https://img.shields.io/badge/Reminders-F59E0B?style=flat-square" alt="Reminders"></picture> | A snoozed reminder stays when you then change the series from that event on or make it a single event |
| <picture><img src="https://img.shields.io/badge/Reminders-F59E0B?style=flat-square" alt="Reminders"></picture> | After the phone was off, two events of a series close together are both caught up |
| <picture><img src="https://img.shields.io/badge/Reminders-F59E0B?style=flat-square" alt="Reminders"></picture> | An event notification opens the event even after a time zone change |
| <picture><img src="https://img.shields.io/badge/Privacy-64748B?style=flat-square" alt="Privacy"></picture> | "Privacy & data sources" also covers pay and tax details and encrypted backups |

</details>

## 2.56.0

- Net pay, not just gross: income tax and social insurance for Austria and Germany with the 2026 and 2027 values, for Switzerland social contributions and your own rates. The app detects the country itself, and every deduction is listed, income tax opens up to show its calculation
- Enter holiday and Christmas bonuses, other bonuses, expenses, benefits in kind, union dues and other deductions, once, monthly or yearly
- Have overtime paid out or save it as time off in lieu, switchable for each month
- "Check with payslip" shows differences and possible reasons
- "What if" works out an extra shift, a pay rise and part-time work, plus a yearly overview

<details>
<summary><picture><img align="absmiddle" src="https://cdn.jsdelivr.net/gh/Hiarni/Gimbo-Calendar@main/docs/badges/fix-en-3.svg" alt="3 bug fixes – Show list"></picture></summary>

<br>

| Area | What is better now |
|:--|:--|
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | Overtime that is paid out no longer counts towards the hours balance as well |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | Salaries above one million can be entered, for example in won or rupiah |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | Open pay dialogs stay visible when you turn the phone |

</details>

## 2.55.0

- Choose the currency for wages and salary, right next to your pay or under Settings → Shift plan. "Automatic" still follows your phone's region, amounts are not converted

<details>
<summary><picture><img align="absmiddle" src="https://cdn.jsdelivr.net/gh/Hiarni/Gimbo-Calendar@main/docs/badges/fix-en-2.svg" alt="2 bug fixes – Show list"></picture></summary>

<br>

| Area | What is better now |
|:--|:--|
| <picture><img src="https://img.shields.io/badge/Controls-EF4444?style=flat-square" alt="Controls"></picture> | In landscape, fields and buttons in input dialogs stay visible above the keyboard |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | Turning the phone keeps open entries and the chosen kind of pay in the shift editor |

</details>

## 2.54.0

- New “Hours & pay” page: hourly wage or monthly salary, breaks, supplements, allowances and pay changes, with help filling it in
- Actual times and notes for each day, extra shifts count as extra work or time off in lieu
- Your own shift templates and, if you like, a “Shifts” button in the bottom bar
- Merge and sort categories and show their events, create and edit event templates directly
- Week and year page more smoothly, shared calendars use less battery

<details>
<summary><picture><img align="absmiddle" src="https://cdn.jsdelivr.net/gh/Hiarni/Gimbo-Calendar@main/docs/badges/fix-en-2.svg" alt="2 bug fixes – Show list"></picture></summary>

<br>

| Area | What is better now |
|:--|:--|
| <picture><img src="https://img.shields.io/badge/Controls-EF4444?style=flat-square" alt="Controls"></picture> | Buttons in input dialogs stay visible while the keyboard is open |
| <picture><img src="https://img.shields.io/badge/Events_%26_templates-6366F1?style=flat-square" alt="Events & templates"></picture> | A birthday template now also fills in the year of birth in the editor |

</details>

## 2.53.2

- Every widget opens its own settings, even while those of another one are still open
- The hourly wage in the shift plan uses the currency of your country, such as francs in Switzerland
- Public holidays always tell you what is happening while they load and what went wrong

<details>
<summary><picture><img align="absmiddle" src="https://cdn.jsdelivr.net/gh/Hiarni/Gimbo-Calendar@main/docs/badges/fix-en-7.svg" alt="7 bug fixes – Show list"></picture></summary>

<br>

| Area | What is better now |
|:--|:--|
| <picture><img src="https://img.shields.io/badge/Widgets-06B6D4?style=flat-square" alt="Widgets"></picture> | If the setup of one widget was still open, another widget could open the same page, and the choice ended up in the wrong widget |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | Hourly wage, totals and export showed the currency of the app language instead of your country, such as euros in Switzerland |
| <picture><img src="https://img.shields.io/badge/Holidays-84CC16?style=flat-square" alt="Holidays"></picture> | After quickly switching back and forth between countries, the progress and the error message were missing |
| <picture><img src="https://img.shields.io/badge/Holidays-84CC16?style=flat-square" alt="Holidays"></picture> | If the provider sends unreadable data, the message now says so instead of asking you to check your input |
| <picture><img src="https://img.shields.io/badge/Holidays-84CC16?style=flat-square" alt="Holidays"></picture> | The note about automatic loading only appears when it is switched on |
| <picture><img src="https://img.shields.io/badge/Holidays-84CC16?style=flat-square" alt="Holidays"></picture> | For school holidays, countries and states are now listed alphabetically |
| <picture><img src="https://img.shields.io/badge/Holidays-84CC16?style=flat-square" alt="Holidays"></picture> | In the German app, 26 December in Liechtenstein now has its local name |

</details>

## 2.53.1

- “Use device country” detects your country from SIM card, network and time zone and switches public and school holidays together
- Public holidays show their loading status and the next dates, and refresh by themselves
- Public holidays now cover 205 instead of 43 countries and territories

<details>
<summary><picture><img align="absmiddle" src="https://cdn.jsdelivr.net/gh/Hiarni/Gimbo-Calendar@main/docs/badges/fix-en-6.svg" alt="6 bug fixes – Show list"></picture></summary>

<br>

| Area | What is better now |
|:--|:--|
| <picture><img src="https://img.shields.io/badge/Holidays-84CC16?style=flat-square" alt="Holidays"></picture> | “Use device country” no longer takes the country of the language setting, such as Germany on a phone in Austria |
| <picture><img src="https://img.shields.io/badge/Holidays-84CC16?style=flat-square" alt="Holidays"></picture> | Taking the same country again keeps the state and the school region |
| <picture><img src="https://img.shields.io/badge/Holidays-84CC16?style=flat-square" alt="Holidays"></picture> | If loading public holidays fails, you see the reason and can try again |
| <picture><img src="https://img.shields.io/badge/Holidays-84CC16?style=flat-square" alt="Holidays"></picture> | Loaded public holidays are renewed every 30 days, so corrections by the provider arrive |
| <picture><img src="https://img.shields.io/badge/Holidays-84CC16?style=flat-square" alt="Holidays"></picture> | Many foreign holidays had English names in the German app |
| <picture><img src="https://img.shields.io/badge/Holidays-84CC16?style=flat-square" alt="Holidays"></picture> | School holidays for Belgium load once you have chosen the school group |

</details>

## 2.53.0

- Press and hold to select several tasks, notes or events at once; delete, move or change them together, and “Undo” takes it back
- You decide how long deleted items stay in the trash: delete immediately (then without “Undo”), 1 to 365 days, or never automatically
- Note tiles come in small, medium, large and wide, and widgets show them in up to three columns
- In the widget you unfold subtasks, tick them off, and delete tasks or move them to tomorrow from the dot menu; you choose the buttons in the header, such as notes, tasks or search
- Pick colours on one clear sheet with a palette, recent colours and your own; school holidays load by themselves once turned on

<details>
<summary><picture><img align="absmiddle" src="https://cdn.jsdelivr.net/gh/Hiarni/Gimbo-Calendar@main/docs/badges/fix-en-2.svg" alt="2 bug fixes – Show list"></picture></summary>

<br>

| Area | What is better now |
|:--|:--|
| <picture><img src="https://img.shields.io/badge/Holidays-84CC16?style=flat-square" alt="Holidays"></picture> | School holidays for Austria and Switzerland load again; previously the region list never arrived |
| <picture><img src="https://img.shields.io/badge/Reminders-F59E0B?style=flat-square" alt="Reminders"></picture> | A snoozed event reminder still arrives after the event was deleted and brought back |

</details>

## 2.52.0

- Notes and tasks each have their own page in the navigation, and tasks can now be searched too; the note editor only shows “Set reminder” at the bottom, everything else is in the menu
- Nine widgets to choose from, each with its own preview picture, including a single note whose checklist you tick right on the home screen
- The light design is clearer and has more contrast
- The settings are sorted by topic, and each one is in a single place
- A guide under “Plan together” shows how to share calendars with an iPhone

<details>
<summary><picture><img align="absmiddle" src="https://cdn.jsdelivr.net/gh/Hiarni/Gimbo-Calendar@main/docs/badges/fix-en-3.svg" alt="3 bug fixes – Show list"></picture></summary>

<br>

| Area | What is better now |
|:--|:--|
| <picture><img src="https://img.shields.io/badge/Widgets-06B6D4?style=flat-square" alt="Widgets"></picture> | Narrow widgets no longer drop a digit from two-digit days and show the last week of the month in full |
| <picture><img src="https://img.shields.io/badge/Interface-6366F1?style=flat-square" alt="Interface"></picture> | Nothing is cut off any more on small phones, in landscape or with large text |
| <picture><img src="https://img.shields.io/badge/Views-8B5CF6?style=flat-square" alt="Views"></picture> | “Tomorrow” is no longer cut off in the agenda |

</details>

## 2.51.0

- Notes are now coloured cards with checklist, pictures and reminder; drag them into order, lock them with your fingerprint and turn them into tasks or events
- Widgets have up to four areas you arrange freely, with lists you can swipe through; the text colour can be set per area, in the app and in widgets
- Events and tasks repeat every few days, on several weekdays or by rules such as "2nd Sunday of the month", also in quick entry ("yoga every Monday 6pm"); tasks have subtasks
- The shift plan adds surcharges for night, Sunday and public holiday, with an hourly wage if you like, also in the export
- Removed events, notes and tasks stay in the trash for 30 days. Backups with new content need version 2.51.0, and only the ZIP file includes pictures

<details>
<summary><picture><img align="absmiddle" src="https://cdn.jsdelivr.net/gh/Hiarni/Gimbo-Calendar@main/docs/badges/fix-en-18.svg" alt="18 bug fixes – Show list"></picture></summary>

<br>

| Area | What is better now |
|:--|:--|
| <picture><img src="https://img.shields.io/badge/Quick_entry-F97316?style=flat-square" alt="Quick entry"></picture> | In German, ranges such as “20.-22.6.” keep both ends |
| <picture><img src="https://img.shields.io/badge/Quick_entry-F97316?style=flat-square" alt="Quick entry"></picture> | Ranges with weekdays such as “Mon 28 - Wed 30 December” are recognised |
| <picture><img src="https://img.shields.io/badge/Quick_entry-F97316?style=flat-square" alt="Quick entry"></picture> | “Mon 12/28 - Sun 1/3” and “from 1/2 to 1/4” keep both days |
| <picture><img src="https://img.shields.io/badge/Readability-EC4899?style=flat-square" alt="Readability"></picture> | Labels on coloured entries are easy to read in light and dark design, in the app and in widgets |
| <picture><img src="https://img.shields.io/badge/Views-8B5CF6?style=flat-square" alt="Views"></picture> | After a time zone change, events move to the correct day in the month, week and today views right away |
| <picture><img src="https://img.shields.io/badge/Views-8B5CF6?style=flat-square" alt="Views"></picture> | A day tapped on the Today page opens even if the year view was active |
| <picture><img src="https://img.shields.io/badge/Views-8B5CF6?style=flat-square" alt="Views"></picture> | The holiday filter resets when you switch holidays off |
| <picture><img src="https://img.shields.io/badge/Reminders-F59E0B?style=flat-square" alt="Reminders"></picture> | “Later” on tasks keeps working after a time zone change |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | Sick leave can replace several days of booked vacation |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | The hours export always includes public holidays and finishes even if you close the dialog |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | Switching on a second partner plan now shows it in the calendar |
| <picture><img src="https://img.shields.io/badge/Connections-14B8A6?style=flat-square" alt="Connections"></picture> | Invitations with a shortened guest list are protected from changes |
| <picture><img src="https://img.shields.io/badge/Connections-14B8A6?style=flat-square" alt="Connections"></picture> | Background sync states the correct interval of 30 minutes |
| <picture><img src="https://img.shields.io/badge/Backup-10B981?style=flat-square" alt="Backup"></picture> | “Back up now” shows success or failure right away |
| <picture><img src="https://img.shields.io/badge/Backup-10B981?style=flat-square" alt="Backup"></picture> | If shift plans cannot be saved while restoring, the app tells you |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | Tasks you import again keep their place in the list |
| <picture><img src="https://img.shields.io/badge/Widgets-06B6D4?style=flat-square" alt="Widgets"></picture> | Screen readers announce the selected preset when you customise a widget |
| <picture><img src="https://img.shields.io/badge/Weather-0EA5E9?style=flat-square" alt="Weather"></picture> | An old error message disappears once stored weather is shown |

</details>

## 2.50.1

- Quick entry understands dates such as “May 5”, “Pat Oct 5” or “12/28-1/3” and keeps “Mon-Fri” in the title
- Reminders follow every change: changed shifts, completed tasks and moved subscription events leave no old notifications behind
- Widgets use the whole space and no longer cut off weeks or rows
- Input in device calendars, subscriptions and shared text is kept when Android closes the app or you rotate the phone

<details>
<summary><picture><img align="absmiddle" src="https://cdn.jsdelivr.net/gh/Hiarni/Gimbo-Calendar@main/docs/badges/fix-en-33.svg" alt="33 bug fixes – Show list"></picture></summary>

<br>

| Area | What is better now |
|:--|:--|
| <picture><img src="https://img.shields.io/badge/Quick_entry-F97316?style=flat-square" alt="Quick entry"></picture> | Quick entry no longer leaves “from”, “by”, “around” or commas in the title |
| <picture><img src="https://img.shields.io/badge/Quick_entry-F97316?style=flat-square" alt="Quick entry"></picture> | Quick entry understands “May 5”, “5/12”, “Fri 3pm” and in German “5. Mai” |
| <picture><img src="https://img.shields.io/badge/Quick_entry-F97316?style=flat-square" alt="Quick entry"></picture> | Words like “Pat” or “chat” before a date no longer hide the date |
| <picture><img src="https://img.shields.io/badge/Quick_entry-F97316?style=flat-square" alt="Quick entry"></picture> | “Gift for Jan 8 tomorrow” is saved for tomorrow and the date stays in the title |
| <picture><img src="https://img.shields.io/badge/Quick_entry-F97316?style=flat-square" alt="Quick entry"></picture> | “Mon-Fri” and “Sat/Sun” stay complete in the title |
| <picture><img src="https://img.shields.io/badge/Quick_entry-F97316?style=flat-square" alt="Quick entry"></picture> | Date ranges such as “28/2 - 1/3” keep both ends |
| <picture><img src="https://img.shields.io/badge/Quick_entry-F97316?style=flat-square" alt="Quick entry"></picture> | “Lunch with June 1-2pm” and “Dinner for 4 May 5” are read correctly |
| <picture><img src="https://img.shields.io/badge/Reminders-F59E0B?style=flat-square" alt="Reminders"></picture> | “Time to leave” stays when you change or skip another event of the series |
| <picture><img src="https://img.shields.io/badge/Reminders-F59E0B?style=flat-square" alt="Reminders"></picture> | When a subscription moves or removes an event, its old notification disappears |
| <picture><img src="https://img.shields.io/badge/Reminders-F59E0B?style=flat-square" alt="Reminders"></picture> | A task snoozed past midnight says “Overdue” instead of “Task for today” |
| <picture><img src="https://img.shields.io/badge/Reminders-F59E0B?style=flat-square" alt="Reminders"></picture> | When you change a shift, its notification updates or disappears; it now shows the date |
| <picture><img src="https://img.shields.io/badge/Reminders-F59E0B?style=flat-square" alt="Reminders"></picture> | Ticking off a repeating task in the app closes its old notification |
| <picture><img src="https://img.shields.io/badge/Reminders-F59E0B?style=flat-square" alt="Reminders"></picture> | “Undo” keeps a snoozed task reminder |
| <picture><img src="https://img.shields.io/badge/Widgets-06B6D4?style=flat-square" alt="Widgets"></picture> | The “Calendar and events” widget no longer cuts off weeks when there is little height |
| <picture><img src="https://img.shields.io/badge/Widgets-06B6D4?style=flat-square" alt="Widgets"></picture> | The countdown also counts to events that only happen every few years |
| <picture><img src="https://img.shields.io/badge/Widgets-06B6D4?style=flat-square" alt="Widgets"></picture> | If not all lists fit into the widget, the others use the whole space |
| <picture><img src="https://img.shields.io/badge/Widgets-06B6D4?style=flat-square" alt="Widgets"></picture> | Day headings and long details no longer cut off the last row |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | Day shift and rotating shifts with free weekends always start on Monday |
| <picture><img src="https://img.shields.io/badge/Subscriptions-84CC16?style=flat-square" alt="Subscriptions"></picture> | Subscriptions that were read incompletely are fully reloaded at the next sync |
| <picture><img src="https://img.shields.io/badge/Subscriptions-84CC16?style=flat-square" alt="Subscriptions"></picture> | After a time zone change, a subscription no longer reports all-day events as changed |
| <picture><img src="https://img.shields.io/badge/Subscriptions-84CC16?style=flat-square" alt="Subscriptions"></picture> | If Android closes the app, the subscribe dialog stays open with its link |
| <picture><img src="https://img.shields.io/badge/Controls-EF4444?style=flat-square" alt="Controls"></picture> | The permission request on first start stays visible when you rotate the phone |
| <picture><img src="https://img.shields.io/badge/Controls-EF4444?style=flat-square" alt="Controls"></picture> | The date picker scrolls to the last week in landscape |
| <picture><img src="https://img.shields.io/badge/Controls-EF4444?style=flat-square" alt="Controls"></picture> | With large text, all buttons and the list of device calendars stay reachable |
| <picture><img src="https://img.shields.io/badge/Controls-EF4444?style=flat-square" alt="Controls"></picture> | Text shared from another app is not lost when you rotate the phone while loading |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | An interrupted holiday import no longer stops the yearly renewal |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | Extra or broken lines in the header of an ICS file no longer prevent the import |
| <picture><img src="https://img.shields.io/badge/Backup-14B8A6?style=flat-square" alt="Backup"></picture> | When you change the backup folder, the app gives up access to the old one |
| <picture><img src="https://img.shields.io/badge/Backup-14B8A6?style=flat-square" alt="Backup"></picture> | Restoring keeps departure reminders even if the subscription already exists |
| <picture><img src="https://img.shields.io/badge/Connections-14B8A6?style=flat-square" alt="Connections"></picture> | A new event in a device or shared calendar starts on the selected day instead of the first of the month |
| <picture><img src="https://img.shields.io/badge/Connections-14B8A6?style=flat-square" alt="Connections"></picture> | If Android closes the app, text typed into a device event is kept |
| <picture><img src="https://img.shields.io/badge/Privacy-64748B?style=flat-square" alt="Privacy"></picture> | The privacy text in the app mentions the automatic holiday download and the daily update check |
| <picture><img src="https://img.shields.io/badge/Views-E5A00D?style=flat-square" alt="Views"></picture> | The time grid in the day view shows all all-day events |

</details>

## 2.50.0

- Safe updates: the app only installs versions with a valid Gimbo signature and no longer offers unsigned ones
- Quick entry understands date ranges and time spans like "2-3pm" or "11-1pm", and shows the end in the preview
- Reminders arrive more reliably: with full storage, after a time zone change, after the app was closed and on Android 12
- Import, subscriptions and backup no longer lose data to broken lines, empty subscriptions, duplicate UIDs or missing attachments
- Large calendars stay smooth, widgets load less often and fit on Android 10/11 and after rotating

<details>
<summary><picture><img align="absmiddle" src="https://cdn.jsdelivr.net/gh/Hiarni/Gimbo-Calendar@main/docs/badges/fix-en-161.svg" alt="161 bug fixes – Show list"></picture></summary>

<br>

| Area | What is better now |
|:--|:--|
| <picture><img src="https://img.shields.io/badge/Updates-0EA5E9?style=flat-square" alt="Updates"></picture> | If the app is in the background when the download ends, the install confirmation arrives as a notification |
| <picture><img src="https://img.shields.io/badge/Updates-0EA5E9?style=flat-square" alt="Updates"></picture> | Updates install without asking again |
| <picture><img src="https://img.shields.io/badge/Updates-0EA5E9?style=flat-square" alt="Updates"></picture> | An abandoned earlier install no longer stops the running update, real failures are no longer called "cancelled" |
| <picture><img src="https://img.shields.io/badge/Updates-0EA5E9?style=flat-square" alt="Updates"></picture> | Updates are installed only with a valid Gimbo release signature |
| <picture><img src="https://img.shields.io/badge/Updates-0EA5E9?style=flat-square" alt="Updates"></picture> | Unsigned versions aren't offered at all |
| <picture><img src="https://img.shields.io/badge/Updates-0EA5E9?style=flat-square" alt="Updates"></picture> | After a failed check, the next start checks again |
| <picture><img src="https://img.shields.io/badge/Updates-0EA5E9?style=flat-square" alt="Updates"></picture> | After updating, the new-version notice disappears too |
| <picture><img src="https://img.shields.io/badge/Reminders-F59E0B?style=flat-square" alt="Reminders"></picture> | "1 hour later" shortly before the end still reminds before the end |
| <picture><img src="https://img.shields.io/badge/Reminders-F59E0B?style=flat-square" alt="Reminders"></picture> | Many task reminders no longer push out event reminders |
| <picture><img src="https://img.shields.io/badge/Reminders-F59E0B?style=flat-square" alt="Reminders"></picture> | All-day reminders do not repeat after travelling across time zones |
| <picture><img src="https://img.shields.io/badge/Reminders-F59E0B?style=flat-square" alt="Reminders"></picture> | Reminders stay when storage is full |
| <picture><img src="https://img.shields.io/badge/Reminders-F59E0B?style=flat-square" alt="Reminders"></picture> | With full storage, event reminders and snooze keep working |
| <picture><img src="https://img.shields.io/badge/Reminders-F59E0B?style=flat-square" alt="Reminders"></picture> | Reminders from subscriptions are scheduled right after syncing |
| <picture><img src="https://img.shields.io/badge/Reminders-F59E0B?style=flat-square" alt="Reminders"></picture> | Android 12: reminders resume even after "Alarms & reminders" was revoked |
| <picture><img src="https://img.shields.io/badge/Reminders-F59E0B?style=flat-square" alt="Reminders"></picture> | Reminders are scheduled even if the app is closed right after saving |
| <picture><img src="https://img.shields.io/badge/Reminders-F59E0B?style=flat-square" alt="Reminders"></picture> | Moved or completed events and tasks close their shown reminder |
| <picture><img src="https://img.shields.io/badge/Reminders-F59E0B?style=flat-square" alt="Reminders"></picture> | Editing a series only closes the affected reminder, moved events also close the departure reminder |
| <picture><img src="https://img.shields.io/badge/Reminders-F59E0B?style=flat-square" alt="Reminders"></picture> | A task reminder already shown stays after a time zone change |
| <picture><img src="https://img.shields.io/badge/Quick_entry-F97316?style=flat-square" alt="Quick entry"></picture> | Time ranges like "2-3pm" start at the first time |
| <picture><img src="https://img.shields.io/badge/Quick_entry-F97316?style=flat-square" alt="Quick entry"></picture> | Times like "9.05am" are no longer read as a date |
| <picture><img src="https://img.shields.io/badge/Quick_entry-F97316?style=flat-square" alt="Quick entry"></picture> | A weekday or "tomorrow" next to a date no longer stays in the title |
| <picture><img src="https://img.shields.io/badge/Quick_entry-F97316?style=flat-square" alt="Quick entry"></picture> | Ranges with "to"/"bis" and am/pm on both sides are recognised, the end time is kept, "11-12pm" starts at 11 am |
| <picture><img src="https://img.shields.io/badge/Quick_entry-F97316?style=flat-square" alt="Quick entry"></picture> | Weekdays and "tomorrow" leave the title only right next to the date ("Black Friday Sale" stays) |
| <picture><img src="https://img.shields.io/badge/Quick_entry-F97316?style=flat-square" alt="Quick entry"></picture> | "18.10-19.30" is a time range, not a date |
| <picture><img src="https://img.shields.io/badge/Quick_entry-F97316?style=flat-square" alt="Quick entry"></picture> | "Holiday 18.10.-20.10." becomes an all-day entry across all days instead of an event at 20:10 |
| <picture><img src="https://img.shields.io/badge/Quick_entry-F97316?style=flat-square" alt="Quick entry"></picture> | Time ranges such as "7.12-8" or "9.00-10.05" are no longer read as a date |
| <picture><img src="https://img.shields.io/badge/Quick_entry-F97316?style=flat-square" alt="Quick entry"></picture> | am/pm on the start also applies to the end ("12pm-1" ends at 1 pm) |
| <picture><img src="https://img.shields.io/badge/Quick_entry-F97316?style=flat-square" alt="Quick entry"></picture> | The end never lies before the start, also on the day the clocks change |
| <picture><img src="https://img.shields.io/badge/Quick_entry-F97316?style=flat-square" alt="Quick entry"></picture> | Preview shows the end and understands entries without a title |
| <picture><img src="https://img.shields.io/badge/Quick_entry-F97316?style=flat-square" alt="Quick entry"></picture> | English: decimals such as "10.5 miles" are no longer a date |
| <picture><img src="https://img.shields.io/badge/Quick_entry-F97316?style=flat-square" alt="Quick entry"></picture> | Reversed ranges such as "20.10.-18.10." no longer become a year-long entry, "18.10.-18.10." becomes one full day |
| <picture><img src="https://img.shields.io/badge/Quick_entry-F97316?style=flat-square" alt="Quick entry"></picture> | "Fair 18.10.-20.10. 9-5pm" runs across all days until 5 pm on the last day |
| <picture><img src="https://img.shields.io/badge/Quick_entry-F97316?style=flat-square" alt="Quick entry"></picture> | "Party 11-1am" starts at 11 pm, "7h" stays the time next to decimals |
| <picture><img src="https://img.shields.io/badge/Quick_entry-F97316?style=flat-square" alt="Quick entry"></picture> | "Dentist 15.5. - 10.05" keeps the time, "Hike 3h from 9:30" starts at 9:30 |
| <picture><img src="https://img.shields.io/badge/Events_%26_templates-6366F1?style=flat-square" alt="Events & templates"></picture> | Templates on the DST change day give a savable time |
| <picture><img src="https://img.shields.io/badge/Events_%26_templates-6366F1?style=flat-square" alt="Events & templates"></picture> | All-day templates stay on the right day when DST starts at midnight |
| <picture><img src="https://img.shields.io/badge/Events_%26_templates-6366F1?style=flat-square" alt="Events & templates"></picture> | All-day series dates on days without midnight can be edited on their own |
| <picture><img src="https://img.shields.io/badge/Events_%26_templates-6366F1?style=flat-square" alt="Events & templates"></picture> | Duplicates and templates keep their category and birth year |
| <picture><img src="https://img.shields.io/badge/Events_%26_templates-6366F1?style=flat-square" alt="Events & templates"></picture> | Long exports no longer lock the event editor |
| <picture><img src="https://img.shields.io/badge/Events_%26_templates-6366F1?style=flat-square" alt="Events & templates"></picture> | Timed built-in templates no longer shift the event by one or two hours |
| <picture><img src="https://img.shields.io/badge/Events_%26_templates-6366F1?style=flat-square" alt="Events & templates"></picture> | The birthday age hint counts from the next birthday |
| <picture><img src="https://img.shields.io/badge/Events_%26_templates-6366F1?style=flat-square" alt="Events & templates"></picture> | An open device calendar event editor reopens after Android closed the app |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | A restored new shift plan no longer overwrites a plan imported in the meantime |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | The "Show in calendar" switch reports save errors |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | "My day" shows only your own shifts, not the partner plan |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | A deleted shift plan no longer blocks the reminder of a new plan |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | A shift type used in day changes can no longer be removed by accident |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | Shift times follow the 12 or 24 hour setting |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | Moving "valid from" keeps the shift rotation, also with special phases |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | Special phase dialog checks only the phase |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | A failed shift plan share says "Export failed" |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | Moving "valid from" later keeps the rotation even before a later special phase |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | An imported second partner plan doesn't replace the current one |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | PDF shift export uses the language's date format and the 12/24-hour setting |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | PDF shift export no longer cuts off 12-hour times |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | "Today" in the shift planner moves on after midnight |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | Target hours only accept valid numbers instead of silently saving 0 or 1.6 |
| <picture><img src="https://img.shields.io/badge/Views-E5A00D?style=flat-square" alt="Views"></picture> | Series management no longer offers read-only subscribed series for editing |
| <picture><img src="https://img.shields.io/badge/Views-E5A00D?style=flat-square" alt="Views"></picture> | The "Shifts" filter stays on while browsing |
| <picture><img src="https://img.shields.io/badge/Views-E5A00D?style=flat-square" alt="Views"></picture> | The month grid follows a time zone change without restart |
| <picture><img src="https://img.shields.io/badge/Views-E5A00D?style=flat-square" alt="Views"></picture> | "This and following" carries attachments into the new part of the series |
| <picture><img src="https://img.shields.io/badge/Views-E5A00D?style=flat-square" alt="Views"></picture> | All views and shift times follow a time zone change when you return |
| <picture><img src="https://img.shields.io/badge/Views-E5A00D?style=flat-square" alt="Views"></picture> | An event in the skipped daylight-saving hour moves to a valid time |
| <picture><img src="https://img.shields.io/badge/Views-E5A00D?style=flat-square" alt="Views"></picture> | Year view: the month count leaves out holidays and shifts like the days |
| <picture><img src="https://img.shields.io/badge/Views-E5A00D?style=flat-square" alt="Views"></picture> | Zooming the year view no longer resets settings |
| <picture><img src="https://img.shields.io/badge/Views-E5A00D?style=flat-square" alt="Views"></picture> | "My day" no longer names the plan because of a partner plan |
| <picture><img src="https://img.shields.io/badge/Views-E5A00D?style=flat-square" alt="Views"></picture> | Year view shows shifts only when the filter allows them |
| <picture><img src="https://img.shields.io/badge/Views-E5A00D?style=flat-square" alt="Views"></picture> | Dates in the same format everywhere |
| <picture><img src="https://img.shields.io/badge/Views-E5A00D?style=flat-square" alt="Views"></picture> | Large calendars show no stale content after a filter change |
| <picture><img src="https://img.shields.io/badge/Views-E5A00D?style=flat-square" alt="Views"></picture> | Overview honestly counts "in the next 7 days" |
| <picture><img src="https://img.shields.io/badge/Views-E5A00D?style=flat-square" alt="Views"></picture> | Upcoming and past results appear even after browsing to other years |
| <picture><img src="https://img.shields.io/badge/Tasks_%26_notes-10B981?style=flat-square" alt="Tasks & notes"></picture> | Task and note filters reset when their calendar or label disappears |
| <picture><img src="https://img.shields.io/badge/Tasks_%26_notes-10B981?style=flat-square" alt="Tasks & notes"></picture> | "Plan time" keeps a time you picked yourself |
| <picture><img src="https://img.shields.io/badge/Tasks_%26_notes-10B981?style=flat-square" alt="Tasks & notes"></picture> | Task import keeps the selection when rotating |
| <picture><img src="https://img.shields.io/badge/Tasks_%26_notes-10B981?style=flat-square" alt="Tasks & notes"></picture> | Task times follow the 12 or 24 hour setting |
| <picture><img src="https://img.shields.io/badge/Tasks_%26_notes-10B981?style=flat-square" alt="Tasks & notes"></picture> | "Schedule time" also works in the DST hour |
| <picture><img src="https://img.shields.io/badge/Tasks_%26_notes-10B981?style=flat-square" alt="Tasks & notes"></picture> | Task import skips unsupported tasks instead of rejecting the whole file |
| <picture><img src="https://img.shields.io/badge/Tasks_%26_notes-10B981?style=flat-square" alt="Tasks & notes"></picture> | Task import reads files with several calendar blocks |
| <picture><img src="https://img.shields.io/badge/Tasks_%26_notes-10B981?style=flat-square" alt="Tasks & notes"></picture> | Tasks with a date range are due on the last day |
| <picture><img src="https://img.shields.io/badge/Widgets-06B6D4?style=flat-square" alt="Widgets"></picture> | The widget list shows later device calendar events in a flipped month |
| <picture><img src="https://img.shields.io/badge/Widgets-06B6D4?style=flat-square" alt="Widgets"></picture> | "Copy from another widget" keeps the layout of older widgets |
| <picture><img src="https://img.shields.io/badge/Widgets-06B6D4?style=flat-square" alt="Widgets"></picture> | The widget preview no longer stutters while dragging sliders |
| <picture><img src="https://img.shields.io/badge/Widgets-06B6D4?style=flat-square" alt="Widgets"></picture> | Widget months flipped far back show their shifts and device events again |
| <picture><img src="https://img.shields.io/badge/Widgets-06B6D4?style=flat-square" alt="Widgets"></picture> | "Copy from another widget" keeps the side-by-side layout of older widgets |
| <picture><img src="https://img.shields.io/badge/Widgets-06B6D4?style=flat-square" alt="Widgets"></picture> | Tasks in the event list show only the shown period and no longer push out events |
| <picture><img src="https://img.shields.io/badge/Widgets-06B6D4?style=flat-square" alt="Widgets"></picture> | Choosing the days keeps wide month widgets side by side |
| <picture><img src="https://img.shields.io/badge/Widgets-06B6D4?style=flat-square" alt="Widgets"></picture> | Shift options in widgets only with your own shift plans |
| <picture><img src="https://img.shields.io/badge/Widgets-06B6D4?style=flat-square" alt="Widgets"></picture> | One-row widgets are no longer cut off |
| <picture><img src="https://img.shields.io/badge/Widgets-06B6D4?style=flat-square" alt="Widgets"></picture> | Device calendar changes reload widgets only once |
| <picture><img src="https://img.shields.io/badge/Widgets-06B6D4?style=flat-square" alt="Widgets"></picture> | Notes widgets update after a restore |
| <picture><img src="https://img.shields.io/badge/Widgets-06B6D4?style=flat-square" alt="Widgets"></picture> | Setting up the countdown widget no longer stutters with large calendars |
| <picture><img src="https://img.shields.io/badge/Widgets-06B6D4?style=flat-square" alt="Widgets"></picture> | Android 10/11: a passed countdown opens its settings, header and gear stay visible |
| <picture><img src="https://img.shields.io/badge/Widgets-06B6D4?style=flat-square" alt="Widgets"></picture> | Android 10/11: small widgets show their content instead of only the header |
| <picture><img src="https://img.shields.io/badge/Widgets-06B6D4?style=flat-square" alt="Widgets"></picture> | Android 10/11: tapping the countdown title opens its settings |
| <picture><img src="https://img.shields.io/badge/Widgets-06B6D4?style=flat-square" alt="Widgets"></picture> | Android 10/11: tapping a small widget without header opens its settings |
| <picture><img src="https://img.shields.io/badge/Widgets-06B6D4?style=flat-square" alt="Widgets"></picture> | Widgets show the right layout after the home screen rotates |
| <picture><img src="https://img.shields.io/badge/Widgets-06B6D4?style=flat-square" alt="Widgets"></picture> | Widgets load once instead of several times at start |
| <picture><img src="https://img.shields.io/badge/Widgets-06B6D4?style=flat-square" alt="Widgets"></picture> | Going back or rotating while widget settings save no longer stops the redraw |
| <picture><img src="https://img.shields.io/badge/Widgets-06B6D4?style=flat-square" alt="Widgets"></picture> | Large month widgets stay reliable with long titles and busy days |
| <picture><img src="https://img.shields.io/badge/Widgets-06B6D4?style=flat-square" alt="Widgets"></picture> | Changing the system font size redraws widgets at once |
| <picture><img src="https://img.shields.io/badge/Widgets-06B6D4?style=flat-square" alt="Widgets"></picture> | Flat month widgets no longer cut off day numbers |
| <picture><img src="https://img.shields.io/badge/Widgets-06B6D4?style=flat-square" alt="Widgets"></picture> | Flat month and week widgets show every week again, and the week instead of a hint |
| <picture><img src="https://img.shields.io/badge/Widgets-06B6D4?style=flat-square" alt="Widgets"></picture> | Running multi-day events show "all day" or "until …" in the widget list instead of the old start time |
| <picture><img src="https://img.shields.io/badge/Widgets-06B6D4?style=flat-square" alt="Widgets"></picture> | The widget's day change arrives right at midnight when exact alarms are allowed |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | Events with a short time zone like EST are no longer lost on export and re-import |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | Tasks from Thunderbird and other apps can be imported despite extra properties |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | The holiday import reports holidays it could not read |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | Large connected device calendars keep the near future, share the limit and show when they are trimmed |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | ICS files with several calendar blocks are read, series beyond 2100 are cut instead of dropped |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | A rejected holiday import keeps the previous one |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | Automatic holiday download retries after a failure without network |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | Contact birthdays with and without year appear only once, with age |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | Device calendars share the 10,000 limit fairly and show "shortened" for the past too |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | Device events without duration can be edited, a title change keeps the time |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | ICS: an overlong exception list skips only that series, date-only exceptions apply |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | Device calendars keep reloading even when a shared file opened a second window |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | Exceptions of all-day series from ICS files are imported correctly |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | Task import applies cleared notes and removed stars |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | ICS series exceptions with a different date type are imported |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | A broken line inside an event no longer rejects the whole ICS file or subscription |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | Task import takes tasks from files that also contain events |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | The unreachable-subscription notice shows reliably |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | Departure reminders are rescheduled after a subscription sync |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | ICS files and subscriptions respect the calendar time zone (X-WR-TIMEZONE) |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | All-day ICS events with a duration stay readable on days without midnight |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | An occurrence without category no longer gets the series category after export and import |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | Android 11+: sync of Google and Exchange calendars is detected |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | Series sharing one UID keep their cancelled dates on ICS import |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | A series listed twice with an exception is read once instead of being dropped |
| <picture><img src="https://img.shields.io/badge/Subscriptions-84CC16?style=flat-square" alt="Subscriptions"></picture> | Older backups keep departure reminders and attachments on the first sync |
| <picture><img src="https://img.shields.io/badge/Subscriptions-84CC16?style=flat-square" alt="Subscriptions"></picture> | A subscription that comes back empty once no longer deletes events and departure reminders |
| <picture><img src="https://img.shields.io/badge/Subscriptions-84CC16?style=flat-square" alt="Subscriptions"></picture> | A subscription that comes back empty only clears after more than an hour and says so instead of "up to date" |
| <picture><img src="https://img.shields.io/badge/Subscriptions-84CC16?style=flat-square" alt="Subscriptions"></picture> | Pickup dates sharing one UID keep their departure reminders when earlier dates drop out |
| <picture><img src="https://img.shields.io/badge/Backup-14B8A6?style=flat-square" alt="Backup"></picture> | If the backup key is missing, settings also ask for the password instead of the folder |
| <picture><img src="https://img.shields.io/badge/Backup-14B8A6?style=flat-square" alt="Backup"></picture> | Export, backup and "Remove calendar" finish even if you leave the app right away |
| <picture><img src="https://img.shields.io/badge/Backup-14B8A6?style=flat-square" alt="Backup"></picture> | A missing attachment no longer stops the backup, the app reports it |
| <picture><img src="https://img.shields.io/badge/Backup-14B8A6?style=flat-square" alt="Backup"></picture> | An interrupted auto backup no longer leaves a broken file |
| <picture><img src="https://img.shields.io/badge/Backup-14B8A6?style=flat-square" alt="Backup"></picture> | Interrupted auto backups leave no copy in the cache |
| <picture><img src="https://img.shields.io/badge/Backup-14B8A6?style=flat-square" alt="Backup"></picture> | A second auto backup on the same day keeps its file |
| <picture><img src="https://img.shields.io/badge/Backup-14B8A6?style=flat-square" alt="Backup"></picture> | A full attachment store no longer aborts a restore; skipped attachments are reported |
| <picture><img src="https://img.shields.io/badge/Backup-14B8A6?style=flat-square" alt="Backup"></picture> | Decrypted attachments from a restore are cleaned up right away |
| <picture><img src="https://img.shields.io/badge/Backup-14B8A6?style=flat-square" alt="Backup"></picture> | Auto backup also writes to providers without truncate mode |
| <picture><img src="https://img.shields.io/badge/Backup-14B8A6?style=flat-square" alt="Backup"></picture> | Backups restore again when a subscribed event with a departure reminder became all-day |
| <picture><img src="https://img.shields.io/badge/Backup-14B8A6?style=flat-square" alt="Backup"></picture> | Subscription events keep their departure reminders after a restore |
| <picture><img src="https://img.shields.io/badge/Speed_%26_battery-8B5CF6?style=flat-square" alt="Speed & battery"></picture> | Search and agenda stay smooth with very large calendars |
| <picture><img src="https://img.shields.io/badge/Speed_%26_battery-8B5CF6?style=flat-square" alt="Speed & battery"></picture> | The shift day dialog opens without reading holidays again |
| <picture><img src="https://img.shields.io/badge/Speed_%26_battery-8B5CF6?style=flat-square" alt="Speed & battery"></picture> | Device calendars are no longer reread constantly in the background |
| <picture><img src="https://img.shields.io/badge/Speed_%26_battery-8B5CF6?style=flat-square" alt="Speed & battery"></picture> | Overdue tasks hold no alarms, reminders no longer redraw widgets needlessly |
| <picture><img src="https://img.shields.io/badge/Speed_%26_battery-8B5CF6?style=flat-square" alt="Speed & battery"></picture> | Year view computes large calendars in the background |
| <picture><img src="https://img.shields.io/badge/Speed_%26_battery-8B5CF6?style=flat-square" alt="Speed & battery"></picture> | Large calendars: agenda, search and year keep their list and position, year computes in the background |
| <picture><img src="https://img.shields.io/badge/Speed_%26_battery-8B5CF6?style=flat-square" alt="Speed & battery"></picture> | Widgets no longer reload twice |
| <picture><img src="https://img.shields.io/badge/Speed_%26_battery-8B5CF6?style=flat-square" alt="Speed & battery"></picture> | Returning to the app rereads device calendars only after errors |
| <picture><img src="https://img.shields.io/badge/Controls-EF4444?style=flat-square" alt="Controls"></picture> | System language uses the first device language the app supports, the clock follows the device setting |
| <picture><img src="https://img.shields.io/badge/Controls-EF4444?style=flat-square" alt="Controls"></picture> | Permission setup continues after rotating |
| <picture><img src="https://img.shields.io/badge/Controls-EF4444?style=flat-square" alt="Controls"></picture> | A discarded shared file no longer sticks to the next event |
| <picture><img src="https://img.shields.io/badge/Controls-EF4444?style=flat-square" alt="Controls"></picture> | Quick add: "4.3.85" becomes 1985, not 2085 |
| <picture><img src="https://img.shields.io/badge/Controls-EF4444?style=flat-square" alt="Controls"></picture> | Quick add inside the DST gap gives a savable time |
| <picture><img src="https://img.shields.io/badge/Controls-EF4444?style=flat-square" alt="Controls"></picture> | Quick add: the end no longer lands in the DST gap either |
| <picture><img src="https://img.shields.io/badge/Controls-EF4444?style=flat-square" alt="Controls"></picture> | More times follow the 12/24 hour setting |
| <picture><img src="https://img.shields.io/badge/Controls-EF4444?style=flat-square" alt="Controls"></picture> | English uses the device's English region |
| <picture><img src="https://img.shields.io/badge/Controls-EF4444?style=flat-square" alt="Controls"></picture> | Android 10–12: no more crash on malformed calls from other apps |

</details>

## 2.34.0

- Build widgets your way: month or week, events, tasks and notes in one or two columns, in any order
- Your own background, text, accent and weekend colour with opacity, separate font sizes for header, calendar and lists
- New widget options: day headings, end times, multi-line titles, copy the settings of another widget

<details>
<summary><picture><img align="absmiddle" src="https://cdn.jsdelivr.net/gh/Hiarni/Gimbo-Calendar@main/docs/badges/fix-en-17.svg" alt="17 bug fixes – Show list"></picture></summary>

<br>

| Area | What is better now |
|:--|:--|
| <picture><img src="https://img.shields.io/badge/Widgets-06B6D4?style=flat-square" alt="Widgets"></picture> | Week numbers line up with the days in the month view |
| <picture><img src="https://img.shields.io/badge/Widgets-06B6D4?style=flat-square" alt="Widgets"></picture> | The shift style “As in the app” is translated into English |
| <picture><img src="https://img.shields.io/badge/Widgets-06B6D4?style=flat-square" alt="Widgets"></picture> | Widgets show changed, pinned or deleted notes right away |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | Saving a category no longer discards an open shift plan draft |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | The hours account of long shift plans is calculated in the background without stutter |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | Shift codes are no longer cut off with a large system font |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | A new shift plan no longer overwrites a plan imported in the meantime |
| <picture><img src="https://img.shields.io/badge/Views-E5A00D?style=flat-square" alt="Views"></picture> | Past days no longer appear between upcoming events in search |
| <picture><img src="https://img.shields.io/badge/Views-E5A00D?style=flat-square" alt="Views"></picture> | Week and day keep their scroll position after rotating |
| <picture><img src="https://img.shields.io/badge/Tasks_%26_notes-10B981?style=flat-square" alt="Tasks & notes"></picture> | Tapping the notes widget asks before replacing an open unsaved note |
| <picture><img src="https://img.shields.io/badge/Tasks_%26_notes-10B981?style=flat-square" alt="Tasks & notes"></picture> | Scheduling a task uses an existing default calendar even if the saved one was deleted |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | Events sharing one UID without a recurrence ID are no longer lost on subscribe or import |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | Subscriptions behind a redirect no longer reload unchanged calendars every time |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | Events from subscribed calendars can no longer be dragged in the week view |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | The subscription dialog asks on Back and Cancel before discarding a typed link or name |
| <picture><img src="https://img.shields.io/badge/Backup-14B8A6?style=flat-square" alt="Backup"></picture> | If the encrypted backup key is missing, the notice asks for the password instead of the folder |
| <picture><img src="https://img.shields.io/badge/Controls-EF4444?style=flat-square" alt="Controls"></picture> | Errors when saving an event or calendar appear only once |

</details>

## 2.33.0

- Landscape reworked: content, side bar and event editor avoid the notch and camera hole
- In landscape the month fills the whole height, more events as "+n", notes and tasks straight from the side bar
- Widgets load their data only once and are up to date faster

<details>
<summary><picture><img align="absmiddle" src="https://cdn.jsdelivr.net/gh/Hiarni/Gimbo-Calendar@main/docs/badges/fix-en-17.svg" alt="17 bug fixes – Show list"></picture></summary>

<br>

| Area | What is better now |
|:--|:--|
| <picture><img src="https://img.shields.io/badge/Controls-EF4444?style=flat-square" alt="Controls"></picture> | Tapping a reminder or widget event asks before discarding an unsaved event |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | Subscriptions say when they can't read some events instead of silently dropping them |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | Shift reminders and widgets are rescheduled after a change even if you leave right away |
| <picture><img src="https://img.shields.io/badge/Small_things-64748B?style=flat-square" alt="Small things"></picture> | An invalid date from another app no longer crashes the calendar |
| <picture><img src="https://img.shields.io/badge/Views-E5A00D?style=flat-square" alt="Views"></picture> | Dialogs with a text field no longer freeze in landscape |
| <picture><img src="https://img.shields.io/badge/Views-E5A00D?style=flat-square" alt="Views"></picture> | Month grid no longer cuts off events with large system font and counts all of them in "+n" |
| <picture><img src="https://img.shields.io/badge/Small_things-64748B?style=flat-square" alt="Small things"></picture> | Licence list without outdated version numbers, ProfileInstaller added |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | Shift reminder comes back even after more than two months without shifts |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | Shift type and special phase dialogs no longer discard changes on Back |
| <picture><img src="https://img.shields.io/badge/Updates-0EA5E9?style=flat-square" alt="Updates"></picture> | Settings show a found update right away |
| <picture><img src="https://img.shields.io/badge/Tasks_%26_notes-10B981?style=flat-square" alt="Tasks & notes"></picture> | "Schedule time" stays open when the device rotates |
| <picture><img src="https://img.shields.io/badge/Controls-EF4444?style=flat-square" alt="Controls"></picture> | A new event while a subscription is filtered goes to the default calendar |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | Shift export: an "until" before "from" moves "from" instead of a wrong error |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | Special phase says "Every week"/"Every month" instead of "Every 1 months" |
| <picture><img src="https://img.shields.io/badge/Reminders-F59E0B?style=flat-square" alt="Reminders"></picture> | Late-reminder warning also covers shift and task reminders |
| <picture><img src="https://img.shields.io/badge/Backup-14B8A6?style=flat-square" alt="Backup"></picture> | Decrypted leftovers of an interrupted import or export are deleted at start |
| <picture><img src="https://img.shields.io/badge/Views-E5A00D?style=flat-square" alt="Views"></picture> | 10,000-occurrence notice also in the wide month; merged duplicate view code |

</details>

## 2.32.0

- Now under the GPL-3.0: modified versions must publish their source code

## 2.31.0

- Year view fills the screen with much larger numbers, pinch to zoom into large months
- Busy days in stronger colours, shifts as a coloured stripe under each day
- Tap a day to open it directly, up to 6 months side by side in landscape

<details>
<summary><picture><img align="absmiddle" src="https://cdn.jsdelivr.net/gh/Hiarni/Gimbo-Calendar@main/docs/badges/fix-en-21.svg" alt="21 bug fixes – Show list"></picture></summary>

<br>

| Area | What is better now |
|:--|:--|
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | Changing the start position no longer alters past shifts, even with special phases at the end of a month |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | Shift changes are no longer lost on Android 10 when the widget reads at the same time |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | A shift plan draft survives Android closing the app in the background |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | Special phase and shift type no longer discard input on a tap outside |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | Day changes after the plan end are no longer stored invisibly |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | “Balance since plan start” now really counts from the plan start |
| <picture><img src="https://img.shields.io/badge/Reminders-F59E0B?style=flat-square" alt="Reminders"></picture> | When travelling, birthday and task reminders no longer arrive twice or not at all |
| <picture><img src="https://img.shields.io/badge/Reminders-F59E0B?style=flat-square" alt="Reminders"></picture> | Many reminders at the same time no longer waste battery |
| <picture><img src="https://img.shields.io/badge/Reminders-F59E0B?style=flat-square" alt="Reminders"></picture> | Alarms are only set again when something has changed |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | Removing a subscription calendar in calendar management no longer leaves copies of its events |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | Subscription events no longer accept attachments that would vanish on the next sync |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | Invitations to single events of someone else's series now appear in Google subscriptions |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | A webcal link is picked up even while the subscription dialog is open |
| <picture><img src="https://img.shields.io/badge/Tasks_%26_notes-10B981?style=flat-square" alt="Tasks & notes"></picture> | “New note” from the app icon no longer copies the note that is open |
| <picture><img src="https://img.shields.io/badge/Tasks_%26_notes-10B981?style=flat-square" alt="Tasks & notes"></picture> | Quick add: “Meeting 18.30 on 24.12.” lands on the right day |
| <picture><img src="https://img.shields.io/badge/Tasks_%26_notes-10B981?style=flat-square" alt="Tasks & notes"></picture> | Quick add with only a date and time opens the editor instead of clearing the field |
| <picture><img src="https://img.shields.io/badge/Tasks_%26_notes-10B981?style=flat-square" alt="Tasks & notes"></picture> | “Schedule” no longer suggests a time in the past late in the evening |
| <picture><img src="https://img.shields.io/badge/Views-E5A00D?style=flat-square" alt="Views"></picture> | The week number in the title is now right in the 5-day week starting on Sunday |
| <picture><img src="https://img.shields.io/badge/Views-E5A00D?style=flat-square" alt="Views"></picture> | TalkBack reads date, today, holiday, event count and shift in the year view |
| <picture><img src="https://img.shields.io/badge/Controls-EF4444?style=flat-square" alt="Controls"></picture> | Settings search also finds year view, notices and update file |
| <picture><img src="https://img.shields.io/badge/Backup-14B8A6?style=flat-square" alt="Backup"></picture> | A running backup no longer blocks editing after deleting an event |

</details>

## 2.30.0

- Notices for problems: a dot on the gear and on the affected setting
- Quiet notification for a new version, a failed backup, a broken subscription or late reminders, each one switchable
- Notifications in the accent colour, with notes to expand

<details>
<summary><picture><img align="absmiddle" src="https://cdn.jsdelivr.net/gh/Hiarni/Gimbo-Calendar@main/docs/badges/fix-en-3.svg" alt="3 bug fixes – Show list"></picture></summary>

<br>

| Area | What is better now |
|:--|:--|
| <picture><img src="https://img.shields.io/badge/Reminders-F59E0B?style=flat-square" alt="Reminders"></picture> | All notification channels are ready in the Android settings right after installing |
| <picture><img src="https://img.shields.io/badge/Reminders-F59E0B?style=flat-square" alt="Reminders"></picture> | Channel names follow the app language |
| <picture><img src="https://img.shields.io/badge/Reminders-F59E0B?style=flat-square" alt="Reminders"></picture> | Exact alarms that were switched off no longer go unnoticed until a reminder comes late |

</details>

## 2.29.0

- Subscribe to calendars by link (school, club, waste collection)
- Shift hours as CSV or PDF, partner plan in the calendar
- Snooze reminders and complete tasks right from the notification
- Password-encrypted backups, "New event" quick settings tile
- Noticeably faster and lighter

<details>
<summary><picture><img align="absmiddle" src="https://cdn.jsdelivr.net/gh/Hiarni/Gimbo-Calendar@main/docs/badges/fix-en-13.svg" alt="13 bug fixes – Show list"></picture></summary>

<br>

| Area | What is better now |
|:--|:--|
| <picture><img src="https://img.shields.io/badge/Tasks_%26_notes-10B981?style=flat-square" alt="Tasks & notes"></picture> | A task ticked off in the widget is no longer reset when its editor was open at the same time |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | The important star can also be removed again through ICS exchange |
| <picture><img src="https://img.shields.io/badge/Views-E5A00D?style=flat-square" alt="Views"></picture> | Multi-day occurrences of a finished series also show after their last start day |
| <picture><img src="https://img.shields.io/badge/Views-E5A00D?style=flat-square" alt="Views"></picture> | Device calendars no longer go missing from agenda and search after paging far |
| <picture><img src="https://img.shields.io/badge/Controls-EF4444?style=flat-square" alt="Controls"></picture> | The side rail is no longer cut off in landscape |
| <picture><img src="https://img.shields.io/badge/Views-E5A00D?style=flat-square" alt="Views"></picture> | Events with a space in the title, such as birthdays with a balloon or with the time in front, show their name again in month and week |
| <picture><img src="https://img.shields.io/badge/Backup-14B8A6?style=flat-square" alt="Backup"></picture> | Restoring no longer duplicates subscribed events in their subscription calendar |
| <picture><img src="https://img.shields.io/badge/Backup-14B8A6?style=flat-square" alt="Backup"></picture> | If the password is lost while saving an encrypted backup, no empty file is left behind |
| <picture><img src="https://img.shields.io/badge/Small_things-64748B?style=flat-square" alt="Small things"></picture> | A subscription calendar can no longer become the default calendar |
| <picture><img src="https://img.shields.io/badge/Speed_%26_battery-8B5CF6?style=flat-square" alt="Speed & battery"></picture> | Reminders and widgets are only rescheduled when something relevant changed, batched instead of on every change |
| <picture><img src="https://img.shields.io/badge/Speed_%26_battery-8B5CF6?style=flat-square" alt="Speed & battery"></picture> | Paging months no longer reloads device calendars every time |
| <picture><img src="https://img.shields.io/badge/Speed_%26_battery-8B5CF6?style=flat-square" alt="Speed & battery"></picture> | Search, week and month do less repeated work, and search reacts after a short typing pause |
| <picture><img src="https://img.shields.io/badge/Speed_%26_battery-8B5CF6?style=flat-square" alt="Speed & battery"></picture> | Smaller fonts and precompiled startup code make the app leaner and faster |

</details>

## 2.28.0

- Configurable gestures
- Keep the update file if you like
- New icons for today and settings
- Shift plan, ICS exchange and holidays more robust

<details>
<summary><picture><img align="absmiddle" src="https://cdn.jsdelivr.net/gh/Hiarni/Gimbo-Calendar@main/docs/badges/fix-en-26.svg" alt="26 bug fixes – Show list"></picture></summary>

<br>

| Area | What is better now |
|:--|:--|
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | An open shift plan editor no longer overwrites vacation or sick days entered in the calendar meanwhile |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | Choosing a new start point no longer changes past months or the special phase's "continue with …" |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | Unreadable shift plans are no longer lost on the next save |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | "Next special phase" no longer appears after the plan has ended |
| <picture><img src="https://img.shields.io/badge/Reminders-F59E0B?style=flat-square" alt="Reminders"></picture> | Shift reminders no longer arrive twice after a time zone change |
| <picture><img src="https://img.shields.io/badge/Reminders-F59E0B?style=flat-square" alt="Reminders"></picture> | Reminders are rescheduled even when the app is closed right after opening |
| <picture><img src="https://img.shields.io/badge/Views-E5A00D?style=flat-square" alt="Views"></picture> | No more crash when browsing years after 2100 or before 1900 with a shift plan |
| <picture><img src="https://img.shields.io/badge/Views-E5A00D?style=flat-square" alt="Views"></picture> | Week view shows the correct week number when weeks start on Sunday |
| <picture><img src="https://img.shields.io/badge/Views-E5A00D?style=flat-square" alt="Views"></picture> | Zoom stays the same when switching between week and day |
| <picture><img src="https://img.shields.io/badge/Views-E5A00D?style=flat-square" alt="Views"></picture> | "Today" changes at midnight even on the day the clocks change |
| <picture><img src="https://img.shields.io/badge/Views-E5A00D?style=flat-square" alt="Views"></picture> | Public holidays load right after changing the country |
| <picture><img src="https://img.shields.io/badge/Controls-EF4444?style=flat-square" alt="Controls"></picture> | Zooming and changing settings no longer recalculate all events |
| <picture><img src="https://img.shields.io/badge/Tasks_%26_notes-10B981?style=flat-square" alt="Tasks & notes"></picture> | "My day": tapping the title no longer completes a task; tick the box, with undo |
| <picture><img src="https://img.shields.io/badge/Tasks_%26_notes-10B981?style=flat-square" alt="Tasks & notes"></picture> | "Schedule" no longer suggests a busy time and follows the 12 or 24 hour clock |
| <picture><img src="https://img.shields.io/badge/Tasks_%26_notes-10B981?style=flat-square" alt="Tasks & notes"></picture> | "Cancel" in tasks and categories asks before discarding |
| <picture><img src="https://img.shields.io/badge/Tasks_%26_notes-10B981?style=flat-square" alt="Tasks & notes"></picture> | Quick entry "29.2." goes to the next leap year instead of 28 February |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | ICS export keeps birthdays with their birth year and the right calendar |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | A very long description no longer aborts the ICS import |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | Task import no longer reports a change every time; "Replace" really takes over star and note |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | Tasks without a title from other apps are imported instead of rejecting the whole file |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | Recoloured default calendars are recognised on import |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | Imported holiday series no longer end after 5 years and include the previous year |
| <picture><img src="https://img.shields.io/badge/Backup-14B8A6?style=flat-square" alt="Backup"></picture> | Backups up to 64 MB instead of 32 MB |
| <picture><img src="https://img.shields.io/badge/Updates-0EA5E9?style=flat-square" alt="Updates"></picture> | A kept update file is never incomplete |
| <picture><img src="https://img.shields.io/badge/Controls-EF4444?style=flat-square" alt="Controls"></picture> | TalkBack announces the time of each hour slot in the week |
| <picture><img src="https://img.shields.io/badge/Small_things-64748B?style=flat-square" alt="Small things"></picture> | Privacy policy names the GitHub update check and all permissions |

</details>

## 2.27.0

- Shift plan reworked: start point by tap, live preview, multi-day vacation
- "My day" with shift, events and due tasks
- Faster tasks and notes: quick entry, groups, checklists on the card
- Searchable settings, widgets to tick off, less battery
- Now under the MIT License

<details>
<summary><picture><img align="absmiddle" src="https://cdn.jsdelivr.net/gh/Hiarni/Gimbo-Calendar@main/docs/badges/fix-en-20.svg" alt="20 bug fixes – Show list"></picture></summary>

<br>

| Area | What is better now |
|:--|:--|
| <picture><img src="https://img.shields.io/badge/Week_view-3B82F6?style=flat-square" alt="Week view"></picture> | The top hour of the week is no longer cut in half |
| <picture><img src="https://img.shields.io/badge/Week_view-3B82F6?style=flat-square" alt="Week view"></picture> | Narrow events in the week show their title again |
| <picture><img src="https://img.shields.io/badge/Shift_plan-F59E0B?style=flat-square" alt="Shift plan"></picture> | Special phases that start before the plan begins are calculated correctly |
| <picture><img src="https://img.shields.io/badge/Shift_plan-F59E0B?style=flat-square" alt="Shift plan"></picture> | The start point after a special phase lands on the right day |
| <picture><img src="https://img.shields.io/badge/Shift_plan-F59E0B?style=flat-square" alt="Shift plan"></picture> | A plan starting in the future counts from the right day |
| <picture><img src="https://img.shields.io/badge/Shift_plan-F59E0B?style=flat-square" alt="Shift plan"></picture> | One damaged plan no longer wipes all other plans |
| <picture><img src="https://img.shields.io/badge/Shift_plan-F59E0B?style=flat-square" alt="Shift plan"></picture> | Long shift codes are no longer cut off |
| <picture><img src="https://img.shields.io/badge/Shift_plan-F59E0B?style=flat-square" alt="Shift plan"></picture> | "Per week" in the hours account fits narrow phones too |
| <picture><img src="https://img.shields.io/badge/Widgets-8B5CF6?style=flat-square" alt="Widgets"></picture> | One broken widget no longer stops the others |
| <picture><img src="https://img.shields.io/badge/Widgets-8B5CF6?style=flat-square" alt="Widgets"></picture> | Widgets follow the system's light and dark theme |
| <picture><img src="https://img.shields.io/badge/Tasks_%26_notes-10B981?style=flat-square" alt="Tasks & notes"></picture> | Converting between text and checklist no longer cuts text |
| <picture><img src="https://img.shields.io/badge/Tasks_%26_notes-10B981?style=flat-square" alt="Tasks & notes"></picture> | Importance and notes of a task arrive on ICS import |
| <picture><img src="https://img.shields.io/badge/Tasks_%26_notes-10B981?style=flat-square" alt="Tasks & notes"></picture> | Planning suggests a free slot that fits the chosen duration |
| <picture><img src="https://img.shields.io/badge/Tasks_%26_notes-10B981?style=flat-square" alt="Tasks & notes"></picture> | Quick add keeps the text when it can't be saved |
| <picture><img src="https://img.shields.io/badge/Tasks_%26_notes-10B981?style=flat-square" alt="Tasks & notes"></picture> | "Next week" is no longer the same as "tomorrow" on Sundays |
| <picture><img src="https://img.shields.io/badge/Controls-EF4444?style=flat-square" alt="Controls"></picture> | Previous and next period are reachable with TalkBack |
| <picture><img src="https://img.shields.io/badge/Controls-EF4444?style=flat-square" alt="Controls"></picture> | Search and open group survive rotation |
| <picture><img src="https://img.shields.io/badge/Controls-EF4444?style=flat-square" alt="Controls"></picture> | The planning dialog scrolls in landscape |
| <picture><img src="https://img.shields.io/badge/Data-64748B?style=flat-square" alt="Data"></picture> | School holidays load even when another setting changes right after |
| <picture><img src="https://img.shields.io/badge/Data-64748B?style=flat-square" alt="Data"></picture> | Shared sync takes the new battery rules after the update too |

</details>

## 2.26.0

- Update hint on the gear
- One-time permission setup on first start
- Updates without asking on Android 12 and later
- Shifts consistently early, late, night

<details>
<summary><picture><img align="absmiddle" src="https://cdn.jsdelivr.net/gh/Hiarni/Gimbo-Calendar@main/docs/badges/fix-en-1.svg" alt="1 bug fix – Show list"></picture></summary>

<br>

| Area | What is better now |
|:--|:--|
| <picture><img src="https://img.shields.io/badge/Controls-EF4444?style=flat-square" alt="Controls"></picture> | "Update & info" also expands for an update when settings were opened before |

</details>

## 2.25.0

- Week with 7 days, work week or 3 days, day as a time grid
- Month with 2 to 4 events per day, with times if you like
- Swipe in week and agenda, zoom is remembered

<details>
<summary><picture><img align="absmiddle" src="https://cdn.jsdelivr.net/gh/Hiarni/Gimbo-Calendar@main/docs/badges/fix-en-12.svg" alt="12 bug fixes – Show list"></picture></summary>

<br>

| Area | What is better now |
|:--|:--|
| <picture><img src="https://img.shields.io/badge/Controls-EF4444?style=flat-square" alt="Controls"></picture> | Swiping in the week view now moves to the next and previous week |
| <picture><img src="https://img.shields.io/badge/Controls-EF4444?style=flat-square" alt="Controls"></picture> | Back returns from day or month to week or year instead of closing the app |
| <picture><img src="https://img.shields.io/badge/Controls-EF4444?style=flat-square" alt="Controls"></picture> | Agenda: arrows and swiping go to the 1st of the month, nothing is skipped |
| <picture><img src="https://img.shields.io/badge/Controls-EF4444?style=flat-square" alt="Controls"></picture> | Swiping also works on the event list below the month |
| <picture><img src="https://img.shields.io/badge/Views-E5A00D?style=flat-square" alt="Views"></picture> | Year view no longer looks fully booked when a shift plan is active |
| <picture><img src="https://img.shields.io/badge/Views-E5A00D?style=flat-square" alt="Views"></picture> | Today and day changes scroll week and day to the current hour |
| <picture><img src="https://img.shields.io/badge/Views-E5A00D?style=flat-square" alt="Views"></picture> | Zooming the week keeps the same time in view |
| <picture><img src="https://img.shields.io/badge/Views-E5A00D?style=flat-square" alt="Views"></picture> | All-day events in the week open on tap and use the category colour |
| <picture><img src="https://img.shields.io/badge/Views-E5A00D?style=flat-square" alt="Views"></picture> | Week view shows week number, weekends and holidays like the month |
| <picture><img src="https://img.shields.io/badge/Views-E5A00D?style=flat-square" alt="Views"></picture> | Year view with weekday row, weekends and holidays |
| <picture><img src="https://img.shields.io/badge/Controls-EF4444?style=flat-square" alt="Controls"></picture> | Opening the current month from the year view selects today, and moving by month no longer drifts the day |
| <picture><img src="https://img.shields.io/badge/Details-64748B?style=flat-square" alt="Details"></picture> | Landscape: settings only once in the side rail |

</details>

## 2.1.1

- Fixes from three thorough reviews
- Faster with large calendars

<details>
<summary><picture><img align="absmiddle" src="https://cdn.jsdelivr.net/gh/Hiarni/Gimbo-Calendar@main/docs/badges/fix-en-27.svg" alt="27 bug fixes – Show list"></picture></summary>

<br>

| Area | What is better now |
|:--|:--|
| <picture><img src="https://img.shields.io/badge/Editing-8B5CF6?style=flat-square" alt="Editing"></picture> | An all-day event from an account calendar switched to a time no longer ends up one or two hours late |
| <picture><img src="https://img.shields.io/badge/Editing-8B5CF6?style=flat-square" alt="Editing"></picture> | An earlier series end now asks before later single changes and skipped dates are removed |
| <picture><img src="https://img.shields.io/badge/Views-E5A00D?style=flat-square" alt="Views"></picture> | Day view shows a night shift only on its start day instead of twice |
| <picture><img src="https://img.shields.io/badge/Views-E5A00D?style=flat-square" alt="Views"></picture> | Year view shows the 10,000 event limit hint like all other views |
| <picture><img src="https://img.shields.io/badge/Controls-EF4444?style=flat-square" alt="Controls"></picture> | Undo and other actions are no longer lost while something is still saving, they now run one after another |
| <picture><img src="https://img.shields.io/badge/Backup-10B981?style=flat-square" alt="Backup"></picture> | Backups are more compact and may be up to 32 MB, large calendars with many notes can be backed up again |
| <picture><img src="https://img.shields.io/badge/Backup-10B981?style=flat-square" alt="Backup"></picture> | Auto backup replaces the file of the same day only after success and runs only once when switched on |
| <picture><img src="https://img.shields.io/badge/Shift_plan-D946EF?style=flat-square" alt="Shift plan"></picture> | Hours on the plan card and in the hours account match even on the night the clocks change and follow the app language |
| <picture><img src="https://img.shields.io/badge/Import-EC4899?style=flat-square" alt="Import"></picture> | ICS files in Windows encoding (such as from older Outlook) are read instead of rejected, also for holiday import |
| <picture><img src="https://img.shields.io/badge/Performance-3B82F6?style=flat-square" alt="Performance"></picture> | Faster with large calendars: less reloading of database and widgets, fewer system calls when scheduling reminders, quicker background start |
| <picture><img src="https://img.shields.io/badge/Details-64748B?style=flat-square" alt="Details"></picture> | An unneeded permission (write sync settings) was removed |
| <picture><img src="https://img.shields.io/badge/Controls-EF4444?style=flat-square" alt="Controls"></picture> | Tasks can be swiped done again and again, including repeating and just renamed ones |
| <picture><img src="https://img.shields.io/badge/Controls-EF4444?style=flat-square" alt="Controls"></picture> | Undo after deleting a task restores it unchanged, importing the same ICS again no longer duplicates it |
| <picture><img src="https://img.shields.io/badge/Controls-EF4444?style=flat-square" alt="Controls"></picture> | Imported holidays are removed only after asking |
| <picture><img src="https://img.shields.io/badge/Controls-EF4444?style=flat-square" alt="Controls"></picture> | An emptied checklist line no longer blocks saving the note |
| <picture><img src="https://img.shields.io/badge/Backup-10B981?style=flat-square" alt="Backup"></picture> | A backup that is too large reports this on restore instead of closing the app |
| <picture><img src="https://img.shields.io/badge/Widgets-0EA5E9?style=flat-square" alt="Widgets"></picture> | Widgets showing one calendar follow it when it is removed and moved into another |
| <picture><img src="https://img.shields.io/badge/Import-EC4899?style=flat-square" alt="Import"></picture> | Contact birthdays with an unreadable date are reported as skipped on import |
| <picture><img src="https://img.shields.io/badge/Accessibility-14B8A6?style=flat-square" alt="Accessibility"></picture> | TalkBack now reads checklist boxes, the calendar choice when removing and settings rows correctly |
| <picture><img src="https://img.shields.io/badge/Details-64748B?style=flat-square" alt="Details"></picture> | For repeating tasks the error message names a wrong interval instead of a missing date |
| <picture><img src="https://img.shields.io/badge/Editing-8B5CF6?style=flat-square" alt="Editing"></picture> | A birthday moved when a calendar was removed keeps its category and birth year when edited |
| <picture><img src="https://img.shields.io/badge/Views-E5A00D?style=flat-square" alt="Views"></picture> | After zooming the week, dragging an event moves it by exactly the dragged time again |
| <picture><img src="https://img.shields.io/badge/Views-E5A00D?style=flat-square" alt="Views"></picture> | The shift dialog stays open while linked calendars reload |
| <picture><img src="https://img.shields.io/badge/Performance-3B82F6?style=flat-square" alt="Performance"></picture> | Linked device calendars are read again only when the month changes, not on every day tap |
| <picture><img src="https://img.shields.io/badge/Device_calendars-F97316?style=flat-square" alt="Device calendars"></picture> | A large linked calendar is cut at 10,000 occurrences instead of being hidden as an error |
| <picture><img src="https://img.shields.io/badge/Device_calendars-F97316?style=flat-square" alt="Device calendars"></picture> | Events without a title or with the same start and end can be removed from the device calendar, a missing title stays empty when saving |
| <picture><img src="https://img.shields.io/badge/Widgets-0EA5E9?style=flat-square" alt="Widgets"></picture> | Month and countdown widgets switch to the right day right after a time zone change |

</details>

## 2.1.0

- Shift work: reminder the evening before, hours account, share as ICS
- Shifts in the month as an entry, day colour or code
- Public holidays for 43 countries, automatic if you like
- Countdown widget and week widget with paging

<details>
<summary><picture><img align="absmiddle" src="https://cdn.jsdelivr.net/gh/Hiarni/Gimbo-Calendar@main/docs/badges/fix-en-3.svg" alt="3 bug fixes – Show list"></picture></summary>

<br>

| Area | What is better now |
|:--|:--|
| <picture><img src="https://img.shields.io/badge/Shift_plan-8B5CF6?style=flat-square" alt="Shift plan"></picture> | The shift plan editor no longer crashes with very many day changes when the app goes to the background or the device is rotated |
| <picture><img src="https://img.shields.io/badge/Views-E5A00D?style=flat-square" alt="Views"></picture> | Paging through months stays smooth even with several shift plans |
| <picture><img src="https://img.shields.io/badge/Views-E5A00D?style=flat-square" alt="Views"></picture> | Shifts no longer appear as tall blocks between events in week and day view |

</details>

## 2.0.0

- Shift plan with all common systems and special phases
- Today as a day planner, birthdays with age, 14 templates
- New widgets with live preview
- New colours, new icon, landscape with side rail

<details>
<summary><picture><img align="absmiddle" src="https://cdn.jsdelivr.net/gh/Hiarni/Gimbo-Calendar@main/docs/badges/fix-en-6.svg" alt="6 bug fixes – Show list"></picture></summary>

<br>

| Area | What is better now |
|:--|:--|
| <picture><img src="https://img.shields.io/badge/Views-E5A00D?style=flat-square" alt="Views"></picture> | Swiping in the month view pages as far as you like and no longer skips the current month |
| <picture><img src="https://img.shields.io/badge/Editing-8B5CF6?style=flat-square" alt="Editing"></picture> | Events from imported calendars keep their kind when edited, birthdays stay birthdays |
| <picture><img src="https://img.shields.io/badge/Backup-10B981?style=flat-square" alt="Backup"></picture> | Years of birth from contacts and older backups no longer end up in the notes |
| <picture><img src="https://img.shields.io/badge/Backup-10B981?style=flat-square" alt="Backup"></picture> | The year of birth survives an ICS export and import |
| <picture><img src="https://img.shields.io/badge/Widget-14B8A6?style=flat-square" alt="Widget"></picture> | Widgets have a preview in the widget picker and show birthdays with age |
| <picture><img src="https://img.shields.io/badge/Usability-EF4444?style=flat-square" alt="Usability"></picture> | Your own templates now come first in the template picker |

</details>

## 1.2.0

- New year view
- Search upcoming or past events
- "Next event" widget

## 1.1.0

- Week hyphenates titles by syllable
- Long press in the month creates an event
- Agenda with "Today" and "Tomorrow"

<details>
<summary><picture><img align="absmiddle" src="https://cdn.jsdelivr.net/gh/Hiarni/Gimbo-Calendar@main/docs/badges/fix-en-6.svg" alt="6 bug fixes – Show list"></picture></summary>

<br>

| Area | What is better now |
|:--|:--|
| <picture><img src="https://img.shields.io/badge/Editing-8B5CF6?style=flat-square" alt="Editing"></picture> | Quick add reads “18.10 Uhr” as a time instead of 18 October |
| <picture><img src="https://img.shields.io/badge/Editing-8B5CF6?style=flat-square" alt="Editing"></picture> | Quick add: “um 12 am Markt” gives noon instead of midnight |
| <picture><img src="https://img.shields.io/badge/Updates-3B82F6?style=flat-square" alt="Updates"></picture> | Leaving the app during the download no longer leaves the update stuck while installing |
| <picture><img src="https://img.shields.io/badge/Backup-10B981?style=flat-square" alt="Backup"></picture> | A failed automatic backup now shows in settings, with “Choose folder” |
| <picture><img src="https://img.shields.io/badge/Backup-10B981?style=flat-square" alt="Backup"></picture> | Tapping “Back up now” several times a day no longer pushes out older weeks |
| <picture><img src="https://img.shields.io/badge/Contacts-E5A00D?style=flat-square" alt="Contacts"></picture> | The note on 29 February birthdays is now correct: they appear every year on the 28th |

</details>

## 1.0.0

- New turquoise look with the Inter font and Material You
- Bottom bar with today, calendar and notes
- Updates inside the app, automatic backup
- German and English only, app about 5 instead of 32 MB
- New app ID: move over once using a backup

## 0.9.3-alpha

- New app icon

## 0.9.2-alpha

- Dates and times fit in all languages
- Landscape usable
- Week start by region

<details>
<summary><picture><img align="absmiddle" src="https://cdn.jsdelivr.net/gh/Hiarni/Gimbo-Calendar@main/docs/badges/fix-en-33.svg" alt="33 bug fixes – Show list"></picture></summary>

<br>

| Area | What is better now |
|:--|:--|
| <picture><img src="https://img.shields.io/badge/Reminders-F59E0B?style=flat-square" alt="Reminders"></picture> | Saving an event with a reminder no longer jumps to the system settings |
| <picture><img src="https://img.shields.io/badge/Reminders-F59E0B?style=flat-square" alt="Reminders"></picture> | Restoring, importing or splitting a series no longer fires a pile of old reminders, and no reminder appears twice |
| <picture><img src="https://img.shields.io/badge/Reminders-F59E0B?style=flat-square" alt="Reminders"></picture> | Notifications show the date when the event is not today |
| <picture><img src="https://img.shields.io/badge/Reminders-F59E0B?style=flat-square" alt="Reminders"></picture> | Departure reminders no longer arrive after the event has started; task and departure reminders are not crowded out by many events |
| <picture><img src="https://img.shields.io/badge/Reminders-F59E0B?style=flat-square" alt="Reminders"></picture> | Reminders are calculated much more efficiently |
| <picture><img src="https://img.shields.io/badge/Widget-14B8A6?style=flat-square" alt="Widget"></picture> | “Customise widget” returns to the home screen after saving, and settings count as saved even if redrawing briefly fails |
| <picture><img src="https://img.shields.io/badge/Widget-14B8A6?style=flat-square" alt="Widget"></picture> | The widget switches to the new day more promptly after midnight |
| <picture><img src="https://img.shields.io/badge/Editing-8B5CF6?style=flat-square" alt="Editing"></picture> | Sharing or the widget “+” asks before an unsaved draft is replaced |
| <picture><img src="https://img.shields.io/badge/Editing-8B5CF6?style=flat-square" alt="Editing"></picture> | Category and task dialogs stay open on errors and ask before discarding |
| <picture><img src="https://img.shields.io/badge/Editing-8B5CF6?style=flat-square" alt="Editing"></picture> | Shared files that are too large or not supported are reported right away, and the event can still be saved |
| <picture><img src="https://img.shields.io/badge/Editing-8B5CF6?style=flat-square" alt="Editing"></picture> | Completed recurring tasks move to the next date from today |
| <picture><img src="https://img.shields.io/badge/Editing-8B5CF6?style=flat-square" alt="Editing"></picture> | “This and following” also works when the time falls into the daylight saving gap; saving while rotating no longer creates a duplicate |
| <picture><img src="https://img.shields.io/badge/Views-E5A00D?style=flat-square" alt="Views"></picture> | All-day events on days with a midnight time change no longer also show on the next day |
| <picture><img src="https://img.shields.io/badge/Views-E5A00D?style=flat-square" alt="Views"></picture> | “Today” moves on after midnight and when you return to the app |
| <picture><img src="https://img.shields.io/badge/Views-E5A00D?style=flat-square" alt="Views"></picture> | Search shows upcoming events first; search and overview respond more smoothly |
| <picture><img src="https://img.shields.io/badge/Views-E5A00D?style=flat-square" alt="Views"></picture> | Event text in week view is readable on every colour |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | ICS files with custom time zones, e.g. from Outlook, import; the preview names skipped entries |
| <picture><img src="https://img.shields.io/badge/Import_%26_export-3B82F6?style=flat-square" alt="Import & export"></picture> | The import message names events, tasks, notes and templates; holidays without a name are called “Untitled” in the app language |
| <picture><img src="https://img.shields.io/badge/Device_calendars-0EA5E9?style=flat-square" alt="Device calendars"></picture> | Connected device calendars no longer reload every 30 seconds, and the overview no longer flickers |
| <picture><img src="https://img.shields.io/badge/Device_calendars-0EA5E9?style=flat-square" alt="Device calendars"></picture> | Cancelled and declined events are no longer shown; background sync respects the account's auto-sync |
| <picture><img src="https://img.shields.io/badge/Backup-10B981?style=flat-square" alt="Backup"></picture> | Backups with more than 10,000 events can be restored; ZIP backups with many attachments restore without using lots of memory |
| <picture><img src="https://img.shields.io/badge/Backup-10B981?style=flat-square" alt="Backup"></picture> | Backups include where imported tasks came from, so importing tasks again creates no duplicates |
| <picture><img src="https://img.shields.io/badge/Backup-10B981?style=flat-square" alt="Backup"></picture> | Damaged backup files or a single invalid entry no longer crash the app |
| <picture><img src="https://img.shields.io/badge/Backup-10B981?style=flat-square" alt="Backup"></picture> | Import, task transfer and ZIP backup finish even if the app is closed |
| <picture><img src="https://img.shields.io/badge/Online_services-EC4899?style=flat-square" alt="Online services"></picture> | Years without holiday data show a clear message; school holidays and regions use the app language where available |
| <picture><img src="https://img.shields.io/badge/Online_services-EC4899?style=flat-square" alt="Online services"></picture> | Weather is taken from storage until the forecast expires and only reloaded when it changed |
| <picture><img src="https://img.shields.io/badge/Languages-D946EF?style=flat-square" alt="Languages"></picture> | Month names use the right form, e.g. “ноябрь 2026”, and times follow the 12/24-hour setting |
| <picture><img src="https://img.shields.io/badge/Languages-D946EF?style=flat-square" alt="Languages"></picture> | Due dates and series ends use the language's date format; reminders show days and hours instead of “1440 minutes” |
| <picture><img src="https://img.shields.io/badge/Usability-EF4444?style=flat-square" alt="Usability"></picture> | Switches, checkboxes and colour swatches are named by TalkBack |
| <picture><img src="https://img.shields.io/badge/Usability-EF4444?style=flat-square" alt="Usability"></picture> | If calendar or contacts access was permanently denied, the app opens its settings; write access is not requested twice after rotating |
| <picture><img src="https://img.shields.io/badge/Usability-EF4444?style=flat-square" alt="Usability"></picture> | Open pickers survive rotation, and messages are no longer lost |
| <picture><img src="https://img.shields.io/badge/Minor-64748B?style=flat-square" alt="Minor"></picture> | Back no longer bounces between overview and calendar; reopening from recent apps does not reopen old items |
| <picture><img src="https://img.shields.io/badge/Minor-64748B?style=flat-square" alt="Minor"></picture> | Shared attachments keep their real file name; file and storage errors are explained clearly |

</details>

## 0.9.1-alpha

- Reliable reminders, even after a restart
- ICS import from Google, Outlook and Apple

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
- Recurring events, categories and reminders
- Notes, checklists and tasks
- Widgets and account calendars

