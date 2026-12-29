package de.luma.calendar.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import de.luma.calendar.i18n.*
import de.luma.calendar.model.*
import kotlin.math.roundToInt
import java.time.*

@Composable fun WeekTimeline(start: LocalDate, occurrences: List<Occurrence>, today: LocalDate, onOpen: (Occurrence) -> Unit, onAdd: (LocalDate, Int) -> Unit,
    onDay: (LocalDate) -> Unit, count: Int = 7, startHour: Int = 7, settings: de.luma.calendar.model.AppSettings = de.luma.calendar.model.AppSettings(), onZoom: (Float) -> Unit = {}, plans: List<ShiftPlan> = emptyList(), onMove: (Occurrence, LocalDateTime) -> Unit) {
    val t = texts(); val calendars = LocalCalendars.current; val categories = LocalCategories.current
    val haptic = LocalHapticFeedback.current; val subscribed by de.luma.calendar.data.SubscribedCalendars.ids.collectAsState()
    var zoom by remember { mutableFloatStateOf(settings.timelineZoom) }
    LaunchedEffect(settings.timelineZoom) { zoom = settings.timelineZoom }
    val hourHeight = 64.dp * zoom; val density = LocalDensity.current; val pixelsPerMinute = with(density) { hourHeight.toPx() } / 60
    val days = remember(start, count) { (0L until count).map(start::plusDays) }
    val shifts = remember(occurrences) { occurrences.filter { de.luma.calendar.model.ShiftEngine.isShift(it.event) } }
    val zone = rememberZone()
    val shiftDays = remember(shifts, days, zone) { days.associateWith { day -> shifts.filter { onDay(it, day) } } }
    val timed = remember(occurrences) { occurrences.filterNot { de.luma.calendar.model.ShiftEngine.isShift(it.event) } }
    val allDay = remember(timed, days) { val whole = timed.filter { it.event.allDay }; days.associateWith { day -> whole.filter { overlapsDay(it, day) } } }
    val partner = remember(plans, start, count) { ShiftPartner.view(plans, start, start.plusDays(count.toLong())) }
    val now by produceState(LocalDateTime.now()) { while (true) { kotlinx.coroutines.delay(60000); value = LocalDateTime.now() } }
    val line = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .6f)
    val dim = LocalDimPast.current
    fun topHour() = if (today in days) maxOf(0, LocalTime.now().hour - 1) else startHour
    fun topOffset() = with(density) { maxOf(0, (topHour() * hourHeight.value).dp.roundToPx() - 10.dp.roundToPx()) }
    val scroll = rememberScrollState(topOffset())
    var anchor by remember { mutableFloatStateOf(-1f) }
    var scrolledFor by rememberSaveable { mutableStateOf("$start|$count") }
    LaunchedEffect(start, count) { if (scrolledFor != "$start|$count") { scrolledFor = "$start|$count"; scroll.scrollTo(topOffset()) } }
    LaunchedEffect(zoom) {
        if (anchor >= 0f) { androidx.compose.runtime.withFrameNanos { }; scroll.scrollTo((anchor * pixelsPerMinute).roundToInt()); anchor = -1f }
        kotlinx.coroutines.delay(600); if (zoom != settings.timelineZoom) onZoom(zoom)
    }
    val hourLabels = remember(t.locale, Formats.is24Hour(t.context)) { (0..23).map { LocalTime.of(it, 0).format(Formats.time(t.context, t.locale)) } }
    val weekendSet = remember(t.locale) { weekendDays(t.locale) }
    val todayTint = MaterialTheme.colorScheme.primary.copy(alpha = .04f); val weekendTint = if (lightTheme()) MaterialTheme.colorScheme.surfaceDim.copy(alpha = .7f) else MaterialTheme.colorScheme.surfaceContainerLow; val holidayTint = Color(de.luma.calendar.model.Category.HOLIDAY.color).copy(alpha = .08f)
    fun dayTint(day: LocalDate) = when {
        day == today -> todayTint
        settings.highlightHolidays && allDay[day].orEmpty().any { it.event.category == de.luma.calendar.model.Category.HOLIDAY } -> holidayTint
        settings.highlightWeekends && day.dayOfWeek in weekendSet -> weekendTint
        else -> Color.Transparent
    }
    BoxWithConstraints(Modifier.fillMaxSize().then(if (lightTheme()) Modifier.background(MaterialTheme.colorScheme.surfaceContainer) else Modifier).testTag("week-timeline")) {
        val dayWidth = (maxWidth - 40.dp) / count
        Column {
            Row(Modifier.padding(start = 40.dp)) {
                days.forEach { day -> Column(Modifier.width(dayWidth).background(dayTint(day)).clickable(onClickLabel = day.pretty(t.locale)) { onDay(day) }.padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(day.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, t.locale), style = MaterialTheme.typography.labelSmall, color = if (day == today) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    Box(Modifier.size(30.dp).background(if (day == today) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape), contentAlignment = Alignment.Center) {
                        Text(day.dayOfMonth.toString(), style = MaterialTheme.typography.titleSmall, color = if (day == today) MaterialTheme.colorScheme.onPrimary else textInk(TextArea.DAYS, MaterialTheme.colorScheme.background) ?: MaterialTheme.colorScheme.onSurface)
                    }
                    shiftDays[day].orEmpty().forEach { o ->
                        val color = o.event.calendarColor(calendars)
                        Text(o.title, Modifier.fillMaxWidth().padding(horizontal = 1.dp, vertical = 1.dp).clip(RoundedCornerShape(4.dp)).background(Color(color)).clickable(onClickLabel = o.title) { onOpen(o) }.padding(horizontal = 2.dp).testTag("week-shift-$day"),
                            maxLines = 1, softWrap = false, overflow = TextOverflow.Clip, fontSize = 9.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = textInk(TextArea.ENTRIES, Color(color)) ?: Color(textOnAccent(color.toInt())))
                    }
                    PartnerStrip(partner, day)
                    val whole = allDay[day].orEmpty()
                    if (whole.isNotEmpty()) Column(if (count == 1) Modifier.heightIn(max = 120.dp).verticalScroll(rememberScrollState()) else Modifier) { (if (count == 1) whole else whole.take(1)).forEach { o ->
                        val chip = Color(o.event.presentationColor()).copy(alpha = .85f).compositeOver(MaterialTheme.colorScheme.background)
                        Text(o.title + if (count > 1 && whole.size > 1) " +${whole.size - 1}" else "", Modifier.fillMaxWidth().padding(horizontal = 1.dp, vertical = 2.dp)
                            .background(chip, RoundedCornerShape(4.dp)).clickable(onClickLabel = o.title) { onOpen(o) }.padding(horizontal = 2.dp),
                            maxLines = 1, softWrap = false, overflow = TextOverflow.Clip, fontSize = 9.sp, color = textInk(TextArea.ENTRIES, chip) ?: Color(textOnAccent(chip.toArgb())))
                    } }
                } }
            }
            HorizontalDivider(color = line)
            Row(Modifier.pointerInput(settings.pinchZoom) { if (settings.pinchZoom) pinch { val next = (zoom * it).coerceIn(.5f, 2.5f); if (next != zoom) { if (anchor < 0f) anchor = scroll.value / (64.dp.toPx() * zoom / 60); if (next == .5f || next == 2.5f) haptic.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate); zoom = next } } }.verticalScroll(scroll)) {
                Column(Modifier.width(40.dp)) { (0..23).forEach { hour -> Text(if (hour == 0) "" else LocalTime.of(hour, 0).format(Formats.hour(t.context, t.locale)), Modifier.height(hourHeight).offset(y = (-7).dp).padding(end = 5.dp).fillMaxWidth(), maxLines = 1, softWrap = false, letterSpacing = 0.sp, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.End) } }
                days.forEach { day ->
                    val blocks = remember(timed, day, zone) { TimelineLayout.blocks(timed, day) }
                    var lifted by remember(day) { mutableStateOf(false) }
                    Box(Modifier.zIndex(if (lifted) 1f else 0f).width(dayWidth).height(hourHeight * 24).background(dayTint(day)).drawBehind { for (hour in 0..23) { val y = (hourHeight * hour).roundToPx() + .5.dp.toPx(); drawLine(line, androidx.compose.ui.geometry.Offset(0f, y), androidx.compose.ui.geometry.Offset(size.width, y), 1.dp.toPx()) }; drawLine(line, androidx.compose.ui.geometry.Offset(.5.dp.toPx(), 0f), androidx.compose.ui.geometry.Offset(.5.dp.toPx(), size.height), 1.dp.toPx()) }) {
                        val actions = remember(day, hourLabels) { day.pretty(t.locale).let { name -> hourLabels.map { t("Termin am %1\$s hinzufügen", "$name, $it") } } }
                        actions.forEachIndexed { hour, label -> Box(Modifier.offset(y = hourHeight * hour).fillMaxWidth().height(hourHeight).clickable(onClickLabel = label) { onAdd(day, hour) }) }
                        blocks.forEach { block -> key(block.occurrence.key) {
                            var dragged by remember(block.occurrence.key) { mutableFloatStateOf(0f) }
                            var sideways by remember(block.occurrence.key) { mutableFloatStateOf(0f) }
                            val currentDays by rememberUpdatedState(days); val columnWidth by rememberUpdatedState(with(density) { dayWidth.toPx() })
                            val currentBlock by rememberUpdatedState(block); val currentDay by rememberUpdatedState(day); val currentMove by rememberUpdatedState(onMove); val currentScale by rememberUpdatedState(pixelsPerMinute)
                            val width = dayWidth / block.lanes
                            val color = Color(categories.firstOrNull { it.id == block.occurrence.event.categoryId }?.color ?: block.occurrence.event.calendarColor(calendars))
                            val fill = color.copy(alpha = .28f).compositeOver(MaterialTheme.colorScheme.surface)
                            Surface(onClick = { onOpen(block.occurrence) }, color = fill, contentColor = textInk(TextArea.ENTRIES, fill) ?: MaterialTheme.colorScheme.onSurface,
                                shape = RoundedCornerShape(6.dp), modifier = Modifier.offset { IntOffset(with(density) { (width * block.lane).roundToPx() } + sideways.roundToInt(), with(density) { (hourHeight * (block.startMinute / 60f)).roundToPx() } + dragged.roundToInt()) }
                                    .width(width).height(maxOf(24.dp, hourHeight * ((block.endMinute - block.startMinute) / 60f))).padding(1.dp).alpha(if (dim && block.occurrence.end.withZoneSameInstant(java.time.ZoneId.systemDefault()).toLocalDateTime() <= now) .5f else 1f)
                                    .testTag("week-event-${block.occurrence.key}")
                                    .semantics { contentDescription = listOfNotNull(block.occurrence.title, block.occurrence.timeLabel(t), if (block.conflict) t("Überschneidung") else null).joinToString(" · ") }
                                    .then(if (block.occurrence.event.id > 0 && block.occurrence.event.calendarId !in subscribed) Modifier.pointerInput(block.occurrence.key) { detectDragGesturesAfterLongPress(onDragStart = { lifted = true; haptic.performHapticFeedback(HapticFeedbackType.LongPress) }, onDrag = { change, amount -> change.consume(); dragged += amount.y; if (currentDays.size > 1) sideways += amount.x },
                                        onDragCancel = { dragged = 0f; sideways = 0f; lifted = false }, onDragEnd = {
                                            val moved = currentBlock
                                            val target = weekMoveDay(currentDays, currentDay, sideways / columnWidth)
                                            val minutes = if (kotlin.math.abs(dragged) > currentScale * 7.5f) dragged / currentScale else 0f
                                            if (moved.occurrence.event.id > 0 && (minutes != 0f || target != currentDay)) currentMove(moved.occurrence, (if (minutes == 0f) moved.occurrence.start.withZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime() else weekMoveStart(moved, currentDay, minutes))
                                                .plusDays(java.time.temporal.ChronoUnit.DAYS.between(currentDay, target)))
                                            dragged = 0f; sideways = 0f; lifted = false
                                        }) } else Modifier)) {
                                Row {
                                    Box(Modifier.width(3.dp).fillMaxHeight().background(color))
                                    if (width >= 18.dp) Column(Modifier.padding(horizontal = if (width >= 32.dp) 3.dp else 1.dp, vertical = 2.dp)) {
                                        Text(block.occurrence.title, maxLines = if (width >= 32.dp) 3 else 4, overflow = TextOverflow.Ellipsis, fontSize = if (width >= 32.dp) 10.sp else 8.sp, lineHeight = if (width >= 32.dp) 12.sp else 9.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium, style = LocalTextStyle.current.copy(hyphens = androidx.compose.ui.text.style.Hyphens.Auto, lineBreak = androidx.compose.ui.text.style.LineBreak.Paragraph))
                                        if (dayWidth / block.lanes >= 70.dp) Text(block.occurrence.timeLabel(t), style = MaterialTheme.typography.labelSmall)
                                        if (block.conflict && width >= 70.dp) Text(t("Überschneidung"), fontSize = 9.sp, color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        } }
                        if (day == today) Box(Modifier.offset { IntOffset(0, (hourHeight * ((now.hour * 60 + now.minute) / 60f) - 1.dp).roundToPx()) }.fillMaxWidth().height(2.dp).background(MaterialTheme.colorScheme.error).semantics { contentDescription = t("Jetzt") })
                    }
                }
            }
        }
    }
}

internal fun weekMoveDay(days: List<LocalDate>, day: LocalDate, columns: Float): LocalDate = days.getOrNull((days.indexOf(day) + columns.roundToInt()).coerceIn(0, days.lastIndex)) ?: day

internal fun weekMoveStart(block: TimeBlock, day: LocalDate, deltaMinutes: Float, zone: ZoneId = ZoneId.systemDefault()): LocalDateTime {
    val start = block.occurrence.start.withZoneSameInstant(zone).toLocalDateTime()
    return (if (start.toLocalDate() < day) start.plusMinutes((kotlin.math.round(deltaMinutes / 15) * 15).toLong())
    else day.atStartOfDay().plusMinutes(TimelineLayout.snappedMinute(block.startMinute + deltaMinutes).toLong())).atZone(zone).toLocalDateTime()
}

internal suspend fun PointerInputScope.pinch(onStart: () -> Unit = {}, onZoom: (Float) -> Unit) = awaitEachGesture {
    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
    onStart()
    do {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        if (event.changes.count { it.pressed } >= 2) { event.calculateZoom().takeIf { it != 1f }?.let(onZoom); event.changes.forEach { it.consume() } }
    } while (event.changes.any { it.pressed })
}
