package de.luma.calendar.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import de.luma.calendar.i18n.*
import java.util.Locale

val gimboPalette = listOf(0xFF40CCBEL, 0xFFB9A7FFL, 0xFF8D78F0L, 0xFFFF7AB6L, 0xFFFF7070L, 0xFFF0BD91L, 0xFFFFA447L,
    0xFFFFD66AL, 0xFFC8DF70L, 0xFFA5D6BEL, 0xFF51CAA4L, 0xFF54D2D5L, 0xFF9DCBEAL, 0xFF69A1FFL, 0xFFAEABFEL, 0xFFD5C6B8L, 0xFFBAC1CAL)
val neutralColors = listOf(0xFFFFFFFFL, 0xFFE9E7EFL, 0xFFBAC1CAL, 0xFF6B6B78L, 0xFF2A2A33L, 0xFF000000L)

internal object RecentColors {
    const val MAX = 6
    private fun prefs(context: android.content.Context) = context.getSharedPreferences("recent-colors", 0)
    fun read(context: android.content.Context): List<Long> = prefs(context).getString("list", null).orEmpty().split(',').mapNotNull(String::toLongOrNull).filter { it in 0xFF000000L..0xFFFFFFFFL }.distinct().take(MAX)
    fun add(context: android.content.Context, color: Long) { prefs(context).edit().putString("list", (listOf(color) + read(context)).distinct().take(MAX).joinToString(",")).apply() }
}

internal fun colorHex(color: Long) = "%06X".format(Locale.ROOT, color and 0xFFFFFF)

@Composable fun ColorPicker(color: Long, enabled: Boolean = true, label: String? = null, palette: List<Long> = gimboPalette, tag: String = "color-field", onChange: (Long) -> Unit) {
    val t = texts()
    var open by rememberSaveable { mutableStateOf(false) }
    Surface({ open = true }, Modifier.fillMaxWidth().testTag(tag), enabled = enabled, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).background(Color(color), RoundedCornerShape(12.dp)).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp)))
            Column(Modifier.weight(1f)) {
                Text(label ?: t("Farbe"), style = MaterialTheme.typography.bodyLarge)
                Text("#" + colorHex(color), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Palette, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (open) ColorSheet(color, { open = false }, palette, label, live = onChange)
}

@Composable private fun Swatch(value: Long, chosen: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val name = texts()("Farbe %1\$s", "#" + colorHex(value))
    Surface(onClick, modifier.height(48.dp).semantics { contentDescription = name; selected = chosen }, shape = RoundedCornerShape(14.dp), color = Color(value),
        border = BorderStroke(if (chosen) 3.dp else 1.dp, if (chosen) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant)) {
        Box(contentAlignment = Alignment.Center) { if (chosen) Icon(Icons.Check, null, tint = Color(textOnAccent(value.toInt()))) }
    }
}
@Composable private fun Swatches(values: List<Long>, color: Long, tag: String, onPick: (Long) -> Unit) = Column(Modifier.testTag(tag), Arrangement.spacedBy(8.dp)) {
    values.chunked(6).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { row.forEach { Swatch(it, it == color, Modifier.weight(1f)) { onPick(it) } }; repeat(6 - row.size) { Spacer(Modifier.weight(1f)) } } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun ColorSheet(initial: Long, onDismiss: () -> Unit, palette: List<Long> = gimboPalette, title: String? = null, extra: (@Composable () -> Unit)? = null, mixed: Boolean = false, live: (Long) -> Unit = {}, onPicked: (Long) -> Unit = {}) {
    val t = texts()
    val context = LocalContext.current
    val start = rememberSaveable { initial }
    var touched by rememberSaveable { mutableStateOf(false) }
    var color by rememberSaveable { mutableLongStateOf(initial or 0xFF000000L) }
    val hsv = remember { FloatArray(3).also { android.graphics.Color.colorToHSV(initial.toInt(), it) } }
    var hue by rememberSaveable { mutableFloatStateOf(hsv[0]) }
    var saturation by rememberSaveable { mutableFloatStateOf(hsv[1]) }
    var brightness by rememberSaveable { mutableFloatStateOf(hsv[2]) }
    var hex by rememberSaveable { mutableStateOf(colorHex(initial)) }
    val recent = remember { RecentColors.read(context) }
    var dragged by remember { mutableStateOf<Long?>(null) }
    val send by rememberUpdatedState(live)
    LaunchedEffect(dragged) { dragged?.let { kotlinx.coroutines.delay(80); send(it) } }
    fun pick(value: Long, typed: Boolean = false) {
        FloatArray(3).also { android.graphics.Color.colorToHSV(value.toInt(), it) }.let { if (it[1] > 0f && it[2] > 0f) hue = it[0]; saturation = it[1]; brightness = it[2] }
        color = value; touched = true; dragged = null; if (!typed) hex = colorHex(value)
        live(value)
    }
    fun mix(h: Float = hue, s: Float = saturation, b: Float = brightness) { hue = h; saturation = s; brightness = b; color = android.graphics.Color.HSVToColor(floatArrayOf(h, s, b)).toLong() and 0xFFFFFFFFL; hex = colorHex(color); touched = true; dragged = color }
    fun close() { if (color != start || mixed && touched) { if (dragged != null) live(color); RecentColors.add(context, color); onPicked(color) }; onDismiss() }
    ModalBottomSheet({ close() }, Modifier.testTag("color-sheet"), sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), sheetMaxWidth = 760.dp, containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.imePadding()) {
            LimitText(1.3f) { Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, bottom = 12.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).background(Color(color), RoundedCornerShape(14.dp)).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)))
                Text(title ?: t("Farbe"), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Button({ close() }, Modifier.testTag("color-done")) { Text(t("Fertig"), maxLines = 1) }
            } }
            BoxWithConstraints(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 24.dp)) {
                val ready: @Composable (Modifier) -> Unit = { modifier -> Column(modifier, Arrangement.spacedBy(10.dp)) {
                    extra?.invoke()
                    if (recent.isNotEmpty()) { SheetLabel(t("Zuletzt benutzt")); Swatches(recent, color, "color-recent", ::pick) }
                    SheetLabel(t("Palette")); Swatches(palette, color, "color-palette", ::pick)
                } }
                val own: @Composable (Modifier) -> Unit = { modifier -> Column(modifier, Arrangement.spacedBy(12.dp)) {
                    SheetLabel(t("Eigene Farbe"))
                    ShadeField(hue, saturation, brightness, color) { s, b -> mix(s = s, b = b) }
                    HueBar(hue) { mix(h = it) }
                    OutlinedTextField(hex, { input ->
                        hex = input.removePrefix("#").filter { it in "0123456789abcdefABCDEF" }.take(6)
                        hex.takeIf { it.length == 6 }?.toLongOrNull(16)?.let { pick(0xFF000000L or it, typed = true) }
                    }, Modifier.fillMaxWidth().testTag("colour-hex"), label = { Text(t("Hex-Farbe")) }, prefix = { Text("#") }, singleLine = true, isError = hex.length != 6, shape = RoundedCornerShape(16.dp))
                } }
                if (maxWidth >= 560.dp) Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) { ready(Modifier.weight(1f)); own(Modifier.weight(1f)) }
                else Column(verticalArrangement = Arrangement.spacedBy(16.dp)) { ready(Modifier); own(Modifier) }
            }
        }
    }
}

