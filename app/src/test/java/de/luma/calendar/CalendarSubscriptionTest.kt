package de.luma.calendar

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import de.luma.calendar.data.*
import de.luma.calendar.integrations.*
import de.luma.calendar.model.*
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = CalendarApplication::class)
class CalendarSubscriptionTest {
    private val context get() = ApplicationProvider.getApplicationContext<CalendarApplication>()
    private lateinit var db: CalendarDatabase
    private val responses = ArrayDeque<(String?, String?) -> Fetched>()
    private val requests = mutableListOf<Triple<String, String?, String?>>()
    private var now = 1_000L
    private val fetcher = SubscriptionFetcher { url, etag, modified -> requests += Triple(url, etag, modified); responses.removeFirst()(etag, modified) }
    private fun sync(database: CalendarDatabase = db) = SubscriptionSync(context, database, fetcher) { now }
    private fun body(text: String, etag: String? = null): (String?, String?) -> Fetched = { _, _ -> Fetched(text.trimIndent().replace("\n", "\r\n").toByteArray(), etag, "Wed, 01 Jan 2030 00:00:00 GMT") }

    private val first = """
        BEGIN:VCALENDAR
        VERSION:2.0
        X-WR-CALNAME:Müllabfuhr
        BEGIN:VEVENT
        UID:waste@test
        DTSTART;VALUE=DATE:20300105
        SUMMARY:Restmüll
        END:VEVENT
        BEGIN:VEVENT
        UID:training@test
        DTSTART:20300110T180000Z
        DTEND:20300110T190000Z
        SUMMARY:Training
        RRULE:FREQ=WEEKLY;COUNT=5
        EXDATE:20300117T180000Z
        BEGIN:VALARM
        ACTION:DISPLAY
        TRIGGER:-PT30M
        END:VALARM
        END:VEVENT
        BEGIN:VEVENT
        UID:party@test
        DTSTART:20300201T200000Z
        DTEND:20300201T230000Z
        SUMMARY:Feier
        END:VEVENT
        END:VCALENDAR
    """
    private val second = """
        BEGIN:VCALENDAR
        VERSION:2.0
        BEGIN:VEVENT
        UID:waste@test
        DTSTART;VALUE=DATE:20300105
        SUMMARY:Restmüll
        END:VEVENT
        BEGIN:VEVENT
        UID:training@test
        DTSTART:20300110T180000Z
        DTEND:20300110T193000Z
        SUMMARY:Training neu
        RRULE:FREQ=WEEKLY;COUNT=5
        EXDATE:20300124T180000Z
        BEGIN:VALARM
        ACTION:DISPLAY
        TRIGGER:-PT30M
        END:VALARM
        END:VEVENT
        BEGIN:VEVENT
        UID:paper@test
        DTSTART;VALUE=DATE:20300120
        SUMMARY:Papier
        END:VEVENT
        END:VCALENDAR
    """

    @Before fun setup() {
        context.scope.cancel(); context.deviceConnections.close()
        db = Room.inMemoryDatabaseBuilder(context, CalendarDatabase::class.java).addCallback(CalendarDatabase.defaultsCallback).allowMainThreadQueries().build()
    }
    @After fun close() { db.close() }

