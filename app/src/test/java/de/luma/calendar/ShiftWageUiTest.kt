package de.luma.calendar

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import de.luma.calendar.data.*
import de.luma.calendar.model.*
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*
import de.luma.calendar.i18n.LocalizedText
import java.time.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class, qualifiers = "de-rAT-w411dp-h891dp")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ShiftWageUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val model get() = ViewModelProvider(compose.activity)[CalendarViewModel::class.java]
    private val state get() = model.state.value
    private val db get() = CalendarDatabase.get(compose.activity)
    private val today = LocalDate.now()
    private fun await(block: () -> Boolean) { compose.waitUntil(10000) { Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); compose.waitForIdle(); block() } }
    private fun settled(block: () -> Boolean) = await { !state.busy && block() }
    private fun shown(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun click(tag: String) { await { shown(tag) }; compose.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick) { it() }; compose.waitForIdle() }
    private fun back() { compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle() }
    private fun undo() { await { compose.onAllNodesWithText("Rückgängig").fetchSemanticsNodes().isNotEmpty() }; compose.onNodeWithText("Rückgängig").performClick(); compose.waitForIdle(); settled { model.undo.value == null } }
    @Before fun ready() { await { !state.loading && state.holidaysLoaded && !state.sourcesLoading } }
    @After fun cleanup() {
        await { !state.busy }
        (compose.activity.application as CalendarApplication).scope.cancel()
        runBlocking { db.notes().all().forEach { db.notes().delete(it.id) }; db.tasks().all().forEach { db.tasks().delete(it.id) }; db.events().all().forEach { db.events().delete(it.id) }; db.categories().all().forEach { db.categories().delete(it.id) }; db.trash().clear() }
        ShiftStore(compose.activity).write(emptyList()); ShiftStore.templates(compose.activity).write(emptyList()); SettingsStore(compose.activity).write(AppSettings())
    }
    private fun event(event: Event): Event { val id = runBlocking { db.events().insert(event) }; settled { state.events.any { it.id == id } }; return state.events.single { it.id == id } }
    private val early = ShiftType("F", "Früh", "F", 0xFFF2B33D, "06:00", "14:00", pause = 30)
    private val free = ShiftType("X", "Frei", "–", 0xFF4CAF50, off = true)
    private fun plan(id: Long, name: String) = ShiftPlan(id, name, listOf(early, free), listOf("F"), today.minusDays(40).toString(), target = 9600, pay = ShiftPay(wage = 2000))
    private fun plans(vararg plans: ShiftPlan) { plans.forEach { model.saveShiftPlan(it, new = true); settled { state.shifts.any { stored -> stored.name == it.name } } } }
    private fun more(tag: String, entry: String) { click(tag); click(entry) }

    private fun open(plan: ShiftPlan) { plans(plan); model.settings(state.settings.copy(shiftNav = true)); click("nav-shifts") }
    private fun reach(tag: String, list: String = "shift-editor") { compose.onNodeWithTag(list).performScrollToNode(hasTestTag(tag)) }
    private fun type(tag: String, text: String) { await { shown(tag) }; compose.onNodeWithTag(tag).performScrollTo().performTextReplacement(text); compose.waitForIdle() }
    private fun texts(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString(" ") { it.text }
    private fun cents(text: String) = text.filter { it.isDigit() }.toLong()
    private val pay get() = state.shifts.single().pay
    private val month = YearMonth.from(today)
    private fun slip() = de.luma.calendar.model.ShiftWork.month(state.shifts.single().landed(PayLand.AT), month, emptySet()).slip!!
    private fun account(value: ShiftPay = ShiftPay(wage = 2000)) { open(plan(1, "Werk").copy(pay = value)); click("shift-hours-1"); await { shown("shift-net") } }
    private fun overview() { click("shift-span-OVERVIEW"); await { shown("shift-net") } }
    private fun fromAccount(tag: String) { val first = tag in setOf("shift-entry-add", "shift-check-open", "shift-whatif-open"); click(if (first) "shift-span-OVERVIEW" else "shift-span-PAY"); var tries = 0; while (runCatching { reach(tag, if (first) "shift-overview" else "shift-pay") }.isFailure && tries++ < 200) { Thread.sleep(50); Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); compose.waitForIdle() }; click(tag) }

    @Test fun theAccountShowsTheNetPayOfTheDevicesCountryAndExplainsIt() {
        account(); assertEquals(slip().net, cents(texts("shift-net"))); compose.onNodeWithTag("shift-gross").assertTextContains("Österreich", substring = true)
        fromAccount("shift-cut-TAX"); await { shown("shift-details") }; compose.onNodeWithText("Verkehrsabsetzbetrag").assertExists(); compose.onNodeWithText("Zu versteuern").assertExists()
        click("shift-details-setup"); await { shown("shift-setup") }; compose.onNodeWithText("Automatisch (Österreich)").assertExists()
    }
    @Test fun theDetailsForTheNetPayAreSavedWithoutTouchingTheShifts() {
        open(plan(1, "Werk").withRecord(today, ShiftRecord("06:00", "15:00", 30))); click("shift-hours-1"); await { shown("shift-net") }; val before = cents(texts("shift-net"))
        click("shift-account-menu"); click("shift-setup-open"); await { shown("shift-net-km") }; type("shift-net-km", "25"); compose.onNodeWithTag("shift-net-kids-more").performScrollTo(); click("shift-net-kids-more"); compose.onNodeWithTag("shift-net-kids").assertTextEquals("1"); click("shift-net-bonus-50")
        click("shift-setup-save"); settled { pay.tax.km == 25 }; assertEquals(PayTax(kids = 1, km = 25, bonus = 50), pay.tax); assertTrue("net" in pay.settled); assertEquals(1, state.shifts.single().records.size)
        await { shown("shift-net") }; assertTrue(cents(texts("shift-net")) > before)
    }
    @Test fun aHalfFilledSetupIsNotLostWithoutAsking() {
        account(); click("shift-account-menu"); click("shift-setup-open"); await { shown("shift-net-km") }; type("shift-net-km", "30"); compose.activityRule.scenario.recreate(); await { !state.loading && shown("shift-net-km") }; compose.onNodeWithTag("shift-net-km").assertTextContains("30")
        back(); compose.onNodeWithText("Verwerfen").performClick(); await { shown("shift-net") }; assertEquals(0, pay.tax.km)
    }
    @Test fun theHoursAlwaysBelongToTheShownMonth() {
        val seen = ArrayList<Pair<YearMonth, YearMonth>>(); var at by androidx.compose.runtime.mutableStateOf(YearMonth.from(today)); val plan = plan(1, "Werk")
        compose.activityRule.scenario.onActivity { activity -> activity.setContentView(androidx.compose.ui.platform.ComposeView(activity).apply { setContent { val shown = at; seen += shown to de.luma.calendar.ui.rememberShiftHours(plan, shown, emptySet()).month } }) }
        repeat(4) { compose.waitForIdle(); at = at.plusMonths(if (it == 2) -2 else 1) }; compose.waitForIdle(); assertTrue(seen.size > 4); seen.forEach { assertEquals(it.first, it.second) }
    }
    @Test fun openQuestionsAreAnsweredOnce() {
        account(); reach("shift-question-BONUS", "shift-overview"); click("shift-question-BONUS"); await { shown("shift-ask-bonus-no") }; click("shift-ask-bonus-no"); click("shift-ask-net"); await { !shown("shift-setup-questions") }
        click("shift-setup-save"); settled { "bonus" in pay.settled }; await { shown("shift-net") }; assertFalse(shown("shift-pay-questions"))
    }
    @Test fun theChristmasBonusIsAddedChangedAndEnded() {
        account(); val before = cents(texts("shift-net")); fromAccount("shift-entry-add"); await { shown("shift-entry") }; compose.onNodeWithText("Leer: ein Monatslohn", substring = true).assertExists()
        while (texts("shift-entry-month") != month.format(java.time.format.DateTimeFormatter.ofPattern("LLLL yyyy", java.util.Locale.forLanguageTag("de-AT")))) click(if (month.monthValue > 11) "shift-entry-later" else "shift-entry-earlier")
        reach2("shift-entry-net"); val added = state.shifts.single().let { it.copy(pay = it.pay.copy(items = listOf(PayItem(1, PayKind.CHRISTMAS, month.toString(), every = PayEvery.YEAR)))) }.landed(PayLand.AT).let { de.luma.calendar.model.ShiftWork.month(it, month, emptySet()).slip!!.net } - before
        await { cents(texts2("shift-entry-net")) == added }; click("shift-entry-save"); settled { pay.items.size == 1 }
        assertEquals(PayItem(1, PayKind.CHRISTMAS, month.toString(), every = PayEvery.YEAR), pay.items.single()); await { shown("shift-net") && cents(texts("shift-net")) == before + added }
        fromAccount("shift-entry-1"); type("shift-entry-amount", "1000"); click("shift-entry-save"); settled { pay.items.single().amount == 100_000 }
        click("shift-span-YEAR"); await { shown("shift-year-total") }; compose.onNodeWithTag("shift-year").performScrollToNode(hasTestTag("shift-year-parts")); compose.onNodeWithText("Weihnachtsgeld").assertExists(); click("shift-span-OVERVIEW")
        fromAccount("shift-entry-1"); await { shown("shift-entry-delete") }; click("shift-entry-delete"); settled { pay.items.isEmpty() }
    }
    @Test fun aMonthlyEntryChangesFromAMonthOnAndKeepsThePast() {
        account(ShiftPay(wage = 2000, items = listOf(PayItem(4, PayKind.COUNCIL, month.minusMonths(1).toString(), 900, PayEvery.MONTH))))
        fromAccount("shift-rest-4"); type("shift-entry-amount", "12"); compose.onNodeWithText("Gilt ab diesem Monat. Frühere Monate bleiben, wie sie sind.").assertExists(); click("shift-entry-save"); settled { pay.items.size == 2 }
        assertEquals(listOf(PayItem(4, PayKind.COUNCIL, month.minusMonths(1).toString(), 900, PayEvery.MONTH, until = month.minusMonths(1).toString()), PayItem(5, PayKind.COUNCIL, month.toString(), 1200, PayEvery.MONTH)), pay.items)
        fromAccount("shift-rest-5"); await { shown("shift-entry-delete") }; assertFalse(shown("shift-entry-stop"))
    }
    @Test fun thePayslipIsComparedAndAConstantDifferenceIsKept() {
        account(); val slip = slip(); fromAccount("shift-check-open"); await { shown("shift-check") }; fun money(value: Long) = "${value / 100},${(value % 100).toString().padStart(2, '0')}"
        type("shift-check-gross", money(slip.gross)); type("shift-check-social", money(slip.social)); type("shift-check-tax", money(slip.tax)); type("shift-check-net", money(slip.net)); await { compose.onAllNodesWithText("Alles passt").fetchSemanticsNodes().isNotEmpty() }
        type("shift-check-net", money(slip.net - 850)); await { shown("shift-check-keep") }; compose.onNodeWithTag("shift-check-keep").performScrollTo(); click("shift-check-keep"); settled { pay.items.size == 1 }
        assertEquals(PayItem(1, PayKind.OTHER, month.toString(), 850, PayEvery.MONTH, name = "Ausgleich"), pay.items.single()); assertEquals((slip.net - 850).toInt(), pay.slips.getValue(month.toString()).net)
        await { compose.onAllNodesWithText("Alles passt").fetchSemanticsNodes().isNotEmpty() }; back(); await { shown("shift-net") }; assertEquals(slip.net - 850, cents(texts("shift-net")))
    }
    private fun amount(value: Long) = "${value / 100},${(value % 100).toString().padStart(2, '0')}"
    @Test fun theDetailsAreChangedFromTheCheckWithoutLosingTheTypedValues() {
        account(ShiftPay(wage = 2000, flipped = listOf("2020-01"))); val slip = slip(); fromAccount("shift-check-open"); type("shift-check-gross", amount(slip.gross)); type("shift-check-tax", amount(slip.tax + 5_000))
        await { shown("shift-check-setup") }; compose.onNodeWithTag("shift-check-setup").performScrollTo(); click("shift-check-setup"); await { shown("shift-net-km") }; settled { pay.slips.size == 1 }
        type("shift-net-km", "20"); click("shift-setup-save"); settled { pay.tax.km == 20 }; await { shown("shift-check-gross") }; compose.onNodeWithTag("shift-check-gross").assertTextContains(amount(slip.gross).removeSuffix(",00"))
        assertEquals(PaySheet(gross = slip.gross.toInt(), tax = (slip.tax + 5_000).toInt()), pay.slips.getValue(month.toString())); assertEquals(listOf("2020-01"), pay.flipped)
        back(); await { shown("shift-net") }
    }
    @Test fun leavingTheSetupUnchangedAfterACheckDoesNotAsk() {
        account(); val slip = slip(); fromAccount("shift-check-open"); type("shift-check-gross", amount(slip.gross)); type("shift-check-tax", amount(slip.tax + 5_000)); await { shown("shift-check-setup") }
        compose.onNodeWithTag("shift-check-setup").performScrollTo(); click("shift-check-setup"); settled { pay.slips.size == 1 && shown("shift-setup") }; back(); await { shown("shift-check") }
    }
    @Test fun aZeroOnThePayslipIsADifference() {
        account(); val slip = slip(); assertTrue(slip.social > 0); fromAccount("shift-check-open"); type("shift-check-social", "0"); await { shown("shift-difference") }; assertTrue(compose.onAllNodesWithText("Alles passt").fetchSemanticsNodes().isEmpty())
        click("shift-check-save"); settled { pay.slips.getValue(month.toString()).social == 0 }; fromAccount("shift-check-open"); await { shown("shift-check-social") }; compose.onNodeWithTag("shift-check-social").assertTextContains("0"); type("shift-check-social", ""); await { !shown("shift-difference") }
    }
    @Test fun onlyFilledInValuesLeadToACause() {
        val worked = plan(1, "Werk").copy(cycle = listOf("X"), pay = ShiftPay(wage = 2000, tax = PayTax(PayLand.AT))).let { it.copy(overrides = mapOf(today.toString() to "F"), records = mapOf(today.toString() to ShiftRecord("06:00", "14:00", 30))) }
        val hours = de.luma.calendar.model.ShiftWork.month(worked, month, emptySet()); val slip = hours.slip!!
        fun causes(sheet: PaySheet) = de.luma.calendar.ui.PayCheck.causes(hours, slip, sheet)
        assertEquals(emptyList<Any>(), causes(PaySheet(net = (slip.net - 5_000).toInt()))); assertEquals(emptyList<Any>(), causes(PaySheet(tax = 9_000)))
        assertEquals(listOf(de.luma.calendar.ui.PayCause.Shift(today, -450)), causes(PaySheet(minutes = hours.total - 450))); assertEquals(emptyList<Any>(), causes(PaySheet(minutes = hours.total + 450)))
        val spent = worked.copy(pay = worked.pay.copy(items = listOf(PayItem(1, PayKind.EXPENSES, month.toString(), 12_000)))); val other = de.luma.calendar.model.ShiftWork.month(spent, month, emptySet())
        assertEquals(emptyList<Any>(), de.luma.calendar.ui.PayCheck.causes(other, other.slip!!, PaySheet(gross = (other.slip!!.gross - 12_000).toInt())))
    }
    @Test fun choosingTheSameOvertimeRuleAgainKeepsSwitchedMonths() {
        account(ShiftPay(wage = 2000, flipped = listOf(month.minusMonths(1).toString()))); click("shift-account-menu"); click("shift-setup-open"); await { shown("shift-setup-leave") }; compose.onNodeWithTag("shift-setup-leave").performScrollTo()
        if (!shown("shift-pay-paid")) compose.onNode(hasClickAction() and hasAnyDescendant(hasText("Überstunden, Urlaub, Krankheit")) or hasText("Überstunden, Urlaub, Krankheit") and hasClickAction()).performClick(); await { shown("shift-pay-paid") }
        click("shift-pay-paid"); click("shift-setup-save"); settled { "net" in pay.settled }; assertEquals(listOf(month.minusMonths(1).toString()), pay.flipped)
    }
    @Test fun aSplitSeriesNeitherDoublesNorSkipsMonths() {
        val first = month.minusMonths(1).toString(); account(ShiftPay(wage = 2000, items = listOf(PayItem(4, PayKind.COUNCIL, first, 900, PayEvery.MONTH))))
        fromAccount("shift-rest-4"); assertFalse(shown("shift-entry-later")); click("shift-entry-YEAR"); compose.onNodeWithTag("shift-entry-earlier").assertIsNotEnabled(); click("shift-entry-later"); click("shift-entry-later"); compose.onNodeWithTag("shift-entry-earlier").assertIsEnabled(); click("shift-entry-MONTH"); assertFalse(shown("shift-entry-later")); type("shift-entry-amount", "10")
        click("shift-entry-save"); settled { pay.items.size == 2 }; (-1L..3L).forEach { step -> assertEquals(1, pay.items.count { it.at(month.plusMonths(step)) }) }
    }
    private fun series(vararg items: PayItem) = account(ShiftPay(wage = 2000, items = items.toList()))
    private fun council(id: Int, from: Long, amount: Int = 900, until: Long? = null, skip: List<Long> = emptyList()) = PayItem(id, PayKind.COUNCIL, month.plusMonths(from).toString(), amount, PayEvery.MONTH, until = until?.let { month.plusMonths(it).toString() }, skip = skip.map { month.plusMonths(it).toString() })
    private fun once(id: Int, at: Long, amount: Int = 300, of: Int = 4) = PayItem(id, PayKind.COUNCIL, month.plusMonths(at).toString(), amount, of = of)
    private fun amounts(steps: LongRange) = steps.map { step -> pay.items.filter { it.at(month.plusMonths(step)) }.map { it.amount } }
    @Test fun anExceptionForOneMonthLeavesTheSeriesRunning() {
        series(council(4, -1)); fromAccount("shift-rest-4"); click("shift-entry-ONCE"); assertFalse(shown("shift-entry-later")); type("shift-entry-amount", "3"); compose.onNodeWithText("Nur dieser Monat wird anders.", substring = true).assertExists(); click("shift-entry-save"); settled { pay.items.size == 2 }
        assertEquals(listOf(900, 300, 900, 900).map(::listOf), amounts(-1L..2L)); assertEquals(pay, de.luma.calendar.model.ShiftCodec.let { codec -> codec.read(org.json.JSONArray(codec.json(state.shifts).toString())).single().pay })
    }
    @Test fun anExceptionInTheFirstMonthKeepsTheRest() {
        series(council(4, 0)); fromAccount("shift-rest-4"); click("shift-entry-ONCE"); type("shift-entry-amount", "3"); click("shift-entry-save"); settled { pay.items.size == 2 }; assertEquals(listOf(300, 900, 900).map(::listOf), amounts(0L..2L))
    }
    @Test fun aChangeReachesTheMonthsAfterAnException() {
        series(council(4, -1, skip = listOf(3)), once(5, 3)); fromAccount("shift-rest-4"); type("shift-entry-amount", "10"); click("shift-entry-save"); settled { pay.items.size == 3 }; assertEquals(listOf(900, 1000, 1000, 1000, 300, 1000).map(::listOf), amounts(-1L..4L))
    }
    @Test fun aMissingHolidayListIsMentionedNextToThePay() {
        account(ShiftPay(wage = 2000, holiday = 10000)); await { shown("shift-holiday-gap") }
        click("shift-span-PAY"); await { shown("shift-holiday-gap") }; click("shift-span-YEAR"); await { shown("shift-year-total") && shown("shift-holiday-gap") }; click("shift-account-menu"); click("shift-setup-open"); await { shown("shift-setup") && shown("shift-holiday-gap") }
    }
    @Test fun everyPageThatComparesPayMentionsMissingHolidays() {
        open(plan(1, "Werk").copy(pay = ShiftPay(wage = 2000, holiday = 10000))); await { shown("shift-balance-1") && shown("shift-holiday-gap") }
        click("shift-hours-1"); await { shown("shift-net") }; click("shift-span-HOURS"); await { shown("shift-hours") && shown("shift-holiday-gap") }
        fromAccount("shift-check-open"); await { shown("shift-check") && shown("shift-holiday-gap") }; back()
        fromAccount("shift-whatif-open"); await { shown("shift-whatif") && shown("shift-holiday-gap") }
    }
    @Test fun changingThePayMentionsPastMonths() {
        account(); click("shift-account-menu"); click("shift-setup-open"); await { shown("shift-pay-wage") }; assertFalse(shown("shift-past")); assertFalse(shown("shift-holiday-gap"))
        type("shift-pay-wage", "25"); await { shown("shift-past") }
    }
    @Test fun aMonthOutsideThePlanShowsNoZeroPay() {
        account(); click("shift-span-PAY"); await { shown("shift-pay-card") || shown("shift-net") || shown("shift-slip-card") }
        repeat(3) { compose.onNodeWithContentDescription("Vorheriger Zeitraum").performClick(); compose.waitForIdle() }
        await { compose.onAllNodesWithText("In diesem Zeitraum läuft der Schichtplan nicht.").fetchSemanticsNodes().isNotEmpty() }; assertFalse(shown("shift-pay-card"))
    }
    @Test fun anExceptionBehindTheEndBecomesItsOwnOpenSeries() {
        series(council(4, -3, until = -1, skip = listOf(-1)), once(5, 0)); fromAccount("shift-rest-5"); click("shift-entry-MONTH"); compose.onNodeWithText("Endet mit", substring = true).assertDoesNotExist(); compose.onNodeWithTag("shift-entry-later").assertIsEnabled()
        click("shift-entry-save"); settled { pay.items.none { it.every == PayEvery.ONCE } }; assertEquals(listOf(listOf(900), listOf(900), emptyList(), listOf(300), listOf(300), listOf(300)), amounts(-3L..2L))
    }
    @Test fun anExceptionBeforeTheSplitStartsBehindIt() {
        series(council(4, -3, until = 0), council(6, 1, 700, skip = listOf(1)), once(5, 0, of = 6)); fromAccount("shift-rest-5"); click("shift-entry-MONTH"); compose.onNodeWithTag("shift-entry-earlier").assertIsNotEnabled()
        click("shift-entry-save"); settled { pay.items.none { it.every == PayEvery.ONCE } }; assertEquals(listOf(900, 900, 900, 900, 300, 300, 300).map(::listOf), amounts(-3L..3L))
    }
    @Test fun aYearlyExceptionBeforeTheSplitWaitsAYear() {
        series(council(4, -12, until = 0).copy(every = PayEvery.YEAR), council(6, 12, 700, skip = listOf(12)).copy(every = PayEvery.YEAR), once(5, 0, of = 6)); fromAccount("shift-rest-5"); click("shift-entry-YEAR"); compose.onNodeWithTag("shift-entry-earlier").assertIsEnabled()
        click("shift-entry-save"); settled { pay.items.none { it.every == PayEvery.ONCE } }; assertEquals(listOf(900, 900, 300, 300).map(::listOf), listOf(-12L, 0L, 12L, 24L).flatMap { amounts(it..it) })
    }
    @Test fun endingAndDeletingASeriesIncludesItsExceptions() {
        series(council(4, -2, skip = listOf(-1, 3)), once(5, 3), once(6, -1)); fromAccount("shift-rest-4"); await { shown("shift-entry-stop") }; click("shift-entry-stop"); settled { pay.items.size == 2 }; assertEquals(listOf(listOf(900), listOf(300)) + List(5) { emptyList() }, amounts(-2L..4L))
    }
    @Test fun deletingASeriesRemovesItsExceptions() {
        series(council(4, -2, skip = listOf(-1, 3)), once(5, 3), once(6, -1)); fromAccount("shift-rest-4"); await { shown("shift-entry-delete") }; click("shift-entry-delete"); await { shown("ask-text") }; click("delete-confirm"); settled { pay.items.isEmpty() }
    }
    @Test fun deletingOneSeriesLeavesTheOthersAlone() {
        series(council(4, -1, skip = listOf(1)), council(5, -1, 500, skip = listOf(1)), once(6, 1), once(7, 1, 200, 5), once(8, 1, 100, 0)); fromAccount("shift-rest-4"); await { shown("shift-entry-delete") }; click("shift-entry-delete"); await { shown("ask-text") }; click("delete-confirm"); settled { pay.items.size == 3 }; assertEquals(listOf(5, 7, 8), pay.items.map { it.id }.sorted())
    }
    @Test fun anExceptionFollowsTheChangedPartOfItsSeries() {
        series(council(4, -2, skip = listOf(-1, 2)), once(5, -1), once(6, 2)); fromAccount("shift-rest-4"); type("shift-entry-amount", "10"); click("shift-entry-save"); settled { pay.items.size == 4 }
        val next = pay.items.single { it.amount == 1000 }.id; assertEquals(mapOf(5 to 4, 6 to next), pay.items.filter { it.of > 0 }.associate { it.id to it.of })
    }
    @Test fun aLimitedSeriesStaysLimitedOnADetour() {
        series(council(4, 0, until = 2)); fromAccount("shift-rest-4"); click("shift-entry-YEAR"); repeat(3) { click("shift-entry-later") }; click("shift-entry-MONTH"); assertEquals(month.format(java.time.format.DateTimeFormatter.ofPattern("LLLL yyyy", java.util.Locale.forLanguageTag("de-AT"))), texts("shift-entry-month"))
        type("shift-entry-amount", "10"); click("shift-entry-save"); settled { pay.items.single().amount == 1000 }; assertEquals(month.plusMonths(2).toString(), pay.items.single().until)
    }
    @Test fun aSecondDifferenceIsKeptToo() {
        account(ShiftPay(wage = 2000, tax = PayTax(PayLand.AT), items = listOf(PayItem(1, PayKind.OTHER, month.toString(), 2_000, PayEvery.MONTH, name = "Ausgleich")))); val slip = slip(); fromAccount("shift-check-open"); type("shift-check-gross", amount(slip.gross)); type("shift-check-social", amount(slip.social)); type("shift-check-tax", amount(slip.tax)); type("shift-check-net", amount(slip.net - 2_000)); await { shown("shift-check-keep") }
        compose.onNodeWithTag("shift-check-keep").performScrollTo(); click("shift-check-keep"); settled { pay.items.size == 2 }
    }
    @Test fun anExceptionCanReplaceTheSeries() {
        series(council(4, -1, skip = listOf(0)), once(5, 0)); fromAccount("shift-rest-5"); click("shift-entry-MONTH"); click("shift-entry-save"); settled { pay.items.single { it.id == 5 }.every == PayEvery.MONTH }; assertEquals(listOf(900, 300, 300, 300).map(::listOf), amounts(-1L..2L))
    }
    @Test fun aReplacedSeriesKeepsItsLaterExceptions() {
        series(council(4, -1, skip = listOf(0, 2)), once(5, 0), once(6, 2, 400)); fromAccount("shift-rest-5"); click("shift-entry-MONTH"); click("shift-entry-save"); settled { pay.items.single { it.id == 5 }.every == PayEvery.MONTH }
        assertEquals(listOf(900, 300, 300, 400, 300).map(::listOf), amounts(-1L..3L)); assertTrue(pay.items.single { it.id == 6 }.exception(pay.items.single { it.id == 5 }))
    }
    @Test fun aReplacedSeriesEndsWhereTheNewOneStarts() {
        series(council(4, -3, skip = listOf(0)), once(5, 0)); fromAccount("shift-rest-5"); click("shift-entry-MONTH"); repeat(2) { click("shift-entry-earlier") }; click("shift-entry-save"); settled { pay.items.single { it.id == 5 }.every == PayEvery.MONTH }
        assertEquals(listOf(900, 300, 300, 300, 300).map(::listOf), amounts(-3L..1L))
    }
    @Test fun aReplacedSeriesRunsOnUntilALaterStart() {
        series(council(4, -1, skip = listOf(0)), once(5, 0)); fromAccount("shift-rest-5"); click("shift-entry-MONTH"); repeat(2) { click("shift-entry-later") }; click("shift-entry-save"); settled { pay.items.single { it.id == 5 }.every == PayEvery.MONTH }
        assertEquals(listOf(900, 900, 900, 300, 300).map(::listOf), amounts(-1L..3L))
    }
    @Test fun aReplacedSeriesKeepsItsEnd() {
        series(council(4, -1, until = 2, skip = listOf(0)), once(5, 0), council(6, 3, 1000)); fromAccount("shift-rest-5"); click("shift-entry-MONTH"); compose.onNodeWithText("Endet mit", substring = true).assertExists(); click("shift-entry-save"); settled { pay.items.single { it.id == 5 }.every == PayEvery.MONTH }
        assertEquals(listOf(900, 300, 300, 300, 1000, 1000).map(::listOf), amounts(-1L..4L))
    }
    @Test fun aReplacedYearlyPaymentMovesItsLaterExceptions() {
        series(council(4, -12, skip = listOf(0, 24)).copy(every = PayEvery.YEAR), once(5, 0), once(6, 24, 400)); fromAccount("shift-rest-5"); click("shift-entry-YEAR"); click("shift-entry-later"); click("shift-entry-save"); settled { pay.items.single { it.id == 5 }.every == PayEvery.YEAR }
        assertEquals(listOf(listOf(900), emptyList(), listOf(300), listOf(300), emptyList(), listOf(400), listOf(300)), listOf(-12L, 0L, 1L, 13L, 24L, 25L, 37L).map { amounts(it..it).single() })
    }
    private fun at(vararg steps: Long) = steps.map { amounts(it..it).single() }
    private fun turned() = settled { pay.items.single { it.id == 5 }.every != PayEvery.ONCE }
    @Test fun aReplacedYearlyPaymentStartingAYearLaterKeepsItsEnd() {
        series(council(4, -12, until = 12, skip = listOf(0)).copy(every = PayEvery.YEAR), once(5, 0)); fromAccount("shift-rest-5"); click("shift-entry-YEAR"); repeat(12) { click("shift-entry-later") }; click("shift-entry-save"); turned()
        assertEquals(listOf(listOf(900), listOf(900), listOf(300), emptyList()), at(-12, 0, 12, 24))
    }
    @Test fun aReplacedYearlyPaymentStartingAYearEarlierKeepsItsEnd() {
        series(council(4, -24, until = 12, skip = listOf(0)).copy(every = PayEvery.YEAR), once(5, 0)); fromAccount("shift-rest-5"); click("shift-entry-YEAR"); repeat(12) { click("shift-entry-earlier") }; click("shift-entry-save"); turned()
        assertEquals(listOf(listOf(900), listOf(300), listOf(300), listOf(300), emptyList()), at(-24, -12, 0, 12, 24))
    }
    @Test fun aMonthlySeriesTurnedYearlyKeepsItsEnd() {
        series(council(4, -1, until = 12, skip = listOf(0)), once(5, 0)); fromAccount("shift-rest-5"); click("shift-entry-YEAR"); click("shift-entry-later"); click("shift-entry-save"); turned()
        assertEquals(listOf(listOf(900), listOf(900), listOf(300), emptyList(), emptyList()), at(-1, 0, 1, 2, 13))
    }
    @Test fun aNewStartOnASkippedMonthCounts() {
        series(council(4, -3, skip = listOf(-1, 0)), once(5, 0)); fromAccount("shift-rest-5"); click("shift-entry-MONTH"); click("shift-entry-earlier"); click("shift-entry-save"); turned()
        assertEquals(listOf(listOf(900), listOf(900), listOf(300), listOf(300), listOf(300)), at(-3, -2, -1, 0, 1))
    }
    @Test fun aReplacedYearlyPaymentCanStartThirteenMonthsEarlier() {
        series(council(4, -24, skip = listOf(0)).copy(every = PayEvery.YEAR), once(5, 0)); fromAccount("shift-rest-5"); click("shift-entry-YEAR"); repeat(13) { click("shift-entry-earlier") }; click("shift-entry-save"); turned()
        assertEquals(listOf(listOf(900), listOf(300), emptyList(), listOf(300), emptyList(), listOf(300), emptyList()), at(-24, -13, -12, -1, 0, 11, 12))
    }
    @Test fun aSplitSeriesStaysApartFromAReplacement() {
        series(council(4, -4, until = 2, skip = listOf(0)), once(5, 0), council(6, 3, 1000, skip = listOf(4)), once(7, 4, 400, 6)); fromAccount("shift-rest-5"); click("shift-entry-MONTH"); click("shift-entry-later"); click("shift-entry-save"); turned()
        assertEquals(listOf(900, 900, 300, 300, 1000, 400, 1000).map(::listOf), at(-1, 0, 1, 2, 3, 4, 5))
    }
    @Test fun theSecondPartOfASplitSeriesStaysBehindTheFirst() {
        series(council(4, -4, until = -2), council(6, -1, 1000, skip = listOf(0)), once(5, 0, of = 6)); fromAccount("shift-rest-5"); click("shift-entry-MONTH"); click("shift-entry-earlier"); compose.onNodeWithTag("shift-entry-earlier").assertIsNotEnabled(); click("shift-entry-save"); turned()
        assertEquals(listOf(listOf(900), listOf(900), listOf(900), listOf(300), listOf(300)), at(-4, -3, -2, -1, 0))
    }
    private fun entry(id: Int, every: String?, vararg moves: Pair<String, Int>) { fromAccount("shift-rest-$id"); if (every != null) click("shift-entry-$every") else await { shown("shift-entry-later") }; moves.forEach { (tag, n) -> repeat(n) { click("shift-entry-$tag") } } }
    private fun save() { click("shift-entry-save"); settled { !shown("shift-entry-save") } }
    @Test fun aSeriesStartingOnASkippedMonthCounts() {
        series(council(4, 0, skip = listOf(2))); entry(4, null, "later" to 2); save(); assertEquals(listOf(emptyList(), emptyList(), listOf(900), listOf(900)), at(0, 1, 2, 3))
    }
    @Test fun aYearlyPaymentStartingInASkippedYearCounts() {
        series(council(4, -12, skip = listOf(12)).copy(every = PayEvery.YEAR)); entry(4, null, "later" to 12); save(); assertEquals(listOf(listOf(900), emptyList(), listOf(900), listOf(900)), at(-12, 0, 12, 24))
    }
    @Test fun anExceptionMovedFirstCannotOverlapTheFirstPart() {
        series(council(4, -4, until = -2), council(6, -1, 1000, skip = listOf(0)), once(5, 0, of = 6)); entry(5, null, "earlier" to 3); click("shift-entry-MONTH"); save(); assertEquals(listOf(1, 1, 1, 1, 1), at(-4, -3, -2, -1, 0).map { it.size })
    }
    @Test fun anExceptionMovedPastTheEndStaysLimited() {
        series(council(4, -1, until = 2, skip = listOf(0)), once(5, 0)); entry(5, null, "later" to 5); click("shift-entry-MONTH"); save(); assertEquals("until=${pay.items.single { it.id == 5 }.until}", listOf(emptyList<Int>(), emptyList()), at(20, 40))
    }
    @Test fun anExceptionBehindTheEndOfAYearlySeriesGetsNoEnd() {
        series(council(4, -12, until = -1).copy(every = PayEvery.YEAR), once(5, 0)); entry(5, "YEAR"); save(); assertEquals(listOf(listOf(300), listOf(300), listOf(300)), at(0, 12, 24))
    }
    @Test fun theSecondYearlyPartCanMoveOneMonthEarlier() {
        series(council(4, -12, until = -1).copy(every = PayEvery.YEAR), council(6, 0, 1000).copy(every = PayEvery.YEAR)); entry(6, null); compose.onNodeWithTag("shift-entry-earlier").assertIsEnabled()
    }
    @Test fun aYearlyPaymentStartingAYearLaterKeepsItsEnd() {
        series(council(4, 0, until = 24).copy(every = PayEvery.YEAR)); entry(4, null, "later" to 12); save(); assertEquals(listOf(emptyList(), listOf(900), listOf(900), emptyList()), at(0, 12, 24, 36))
    }
    @Test fun aYearlyPaymentStartingAMonthLaterMovesItsEnd() {
        series(council(4, 0, until = 24).copy(every = PayEvery.YEAR)); entry(4, null, "later" to 1); save(); assertEquals(listOf(emptyList(), listOf(900), listOf(900), listOf(900), emptyList()), at(0, 1, 13, 25, 37))
    }
    @Test fun aDetourOverYearlyKeepsTheEnd() {
        series(council(4, -1, until = 12, skip = listOf(0)), once(5, 0)); entry(5, "YEAR", "later" to 2); click("shift-entry-MONTH"); save(); assertEquals(listOf(listOf(900), listOf(900), listOf(900), listOf(300), listOf(300), emptyList()), at(-1, 0, 1, 2, 12, 13))
    }
    @Test fun aReplacedYearlyPaymentStartingAMonthEarlierMovesItsEnd() {
        series(council(4, -12, until = 12, skip = listOf(0)).copy(every = PayEvery.YEAR), once(5, 0)); entry(5, "YEAR", "earlier" to 1); save(); assertEquals(listOf(listOf(900), listOf(300), emptyList(), listOf(300), emptyList(), emptyList()), at(-12, -1, 0, 11, 12, 23))
    }
    @Test fun aMovedYearlyPaymentTakesItsExceptionsAlong() {
        val next = council(4, -12, skip = listOf(12)).copy(every = PayEvery.YEAR)
        series(next, once(5, 12)); fromAccount("shift-rest-4"); await { shown("shift-entry-later") }; click("shift-entry-later"); click("shift-entry-save"); settled { pay.items.size == 3 }
        assertEquals(listOf(listOf(900), emptyList(), listOf(900), emptyList(), listOf(300), emptyList()), listOf(-12L, 0L, 1L, 12L, 13L, 14L).map { amounts(it..it).single() })
    }
    @Test fun movingTheStartKeepsTheEnd() {
        series(council(4, 0, until = 2), council(5, 3, 1000)); fromAccount("shift-rest-4"); await { shown("shift-entry-later") }; compose.onNodeWithText("Endet mit", substring = true).assertExists(); repeat(2) { click("shift-entry-later") }; compose.onNodeWithTag("shift-entry-later").assertIsNotEnabled()
        click("shift-entry-earlier"); click("shift-entry-save"); settled { pay.items.any { it.month == month.plusMonths(1).toString() } }; assertEquals(listOf(emptyList(), listOf(900), listOf(900), listOf(1000), listOf(1000)), amounts(0L..4L))
    }
    @Test fun aDifferenceIsKeptOnlyOnce() {
        account(ShiftPay(wage = 2000, tax = PayTax(PayLand.AT))); val slip = slip(); fromAccount("shift-check-open"); type("shift-check-gross", amount(slip.gross)); type("shift-check-social", amount(slip.social)); type("shift-check-tax", amount(slip.tax)); type("shift-check-net", amount(slip.net - 2_000)); await { shown("shift-check-keep") }
        compose.onNodeWithTag("shift-check-keep").performScrollTo(); compose.mainClock.autoAdvance = false; repeat(2) { compose.onNodeWithTag("shift-check-keep").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) { it() } }; compose.mainClock.autoAdvance = true
        settled { pay.items.isNotEmpty() }; repeat(3) { compose.mainClock.advanceTimeBy(500); compose.waitForIdle() }; assertEquals(listOf(2_000), pay.items.map { it.amount })
    }
    @Test fun aChosenMonthIsNotLostWithoutAsking() {
        account(); fromAccount("shift-entry-add"); await { shown("shift-entry-later") }; click("shift-entry-later"); back(); await { compose.onAllNodes(isDialog()).fetchSemanticsNodes().isNotEmpty() }
    }
    @Test fun typedValuesSurviveAChangeOfThePlan() {
        val bonus = PayItem(1, PayKind.BONUS, month.toString(), 50_000)
        account(ShiftPay(wage = 2000, tax = PayTax(PayLand.CH), items = listOf(bonus))); if (month.monthValue == 1) { click("shift-account-next"); compose.waitForIdle() }; fromAccount("shift-check-open"); await { shown("shift-check-gross") }; type("shift-check-gross", "4711")
        model.setShiftPay(state.shifts.single().id) { it.withRecord(today, ShiftRecord("06:00", "15:00", 0)) }; settled { state.shifts.single().records.isNotEmpty() }; compose.mainClock.advanceTimeBy(500); await { shown("shift-check-gross") }
        compose.onNodeWithTag("shift-check-gross").assertTextContains("4711")
    }
    @Test fun deletingASeriesWithAPastAsksFirst() {
        account(ShiftPay(wage = 2000, items = listOf(PayItem(4, PayKind.COUNCIL, month.minusMonths(1).toString(), 900, PayEvery.MONTH))))
        fromAccount("shift-rest-4"); await { shown("shift-entry-delete") }; click("shift-entry-delete"); await { shown("ask-text") }; assertEquals(1, pay.items.size); click("delete-confirm"); settled { pay.items.isEmpty() }
    }
    @Test fun overtimeWithoutARateIsExplained() {
        open(plan(1, "Werk").copy(target = 0, pay = ShiftPay(salary = 300_000))); click("shift-hours-1"); await { shown("shift-net") }; fromAccount("shift-entry-add"); click("shift-entry-OVERTIME"); await { shown("shift-entry-unrated") }; type("shift-entry-hours", "2"); compose.onNodeWithTag("shift-entry-save").assertIsNotEnabled()
    }
    @Test fun aLargeSalaryIsAccepted() {
        account(); click("shift-account-menu"); click("shift-setup-open"); await { shown("shift-pay-wage") }; compose.onNodeWithText("Monatsgehalt").performClick(); type("shift-pay-salary", "3000000"); click("shift-setup-save"); settled { pay.salary == 300_000_000 }
    }
    @Test fun anOpenWindowSurvivesTurningTheDevice() {
        account(); click("shift-account-menu"); click("shift-setup-open"); await { shown("shift-net-land") }; compose.onNodeWithTag("shift-net-land").performScrollTo(); click("shift-net-land"); await { compose.onAllNodes(isDialog()).fetchSemanticsNodes().isNotEmpty() }
        org.robolectric.RuntimeEnvironment.setQualifiers("+land"); compose.activityRule.scenario.recreate(); await { !state.loading && compose.onAllNodes(isDialog()).fetchSemanticsNodes().isNotEmpty() }
    }
    @Test fun withoutTaxRulesPartTimeShowsTheGross() {
        account(ShiftPay(wage = 2000, tax = PayTax(PayLand.AT))); model.setShiftPay(state.shifts.single().id) { it.copy(pay = it.pay.copy(tax = PayTax(PayLand.NONE))) }; settled { pay.tax.land == PayLand.NONE }; await { shown("shift-gross") && !shown("shift-net") }
        fromAccount("shift-whatif-open"); click("shift-whatif-PART"); await { compose.onAllNodesWithText("neues Brutto", substring = true).fetchSemanticsNodes().isNotEmpty() }
    }
    @Test fun whatIfNeverChangesThePlan() {
        open(plan(1, "Werk").copy(cycle = listOf("F", "X"), pay = ShiftPay(wage = 2000))); val stored = state.shifts.single(); click("shift-hours-1"); await { shown("shift-net") }; fromAccount("shift-whatif-open"); await { shown("shift-whatif-net") }
        assertTrue(texts("shift-whatif-net").startsWith("+")); click("shift-whatif-PART"); await { shown("shift-whatif-net") && texts("shift-whatif-net").startsWith("−") }; click("shift-whatif-RAISE"); await { shown("shift-whatif-net") && texts("shift-whatif-net").startsWith("+") }
        back(); await { shown("shift-net") }; assertEquals(stored, state.shifts.single())
    }
    @Test fun overtimeOfAMonthMovesToTheHoursAccount() {
        open(plan(1, "Werk").copy(pay = ShiftPay(wage = 2000, overtime = 5000)).withRecord(today, ShiftRecord("06:00", "17:00", 30))); click("shift-hours-1"); await { shown("shift-net") }; val before = cents(texts("shift-net"))
        click("shift-span-HOURS"); reach("shift-bank", "shift-hours"); click("shift-bank-true"); settled { pay.flipped == listOf(month.toString()) }; overview(); await { shown("shift-net") && cents(texts("shift-net")) < before }
        click("shift-span-HOURS"); reach("shift-bank", "shift-hours"); click("shift-bank-false"); settled { pay.flipped.isEmpty() }
    }
    @Test fun aDayOffInLieuIsChosenOnTheDay() {
        open(plan(1, "Werk")); click("shift-strip-1-$today"); await { shown("shift-day-ZA") }; click("shift-day-ZA"); settled { state.shifts.single().overrides[today.toString()] == "ZA" }; assertEquals("Zeitausgleich", state.shifts.single().day(today).type?.name)
    }
    @Test fun everyTextOfThePayslipIsTranslated() {
        val keys = (PayCutKind.entries.map { it.title } + PayKind.entries.map { it.title }).toMutableSet()
        val inputs = listOf(PayInput(100_000), PayInput(320_000, 320_000, 60_000, 40_000, 30_000, 2_000, 20, true), PayInput(1_500_000, 1_500_000, 60_000, union = 2_000), PayInput(40_000))
        val taxes = listOf(PayTax(PayLand.AT), PayTax(PayLand.AT, kids = 2, grown = 1, single = true, km = 45, exempt = 10_000), PayTax(PayLand.AT, PayJob.MINOR), PayTax(PayLand.AT, PayJob.APPRENTICE), PayTax(PayLand.DE, church = 9), PayTax(PayLand.DE, PayJob.MINOR), PayTax(PayLand.DE, private = 40_000, exempt = 5_000), PayTax(PayLand.CH, source = 1200, accident = 150, fund = 20_000))
        inputs.forEach { input -> taxes.forEach { tax -> listOf(2026, 2027).forEach { year -> PayRules.settle(input, tax, year).steps.values.flatten().forEach { step -> keys += step.title; step.note?.let { if (it != "%1\$s") keys += it }; assertFalse(ui(step), "%" in ui(step).replace("\u00A0%", "").replace(" %", "")) } } } }
        assertEquals(emptyList<String>(), keys.filter { it !in LocalizedText.resources })
    }
    private fun ui(step: PayStep) = de.luma.calendar.ui.stepNote(step, de.luma.calendar.i18n.Texts(compose.activity)).orEmpty()
    private fun reach2(tag: String) { await { shown(tag) }; compose.onNodeWithTag(tag).performScrollTo() }
    private fun texts2(tag: String) = texts(tag).substringAfter("dazu")
}
