package de.luma.calendar

import android.app.Application
import android.content.Context
import android.view.View
import android.widget.FrameLayout
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.model.*
import de.luma.calendar.widget.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.YearMonth

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "de-rDE-xhdpi")
class AuditRound12WidgetTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val today = LocalDate.now()

    @Test fun aPassedCountdownOpensItsSettingsOnTap() {
        val options = WidgetSettings(countdownTitle = "Urlaub", countdownDate = today.minusDays(3).toString())
        val root = CalendarWidgets.renderCountdown(context, 80, AppSettings(), emptyList(), emptyList(), options, 200 to 200, today).apply(context, FrameLayout(context))
        assertTrue(root.findViewById<View>(R.id.widget_root).performClick())
        assertEquals(WidgetConfigurationActivity::class.java.name, Shadows.shadowOf(context as Application).nextStartedActivity.component?.className)
    }

    @Test fun beforeAndroid12TheCountdownTitleOpensItsSettingsEvenForAFutureTarget() {
        val options = WidgetSettings(countdownTitle = "Urlaub", countdownDate = today.plusDays(30).toString())
        fun render(sdk: Int) = CalendarWidgets.renderCountdown(context, 83, AppSettings(), emptyList(), emptyList(), options, 200 to 200, today, sdk).apply(context, FrameLayout(context))
        val shadow = Shadows.shadowOf(context as Application)
        assertTrue(render(29).findViewById<View>(R.id.countdown_title).performClick())
        assertEquals(WidgetConfigurationActivity::class.java.name, shadow.nextStartedActivity.component?.className)
        assertTrue(render(29).findViewById<View>(R.id.widget_root).performClick())
        assertEquals(MainActivity::class.java.name, shadow.nextStartedActivity.component?.className)
        assertFalse(render(31).findViewById<View>(R.id.countdown_title).hasOnClickListeners())
    }

    @Test fun beforeAndroid12TheHeaderAndItsGearCannotBeHidden() {
        val options = WidgetSettings(header = false, configure = false)
        fun render(sdk: Int) = CalendarWidgets.render(context, 81, true, AppSettings(), emptyList(), UserCalendar.defaults(), emptyList(), emptyList(), false,
            options = options, size = 320 to 350, shown = YearMonth.from(today), week = today, sdk = sdk).apply(context, FrameLayout(context))
        render(29).let { assertEquals(View.VISIBLE, it.findViewById<View>(R.id.widget_header).visibility); assertEquals(View.VISIBLE, it.findViewById<View>(R.id.widget_configure).visibility) }
        render(31).let { assertEquals(View.GONE, it.findViewById<View>(R.id.widget_header).visibility) }
    }

    @Test fun aTinyWidgetBeforeAndroid12KeepsItsRowInsteadOfTheHeader() {
        val view = CalendarWidgets.render(context, 82, false, AppSettings(), emptyList(), UserCalendar.defaults(), emptyList(), emptyList(), false,
            options = WidgetSettings(), size = 250 to 70, shown = YearMonth.from(today), week = today, sdk = 29).apply(context, FrameLayout(context))
        assertEquals(View.GONE, view.findViewById<View>(R.id.widget_header).visibility)
        assertTrue(view.findViewById<View>(R.id.widget_root).performClick())
        assertEquals(WidgetConfigurationActivity::class.java.name, Shadows.shadowOf(context as Application).nextStartedActivity.component?.className)
    }
}
