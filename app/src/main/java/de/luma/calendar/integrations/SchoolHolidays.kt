package de.luma.calendar.integrations

import androidx.core.util.writeText
import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import de.luma.calendar.data.HolidayStore
import de.luma.calendar.model.*
import org.json.*
import java.io.File
import java.time.LocalDate
import java.util.Locale

fun openHolidaysLanguage(locale: Locale) = when (locale.language) { "iw" -> "HE"; "in" -> "ID"; "nb", "nn", "no" -> "NO"; else -> locale.language.uppercase(Locale.ROOT) }
data class HolidayChoice(val code: String, val de: String, val en: String, val names: Map<String, String> = emptyMap()) { fun label(locale: Locale) = names[openHolidaysLanguage(locale)] ?: if (locale.language == "de") de else en }
data class SchoolPeriod(val id: String, val start: LocalDate, val end: LocalDate, val de: String, val en: String, val country: String, val region: String, val group: String, val names: Map<String, String> = emptyMap()) {
    fun event(locale: Locale) = Holiday("school/$country/$region/$group/$id", start, end, en, de).event(locale).let { it.copy(title = names[openHolidaysLanguage(locale)] ?: it.title) }.copy(notes = if (locale.language == "de") "Quelle: $SCHOOL_SOURCE" else "Source: $SCHOOL_SOURCE")
}
data class SchoolSnapshot(val periods: List<SchoolPeriod> = emptyList(), val countries: List<HolidayChoice> = emptyList(), val regions: List<HolidayChoice> = emptyList(), val groups: List<HolidayChoice> = emptyList(), val loadedYears: List<Int> = emptyList()) {
    fun groupNeeded(settings: AppSettings) = regions.isEmpty() && groups.isNotEmpty() && settings.schoolGroup.isEmpty()
    fun events(settings: AppSettings, locale: Locale) = if (!settings.schoolHolidays) emptyList() else periods.filter { it.country == settings.schoolCountry && it.region == settings.schoolRegion && it.group == settings.schoolGroup }.distinctBy { it.id }.map { it.event(locale) }
}

data class SchoolLoad(val busy: Boolean = false, val problem: String? = null)
enum class SchoolResult { READY, REGION_NEEDED, GROUP_NEEDED }

