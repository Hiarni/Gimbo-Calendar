package de.luma.calendar.data

import androidx.core.util.writeText
import android.content.Context
import android.util.AtomicFile
import de.luma.calendar.model.ShiftCodec
import de.luma.calendar.model.ShiftEngine
import de.luma.calendar.model.ShiftPartner
import de.luma.calendar.model.ShiftPlan
import org.json.JSONArray
import java.io.File

class ShiftStore(context: Context, name: String = "shifts.json") {
    private val file = AtomicFile(File(context.applicationContext.filesDir, name))
    fun read(): List<ShiftPlan> = synchronized(LOCK) { runCatching {
        if (!file.baseFile.exists()) emptyList() else ShiftCodec.readTolerant(JSONArray(String(file.readFully(), Charsets.UTF_8))).let { (plans, skipped) -> if (skipped > 0) keepUnreadable(unreadable()); plans }
    }.onFailure { android.util.Log.e("GimboCalendar", "Cannot read shift plans", it); keepUnreadable(null) }.getOrDefault(emptyList()) }
    private fun keepUnreadable(entries: List<org.json.JSONObject>?) { runCatching {
        val content = entries?.let { JSONArray(it).toString().toByteArray(Charsets.UTF_8) } ?: file.baseFile.readBytes()
        File(file.baseFile.parentFile, "shifts-unreadable-${java.util.zip.CRC32().apply { update(content) }.value}.json").let { if (!it.exists()) it.writeBytes(content) }
    } }
    private fun unreadable(): List<org.json.JSONObject>? {
        if (!file.baseFile.exists()) return emptyList()
        val array = runCatching { JSONArray(String(file.readFully(), Charsets.UTF_8)) }.getOrNull() ?: return null
        return (0 until array.length()).mapNotNull { i -> array.optJSONObject(i)?.takeIf { runCatching { ShiftCodec.read(it) }.isFailure } }
    }
    fun intact(): Boolean = synchronized(LOCK) { unreadable()?.isEmpty() == true }
    fun write(plans: List<ShiftPlan>) = synchronized(LOCK) {
        val checked = plans.map { it.checked() }
        require(checked.size <= 20 && checked.map { it.id }.distinct().size == checked.size) { "Höchstens 20 Schichtpläne." }
        val kept = unreadable()
        if (kept == null || kept.isNotEmpty()) keepUnreadable(kept)
        val output = ShiftCodec.json(checked).also { array -> kept.orEmpty().forEach { array.put(it) } }
        file.writeText(output.toString())
    }
    fun fresh(incoming: List<ShiftPlan>): List<ShiftPlan> {
        val current = read()
        return incoming.filter { plan -> current.none { it.copy(id = 0, enabled = true) == plan.copy(id = 0, enabled = true) } }.distinctBy { it.copy(id = 0, enabled = true) }
            .also { require(current.size + it.size <= 20) { "Höchstens 20 Schichtpläne." } }
    }
    fun merge(incoming: List<ShiftPlan>): Int = synchronized(LOCK) {
        val current = read()
        val fresh = fresh(incoming)
        if (fresh.isEmpty()) return 0
        var next = (current.maxOfOrNull { it.id } ?: 0) + 1
        val added = ShiftPartner.imported(current, fresh.map { plan -> plan.copy(id = next++) })
        write(current + added)
        return added.size
    }
    companion object {
        fun templates(context: Context) = ShiftStore(context, "shift-templates.json")
        private val LOCK = Any()
        fun ics(plan: ShiftPlan, from: java.time.LocalDate, until: java.time.LocalDate, zone: java.time.ZoneId = java.time.ZoneId.systemDefault(), namespace: String = java.util.UUID.randomUUID().toString()): String {
            val shown = listOf(plan.copy(enabled = true, partner = false))
            return IcsFiles.write(ShiftEngine.events(shown, from, until, zone), ShiftEngine.calendars(shown), emptyList(), namespace = namespace)
        }
    }
}
