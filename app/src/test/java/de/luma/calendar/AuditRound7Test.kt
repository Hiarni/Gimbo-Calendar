package de.luma.calendar

import de.luma.calendar.model.ShiftPlan
import de.luma.calendar.model.ShiftType
import de.luma.calendar.ui.overviewShifts
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class AuditRound7Test {
    private val early = ShiftType("F", "Früh", "F", 0xFFF2B33D, "06:00", "14:00")
    private val late = ShiftType("S", "Spät", "S", 0xFFE8743B, "14:00", "22:00")

    @Test fun myDayShowsOnlyOwnShifts() {
        val today = LocalDate.of(2026, 3, 2)
        val own = ShiftPlan(1, "Ich", listOf(early), listOf("F"), today.toString())
        val partner = ShiftPlan(2, "Anna", listOf(late), listOf("S"), today.toString(), partner = true)
        assertEquals(listOf(1L), overviewShifts(listOf(own, partner), today).map { it.first.id })
        assertEquals(emptyList<Long>(), overviewShifts(listOf(own.copy(enabled = false), partner), today).map { it.first.id })
    }
}

class SystemLanguageTest {
    @Test fun firstDeviceLanguageTheAppKnowsWins() {
        assertEquals("de", de.luma.calendar.i18n.AppLocale.firstSupported(listOf(java.util.Locale.FRENCH, java.util.Locale.GERMANY)).language)
        assertEquals("fr", de.luma.calendar.i18n.AppLocale.firstSupported(listOf(java.util.Locale.FRENCH)).language)
    }
}

class WidgetMixedTasksTest {
    private fun task(title: String, due: String?) = de.luma.calendar.model.CalendarTask(title = title, due = due)
    @Test fun flippedMonthOnlyShowsTasksDueInIt() {
        val tasks = listOf(task("Dezember", "2026-12-10"), task("Februar", "2027-02-10"), task("Irgendwann", null))
        assertEquals(listOf("Februar"), de.luma.calendar.widget.CalendarWidgets.listTasks(tasks, false, LocalDate.of(2027, 2, 1), LocalDate.of(2027, 3, 1)).map { it.title })
    }
    @Test fun tasksWithoutDateComeLast() {
        val tasks = listOf(task("Irgendwann", null), task("Morgen", "2026-12-23"), task("Überfällig", "2026-12-01"))
        assertEquals(listOf("Überfällig", "Morgen", "Irgendwann"), de.luma.calendar.widget.CalendarWidgets.listTasks(tasks, true, LocalDate.of(2026, 12, 22), LocalDate.of(2027, 3, 22)).map { it.title })
    }
}

class SpringForwardTest {
    @Test fun newEventInTheMissingHourMovesToAValidTime() {
        val zone = java.time.ZoneId.of("Europe/Berlin")
        val event = de.luma.calendar.ui.newEvent(LocalDate.of(2026, 3, 29), 2, zone = zone)
        assertEquals("2026-03-29T03:00", event.start)
        assertEquals("2026-03-29T04:00", event.end)
        event.copy(title = "Termin").checked()
    }
}

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [35], application = android.app.Application::class)
class ShiftLedgerForgetTest {
    @Test fun removedPlanNoLongerBlocksItsSuccessor() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        val at = java.time.Instant.now()
        val ledger = de.luma.calendar.reminders.ReminderLedger
        ledger.mark(context, listOf(ledger.key("shift", 1, at, "2026-12-23"), ledger.key("shift", 12, at, "2026-12-23"), ledger.key("event", 1, at, "x")), now = at)
        ledger.forget(context, "shift", 1)
        assertEquals(setOf("shift|12|2026-12-23", "event|1|x"), ledger.delivered(context).map { it.substringAfter('|') }.toSet())
    }
}

class YearCountTest {
    @Test fun monthTitleCountsLikeTheDays() {
        val zone = java.time.ZoneId.of("Europe/Vienna")
        val events = listOf(
            de.luma.calendar.model.Event(id = 1, title = "Arzt", start = "2027-01-12T09:00", end = "2027-01-12T10:00", zone = zone.id),
            de.luma.calendar.model.Event(id = 2, title = "Neujahr", start = "2027-01-01T00:00", end = "2027-01-02T00:00", allDay = true, category = de.luma.calendar.model.Category.HOLIDAY, zone = zone.id))
        val occurrences = de.luma.calendar.model.EventEngine.occurrences(events, LocalDate.of(2027, 1, 1), LocalDate.of(2027, 2, 1), zone)
        assertEquals(1, de.luma.calendar.ui.monthCount(de.luma.calendar.ui.countedInYear(occurrences), java.time.YearMonth.of(2027, 1), zone))
    }
}

class ListLoadTest {
    @Test fun repeatingSeriesCountAsTheirOccurrences() {
        val one = de.luma.calendar.model.Event(id = 1, title = "A", start = "2027-01-12T09:00", end = "2027-01-12T10:00")
        assertEquals(1 + 365 * 6, de.luma.calendar.ui.listLoad(listOf(one) + List(6) { one.copy(id = it + 2L, repeat = de.luma.calendar.model.Repeat.DAILY) }))
    }
}
