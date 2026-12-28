package de.luma.calendar

import android.view.View
import android.view.ViewGroup
import android.widget.ListView
import android.widget.TextView
import de.luma.calendar.widget.WidgetPart

internal fun View.lists(): List<ListView> = when {
    visibility != View.VISIBLE -> emptyList()
    this is ListView -> listOf(this)
    this is ViewGroup -> (0 until childCount).flatMap { getChildAt(it).lists() }
    else -> emptyList()
}
internal fun ListView.rows(): List<View> = adapter?.let { adapter -> (0 until adapter.count).map { adapter.getView(it, null, this) } }.orEmpty()
internal fun View.rows(part: WidgetPart? = null): List<View> = lists().filter { part == null || it.tag == part }.flatMap { it.rows() }
internal fun View.titles(part: WidgetPart? = null): List<String> = rows(part).mapNotNull { row -> (row.findViewById<TextView?>(R.id.widget_event_title) ?: row.findViewById<TextView?>(R.id.widget_note_title))?.text?.toString() }
internal fun View.texts(id: Int): List<String> = when {
    this is TextView && this.id == id -> listOf(text.toString())
    this is ListView -> rows().flatMap { it.texts(id) }
    this is ViewGroup -> (0 until childCount).flatMap { getChildAt(it).texts(id) }
    else -> emptyList()
}
internal fun ListView.tap(index: Int, child: Int? = null, reused: View? = null) {
    val row = adapter.getView(index, reused, this)
    addViewInLayoutForTest(row)
    if (child == null) performItemClick(row, index, index.toLong()) else row.findViewById<View>(child).performClick()
}
private fun ListView.addViewInLayoutForTest(row: View) {
    ViewGroup::class.java.getDeclaredMethod("addViewInLayout", View::class.java, Int::class.javaPrimitiveType, ViewGroup.LayoutParams::class.java).apply { isAccessible = true }
        .invoke(this, row, 0, android.widget.AbsListView.LayoutParams(-1, -2))
}
