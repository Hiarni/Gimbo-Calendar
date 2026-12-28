package de.luma.calendar.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import de.luma.calendar.i18n.*

@Composable internal fun PageHead(title: String, count: Int, query: String, onQuery: (String) -> Unit, hint: String, tag: String, actions: @Composable RowScope.() -> Unit = {}) {
    val t = texts()
    var open by rememberSaveable { mutableStateOf(query.isNotEmpty()) }
    val focus = remember { FocusRequester() }
    fun close() { open = false; onQuery("") }
    val shown = open || query.isNotEmpty()
    LimitText(1.3f) { BoxWithConstraints(Modifier.fillMaxWidth()) {
        val wide = maxWidth >= 600.dp
        BackHandler(shown && !wide && !LocalSelecting.current.value) { close() }
        Column {
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 20.dp, end = 8.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) { Text(title, Modifier.weight(1f, fill = false).semantics { heading() }, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (count > 0) Text("$count", Modifier.padding(start = 10.dp), maxLines = 1, softWrap = false, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                if (wide) CompactSearch(query, { onQuery(it.take(200)) }, hint, Modifier.widthIn(max = 340.dp), tag)
                else IconButton({ if (shown) close() else open = true }, Modifier.testTag("$tag-open")) { Icon(if (shown) Icons.Close else Icons.Search, t(if (shown) "Suche schließen" else "Suche")) }
                actions()
            }
            if (shown && !wide) {
                CompactSearch(query, { open = true; onQuery(it.take(200)) }, hint, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), tag, focus)
                LaunchedEffect(Unit) { if (query.isEmpty()) runCatching { focus.requestFocus() } }
            }
        }
    } }
}
