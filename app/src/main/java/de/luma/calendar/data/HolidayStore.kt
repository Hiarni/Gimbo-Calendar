package de.luma.calendar.data

import androidx.core.util.writeText
import androidx.core.util.writeBytes
import android.content.Context
import android.util.AtomicFile
import de.luma.calendar.model.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.time.LocalDate
import java.time.format.DateTimeFormatter

class HolidayStore(context: Context, private val download: (String) -> String = ::downloadHttps) {
    private val directory = java.io.File(context.filesDir, "holidays").apply { mkdirs() }
    fun read(): HolidaySnapshot = synchronized(storageLock) { HolidaySnapshot(directory.listFiles().orEmpty().filter { it.extension == "json" }.flatMap { file ->
        runCatching { decode(AtomicFile(file).openRead().use { boundedText(it) }) }.getOrDefault(emptyList())
    }) }
    private fun yearFile(country: String, year: Int) = java.io.File(directory, "$country-$year.json")
    fun due(country: String, year: Int, now: Long = System.currentTimeMillis(), since: Int = year): List<Int> {
        val loaded = read().years(country)
        return (since..minOf(year + 1, 2100)).filter { it !in loaded || it >= year && now - yearFile(country, it).lastModified() > STALE }
    }
    fun fetch(country: String, year: Int) {
        require(country in COUNTRIES) { NO_COUNTRY }
        require(year in 1900..2100) { "Ungültige Feiertagsdaten." }
        val holidays = parseApiV4(download("https://nagerholidays.com/api/v4/Holidays/$country/$year"), country, year)
        write("$country-$year.json", holidays)
    }
    fun refreshImport(untitled: String = "Ohne Titel", today: LocalDate = LocalDate.now()) = synchronized(storageLock) {
        val source = java.io.File(directory, "import.ics")
        if (!source.exists() || !java.io.File(directory, "import.json").exists()) return@synchronized
        val stamp = java.io.File(directory, "import.year")
        if (runCatching { stamp.readText().toInt() }.getOrNull() == today.year) return@synchronized
        importCalendarIcs(source.readText(), today.minusYears(1).withDayOfYear(1), untitled)
    }
    fun importCalendarIcs(text: String, from: LocalDate = LocalDate.now().minusYears(1).withDayOfYear(1), untitled: String = "Ohne Titel") = synchronized(storageLock) {
        require(text.toByteArray(Charsets.UTF_8).size <= MAX_BYTES) { "Die Feiertagsdatei ist zu groß (maximal 2 MB)." }
        val backup = IcsFiles.read(text, java.time.ZoneOffset.UTC, untitled)
        require(backup.events.all { it.allDay } && backup.exceptions.all { it.replacement?.allDay != false }) { "Nur ganztägige Feiertagstermine sind erlaubt." }
        val singles = backup.events.filter { it.repeat == Repeat.NONE }.map { event ->
            Holiday("import/${event.id}/${event.start}", java.time.LocalDateTime.parse(event.start).toLocalDate(), java.time.LocalDateTime.parse(event.end).toLocalDate(), event.title, imported = true)
        }
        val recurring = EventEngine.occurrences(backup.events.filter { it.repeat != Repeat.NONE }, from, from.plusYears(7), java.time.ZoneOffset.UTC, backup.exceptions, maxOccurrences = 10001)
        val entries = singles + recurring.map { o -> Holiday("import/${o.key}", o.start.toLocalDate(), o.end.toLocalDate(), o.event.title, imported = true) }

        require(entries.isNotEmpty() && entries.size <= 10000) { "Keine Feiertage in dieser Datei." }
        val bytes = bytes(entries); val source = java.io.File(directory, "import.ics"); val stamp = java.io.File(directory, "import.year")
        stamp.delete()
        if (recurring.isNotEmpty()) AtomicFile(source).writeText(text) else source.delete()
        AtomicFile(java.io.File(directory, "import.json")).writeBytes(bytes)
        if (recurring.isNotEmpty()) stamp.writeText(from.plusYears(1).year.toString())
        backup.skipped
    }
    fun removeImport() = synchronized(storageLock) { AtomicFile(java.io.File(directory, "import.json")).delete(); java.io.File(directory, "import.ics").delete(); java.io.File(directory, "import.year").delete() }
    private fun bytes(holidays: List<Holiday>) = encode(holidays).toByteArray(Charsets.UTF_8).also { require(it.size <= MAX_BYTES) { "Die Feiertagsdatei ist zu groß (maximal 2 MB)." } }
    private fun write(name: String, holidays: List<Holiday>) = synchronized(storageLock) { AtomicFile(java.io.File(directory, name)).writeBytes(bytes(holidays)) }
    companion object {
        private val storageLock = Any()
        const val MAX_BYTES = 2 * 1024 * 1024
        const val NO_COUNTRY = "Für dieses Land gibt es keine Feiertage zum Laden. Du kannst eine Feiertagsdatei (.ics) importieren."
        const val FAILED = "Feiertage konnten nicht geladen werden. Bereits geladene Daten bleiben erhalten."
        private const val STALE = 30L * 86_400_000
        const val NO_YEAR = "Für dieses Jahr liefert der Anbieter keine Feiertage."

        val COUNTRIES: Set<String> = ("AD AG AI AL AM AO AR AT AU AW AX BA BB BD BE BF BG BH BI BJ BL BM BO BQ BR BS BW BY BZ CA CC CD CF CG CH CI CK CL CM CN CO CR CU CV CW CX CY CZ DE DJ DK DM DO DZ EC EE EG ER ES ET FI FK FM FO FR GA GB GD GE GF GG GH GI GL GM GN GP GQ GR GT GW GY HK HN HR HT HU ID IE IM IQ IS IT JE JM JP KE KH KI KM KN KR KY " +
            "KZ LC LI LR LS LT LU LV LY MA MC MD ME MF MG MH MK ML MN MP MQ MR MS MT MW MX MZ NA NC NE NF NG NI NL NO NR NU NZ PA PE PF PG PH PL PM PN PR PT PW PY RO RS RU RW SB SC SD SE SG SH SI SJ SK SL SM SN SO SR SS ST SV SX SY SZ TC TD TG TK TN TO TR TT TV TZ UA UG US UY UZ VA VC VE VG VI VN VU WF WS YE ZA ZM ZW").split(' ').toSet()
        fun boundedText(input: InputStream) = String(de.luma.calendar.integrations.AttachmentStore.bounded(input, MAX_BYTES, "Die Feiertagsdatei ist zu groß (maximal 2 MB)."), Charsets.UTF_8)

        fun parseApiV4(text: String, country: String, year: Int): List<Holiday> {
            require(text.toByteArray(Charsets.UTF_8).size <= MAX_BYTES) { "Die Feiertagsdatei ist zu groß (maximal 2 MB)." }
            val values = JSONArray(text)
            require(values.length() in 1..1000) { "Ungültige Feiertagsdaten." }
            val normalized = JSONArray()
            for (i in 0 until values.length()) {
                val row = values.getJSONObject(i)
                normalized.put(JSONObject(row.toString()).put("types", row.getJSONArray("holidayTypes"))
                    .put("counties", row.optJSONArray("subdivisionCodes") ?: JSONObject.NULL).put("global", row.getBoolean("nationalHoliday"))
                    .put("localName", HolidayNames.german(row.getString("name"), country, row.getString("date").takeLast(5))))
            }
            return parseApi(normalized.toString(), country, year)
        }
        fun parseApi(text: String, country: String, year: Int): List<Holiday> {
            require(text.toByteArray().size <= MAX_BYTES) { "Die Feiertagsdatei ist zu groß (maximal 2 MB)." }
            val array = JSONArray(text)
            require(array.length() in 1..1000) { "Ungültige Feiertagsdaten." }
            val holidays = (0 until array.length()).mapNotNull { index ->
                val item = array.getJSONObject(index)
                require(item.getString("countryCode") == country) { "Ungültige Feiertagsdaten." }
                val date = LocalDate.parse(item.getString("date"))
                require(date.year == year) { "Ungültige Feiertagsdaten." }
                val types = item.getJSONArray("types")
                if ((0 until types.length()).none { types.getString(it) == "Public" }) return@mapNotNull null
                val regions = item.optJSONArray("counties")?.let { values -> (0 until values.length()).map { values.getString(it) }.toSet() }.orEmpty()
                require(regions.all { it.startsWith("$country-") && it.length <= 20 }) { "Ungültige Feiertagsdaten." }
                val name = item.getString("name").trim()
                val local = item.getString("localName").trim()
                require(name.isNotEmpty() && name.length <= 200 && local.isNotEmpty() && local.length <= 200) { "Ungültige Feiertagsdaten." }
                Holiday("api/$country/$date/$name/${regions.sorted()}", date, name = name, localName = local,
                    country = country, regions = regions, national = item.getBoolean("global"))
            }
            require(holidays.isNotEmpty()) { "Ungültige Feiertagsdaten." }
            return holidays.distinctBy { it.uid }
        }
        fun encode(holidays: List<Holiday>): String = JSONArray().also { array -> holidays.forEach { h ->
            array.put(JSONObject().put("uid", h.uid).put("date", h.date.toString()).put("end", h.end.toString())
                .put("name", h.name).put("localName", h.localName).put("country", h.country)
                .put("regions", JSONArray(h.regions.toList())).put("national", h.national).put("imported", h.imported))
        } }.toString()
        fun decode(text: String): List<Holiday> {
            val array = JSONArray(text)
            return (0 until array.length()).map { index -> val h = array.getJSONObject(index)
                val regions = h.getJSONArray("regions")
                val date = LocalDate.parse(h.getString("date")); val name = h.getString("name"); val country = h.getString("country"); val imported = h.getBoolean("imported")
                val local = h.getString("localName").let { if (!imported && it == name) HolidayNames.german(name, country, h.getString("date").takeLast(5)) else it }
                Holiday(h.getString("uid"), date, LocalDate.parse(h.getString("end")), name, local, country,
                    (0 until regions.length()).map { regions.getString(it) }.toSet(), h.getBoolean("national"), imported)
            }
        }
        private fun downloadHttps(url: String): String = de.luma.calendar.integrations.IntegrationHttp.download(url, FAILED, NO_YEAR)
    }
}
