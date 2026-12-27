package de.luma.calendar.model

enum class TextArea(val label: String) { HEADER("Monatsname und Titel"), DAYS("Tageszahlen"), ENTRIES("Einträge im Kalender"), LISTS("Termine und Agenda"), TASKS("Aufgaben"), NOTES("Notizen") }

data class TextInks(val colors: Map<TextArea, Long> = emptyMap(), val readable: Boolean = true) : java.io.Serializable {
    operator fun get(area: TextArea): Long? = colors[area]
    fun with(area: TextArea, color: Long?): TextInks = copy(colors = if (color == null) colors - area else colors + (area to (color or 0xFF000000L)))
    fun store(): String = colors.toSortedMap().entries.joinToString(",") { "${it.key.name}=${it.value.toString(16)}" }
    fun checked(): TextInks { require(colors.values.all { it in 0xFF000000L..0xFFFFFFFFL }); return this }
    companion object {
        fun read(text: String?, readable: Boolean): TextInks = TextInks(text.orEmpty().split(',').mapNotNull { part ->
            val (name, value) = part.split('=').takeIf { it.size == 2 } ?: return@mapNotNull null
            val area = TextArea.entries.firstOrNull { it.name == name } ?: return@mapNotNull null
            value.toLongOrNull(16)?.takeIf { it in 0xFF000000L..0xFFFFFFFFL }?.let { area to it }
        }.toMap(), readable)
    }
}
