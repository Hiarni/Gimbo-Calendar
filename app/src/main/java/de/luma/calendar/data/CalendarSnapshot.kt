package de.luma.calendar.data

import androidx.room.withTransaction
import de.luma.calendar.model.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen

data class CalendarSnapshot(val events: List<Event>, val calendars: List<UserCalendar>, val exceptions: List<EventException>, val tasks: List<CalendarTask>, val templates: List<EventTemplate>, val attachments: List<EventAttachment> = emptyList(), val travel: List<TravelPlan> = emptyList(), val categories: List<EventCategory> = emptyList(), val notes: List<CalendarNote> = emptyList())

fun <T> Flow<T>.retrying(onError: (Throwable) -> Unit = {}, pause: (Long) -> Long = { 1000L shl it.coerceAtMost(5).toInt() }): Flow<T> = retryWhen { cause, attempt ->
    (cause is Exception && cause !is CancellationException).also { if (it) { onError(cause); delay(pause(attempt)) } }
}
fun CalendarDatabase.observeSnapshot(background: Boolean = false, onError: (Throwable) -> Unit = {}) = invalidationTracker.createFlow(*(listOf("events", "calendars", "event_exceptions", "tasks", "attachments", "travel_plans", "event_categories") + if (background) emptyList() else listOf("templates", "notes")).toTypedArray()).map {
    withTransaction { CalendarSnapshot(events().all(), calendars().all(), exceptions().all(), tasks().all(), if (background) emptyList() else templates().all(), integrations().attachments(), integrations().travel(), categories().all(), if (background) emptyList() else notes().all()) }
}.retrying(onError)
