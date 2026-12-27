package de.luma.calendar.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import de.luma.calendar.i18n.*
import de.luma.calendar.integrations.NoteImages
import de.luma.calendar.model.*
import kotlinx.coroutines.*

@Composable internal fun NotePicture(id: String, side: Int, description: String?, modifier: Modifier, scale: ContentScale = ContentScale.Crop) {
    val context = LocalContext.current
    val picture by produceState(NoteImages.cached(id, side), id, side) { if (value == null) value = withContext(Dispatchers.IO) { runCatching { NoteImages.load(context, id, side) }.getOrNull() } }
    val bitmap = picture
    if (bitmap != null) Image(remember(bitmap) { bitmap.asImageBitmap() }, description, modifier, contentScale = scale) else Box(modifier.background(LocalContentColor.current.copy(alpha = .08f)))
}

@Composable internal fun CardPictures(note: CalendarNote, grid: Boolean) {
    if (note.locked || note.images.isEmpty()) return
    val t = texts()
    val shown = note.images.take(if (grid) 1 else 4)
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag("note-pictures-${note.id}"), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        shown.forEachIndexed { index, image -> NotePicture(image.id, if (grid) 480 else 200, t("Bild %1\$s", index + 1), (if (grid) Modifier.weight(1f).height(110.dp) else Modifier.size(56.dp)).clip(RoundedCornerShape(10.dp))) }
        if (note.images.size > shown.size) Text("+${note.images.size - shown.size}", style = MaterialTheme.typography.labelMedium)
    }
}

@Composable internal fun PictureStrip(images: List<NoteImage>, busy: Boolean, onOpen: (Int) -> Unit, onRemove: (NoteImage) -> Unit) {
    val t = texts()
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp).testTag("note-pictures"), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        images.forEachIndexed { index, image -> key(image.id) { Box {
            NotePicture(image.id, 480, t("Bild %1\$s", index + 1), Modifier.size(132.dp).clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClickLabel = t("Vergrößern")) { onOpen(index) }.testTag("note-picture-$index"))
            FilledIconButton({ onRemove(image) }, Modifier.align(Alignment.TopEnd).padding(4.dp).size(36.dp).testTag("note-picture-remove-$index"), enabled = !busy, colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.Black.copy(alpha = .6f), contentColor = Color.White)) {
                Icon(Icons.Close, t("Bild entfernen") + ": ${index + 1}", Modifier.size(18.dp))
            }
        } } }
    }
}

@Composable internal fun PictureAdder(count: Int, enabled: Boolean, onLaunch: () -> Unit, onError: (String) -> Unit, onWorking: (Boolean) -> Unit, onAdded: (List<NoteImage>) -> Unit) {
    val t = texts(); val context = LocalContext.current; val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(CalendarNote.MAX_IMAGES)) { uris ->
        if (uris.isNotEmpty()) scope.launch {
            onWorking(true)
            try {
                val taken = withContext(Dispatchers.IO) { uris.take(CalendarNote.MAX_IMAGES - count).map { uri -> runCatching { NoteImages.take(context, uri) } } }
                onAdded(taken.mapNotNull { it.getOrNull() })
                val failure = taken.firstNotNullOfOrNull { it.exceptionOrNull() }
                if (failure != null) onError(t.error((failure as? IllegalArgumentException)?.message ?: "Dieses Bild kann nicht gelesen werden."))
                else if (uris.size > CalendarNote.MAX_IMAGES - count) onError(t("Höchstens 10 Bilder je Notiz."))
            } finally { onWorking(false) }
        }
    }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(enabled = enabled && count < CalendarNote.MAX_IMAGES, role = Role.Button) {
        onLaunch()
        try { launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) } catch (_: android.content.ActivityNotFoundException) { onError(t("Keine passende App verfügbar.")) }
    }.heightIn(min = 52.dp).padding(horizontal = 16.dp).testTag("note-picture-add"), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Picture, null, Modifier.size(22.dp))
        Text(t("Bilder hinzufügen") + if (count > 0) " · $count/${CalendarNote.MAX_IMAGES}" else "", Modifier.padding(start = 14.dp), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable internal fun PictureViewer(images: List<NoteImage>, start: Int, secure: Boolean, onDismiss: () -> Unit) {
    val t = texts()
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, securePolicy = if (secure) SecureFlagPolicy.SecureOn else SecureFlagPolicy.Inherit)) {
        val view = LocalView.current
        SideEffect { (view.parent as? DialogWindowProvider)?.window?.let { androidx.core.view.WindowCompat.getInsetsController(it, view).apply { isAppearanceLightStatusBars = false; isAppearanceLightNavigationBars = false } } }
        val pager = rememberPagerState(start.coerceIn(images.indices)) { images.size }
        var zoomed by remember { mutableStateOf(false) }
        Box(Modifier.fillMaxSize().background(Color.Black).testTag("picture-viewer")) {
            HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = !zoomed, key = { images[it].id }) { page ->
                var scale by remember { mutableFloatStateOf(1f) }
                var offset by remember { mutableStateOf(Offset.Zero) }
                fun set(value: Float, moved: Offset = offset) { scale = value.coerceIn(1f, 6f); offset = if (scale == 1f) Offset.Zero else moved; if (page == pager.currentPage) zoomed = scale > 1f }
                val transform = rememberTransformableState { zoom, pan, _ -> set(scale * zoom, offset + pan) }
                LaunchedEffect(pager.settledPage) { if (pager.settledPage != page) set(1f) }
                BoxWithConstraints(Modifier.fillMaxSize().transformable(transform, canPan = { scale > 1f }).pointerInput(Unit) { detectTapGestures(onDoubleTap = { set(if (scale > 1f) 1f else 2.5f) }) }, contentAlignment = Alignment.Center) {
                    val wide = constraints.maxWidth * (scale - 1) / 2; val high = constraints.maxHeight * (scale - 1) / 2
                    NotePicture(images[page].id, NoteImages.MAX_SIDE, t("Bild %1\$s", page + 1), Modifier.fillMaxSize().graphicsLayer { scaleX = scale; scaleY = scale; translationX = offset.x.coerceIn(-wide, wide); translationY = offset.y.coerceIn(-high, high) }, ContentScale.Fit)
                }
            }
            Row(Modifier.fillMaxWidth().safeDrawingPadding().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilledIconButton(onDismiss, Modifier.testTag("picture-close"), colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.Black.copy(alpha = .6f), contentColor = Color.White)) { Icon(Icons.Back, t("Zurück")) }
                if (images.size > 1) Text("${pager.currentPage + 1}/${images.size}", Modifier.padding(start = 12.dp), color = Color.White)
            }
        }
    }
}
