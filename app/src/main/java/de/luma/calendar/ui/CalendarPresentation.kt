package de.luma.calendar.ui

import androidx.compose.runtime.*
import androidx.lifecycle.compose.LifecycleResumeEffect
import de.luma.calendar.model.*
import de.luma.calendar.i18n.*
import java.time.*
import java.util.Locale

val LocalCategories = compositionLocalOf<List<EventCategory>> { emptyList() }
@Composable fun Event.presentationColor(): Long = LocalCategories.current.firstOrNull { it.id == categoryId }?.color ?: calendarColor(LocalCalendars.current)
val LocalCalendars = compositionLocalOf<List<UserCalendar>> { UserCalendar.defaults() }
val LocalDimPast = compositionLocalOf { false }
@Composable fun Event.calendarDisplayName(): String {
    val t = texts()
    return calendarLabel(LocalCalendars.current) { t(it) }
}
@Composable internal fun rememberZone(): ZoneId {
    var zone by remember { mutableStateOf(ZoneId.systemDefault()) }
    LifecycleResumeEffect(Unit) { zone = ZoneId.systemDefault(); onPauseOrDispose { } }
    return zone
}
@Composable internal fun rememberToday(): LocalDate {
    var today by remember { mutableStateOf(LocalDate.now()) }
    LifecycleResumeEffect(Unit) { today = LocalDate.now(); onPauseOrDispose { } }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(millisUntilNextDay(LocalDateTime.now())); today = LocalDate.now() } }
    return today
}
internal fun millisUntilNextDay(now: LocalDateTime, zone: ZoneId = ZoneId.systemDefault()): Long = Duration.between(now.atZone(zone), now.toLocalDate().plusDays(1).atStartOfDay(zone)).toMillis() + 1000
internal fun mediumDate(value: String, locale: Locale): String = runCatching { LocalDate.parse(value).format(Formats.mediumDate(locale)) }.getOrDefault(value)
