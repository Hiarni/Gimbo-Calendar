package de.luma.calendar

import android.app.Application
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import de.luma.calendar.model.*
import de.luma.calendar.ui.*
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*
import java.time.*
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "de-rDE")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ShiftPayTest {
    @get:Rule val compose = createComposeRule()
    private val berlin = ZoneId.of("Europe/Berlin")
    private val saturday = LocalDate.parse("2026-03-14")
    private val night = ShiftType("N", "Nacht", "N", 0xFF6A6FD8, "22:00", "06:00")
    private val free = ShiftType("X", "Frei", "–", 0xFF4CAF50, off = true)
    private val pay = ShiftPay(wage = 2000, night = 2500, sunday = 5000, holiday = 10000)
    private fun plan(pay: ShiftPay) = ShiftPlan(1, "Plan", listOf(night, free), listOf("N", "X", "X", "X", "X", "X", "X"), saturday.toString(), pay = pay).checked()
    private fun export(pay: ShiftPay, holidays: Map<LocalDate, String> = mapOf(saturday.plusDays(1) to "Ostern")) = ShiftExports.build(plan(pay), saturday, saturday, holidays, berlin)
    private fun csv(export: ShiftExport) = ShiftExports.csv(export, ShiftExportLabels(), Locale.GERMANY).replace('\u00A0', ' ').split("\r\n")
    private fun click(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).performSemanticsAction(SemanticsActions.OnClick) { it() }

    private fun ShiftPay.payout(total: Int, minutes: ShiftMinutes) = settle(listOf(ShiftSlice(total, minutes, wage)), 0)

    @Test fun nightAddsUpAndOnlyTheHigherOfSundayAndHolidayCounts() {
        val period = export(pay).period
        assertEquals(ShiftMinutes(480, 480, 360, 360, 360), period.days.single().minutes)
        fun payout(value: ShiftPay) = value.payout(period.total, period.days.single().minutes)
        val holidayWins = payout(pay)!!
        assertEquals(16000L, holidayWins.base); assertEquals(listOf(4000L, 0L, 12000L), holidayWins.extras.map { it.value }); assertEquals(32000L, holidayWins.total)
        assertEquals(listOf(4000L, 18000L, 0L), payout(pay.copy(sunday = 15000))!!.extras.map { it.value })
        assertEquals(listOf(12000L), payout(pay.copy(night = 0, sunday = 0))!!.extras.map { it.value })
        val hours = payout(pay.copy(wage = 0))!!
        assertNull(hours.base); assertEquals(listOf(120L, 0L, 360L), hours.extras.map { it.value })
        assertNull(payout(ShiftPay()))
        assertEquals(1333L, ShiftPay(wage = 4000, night = 3333).payout(60, ShiftMinutes(60, 60))!!.extras.single().value)
    }

    @Test fun theNightWindowIsAdjustableAndHandlesBothSidesOfMidnight() {
        fun minutes(from: String, to: String, start: String = "22:00", end: String = "06:00") =
            ShiftWork.minutes(ShiftDay(saturday, night.copy(start = start, end = end), 0, null, false), emptySet(), berlin, ShiftPay(nightFrom = from, nightTo = to)).night
        assertEquals(480, minutes("20:00", "06:00")); assertEquals(360, minutes("23:00", "05:00")); assertEquals(240, minutes("00:00", "04:00"))
        assertEquals(120, minutes("20:00", "06:00", "14:00", "22:00")); assertEquals(60, minutes("22:00", "06:00", "05:00", "13:00"))
        assertEquals(480, minutes("22:00", "06:00", "07:00", "07:00")); assertEquals(1439, minutes("06:00", "05:59", "07:00", "07:00"))
        assertThrows(IllegalArgumentException::class.java) { ShiftPay(nightFrom = "06:00", nightTo = "06:00").checked() }
        assertThrows(IllegalArgumentException::class.java) { ShiftPay(night = -1).checked() }
    }

    @Test fun exportsCarryAmountsOnlyWhenWanted() {
        val lines = csv(export(pay))
        assertTrue(lines.toString(), lines.containsAll(listOf("Grundlohn (EUR);160,00", "Nachtzuschlag 25 % (EUR);40,00", "Feiertagszuschlag 100 % (EUR);120,00", "Brutto gesamt (EUR);320,00")))
        assertTrue(csv(export(pay.copy(wage = 0, night = 1250))).containsAll(listOf("Nachtzuschlag 12,5 % (Std.);1,00", "Zuschläge gesamt (Std.);7,00")))
        assertTrue(csv(export(pay.withoutAmounts())).none { "zuschlag" in it || "EUR" in it })
        assertTrue(csv(export(ShiftPay())).none { "zuschlag" in it })
    }

    @Test fun plansKeepTheirPayAndOlderPlansStartWithoutIt() {
        val plan = plan(pay.copy(nightFrom = "20:00"))
        assertEquals(listOf(plan), ShiftCodec.read(JSONArray(ShiftCodec.json(listOf(plan)).toString())))
        assertFalse(ShiftCodec.json(plan(ShiftPay())).has("pay")); assertEquals(ShiftPay(), ShiftCodec.read(ShiftCodec.json(plan).apply { remove("pay") }).pay)
    }

    @Test fun amountsAreReadWithCommaAndPoint() {
        assertEquals(1850, hundredths("18,5", 6)); assertEquals(1999, hundredths("19.99", 6)); assertEquals(0, hundredths("", 3)); assertEquals(3333, hundredths("33,33", 3))
        assertEquals(0, hundredths(",", 3)); assertNull(hundredths("1,234", 3)); assertNull(hundredths("1000", 3)); assertNull(hundredths("-1", 3)); assertNull(hundredths("a", 3))
        assertEquals("EUR", payCurrency("AT").currencyCode); assertEquals("CHF", payCurrency("CH").currencyCode); assertEquals("EUR", payCurrency("").currencyCode)
    }
    @Test fun currenciesStartWithTheUsualOnesAndHoldNoOldOrDoubleOnes() {
        val codes = currencies(Locale.GERMANY).map { it.currencyCode }
        assertEquals(listOf("EUR", "CHF", "USD", "GBP"), codes.take(4)); assertEquals(codes.distinct(), codes); assertTrue(codes.containsAll(listOf("PLN", "CZK", "TRY", "SEK"))); assertTrue(codes.none { it in setOf("DEM", "ATS", "XXX", "XAU") })
    }

    @Test fun theEditorTakesRatesAndWage() {
        var saved: ShiftPlan? = null
        compose.setContent { ShiftPlanEditor(ShiftDraft(plan(ShiftPay())), CalendarState(), emptyMap(), { saved = it }) {} }
        compose.onNodeWithTag("shift-editor").performScrollToNode(hasTestTag("shift-row-pay")); click("shift-row-pay"); compose.waitForIdle()
        click("shift-setup-extras"); compose.waitForIdle()
        compose.onNodeWithTag("shift-pay-night").performTextReplacement("25"); compose.onNodeWithTag("shift-pay-wage").performTextReplacement("18,50")
        compose.onNodeWithTag("shift-pay-wage").performTextReplacement("18,505"); click("shift-setup-save"); compose.waitForIdle(); click("shift-save"); compose.waitForIdle()
        assertEquals(ShiftPay(settled = listOf("net"), wage = 1850, night = 2500), saved!!.pay)
    }
}
