package de.luma.calendar.model

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "calendar_subscriptions", foreignKeys = [ForeignKey(entity = UserCalendar::class, parentColumns = ["id"], childColumns = ["calendarId"], onDelete = ForeignKey.CASCADE)])
data class CalendarSubscription(
    @PrimaryKey val calendarId: Long,
    val url: String,
    val etag: String? = null,
    val modified: String? = null,
    val updatedAt: Long = 0,
    val checkedAt: Long = 0,
    val error: String? = null,
)

@Entity(tableName = "subscription_events", primaryKeys = ["calendarId", "uid"],
    foreignKeys = [ForeignKey(entity = CalendarSubscription::class, parentColumns = ["calendarId"], childColumns = ["calendarId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = Event::class, parentColumns = ["id"], childColumns = ["eventId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["eventId"], unique = true)])
data class SubscriptionEvent(val calendarId: Long, val uid: String, val eventId: Long)