    @Test fun aNewTimeZoneDoesNotChangeAllDayEvents() = runBlocking {
        val before = java.util.TimeZone.getDefault()
        try {
            java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Europe/Berlin"))
            responses += body(first, "\"v1\""); responses += body(first, "\"v2\"")
            val id = sync().add("https://example.org/zone.ics", "", 0xFF51CAA4)
            java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("America/New_York"))
            val changes = sync().refresh(id)
            assertEquals(0, changes.changed); assertEquals(0, changes.added)
        } finally { java.util.TimeZone.setDefault(before) }
    }

    @Test fun linksAreNormalizedAndUnsafeLinksRejected() {
        assertEquals("https://calendar.example.org/feed.ics?key=1", SubscriptionLinks.normalize(" webcal://Calendar.Example.org/feed.ics?key=1#top "))
        assertEquals("https://example.org/a.ics", SubscriptionLinks.normalize("WEBCALS://example.org:443/a.ics"))
        assertEquals("https://example.org:8443/a.ics", SubscriptionLinks.normalize("https://example.org:8443/a.ics"))
        assertEquals("https://example.org/a.ics", SubscriptionLinks.normalize("example.org/a.ics"))
        assertEquals("https://example.org/", SubscriptionLinks.normalize("https://example.org"))
        fun rejected(link: String) = runCatching { SubscriptionLinks.normalize(link) }.exceptionOrNull()?.message
        assertEquals(SubscriptionLinks.HTTPS_ONLY, rejected("http://example.org/a.ics"))
        listOf("", "   ", "ftp://example.org/a.ics", "https://user:secret@example.org/a.ics", "https://exa mple.org/a.ics", "mailto:test@example.org", "https://localhost/a.ics", "webcal://", "https://example.org:99999/a.ics", "file:///sdcard/a.ics")
            .forEach { assertEquals(it, SubscriptionLinks.INVALID, rejected(it)) }
        assertEquals("Müllabfuhr", SubscriptionLinks.calendarName("BEGIN:VCALENDAR\r\nX-WR-CALNAME:Müllabfuhr\r\n"))
    }

    @Test fun aDepartureReminderGoesWhenTheFeedMakesTheEventAllDayAndBackupsStillRestore(): Unit = runBlocking {
        responses += body(first, "\"v1\"")
        val id = sync().add("webcal://example.org/waste.ics", "", 0xFF51CAA4)
        val party = db.subscriptions().events(id).first { it.title == "Feier" }
        db.integrations().travel(de.luma.calendar.model.TravelPlan(party.id, 30))
        responses += body(first.replace("DTSTART:20300201T200000Z\n        DTEND:20300201T230000Z", "DTSTART;VALUE=DATE:20300201"), "\"v2\"")
        sync().refresh(id)
        assertTrue(db.integrations().travel().none { it.eventId == party.id })
        val stale = de.luma.calendar.data.CalendarFiles.backup(db.events().all(), db.calendars().all(), travel = listOf(de.luma.calendar.model.TravelPlan(party.id, 30)), categories = db.categories().all())
        assertTrue(de.luma.calendar.data.CalendarFiles.readCalendarBackup(stale).travel.isEmpty())
    }

    @Test fun secondFetchUpdatesInPlaceRemovesStaleAndKeepsIdsStable(): Unit = runBlocking {
        responses += body(first, "\"v1\"")
        val id = sync().add("webcal://example.org/waste.ics", "", 0xFF51CAA4)
        val calendar = db.calendars().find(id)!!
        assertEquals("Müllabfuhr", calendar.name); assertEquals(0xFF51CAA4, calendar.color)
        val before = db.subscriptions().events(id).associateBy { it.title }
        assertEquals(setOf("Restmüll", "Training", "Feier"), before.keys)
        assertEquals(listOf(30), before.getValue("Training").reminderOffsets)
        assertEquals(listOf("2030-01-17T18:00"), db.exceptions().forEvent(before.getValue("Training").id).map { it.originalStart })
        val subscription = db.subscriptions().find(id)!!
        assertEquals("https://example.org/waste.ics", subscription.url); assertEquals("\"v1\"", subscription.etag); assertNull(subscription.error)

        responses += body(second, "\"v2\"")
        val changes = sync().refresh(id)
        assertEquals(Triple("https://example.org/waste.ics", "\"v1\"", "Wed, 01 Jan 2030 00:00:00 GMT"), requests.last())
        assertEquals(1, changes.added); assertEquals(1, changes.changed); assertEquals(1, changes.removed)
        val after = db.subscriptions().events(id).associateBy { it.title }
        assertEquals(setOf("Restmüll", "Training neu", "Papier"), after.keys)
        assertEquals(before.getValue("Restmüll"), after.getValue("Restmüll"))
        assertEquals(before.getValue("Training").id, after.getValue("Training neu").id)
        assertEquals("2030-01-10T19:30", after.getValue("Training neu").end)
        assertEquals(listOf("2030-01-24T18:00"), db.exceptions().forEvent(after.getValue("Training neu").id).map { it.originalStart })
        assertEquals(3, db.subscriptions().links(id).size)
        assertEquals(db.subscriptions().events(id).map { it.id }.toSet(), db.subscriptions().links(id).map { it.eventId }.toSet())

        responses += body(second, "\"v2\"")
        val again = sync().refresh(id)
        assertEquals(SubscriptionRepository.Changes(0, 0, 0, 3), again)
        assertEquals(after, db.subscriptions().events(id).associateBy { it.title })
    }

    @Test fun failuresKeepPreviousStateAndRecordTheError(): Unit = runBlocking {
        responses += body(first)
        val id = sync().add("https://example.org/club.ics", "Verein", 0xFF69A1FF)
        val events = db.subscriptions().events(id)
        val exceptions = db.subscriptions().exceptions(id)
        now = 5_000L
        responses += { _, _ -> throw IllegalStateException(SubscriptionHttp.UNREACHABLE) }
        assertEquals(SubscriptionHttp.UNREACHABLE, runCatching { sync().refresh(id) }.exceptionOrNull()?.message)
        var state = db.subscriptions().find(id)!!
        assertEquals(SubscriptionHttp.UNREACHABLE, state.error); assertEquals(5_000L, state.checkedAt); assertEquals(1_000L, state.updatedAt)
        assertEquals(events, db.subscriptions().events(id)); assertEquals(exceptions, db.subscriptions().exceptions(id))

        now = 6_000L
        responses += body("BEGIN:VCALENDAR\nVERSION:2.0\nBEGIN:VEVENT\nUID:x\nEND:VCALENDAR")
        assertTrue(runCatching { sync().refresh(id) }.isFailure)
        state = db.subscriptions().find(id)!!
        assertEquals("Ungültige ICS-Datei.", state.error); assertEquals(6_000L, state.checkedAt)
        assertEquals(events, db.subscriptions().events(id))

        now = 7_000L
        responses += { etag, modified -> Fetched(null, etag, modified) }
        assertEquals(SubscriptionRepository.Changes(), sync().refresh(id))
        state = db.subscriptions().find(id)!!
        assertNull(state.error); assertEquals(7_000L, state.updatedAt)
        assertEquals(events, db.subscriptions().events(id))

        responses += { _, _ -> Fetched(ByteArray(SubscriptionHttp.MAX_BYTES + 1) { 'A'.code.toByte() }) }
        assertEquals(SubscriptionHttp.TOO_LARGE, runCatching { sync().refresh(id) }.exceptionOrNull()?.message)
        assertEquals(events, db.subscriptions().events(id))

        responses += body(first)
        assertEquals(SubscriptionLinks.DUPLICATE, runCatching { sync().add("webcal://example.org/club.ics", "", 0xFF69A1FF) }.exceptionOrNull()?.message)
        assertEquals(1, responses.size)
        assertEquals(1, db.subscriptions().all().size)
    }

    @Test fun subscribedCalendarsAreReadOnlyAndRemovalDeletesCalendarAndEvents(): Unit = runBlocking {
        responses += body(first)
        val id = sync().add("https://example.org/school.ics", "Schule", 0xFF69A1FF)
        val event = db.subscriptions().events(id).first { it.repeat == Repeat.NONE }
        val repository = EventRepository(db)
        assertEquals(SubscriptionRepository.READ_ONLY, runCatching { repository.save(event.copy(title = "Lokal")) }.exceptionOrNull()?.message)
        assertEquals(SubscriptionRepository.READ_ONLY, runCatching { repository.save(event.copy(id = 0)) }.exceptionOrNull()?.message)
        assertEquals(SubscriptionRepository.READ_ONLY, runCatching { repository.save(event.copy(calendarId = 1)) }.exceptionOrNull()?.message)
        assertEquals(SubscriptionRepository.READ_ONLY, runCatching { CalendarRepository(db).removeAndMove(2, id) }.exceptionOrNull()?.message)
        val task = db.tasks().insert(CalendarTask(title = "Schulsachen", calendarId = id))
        assertEquals(1L, sync().remove(id, 1))
        assertNull(db.calendars().find(id)); assertNull(db.subscriptions().find(id))
        assertTrue(db.subscriptions().events(id).isEmpty()); assertTrue(db.subscriptions().links(id).isEmpty())
        assertEquals(1L, db.tasks().find(task)!!.calendarId)
        assertTrue(db.events().all().none { it.calendarId == id })
    }

    @Test fun aRestoredSubscriptionKeepsItsEventsAndDepartureRemindersOnTheFirstSync(): Unit = runBlocking {
        responses += body(first)
        val id = sync().add("https://example.org/waste.ics", "Abfall", 0xFF51CAA4)
        val training = db.subscriptions().events(id).first { it.title == "Training" }
        db.integrations().travel(TravelPlan(training.id, 30))
        db.events().insert(Event(title = "Eigener", start = "2030-01-03T09:00", end = "2030-01-03T10:00", calendarId = 1))
        val json = CalendarFiles.backup(db.events().all(), db.calendars().all(), db.exceptions().all(), travel = db.integrations().travel(),
            subscriptions = db.subscriptions().all(), subscriptionLinks = db.subscriptions().links()).let { text ->
                val root = JSONObject(text); val events = root.getJSONArray("events")
                root.put("events", org.json.JSONArray((events.length() - 1 downTo 0).map { events.get(it) })).toString() }
        val restored = Room.inMemoryDatabaseBuilder(context, CalendarDatabase::class.java).addCallback(CalendarDatabase.defaultsCallback).allowMainThreadQueries().build()
        try {
            CalendarRepository(restored).import(CalendarFiles.readCalendarBackup(json))
            val calendar = restored.subscriptions().all().single().calendarId
            val before = restored.subscriptions().events(calendar).associate { it.title to it.id }
            responses += body(first)
            assertEquals(0, sync(restored).refresh(calendar).removed)
            assertEquals(before, restored.subscriptions().events(calendar).associate { it.title to it.id })
            assertEquals(listOf(before.getValue("Training")), restored.integrations().travel().map { it.eventId })
        } finally { restored.close() }
    }

    @Test fun aFeedThatComesBackEmptyOnceKeepsEventsAndDepartureReminders(): Unit = runBlocking {
        responses += body(first)
        val id = sync().add("https://example.org/waste.ics", "Abfall", 0xFF51CAA4)
        val training = db.subscriptions().events(id).first { it.title == "Training" }
        db.integrations().travel(TravelPlan(training.id, 30))
        val empty = "BEGIN:VCALENDAR\nVERSION:2.0\nEND:VCALENDAR"
        responses += body(empty)
        assertEquals(0, sync().refresh(id).removed)
        assertEquals(listOf(training.id), db.integrations().travel().map { it.eventId })
        assertEquals(SubscriptionRepository.EMPTY, db.subscriptions().find(id)!!.error)
        responses += body(first)
        sync().refresh(id)
        assertEquals(null, db.subscriptions().find(id)!!.error)
        assertEquals(listOf(training.id), db.integrations().travel().map { it.eventId })
        responses += body(empty); assertTrue(sync().refresh(id).empty)
        responses += body(empty); now += 30 * 60_000L
        assertTrue(sync().refresh(id).empty)
        assertEquals(listOf(training.id), db.integrations().travel().map { it.eventId })
        responses += body(empty); now += 31 * 60_000L
        assertTrue(sync().refresh(id).removed > 0)
        assertTrue(db.subscriptions().events(id).isEmpty())
    }

    @Test fun pickupDaysSharingOneUidKeepTheirDepartureRemindersWhenEarlierDaysDropOut(): Unit = runBlocking {
        fun feed(vararg days: Int) = "BEGIN:VCALENDAR\nVERSION:2.0\n" + days.joinToString("") { "BEGIN:VEVENT\nUID:restmuell\nDTSTART:203002${"%02d".format(it)}T060000Z\nDTEND:203002${"%02d".format(it)}T070000Z\nSUMMARY:Restmüll\nEND:VEVENT\n" } + "END:VCALENDAR"
        responses += body(feed(3, 10, 17, 24))
        val id = sync().add("https://example.org/waste.ics", "Abfall", 0xFF51CAA4)
        val third = db.subscriptions().events(id).single { it.start.startsWith("2030-02-17") }
        db.integrations().travel(TravelPlan(third.id, 30))
        responses += body(feed(10, 17, 24))
        val changes = sync().refresh(id)
        assertEquals(0, changes.changed)
        assertEquals(1, changes.removed)
        assertEquals(listOf(third.id), db.integrations().travel().map { it.eventId })
        assertTrue(db.subscriptions().events(id).single { it.id == third.id }.start.startsWith("2030-02-17"))
    }

    @Test fun linksFromOlderVersionsAreMatchedOnceByTimeAndTitle(): Unit = runBlocking {
        val text = "BEGIN:VCALENDAR\nVERSION:2.0\n" + listOf(3, 10).joinToString("") { "BEGIN:VEVENT\nUID:bio\nDTSTART:203002${"%02d".format(it)}T060000Z\nDTEND:203002${"%02d".format(it)}T070000Z\nSUMMARY:Bio\nEND:VEVENT\n" } + "END:VCALENDAR"
        responses += body(text)
        val id = sync().add("https://example.org/bio.ics", "Bio", 0xFF51CAA4)
        val links = db.subscriptions().links(id)
        db.subscriptions().unlink(id); links.forEachIndexed { index, link -> db.subscriptions().link(listOf(link.copy(uid = if (index == 0) "bio" else "bio#${index + 1}"))) }
        val second = db.subscriptions().events(id).single { it.start.startsWith("2030-02-10") }
        db.integrations().travel(TravelPlan(second.id, 15))
        responses += body(text)
        assertEquals(0, sync().refresh(id).removed)
        assertEquals(listOf(second.id), db.integrations().travel().map { it.eventId })
    }

    @Test fun anOlderBackupWithoutLinksStillKeepsDepartureRemindersOnTheFirstSync(): Unit = runBlocking {
        responses += body(first)
        val id = sync().add("https://example.org/waste.ics", "Abfall", 0xFF51CAA4)
        val training = db.subscriptions().events(id).first { it.title == "Training" }
        db.integrations().travel(TravelPlan(training.id, 30))
        val json = CalendarFiles.backup(db.events().all(), db.calendars().all(), db.exceptions().all(), travel = db.integrations().travel(), subscriptions = db.subscriptions().all())
        val restored = Room.inMemoryDatabaseBuilder(context, CalendarDatabase::class.java).addCallback(CalendarDatabase.defaultsCallback).allowMainThreadQueries().build()
        try {
            CalendarRepository(restored).import(CalendarFiles.readCalendarBackup(json))
            val calendar = restored.subscriptions().all().single().calendarId
            val before = restored.subscriptions().events(calendar).associate { it.title to it.id }
            responses += body(first)
            assertEquals(0, sync(restored).refresh(calendar).removed)
            assertEquals(before, restored.subscriptions().events(calendar).associate { it.title to it.id })
            assertEquals(listOf(before.getValue("Training")), restored.integrations().travel().map { it.eventId })
        } finally { restored.close() }
    }

    @Test fun backupKeepsTheLinkAndRestoreDoesNotDuplicateEvents(): Unit = runBlocking {
        responses += body(first)
        val id = sync().add("https://example.org/waste.ics", "Abfall", 0xFF51CAA4)
        val json = CalendarFiles.backup(db.events().all(), db.calendars().all(), db.exceptions().all(), subscriptions = db.subscriptions().all())
        assertEquals("https://example.org/waste.ics", JSONObject(json).getJSONArray("subscriptions").getJSONObject(0).getString("url"))
        val backup = CalendarFiles.readCalendarBackup(json)
        assertEquals(mapOf(id to "https://example.org/waste.ics"), backup.subscriptions)

        val restored = Room.inMemoryDatabaseBuilder(context, CalendarDatabase::class.java).addCallback(CalendarDatabase.defaultsCallback).allowMainThreadQueries().build()
        try {
            CalendarRepository(restored).import(backup)
            val subscription = restored.subscriptions().all().single()
            assertEquals("https://example.org/waste.ics", subscription.url); assertEquals(0L, subscription.checkedAt)
            assertEquals("Abfall", restored.calendars().find(subscription.calendarId)!!.name)
            assertEquals(3, restored.subscriptions().events(subscription.calendarId).size)
            responses += body(first)
            sync(restored).refresh(subscription.calendarId)
            assertEquals(setOf("Restmüll", "Training", "Feier"), restored.subscriptions().events(subscription.calendarId).map { it.title }.toSet())
            assertEquals(3, restored.subscriptions().events(subscription.calendarId).size)
            CalendarRepository(restored).import(backup)
            assertEquals(1, restored.subscriptions().all().size)
            assertEquals(3, restored.subscriptions().events(subscription.calendarId).size)
            assertEquals(3, restored.events().all().size)
        } finally { restored.close() }

        val calendars = db.calendars().all().size
        CalendarRepository(db).import(backup)
        assertEquals(1, db.subscriptions().all().size)
        assertEquals(3, db.subscriptions().events(id).size)
        assertEquals(calendars, db.calendars().all().size)
    }

    @Test fun schemaNineMigratesToSubscriptionTables(): Unit = runBlocking {
        val name = "subscriptions-schema-nine"
        context.deleteDatabase(name)
        val schema = javaClass.classLoader!!.getResourceAsStream("de.luma.calendar.data.CalendarDatabase/9.json")!!.use { JSONObject(it.bufferedReader().readText()).getJSONObject("database") }
        val old = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(name), null)
        val entities = schema.getJSONArray("entities")
        for (i in 0 until entities.length()) {
            val entity = entities.getJSONObject(i); val table = entity.getString("tableName")
            old.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", table))
            val indices = entity.optJSONArray("indices")
            for (j in 0 until (indices?.length() ?: 0)) old.execSQL(indices!!.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table))
        }
        old.execSQL("INSERT INTO calendars (id,name,color,defaultCategory) VALUES(1,'Keep',4288539626,NULL)")
        old.version = 9; old.close()
        val migrated = CalendarDatabase.builder(context, name).build()
        try {
            assertEquals(13, migrated.openHelper.readableDatabase.version)
            assertTrue(migrated.subscriptions().all().isEmpty())
            migrated.subscriptions().insert(CalendarSubscription(1, "https://example.org/a.ics"))
            assertTrue(migrated.subscriptions().subscribed(1))
            migrated.calendars().delete(1)
            assertTrue(migrated.subscriptions().all().isEmpty())
        } finally { migrated.close(); context.deleteDatabase(name) }
    }

    @Test fun removingASubscriptionInCalendarManagementDeletesItsEventsAndKeepsTasks(): Unit = runBlocking {
        responses += body(first)
        val id = sync().add("https://example.org/school.ics", "Schule", 0xFF69A1FF)
        val task = db.tasks().insert(CalendarTask(title = "Schulsachen", calendarId = id))
        val before = db.events().all().count { it.calendarId != id }
        CalendarRepository(db).removeAndMove(id, 1)
        assertNull(db.calendars().find(id)); assertNull(db.subscriptions().find(id))
        assertEquals(before, db.events().all().size)
        assertEquals(1L, db.tasks().find(task)!!.calendarId)
    }

    @Test fun subscriptionEventsRejectAttachments(): Unit = runBlocking {
        responses += body(first)
        val id = sync().add("https://example.org/school.ics", "Schule", 0xFF69A1FF)
        val event = db.subscriptions().events(id).first()
        val error = runCatching { AttachmentStore(context, db).add(event.id, android.net.Uri.parse("content://test/file.pdf")) }.exceptionOrNull()
        assertEquals(AttachmentStore.SUBSCRIBED, error?.message)
    }

    @Test fun aSetBackClockKeepsTheEventsOfAnEmptyFeed(): Unit = runBlocking {
        responses += body(first); now = 10_000_000L
        val id = sync().add("https://example.org/waste.ics", "Abfall", 0xFF51CAA4)
        val empty = body("BEGIN:VCALENDAR\nVERSION:2.0\nEND:VCALENDAR")
        responses += empty; assertTrue(sync().refresh(id).empty)
        now -= 120_000; responses += empty; assertTrue(sync().refresh(id).empty)
        assertEquals(3, db.subscriptions().events(id).size); assertEquals(now, db.subscriptions().find(id)!!.checkedAt)
    }
    @Test fun restoringNextToAnOwnCalendarOfTheSameNameKeepsTheSubscription(): Unit = runBlocking {
        responses += body(first)
        sync().add("https://example.org/waste.ics", "Abfall", 0xFF51CAA4)
        val backup = CalendarFiles.readCalendarBackup(CalendarFiles.backup(db.events().all(), db.calendars().all(), db.exceptions().all(), subscriptions = db.subscriptions().all()))
        val other = Room.inMemoryDatabaseBuilder(context, CalendarDatabase::class.java).addCallback(CalendarDatabase.defaultsCallback).allowMainThreadQueries().build()
        try {
            val own = CalendarRepository(other).save(UserCalendar(name = "Abfall", color = 0xFF51CAA4))
            CalendarRepository(other).import(backup)
            val feed = other.subscriptions().all().single()
            assertNotEquals(own, feed.calendarId); assertEquals("https://example.org/waste.ics", feed.url)
            assertEquals(3, other.subscriptions().events(feed.calendarId).size); assertTrue(other.events().all().none { it.calendarId == own })
        } finally { other.close() }
    }
    @Test fun anOwnCalendarOfTheBackupNeverLandsInAJustRestoredSubscription(): Unit = runBlocking {
        val red = 0xFF51CAA4; val own = UserCalendar(50, "Abfall (Import 2)", red)
        val backup = CalendarBackup(listOf(UserCalendar(40, "Abfall", red), own), listOf(Event(id = 1, title = "Eigener", start = "2030-01-05T10:00", end = "2030-01-05T11:00", calendarId = 50)), subscriptions = mapOf(40L to "https://example.org/waste.ics"))
        CalendarRepository(db).save(UserCalendar(name = "Abfall", color = red)); CalendarRepository(db).import(backup)
        responses += body(first); sync().refreshAll(onlyNew = true)
        val kept = db.events().all().single { it.title == "Eigener" }
        assertFalse(db.subscriptions().subscribed(kept.calendarId))
        assertEquals(3, db.subscriptions().events(db.subscriptions().all().single().calendarId).size)
    }
    @Test fun removingWaitsOnlyForTheRunningFetchAndNewFeedsLoadOnce(): Unit = runBlocking {
        val ids = (1..3).map { responses += body(first); sync().add("https://example.org/$it.ics", "Abo $it", 0xFF51CAA4) }
        requests.clear(); var removal: kotlinx.coroutines.Deferred<Long>? = null
        responses += { etag, modified ->
            removal = kotlinx.coroutines.GlobalScope.async(kotlinx.coroutines.Dispatchers.Default) { sync().remove(ids[2], 1) }
            Thread.sleep(500); body(first)(etag, modified)
        }
        responses += body(first); responses += body(first)
        assertEquals(0, sync().refreshAll()); removal!!.await()
        assertEquals(listOf("https://example.org/1.ics", "https://example.org/2.ics"), requests.map { it.first })
        db.subscriptions().update(db.subscriptions().find(ids[1])!!.copy(checkedAt = 0)); requests.clear()
        repeat(3) { sync().refreshAll(onlyNew = true) }
        assertEquals(listOf("https://example.org/2.ics"), requests.map { it.first })
    }
    @Test fun umlautDomainsAreAccepted() {
        assertEquals("https://xn--mll-hoa.example.org/a.ics", SubscriptionLinks.normalize("webcal://müll.example.org/a.ics"))
        assertEquals("https://xn--mll-hoa.example.org:8443/?k=1", SubscriptionLinks.normalize("https://müll.example.org:8443?k=1"))
    }
    @Test fun skippedEventsAreRecordedTogetherWithTheSubscription(): Unit = runBlocking {
        val feed = CalendarBackup(emptyList(), emptyList(), skipped = 1)
        val id = SubscriptionRepository(db).create(UserCalendar(name = "Uni", color = 0xFF51CAA4), "https://example.org/uni.ics", feed, now)
        assertEquals(SubscriptionRepository.PARTIAL, db.subscriptions().find(id)!!.error)
    }

    @Test fun unreadableEventsInAFeedAreShownInsteadOfSilentlyMissing(): Unit = runBlocking {
        val partial = """
            BEGIN:VCALENDAR
            VERSION:2.0
            BEGIN:VEVENT
            UID:lecture@test
            DTSTART:20300107T080000Z
            DTEND:20300107T100000Z
            SUMMARY:Vorlesung
            RRULE:FREQ=MONTHLY;BYDAY=MO,WE
            END:VEVENT
            BEGIN:VEVENT
            UID:exam@test
            DTSTART:20300301T080000Z
            DTEND:20300301T100000Z
            SUMMARY:Prüfung
            END:VEVENT
            END:VCALENDAR
        """
        responses += body(partial, "\"v1\"")
        val id = sync().add("https://example.org/uni.ics", "", 0xFF51CAA4)
        assertEquals(listOf("Prüfung"), db.subscriptions().events(id).map { it.title })
        assertEquals(SubscriptionRepository.PARTIAL, db.subscriptions().find(id)!!.error)
        now = 2_000L; responses += { etag, modified -> assertNull(etag); assertNull(modified); Fetched(null, etag, modified) }
        sync().refresh(id)
        assertEquals(SubscriptionRepository.PARTIAL, db.subscriptions().find(id)!!.error); assertEquals(2_000L, db.subscriptions().find(id)!!.updatedAt)
        now = 3_000L; responses += { _, _ -> throw IllegalStateException(SubscriptionHttp.UNREACHABLE) }
        runCatching { sync().refresh(id) }
        assertEquals(SubscriptionHttp.UNREACHABLE, db.subscriptions().find(id)!!.error)
        var asked: String? = "unset"
        now = 4_000L; responses += { etag, modified -> asked = etag; Fetched(null, etag, modified) }
        runCatching { sync().refresh(id) }
        assertNull(asked)
        now = 5_000L; responses += body(first, "\"v2\"")
        sync().refresh(id)
        assertNull(db.subscriptions().find(id)!!.error)
    }
}
