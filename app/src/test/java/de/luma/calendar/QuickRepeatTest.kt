package de.luma.calendar

import de.luma.calendar.model.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.util.Locale

class QuickRepeatTest {
    private val today = LocalDate.of(2026, 12, 16)
    private fun read(text: String, locale: Locale = Locale.GERMAN): String {
        val p = QuickAdd.parse(text, today, locale, allowEmpty = true) ?: return "null"
        val r = p.rule
        return listOfNotNull(p.title, p.date, p.time, p.end, p.endDate, r?.let { "${it.repeat}/${it.interval}" }, r?.on?.ifEmpty { null }, r?.until?.let { "bis $it" }).joinToString(" | ")
    }
    private fun check(locale: Locale, vararg cases: Pair<String, String>) {
        val wrong = cases.mapNotNull { (text, expected) -> read(text, locale).takeIf { it != expected }?.let { "$text\n   ist:  $it\n   soll: $expected" } }
        assertTrue(wrong.joinToString("\n", "\n"), wrong.isEmpty())
    }

    @Test fun germanSeries() = check(Locale.GERMAN,
        "Yoga jeden Montag 18 Uhr" to "Yoga | 2026-12-21 | 18:00 | WEEKLY/1",
        "Müll jeden Dienstag 7 Uhr" to "Müll | 2026-12-22 | 07:00 | WEEKLY/1",
        "Training alle 2 Wochen Mo und Do" to "Training | 2026-12-17 | WEEKLY/2 | MO,TH",
        "Training alle zwei Wochen am Montag und Donnerstag 18-20 Uhr" to "Training | 2026-12-17 | 18:00 | 20:00 | WEEKLY/2 | MO,TH",
        "Kurs jeden Mo, Mi und Fr 9 Uhr" to "Kurs | 2026-12-16 | 09:00 | WEEKLY/1 | MO,WE,FR",
        "Kurs jeden Mo Mi Fr 9 Uhr" to "Kurs | 2026-12-16 | 09:00 | WEEKLY/1 | MO,WE,FR",
        "Arbeit jeden Montag bis Freitag 8-16 Uhr" to "Arbeit | 2026-12-16 | 08:00 | 16:00 | WEEKLY/1 | MO,TU,WE,TH,FR",
        "Tabletten täglich 8 Uhr" to "Tabletten | 2026-12-16 | 08:00 | DAILY/1",
        "2 mal täglich Tablette" to "2 mal Tablette | 2026-12-16 | DAILY/1",
        "Blumen gießen alle 3 Tage" to "Blumen gießen | 2026-12-16 | DAILY/3",
        "Blumen jeden zweiten Tag" to "Blumen | 2026-12-16 | DAILY/2",
        "Putzen jeden 2. Samstag" to "Putzen | 2026-12-19 | WEEKLY/2",
        "Sport dienstags und donnerstags 19 Uhr" to "Sport | 2026-12-17 | 19:00 | WEEKLY/1 | TU,TH",
        "Sport immer mittwochs 19 Uhr" to "Sport | 2026-12-16 | 19:00 | WEEKLY/1",
        "Wecker werktags 6:30" to "Wecker | 2026-12-16 | 06:30 | WEEKLY/1 | MO,TU,WE,TH,FR",
        "Ausschlafen jedes Wochenende" to "Ausschlafen | 2026-12-19 | WEEKLY/1 | SA,SU",
        "Miete jeden 1. im Monat" to "Miete | 2027-01-01 | MONTHLY/1",
        "Miete am 1. jeden Monats" to "Miete | 2027-01-01 | MONTHLY/1",
        "Gehalt monatlich am 15." to "Gehalt | 2027-01-15 | MONTHLY/1",
        "Abrechnung jeden 31." to "Abrechnung | 2026-12-31 | MONTHLY/1 | FIT31",
        "Stammtisch jeden ersten Montag im Monat 19 Uhr" to "Stammtisch | 2027-01-04 | 19:00 | MONTHLY/1 | 1MO",
        "Stammtisch jeden Monat am zweiten Freitag" to "Stammtisch | 2027-01-08 | MONTHLY/1 | 2FR",
        "Bericht jeden letzten Werktag im Monat" to "Bericht | 2026-12-31 | MONTHLY/1 | -1WD",
        "Zähler jeden letzten Tag im Monat" to "Zähler | 2026-12-31 | MONTHLY/1 | LAST",
        "Zählerstand jedes Quartal" to "Zählerstand | 2026-12-16 | MONTHLY/3",
        "TÜV alle 2 Jahre am 5.3." to "TÜV | 2027-03-05 | YEARLY/2",
        "Hochzeitstag jedes Jahr am 12. Juni" to "Hochzeitstag | 2027-06-12 | YEARLY/1",
        "Urlaub jedes Jahr vom 5.8. bis 8.8." to "Urlaub | 2027-08-05 | 2027-08-08 | YEARLY/1",
        "Kurs jeden Dienstag ab 5.1. 18 Uhr bis 30.6." to "Kurs | 2027-01-05 | 18:00 | WEEKLY/1 | bis 2027-06-30",
        "Kurs vom 5.1. bis 30. Juni jeden Dienstag 18 Uhr" to "Kurs | 2027-01-05 | 18:00 | WEEKLY/1 | bis 2027-06-30",
        "Kurs jeden Dienstag bis Ende März" to "Kurs | 2026-12-22 | WEEKLY/1 | bis 2027-03-31",
        "Kurs jeden Dienstag 10 mal" to "Kurs | 2026-12-22 | WEEKLY/1 | bis 2027-02-23",
        "Dienst jeden Tag von 9 bis 17 Uhr" to "Dienst | 2026-12-16 | 09:00 | 17:00 | DAILY/1",
        "jeden Freitag 18 Uhr Kochen" to "Kochen | 2026-12-18 | 18:00 | WEEKLY/1",
        "Jeden Dienstag morgen 7 Uhr laufen" to "laufen | 2026-12-22 | 07:00 | WEEKLY/1",
        "Montag und Donnerstag jede Woche Yoga" to "Yoga | 2026-12-17 | WEEKLY/1 | MO,TH",
        "Müll 14-tägig Freitag" to "Müll | 2026-12-18 | WEEKLY/2",
        "Reinigung halbjährlich" to "Reinigung | 2026-12-16 | MONTHLY/6",
    )

