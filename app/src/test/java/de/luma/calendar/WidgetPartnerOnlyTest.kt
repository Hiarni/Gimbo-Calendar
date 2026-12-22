package de.luma.calendar

import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.data.ShiftStore
import de.luma.calendar.model.ShiftPlan
import de.luma.calendar.model.ShiftType
import de.luma.calendar.widget.CalendarWidgets
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.YearMonth

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class)
class WidgetPartnerOnlyTest {
    private val context get() = ApplicationProvider.getApplicationContext<CalendarApplication>()
    @After fun clear() { ShiftStore(context).write(emptyList()) }

    @Test fun partnerPlanAloneDoesNotOfferShiftOptions() = runBlocking {
        val late = ShiftType("S", "Spät", "S", 0xFFE8743B, "14:00", "22:00")
        ShiftStore(context).write(listOf(ShiftPlan(2, "Anna", listOf(late), listOf("S"), LocalDate.now().toString(), partner = true)))
        assertFalse(CalendarWidgets.load(context, listOf(YearMonth.now())).shifts)
    }
}
