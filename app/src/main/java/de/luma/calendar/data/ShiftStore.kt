package de.luma.calendar.data

import android.content.Context
import android.util.AtomicFile
import de.luma.calendar.model.ShiftCodec
import de.luma.calendar.model.ShiftEngine
import de.luma.calendar.model.ShiftPlan
import org.json.JSONArray
import java.io.File

class ShiftStore(context: Context) {
    private val file = AtomicFile(File(context.applicationContext.filesDir, "shifts.json"))
    @Synchronized fun read(): List<ShiftPlan> = runCatching {
        if (!file.baseFile.exists()) emptyList() else ShiftCodec.readTolerant(JSONArray(String(file.readFully(), Charsets.UTF_8))).let { (plans, skipped) -> if (skipped > 0) keepUnreadable(); plans }
    }.onFailure { android.util.Log.e("GimboCalendar", "Cannot read shift plans", it); keepUnreadable() }.getOrDefault(emptyList())
    private fun keepUnreadable() { runCatching { File(file.baseFile.parentFile, "shifts-unreadable.json").takeIf { !it.exists() }?.let { file.baseFile.copyTo(it) } } }
    @Synchronized fun write(plans: List<ShiftPlan>) {
        val checked = plans.map { it.checked() }
        require(checked.size <= 20 && checked.map { it.id }.distinct().size == checked.size) { "Höchstens 20 Schichtpläne." }
        val stream = file.startWrite()
        try { stream.write(ShiftCodec.json(checked).toString().toByteArray(Charsets.UTF_8)); file.finishWrite(stream) } catch (error: Exception) { file.failWrite(stream); throw error }
    }
    fun fresh(incoming: List<ShiftPlan>): List<ShiftPlan> {
        val current = read()
        return incoming.filter { plan -> current.none { it.copy(id = 0, enabled = true) == plan.copy(id = 0, enabled = true) } }.distinctBy { it.copy(id = 0, enabled = true) }
            .also { require(current.size + it.size <= 20) { "Höchstens 20 Schichtpläne." } }
    }
    fun merge(incoming: List<ShiftPlan>): Int {
        val current = read()
        val fresh = fresh(incoming)
        if (fresh.isEmpty()) return 0
        var next = (current.maxOfOrNull { it.id } ?: 0) + 1
        val added = fresh.map { plan -> plan.copy(id = next++) }
        write(current + added)
        return added.size
    }
    companion object {
        fun ics(plan: ShiftPlan, from: java.time.LocalDate, until: java.time.LocalDate, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String {
            val shown = listOf(plan.copy(enabled = true))
            return IcsFiles.write(ShiftEngine.events(shown, from, until, zone), ShiftEngine.calendars(shown), emptyList())
        }
    }
}