    @Test fun englishSeries() = check(Locale.ENGLISH,
        "yoga every Monday 6pm" to "yoga | 2026-12-21 | 18:00 | WEEKLY/1",
        "Trash every Tuesday 7am" to "Trash | 2026-12-22 | 07:00 | WEEKLY/1",
        "Training every 2 weeks on Mon and Thu" to "Training | 2026-12-17 | WEEKLY/2 | MO,TH",
        "Gym every other Friday at 6pm" to "Gym | 2026-12-18 | 18:00 | WEEKLY/2",
        "Pills daily 8am" to "Pills | 2026-12-16 | 08:00 | DAILY/1",
        "Water plants every three days" to "Water plants | 2026-12-16 | DAILY/3",
        "Work every weekday 9am-5pm" to "Work | 2026-12-16 | 09:00 | 17:00 | WEEKLY/1 | MO,TU,WE,TH,FR",
        "Yoga on Tuesdays and Thursdays 7pm" to "Yoga | 2026-12-17 | 19:00 | WEEKLY/1 | TU,TH",
        "Shift every Mon-Fri" to "Shift | 2026-12-16 | WEEKLY/1 | MO,TU,WE,TH,FR",
        "Rent every month on the 1st" to "Rent | 2027-01-01 | MONTHLY/1",
        "Rent on the 15th of every month" to "Rent | 2027-01-15 | MONTHLY/1",
        "Pub first Monday of every month 7pm" to "Pub | 2027-01-04 | 19:00 | MONTHLY/1 | 1MO",
        "Report every last Friday" to "Report | 2026-12-25 | MONTHLY/1 | -1FR",
        "Anniversary every year on June 12" to "Anniversary | 2027-06-12 | YEARLY/1",
        "Course every Tuesday 6pm until June 30" to "Course | 2026-12-22 | 18:00 | WEEKLY/1 | bis 2027-06-30",
        "Course every Tuesday 10 times" to "Course | 2026-12-22 | WEEKLY/1 | bis 2027-02-23",
        "Backup biweekly" to "Backup | 2026-12-16 | WEEKLY/2",
        "Tax quarterly" to "Tax | 2026-12-16 | MONTHLY/3",
    )