@Composable private fun SheetLabel(text: String) = Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)

private fun Modifier.touchAt(key: Any?, at: (Offset, IntSize) -> Unit) = pointerInput(key) {
    awaitEachGesture {
        val down = awaitFirstDown(); down.consume(); at(down.position, size)
        drag(down.id) { it.consume(); at(it.position, size) }
    }
}

@Composable private fun ShadeField(hue: Float, saturation: Float, brightness: Float, color: Long, onChange: (Float, Float) -> Unit) {
    val t = texts()
    val send by rememberUpdatedState(onChange)
    fun nudge(s: Float, b: Float): Boolean { send((saturation + s).coerceIn(0f, 1f), (brightness + b).coerceIn(0f, 1f)); return true }
    Canvas(Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(16.dp)).testTag("color-shade").touchAt(Unit) { at, size -> send((at.x / size.width).coerceIn(0f, 1f), 1f - (at.y / size.height).coerceIn(0f, 1f)) }.semantics {
        contentDescription = t("Sättigung und Helligkeit"); stateDescription = "${(saturation * 100).toInt()} %, ${(brightness * 100).toInt()} %"
        customActions = listOf(CustomAccessibilityAction(t("Kräftiger")) { nudge(.1f, 0f) }, CustomAccessibilityAction(t("Blasser")) { nudge(-.1f, 0f) }, CustomAccessibilityAction(t("Heller")) { nudge(0f, .1f) }, CustomAccessibilityAction(t("Dunkler")) { nudge(0f, -.1f) })
    }) {
        drawRect(Color.hsv(hue.coerceIn(0f, 360f), 1f, 1f))
        drawRect(Brush.horizontalGradient(listOf(Color.White, Color.Transparent)))
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
        val spot = Offset((saturation * size.width).coerceIn(14.dp.toPx(), size.width - 14.dp.toPx()), ((1f - brightness) * size.height).coerceIn(14.dp.toPx(), size.height - 14.dp.toPx()))
        thumb(spot, Color(color))
    }
}

@Composable private fun HueBar(hue: Float, onChange: (Float) -> Unit) {
    val t = texts()
    val send by rememberUpdatedState(onChange)
    Canvas(Modifier.fillMaxWidth().height(36.dp).clip(CircleShape).testTag("color-hue").touchAt(Unit) { at, size -> send((at.x / size.width).coerceIn(0f, 1f) * 360f) }.semantics {
        contentDescription = t("Farbton"); progressBarRangeInfo = ProgressBarRangeInfo(hue, 0f..360f); setProgress { send(it.coerceIn(0f, 360f)); true }
    }) {
        drawRect(Brush.horizontalGradient(listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red)))
        thumb(Offset((hue / 360f * size.width).coerceIn(size.height / 2, size.width - size.height / 2), size.height / 2), Color.hsv(hue.coerceIn(0f, 360f), 1f, 1f))
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.thumb(at: Offset, color: Color) {
    drawCircle(color, 12.dp.toPx(), at)
    drawCircle(Color.Black.copy(alpha = .35f), 13.5.dp.toPx(), at, style = Stroke(1.dp.toPx()))
    drawCircle(Color.White, 12.dp.toPx(), at, style = Stroke(3.dp.toPx()))
}
