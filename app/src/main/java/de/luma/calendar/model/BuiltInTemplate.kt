package de.luma.calendar.model

data class BuiltInTemplate(val name: String, val emoji: String, val calendarId: Long, val minutes: Int, val allDay: Boolean = false, val repeat: Repeat = Repeat.NONE,
    val interval: Int = 1, val reminder: Int = -1, val reminderClock: String = "09:00", val hour: Int = 9, val extra: List<Int> = emptyList()) {
    companion object {
        val all = listOf(
            BuiltInTemplate("Arzttermin", "🩺", 1, 60, reminder = 60, hour = 9),
            BuiltInTemplate("Zahnarzt", "🦷", 1, 60, reminder = 60, hour = 10),
            BuiltInTemplate("Friseur", "💇", 1, 60, reminder = 60, hour = 15),
            BuiltInTemplate("Sport", "🏃", 1, 90, reminder = 30, hour = 18),
            BuiltInTemplate("Besprechung", "💼", 2, 60, reminder = 15, hour = 10),
            BuiltInTemplate("Telefonat", "📞", 2, 30, reminder = 10, hour = 11),
            BuiltInTemplate("Mittagessen", "🍽️", 1, 60, reminder = 30, hour = 12),
            BuiltInTemplate("Abendessen", "🍷", 3, 120, reminder = 60, hour = 19),
            BuiltInTemplate("Elternabend", "🏫", 3, 120, reminder = 120, hour = 19),
            BuiltInTemplate("Geburtstag", "🎈", 4, 1440, allDay = true, repeat = Repeat.YEARLY, reminder = 0, extra = listOf(7 * 1440)),
            BuiltInTemplate("Jahrestag", "💞", 3, 1440, allDay = true, repeat = Repeat.YEARLY, reminder = 0),
            BuiltInTemplate("Müllabfuhr", "🗑️", 1, 1440, allDay = true, repeat = Repeat.WEEKLY, interval = 2, reminder = 1440, reminderClock = "18:00"),
            BuiltInTemplate("Urlaub", "🏖️", 1, 7 * 1440, allDay = true),
            BuiltInTemplate("Lernen", "📚", 1, 120, reminder = 15, hour = 17),
        )
    }
}