    @Test fun ordinaryEntriesStaySingle() {
        check(Locale.GERMAN,
            "Zahnarzt Dienstag 10 Uhr" to "Zahnarzt | 2026-12-22 | 10:00",
            "Daily 9 Uhr" to "Daily | 2026-12-16 | 09:00",
            "Alle Kinder abholen 15 Uhr" to "Alle Kinder abholen | 2026-12-16 | 15:00",
            "Tägliche Übung" to "Tägliche Übung | 2026-12-16",
            "Kino am zweiten Dienstag" to "Kino am zweiten | 2026-12-22",
            "Rechnung am letzten Tag des Monats" to "Rechnung am letzten Tag des Monats | 2026-12-16",
            "Fest am 1. Mai" to "Fest | 2027-05-01")
        check(Locale.ENGLISH, "Daily 9am" to "Daily | 2026-12-16 | 09:00", "Call the second dentist tomorrow" to "Call the second dentist | 2026-12-17", "Everyday carry list" to "Everyday carry list | 2026-12-16")
        assertEquals("| 2026-12-22 | 07:00 | WEEKLY/1", read("jeden Dienstag 7 Uhr").trim())
    }

    @Test fun countsPerDayAndHoursAreNoSeriesRules() {
        check(Locale.GERMAN,
            "Jeden Tag 3 mal Zähne putzen" to "3 mal Zähne putzen | 2026-12-16 | DAILY/1",
            "Yoga jeden Montag 10 mal" to "Yoga | 2026-12-21 | WEEKLY/1 | bis 2027-02-22",
            "Yoga jeden Montag 10 mal um 18 Uhr" to "Yoga | 2026-12-21 | 18:00 | WEEKLY/1 | bis 2027-02-22",
            "Yoga jeden Montag insgesamt 10 mal Halle" to "Yoga Halle | 2026-12-21 | WEEKLY/1 | bis 2027-02-22",
            "Tabletten täglich 3 mal am Tag" to "Tabletten 3 mal am Tag | 2026-12-16 | DAILY/1",
            "Müll jeden 15. abends rausstellen" to "Müll abends rausstellen | 2027-01-15 | MONTHLY/1",
            "Stammtisch jeden 1. Spieleabend" to "Stammtisch Spieleabend | 2027-01-01 | MONTHLY/1",
            "Miete monatlich am 3. für 1./2. OG" to "Miete für 1./2. OG | 2027-01-03 | MONTHLY/1",
            "Beitrag monatlich 1. und 2. Mannschaft" to "Beitrag 1. und 2. Mannschaft | 2026-12-16 | MONTHLY/1",
            "Miete jeden 15. und Strom" to "Miete und Strom | 2027-01-15 | MONTHLY/1",
            "Tabletten jede 4. Stunde" to "Tabletten jede 4. Stunde | 2026-12-16",
            "Gießen jedes 2. Mal" to "Gießen jedes 2. Mal | 2026-12-16")
        check(Locale.ENGLISH, "every day 3 times stretching" to "3 times stretching | 2026-12-16 | DAILY/1", "Pills every 4th hour" to "Pills every 4th hour | 2026-12-16",
            "Pills daily 3 times in a day" to "Pills 3 times in a day | 2026-12-16 | DAILY/1")
        listOf("Kegeln jeden 2. Freitagabend", "Gießen jeden 2. Abend", "Miete jeden 1. und 15.", "Miete monatlich am 1. und 15.", "Treffen jeden 1. und 3. Montag", "Treffen am ersten und dritten Montag im Monat", "Sport jeden Freitag bis 17.12.").forEach { assertFalse(it, "MONTHLY" in read(it) || "WEEKLY" in read(it)) }
    }

    @Test fun tasksBecomeRepeatingAndValid() {
        fun task(text: String) = TaskQuickAdd.parse(text, today, Locale.GERMAN, 1)!!.checked()
        assertEquals(CalendarTask(title = "Müll", due = "2026-12-22", repeat = Repeat.WEEKLY, reminderTime = "07:00"), task("Müll jeden Dienstag 7 Uhr"))
        assertEquals(CalendarTask(title = "Miete", due = "2026-12-31", repeat = Repeat.MONTHLY, repeatOn = "FIT31", important = true), task("Miete jeden 31. !"))
        assertEquals("2027-06-30", task("Kurs jeden Dienstag bis 30.6.").until)
        listOf("Training alle 2 Wochen Mo und Do", "Bericht jeden letzten Werktag", "Zähler jedes Quartal", "Steuer jedes Jahr am 29.2.2028", "Laufen täglich 5 mal").forEach { task(it) }
        assertEquals(CalendarTask(title = "Daily", due = "2026-12-16", reminderTime = "09:00"), task("Daily 9 Uhr"))
    }
}
