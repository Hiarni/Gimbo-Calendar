package de.luma.calendar

import de.luma.calendar.model.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class AuditRound10Test {
    private val zone = ZoneId.of("Europe/Berlin")
    private fun occurrence(start: String, end: String, category: Category = Category.PERSONAL) =
        EventEngine.occurrences(listOf(Event(id = 1, title = "x", start = start, end = end, zone = zone.id, category = category)), LocalDate.of(2025, 1, 1), LocalDate.of(2028, 1, 1), zone).single()

    @Test fun yearDataCountsEachEventOncePerMonthInOnePass() {
        val data = de.luma.calendar.ui.yearData(listOf(occurrence("2026-12-30T09:00", "2027-02-02T10:00"), occurrence("2027-03-01T09:00", "2027-03-01T10:00"),
            occurrence("2027-05-01T00:00", "2027-05-02T00:00", Category.HOLIDAY)), 2027, zone, true)
        assertEquals(listOf(1, 1, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0), data.months.toList())
        assertEquals(3, data.occurrences)
        assertEquals(setOf(LocalDate.of(2027, 5, 1)), data.holidays)
        assertEquals(1, data.days[LocalDate.of(2027, 1, 15)])
    }

    @Test fun taskImportSkipsEventsInAMixedFile() {
        val text = listOf("BEGIN:VCALENDAR", "VERSION:2.0", "BEGIN:VEVENT", "UID:e", "DTSTART:20270110T090000Z", "SUMMARY:Termin", "BEGIN:VALARM", "TRIGGER:-PT15M", "ACTION:DISPLAY", "END:VALARM", "END:VEVENT",
            "BEGIN:VTODO", "UID:t", "SUMMARY:Einkaufen", "END:VTODO", "BEGIN:VJOURNAL", "UID:j", "SUMMARY:Notiz", "END:VJOURNAL", "END:VCALENDAR").joinToString("\r\n")
        assertEquals(listOf("Einkaufen"), de.luma.calendar.integrations.TaskExchange.scan(text, 1).first.map { it.task.title })
    }

    @Test fun aTemplateInsideTheSpringGapGivesASavableEvent() {
        val template = EventTemplate(name = "Nacht", event = Event(title = "Nacht", start = "2027-01-01T02:30", end = "2027-01-01T03:30", zone = zone.id))
        val draft = template.draft(LocalDate.of(2027, 3, 28))
        assertEquals("2027-03-28T03:30", draft.start)
        draft.checked()
    }

    @Test fun importingASecondPartnerPlanKeepsTheCurrentPartnerVisible() {
        fun plan(id: Long, name: String) = ShiftPresets.plan(id, ShiftPresets.models.first(), LocalDate.of(2026, 1, 1), { it }).copy(name = name, partner = true).checked()
        val all = listOf(plan(1, "Ben")) + ShiftPartner.imported(listOf(plan(1, "Ben")), listOf(plan(2, "Anna"), plan(3, "Eigener").copy(partner = false)))
        assertEquals("Ben", ShiftPartner.plan(all)?.name)
        assertEquals(listOf("Ben"), all.filter { it.partner && it.enabled }.map { it.name })
        assertEquals(listOf("Anna"), ShiftPartner.imported(emptyList(), listOf(plan(2, "Anna"))).filter { it.enabled }.map { it.name })
        assertEquals(listOf("Anna"), ShiftPartner.imported(listOf(plan(1, "Ben").copy(enabled = false)), listOf(plan(2, "Anna"))).filter { it.enabled }.map { it.name })
    }

    @Test fun englishKeepsTheEnglishRegionEvenWhenGermanComesFirst() {
        val device = listOf(java.util.Locale.GERMANY, java.util.Locale.UK)
        assertEquals(java.util.Locale.UK, de.luma.calendar.i18n.AppLocale.firstSupported(device, de.luma.calendar.i18n.AppLanguage.ENGLISH))
        assertEquals(java.util.Locale.GERMANY, de.luma.calendar.i18n.AppLocale.firstSupported(device))
    }

    @Test fun updatesNeedAReleaseSignatureOverExactlyThisPackage() {
        val keys = java.security.KeyPairGenerator.getInstance("EC").apply { initialize(java.security.spec.ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val public = java.util.Base64.getEncoder().encodeToString(keys.public.encoded)
        fun sign(name: String, sha: String, key: java.security.PrivateKey = keys.private) = "$name " + java.util.Base64.getEncoder().encodeToString(
            java.security.Signature.getInstance("SHA256withECDSAinP1363Format").run { initSign(key); update("$name\n$sha".toByteArray()); sign() })
        fun notes(line: String) = "- Neu · New\n\n<!-- gimbo-signature\n$line\n-->\n"
        val apk = "Gimbo-Calendar-9.9.9.apk"; val sha = "a".repeat(64)
        repeat(20) { assertTrue(de.luma.calendar.Updater.signed(notes(sign(apk, sha)), apk, sha, public)) }
        assertFalse(de.luma.calendar.Updater.signed("- Neu · New", apk, sha, public))
        assertFalse(de.luma.calendar.Updater.signed(notes(sign(apk, "b".repeat(64))), apk, sha, public))
        assertFalse(de.luma.calendar.Updater.signed(notes(sign("Gimbo-Calendar-9.9.8.apk", sha)).replace("9.9.8", "9.9.9"), apk, sha, public))
        val foreign = java.security.KeyPairGenerator.getInstance("EC").apply { initialize(java.security.spec.ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        assertFalse(de.luma.calendar.Updater.signed(notes(sign(apk, sha, foreign.private)), apk, sha, public))
        assertFalse(de.luma.calendar.Updater.signed(notes("$apk AAAA"), apk, sha, public))
        java.security.KeyFactory.getInstance("EC").generatePublic(java.security.spec.X509EncodedKeySpec(java.util.Base64.getDecoder().decode(de.luma.calendar.Updater.RELEASE_KEY)))
    }

    @Test fun anUnsignedNewerReleaseIsNotOffered() {
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        val unsigned = de.luma.calendar.UpdateInfo("9.9.9", "https://example.invalid/a.apk", 1, emptyList())
        val state = de.luma.calendar.Updater.offered(app, unsigned, "2.34.0")
        assertTrue(state is de.luma.calendar.UpdateState.Failed && state.info == null)
        assertTrue(de.luma.calendar.Updater.offered(app, unsigned.copy(sha256 = "a".repeat(64)), "2.34.0") is de.luma.calendar.UpdateState.Available)
        assertEquals(de.luma.calendar.UpdateState.UpToDate, de.luma.calendar.Updater.offered(app, unsigned.copy(version = "2.34.0"), "2.34.0"))
    }

    @Test fun allDayTemplatesStayAtMidnightWhereDaylightSavingStartsAtMidnight() {
        val template = EventTemplate(name = "Frei", event = Event(title = "Frei", start = "2026-01-01T00:00", end = "2026-01-02T00:00", allDay = true, zone = "America/Santiago"))
        val draft = template.draft(LocalDate.of(2026, 9, 6))
        assertEquals("2026-09-06T00:00" to "2026-09-07T00:00", draft.start to draft.end)
    }
}