class SchoolHolidays(context: Context, private val download: (String) -> String = IntegrationHttp::download) {
    private val directory = File(context.filesDir, "school-holidays").apply { mkdirs() }
    fun metadata(country: String) {
        require(country.matches(Regex("[A-Z]{2}")))
        val countries = download("$BASE/Countries"); choices(countries, true); write("countries.json", countries); val regions = download("$BASE/Subdivisions?countryIsoCode=$country"); val groups = download("$BASE/Groups?countryIsoCode=$country")
        choices(regions); choices(groups)
        write("regions-$country.json", regions); write("groups-$country.json", groups)
    }
    private fun age(name: String, now: Long) = AtomicFile(File(directory, name)).let { file -> runCatching { file.openRead().close() }.fold({ (now - file.baseFile.lastModified()).coerceAtLeast(0) }, { Long.MAX_VALUE }) }
    fun ensure(settings: AppSettings, year: Int, force: Boolean = false, now: Long = System.currentTimeMillis(), active: () -> Boolean = { true }): SchoolResult {
        val country = settings.schoolCountry
        fun refresh(name: String, load: () -> Unit) {
            val age = age(name, now)
            if (!force && age < STALE) return
            try { load() } catch (error: Exception) { if (force || age == Long.MAX_VALUE) throw error }
        }
        refresh("groups-$country.json") { metadata(country) }
        if (settings.schoolRegion.isEmpty() && read(settings).regions.isNotEmpty()) return SchoolResult.REGION_NEEDED
        if (read(settings).groupNeeded(settings)) return SchoolResult.GROUP_NEEDED
        for (y in year..minOf(year + 1, 2100)) if (active()) refresh(file(country, settings.schoolRegion, settings.schoolGroup, y)) { fetch(country, settings.schoolRegion, settings.schoolGroup, y, keep = !force) }
        return SchoolResult.READY
    }
    private fun file(country: String, region: String, group: String, year: Int) = "periods-" + java.util.UUID.nameUUIDFromBytes("$country/$region/$group/$year".toByteArray()) + ".json"
    private fun stored(name: String) = synchronized(lock) { runCatching { AtomicFile(File(directory, name)).openRead().use { JSONObject(HolidayStore.boundedText(it)).getJSONArray("data").length() } }.getOrDefault(0) }
    fun fetch(country: String, region: String, group: String, year: Int, keep: Boolean = false) {
        validate(country, region, group); require(year in 1900..2100)
        val query = "countryIsoCode=$country&validFrom=$year-01-01&validTo=$year-12-31&subdivisionCode=${Uri.encode(region)}&groupCode=${Uri.encode(group)}"
        val content = download("$BASE/SchoolHolidays?$query")
        if (parse(content, country, region, group, year).isEmpty() && keep && stored(file(country, region, group, year)) > 0) { synchronized(lock) { File(directory, file(country, region, group, year)).setLastModified(System.currentTimeMillis()) }; return }
        require(region.isNotEmpty() || group.isNotEmpty() || JSONArray(content).let { a -> (0 until a.length()).all { a.getJSONObject(it).optBoolean("nationwide", true) } }) { "Bitte eine Region wählen. Schulferien unterscheiden sich je Region." }
        val wrapper = JSONObject().put("country", country).put("region", region).put("group", group).put("year", year).put("data", JSONArray(content))
        write(file(country, region, group, year), wrapper.toString())
        synchronized(lock) { directory.listFiles().orEmpty().filter { it.name.startsWith("periods-") }.sortedByDescending { it.lastModified() }.drop(12).forEach { AtomicFile(it).delete() } }
    }
    fun read(settings: AppSettings): SchoolSnapshot = synchronized(lock) {
        fun content(name: String) = runCatching { AtomicFile(File(directory, name)).openRead().use { HolidayStore.boundedText(it) } }.getOrNull()
        val years = mutableListOf<Int>()
        val periods = directory.listFiles().orEmpty().filter { it.name.startsWith("periods-") && it.extension == "json" }.sortedByDescending { it.lastModified() }.take(12).flatMap { f -> runCatching {
            val root = JSONObject(content(f.name) ?: error("cache")); val c = root.getString("country"); val r = root.getString("region"); val g = root.getString("group"); val y = root.getInt("year")
            val values = parse(root.getJSONArray("data").toString(), c, r, g, y)
            if (c == settings.schoolCountry && r == settings.schoolRegion && g == settings.schoolGroup) years += y
            values
        }.getOrDefault(emptyList()) }
        SchoolSnapshot(periods, content("countries.json")?.let { runCatching { choices(it, true) }.getOrDefault(emptyList()) }.orEmpty(),
            content("regions-${settings.schoolCountry}.json")?.let { runCatching { choices(it) }.getOrDefault(emptyList()) }.orEmpty(),
            content("groups-${settings.schoolCountry}.json")?.let { runCatching { choices(it) }.getOrDefault(emptyList()) }.orEmpty(), years.distinct().sorted())
    }
    private fun write(name: String, text: String) = synchronized(lock) {
        require(text.toByteArray().size <= HolidayStore.MAX_BYTES)
        AtomicFile(File(directory, name)).writeText(text)
    }
    companion object {
        const val BASE = "https://openholidaysapi.org"
        private const val MAX_CHOICES = 5000
        private const val STALE = 30L * 86_400_000
        private val CODE = Regex("[\\p{L}\\p{N}-]+")
        private val lock = Any()
        fun validate(country: String, region: String, group: String) { require(country.matches(Regex("[A-Z]{2}")) && listOf(region, group).all { it.isEmpty() || it.length <= 80 && it.matches(CODE) }) }
        fun names(array: JSONArray): Map<String, String> {
            require(array.length() in 1..30)
            val values = (0 until array.length()).map { i -> array.getJSONObject(i).let { it.getString("language").uppercase(Locale.ROOT) to it.getString("text").trim() } }.toMap()
            require(values.values.all { it.isNotBlank() && it.length <= 200 })
            return values
        }
        private fun english(values: Map<String, String>) = values["EN"] ?: values.values.first()
        fun choices(text: String, countries: Boolean = false): List<HolidayChoice> {
            require(text.toByteArray().size <= HolidayStore.MAX_BYTES)
            val result = mutableListOf<HolidayChoice>()
            fun walk(array: JSONArray, depth: Int) { require(depth <= 5 && array.length() <= MAX_CHOICES); for (i in 0 until array.length()) {
                val row = array.getJSONObject(i); val code = row.getString(if (countries) "isoCode" else "code")
                require(if (countries) code.matches(Regex("[A-Z]{2}")) else code.length in 1..80 && code.matches(CODE)); val all = names(row.getJSONArray("name")); val en = english(all); result += HolidayChoice(code, all["DE"] ?: en, en, all); require(result.size <= MAX_CHOICES)
                row.optJSONArray("children")?.let { walk(it, depth + 1) }
            } }
            walk(JSONArray(text), 0); require(result.map { it.code }.distinct().size == result.size); return result
        }
        fun parse(text: String, country: String, region: String, group: String, year: Int): List<SchoolPeriod> {
            validate(country, region, group); require(year in 1900..2100 && text.toByteArray().size <= HolidayStore.MAX_BYTES)
            val array = JSONArray(text); require(array.length() <= 1000)
            return (0 until array.length()).map { i -> val row = array.getJSONObject(i)
                require(row.getString("type") in setOf("School", "BackToSchool", "EndOfLessons"))
                val start = LocalDate.parse(row.getString("startDate")); val last = LocalDate.parse(row.getString("endDate"))
                require(start.year in 1900..2100 && last >= start && last <= start.plusDays(365) && last >= LocalDate.of(year, 1, 1) && start <= LocalDate.of(year, 12, 31))
                val id = row.getString("id"); java.util.UUID.fromString(id)
                val all = names(row.getJSONArray("name")); val en = english(all); SchoolPeriod(id, start, last.plusDays(1), all["DE"] ?: en, en, country, region, group, all)
            }.also { require(it.map { p -> p.id }.distinct().size == it.size) }
        }
    }
}
