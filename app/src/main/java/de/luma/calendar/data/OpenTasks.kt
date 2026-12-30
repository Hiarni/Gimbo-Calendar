package de.luma.calendar.data

import android.content.Context

class OpenTasks(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("open-tasks", Context.MODE_PRIVATE)
    fun all(): List<Long> = prefs.getString("ids", null).orEmpty().split(',').mapNotNull(String::toLongOrNull)
    operator fun contains(task: Long) = task in all()
    operator fun set(task: Long, open: Boolean) {
        val before = all()
        if (task in before != open) prefs.edit().putString("ids", (if (open) (before + task).takeLast(LIMIT) else before - task).joinToString(",")).apply()
    }
    companion object { const val LIMIT = 500 }
}
