package de.luma.calendar

import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.data.*
import de.luma.calendar.model.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class Release2Test {
    private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()
    private fun birthday(year: Int?) = Event(title = "Anna", start = "1990-05-12T00:00", end = "1990-05-13T00:00", allDay = true, category = Category.BIRTHDAY, repeat = Repeat.YEARLY, calendarId = 4, birthYear = year).checked()
    @Test fun birthdayShowsBalloonAndAgeOfThatYear() {
        val zone = ZoneId.of("Europe/Vienna")
        val event = birthday(1990)
        val occurrence = EventEngine.occurrences(listOf(event), LocalDate.of(2026, 5, 1), LocalDate.of(2026, 6, 1)).single()
        assertEquals("🎈 Anna (36)", occurrence.title)
        assertEquals("🎉 Anna (40)", EventEngine.occurrences(listOf(event), LocalDate.of(2030, 5, 1), LocalDate.of(2030, 6, 1)).single().title)
        assertEquals(listOf(7 * 1440), BuiltInTemplate.all.single { it.name == "Geburtstag" }.extra)
        val store = SettingsStore(context)
        val settings = AppSettings(shiftStyle = ShiftStyle.TINT, shiftsInLists = true, holidayAuto = false, pinnedTemplates = setOf(3L, 9L))
        store.write(settings)
        assertEquals(settings.copy(), store.read().copy(schoolCountry = settings.schoolCountry, holidayCountry = settings.holidayCountry))
        assertEquals("🎈 Anna", Occurrence(birthday(null), LocalDate.of(2026, 5, 12).atStartOfDay(zone), LocalDate.of(2026, 5, 13).atStartOfDay(zone)).title)
        assertEquals("Meeting", Occurrence(event.copy(title = "Meeting", category = Category.PERSONAL), occurrence.start, occurrence.end).title)
        assertThrows(IllegalArgumentException::class.java) { birthday(1800) }
        assertEquals(1990, EventCodec.read(EventCodec.json(event)).birthYear)
        assertNull(EventCodec.read(EventCodec.json(event).apply { remove("birthYear") }).birthYear)
        val legacy = EventCodec.read(EventCodec.json(birthday(null).copy(notes = "1985")).apply { remove("birthYear") })
        assertEquals(1985, legacy.birthYear); assertEquals("", legacy.notes)
        assertEquals("1985", EventCodec.read(EventCodec.json(birthday(null).copy(notes = "1985", category = Category.PERSONAL)).apply { remove("birthYear") }).notes)
        assertEquals(1990, IcsFiles.read(IcsFiles.write(listOf(event), UserCalendar.defaults(), emptyList())).events.single().birthYear)
    }
    @Test fun restoringTheSameShiftPlanTwiceAddsItOnlyOnce() {
        val store = ShiftStore(context)
        val plan = ShiftPresets.plan(1, ShiftPresets.models[0], LocalDate.of(2026, 1, 1), { it })
        store.write(listOf(plan))
        assertTrue(store.fresh(listOf(plan.copy(id = 7, enabled = false))).isEmpty())
        assertEquals(1, store.fresh(listOf(plan.copy(id = 7, name = "Andere"), plan.copy(id = 8, name = "Andere"))).size)
        assertThrows(IllegalArgumentException::class.java) { store.fresh((1..20).map { plan.copy(id = it + 10L, name = "P$it") }) }
    }
    @Test fun schemaSevenMovesContactBirthYearFromNotesIntoItsOwnColumn(): Unit = runBlocking {
        val name = "schema-seven"
        context.deleteDatabase(name)
        val schema = javaClass.classLoader!!.getResourceAsStream("de.luma.calendar.data.CalendarDatabase/7.json")!!.use { JSONObject(it.bufferedReader().readText()).getJSONObject("database") }
        val old = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(name), null)
        val entities = schema.getJSONArray("entities")
        for (i in 0 until entities.length()) {
            val entity = entities.getJSONObject(i); val table = entity.getString("tableName")
            old.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", table))
            val indices = entity.optJSONArray("indices")
            for (j in 0 until (indices?.length() ?: 0)) old.execSQL(indices!!.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table))
        }
        old.execSQL("INSERT INTO calendars (id,name,color,defaultCategory) VALUES(4,'Birthdays',4293967249,'BIRTHDAY')")
        old.execSQL("INSERT INTO events (id,title,start,end,zone,allDay,category,location,notes,repeat,interval,until,reminderMinutes,calendarId) VALUES(1,'Anna','1990-05-12T00:00','1990-05-13T00:00','Europe/Vienna',1,'BIRTHDAY','','1990','YEARLY',1,NULL,-1,4)")
        old.execSQL("INSERT INTO events (id,title,start,end,zone,allDay,category,location,notes,repeat,interval,until,reminderMinutes,calendarId) VALUES(2,'Ben','2024-03-01T00:00','2024-03-02T00:00','Europe/Vienna',1,'BIRTHDAY','','Gift idea: book','YEARLY',1,NULL,-1,4)")
        old.execSQL("INSERT INTO events (id,title,start,end,zone,allDay,category,location,notes,repeat,interval,until,reminderMinutes,calendarId) VALUES(3,'Room','2030-10-05T09:00','2030-10-05T10:00','Europe/Vienna',0,'PERSONAL','','1990','NONE',1,NULL,15,4)")
        old.version = 7; old.close()
        val db = CalendarDatabase.builder(context, name).build()
        try {
            val anna = db.events().find(1)!!; val ben = db.events().find(2)!!; val room = db.events().find(3)!!
            assertEquals(1990, anna.birthYear); assertEquals("", anna.notes)
            assertNull(ben.birthYear); assertEquals("Gift idea: book", ben.notes)
            assertNull(room.birthYear); assertEquals("1990", room.notes)
            assertEquals(10, db.openHelper.readableDatabase.version)
        } finally { db.close(); context.deleteDatabase(name) }
    }
    @Test fun shiftStoreKeepsDayChangesAcrossRewrites() {
        val store = ShiftStore(context)
        val plan = ShiftPresets.plan(1, ShiftPresets.models[0], LocalDate.of(2026, 1, 1), { it })
        store.write(listOf(plan))
        store.write(store.read().map { it.copy(overrides = it.overrides + ("2026-01-02" to "X")) })
        assertEquals(mapOf("2026-01-02" to "X"), store.read().single().overrides)
        store.write(store.read().map { it.copy(overrides = it.overrides + ("2026-01-03" to "")) })
        assertEquals(mapOf("2026-01-02" to "X", "2026-01-03" to ""), store.read().single().overrides)
    }
    @Test fun builtInTemplatesAreValidEvents() {
        BuiltInTemplate.all.forEach { built ->
            val day = LocalDate.of(2026, 3, 2)
            val from = if (built.allDay) day.atStartOfDay() else day.atTime(built.hour, 0)
            Event(title = built.name, start = from.toString(), end = from.plusMinutes(built.minutes.toLong()).toString(), allDay = built.allDay, repeat = built.repeat, interval = built.interval,
                reminderMinutes = built.reminder, allDayReminderTime = built.reminderClock, calendarId = built.calendarId).checked()
        }
        assertEquals(BuiltInTemplate.all.size, BuiltInTemplate.all.map { it.name }.distinct().size)
    }
}
