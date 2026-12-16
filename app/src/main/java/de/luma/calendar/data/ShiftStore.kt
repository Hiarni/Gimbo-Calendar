package de.luma.calendar.data

import android.content.Context
import android.util.AtomicFile
import de.luma.calendar.model.ShiftCodec
import de.luma.calendar.model.ShiftPlan
import org.json.JSONArray
import java.io.File

class ShiftStore(context: Context) {
    private val file = AtomicFile(File(context.applicationContext.filesDir, "shifts.json"))
    @Synchronized fun read(): List<ShiftPlan> = runCatching { if (!file.baseFile.exists()) emptyList() else ShiftCodec.read(JSONArray(String(file.readFully(), Charsets.UTF_8))) }
        .onFailure { android.util.Log.e("GimboCalendar", "Cannot read shift plans", it) }.getOrDefault(emptyList())
    @Synchronized fun write(plans: List<ShiftPlan>) {
        val checked = plans.map { it.checked() }
        require(checked.size <= 20 && checked.map { it.id }.distinct().size == checked.size) { "Höchstens 20 Schichtpläne." }
        val stream = file.startWrite()
        try { stream.write(ShiftCodec.json(checked).toString().toByteArray(Charsets.UTF_8)); file.finishWrite(stream) } catch (error: Exception) { file.failWrite(stream); throw error }
    }
    fun merge(incoming: List<ShiftPlan>): Int {
        if (incoming.isEmpty()) return 0
        val current = read()
        var next = (current.maxOfOrNull { it.id } ?: 0) + 1
        val added = incoming.map { plan -> plan.copy(id = next++) }
        write(current + added)
        return added.size
    }
}
