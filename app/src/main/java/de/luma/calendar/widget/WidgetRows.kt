package de.luma.calendar.widget

import android.app.Activity
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.*
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.*
import android.widget.*
import de.luma.calendar.*
import kotlinx.coroutines.runBlocking
import java.util.concurrent.ConcurrentHashMap

internal class WidgetList(val view: Int, val rows: List<RemoteViews>)

internal class WidgetFrame(val views: RemoteViews, val lists: Map<WidgetPart, WidgetList>) {
    fun apply(context: Context, parent: ViewGroup): View = views.apply(context, parent).also { root ->
        lists.forEach { (part, list) -> root.findViewById<ListView>(list.view)?.let { it.tag = part; it.adapter = Rows(context, list.rows) } }
    }
    private class Rows(private val context: Context, private val rows: List<RemoteViews>) : BaseAdapter() {
        override fun getCount() = rows.size
        override fun getItem(position: Int) = rows[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View = rows[position].apply(context, parent)
    }
}

internal object WidgetRows {
    private const val TYPES = 8
    private val kept = ConcurrentHashMap<String, List<RemoteViews>>()
    fun attach(context: Context, views: RemoteViews, id: Int, list: WidgetList, size: Pair<Int, Int>, sdk: Int) {
        if (Build.VERSION.SDK_INT >= 31 && sdk >= 31) {
            val items = RemoteViews.RemoteCollectionItems.Builder().setViewTypeCount(TYPES)
            list.rows.forEachIndexed { index, row -> items.addItem(index.toLong(), row) }
            views.setRemoteAdapter(list.view, items.build())
        } else {
            val key = "$id/${list.view}/${size.first}/${size.second}"
            kept[key] = list.rows
            views.setRemoteAdapter(list.view, Intent(context, WidgetRowsService::class.java).setData(Uri.parse("luma://widget-rows/$key")))
        }
        views.setPendingIntentTemplate(list.view, tap(context))
    }
    fun forget(id: Int) { kept.keys.removeAll { it.startsWith("$id/") } }
    fun changed(manager: AppWidgetManager, id: Int) {
        if (Build.VERSION.SDK_INT >= 31) return
        @Suppress("DEPRECATION") kept.keys.filter { it.startsWith("$id/") }.mapNotNull { it.split('/').getOrNull(1)?.toIntOrNull() }.distinct().forEach { manager.notifyAppWidgetViewDataChanged(id, it) }
    }
    fun tap(context: Context): PendingIntent = PendingIntent.getActivity(context, 0, Intent(context, WidgetTapActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
    class Factory(private val context: Context, private val key: String) : RemoteViewsService.RemoteViewsFactory {
        private var rows: List<RemoteViews> = emptyList()
        private var restored = false
        override fun onCreate() = Unit
        override fun onDestroy() = Unit
        override fun onDataSetChanged() {
            if (kept[key] == null && !restored) {
                restored = true
                runBlocking { logged("Cannot restore widget rows") { key.substringBefore('/').toIntOrNull()?.let { CalendarWidgets.forget(intArrayOf(it)) }; CalendarWidgets.update(context) } }
            }
            rows = kept[key] ?: rows
        }
        override fun getCount() = rows.size
        override fun getViewAt(position: Int): RemoteViews? = rows.getOrNull(position)
        override fun getLoadingView(): RemoteViews? = null
        override fun getViewTypeCount() = TYPES
        override fun getItemId(position: Int) = position.toLong()
        override fun hasStableIds() = false
    }
}

class WidgetRowsService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory = WidgetRows.Factory(applicationContext, intent.data?.path.orEmpty().trimStart('/'))
}

class WidgetTapActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val task = intent.getLongExtra("task", 0)
        val menu = intent.getLongExtra("menuTask", 0)
        if (menu > 0) startActivity(Intent(this, WidgetTaskActivity::class.java).setData(Uri.parse("luma://widget-actions/$menu")).putExtra("task", menu).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        else if (intent.hasExtra("expand")) sendBroadcast(Intent(this, WidgetClockReceiver::class.java).setAction(CalendarWidgets.EXPAND).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, intent.getIntExtra("widget", 0)).putExtra("expand", intent.getLongExtra("expand", 0)))
        else if (intent.hasExtra("step")) sendBroadcast(Intent(this, WidgetClockReceiver::class.java).setAction(CalendarWidgets.STEP).putExtra("stepTask", intent.getLongExtra("stepTask", 0)).putExtra("step", intent.getStringExtra("step")).putExtra("due", intent.getStringExtra("due")).putExtra("checked", intent.getBooleanExtra("checked", false)))
        else if (task > 0) sendBroadcast(Intent(this, WidgetClockReceiver::class.java).setAction(CalendarWidgets.TASK).putExtra("task", task).putExtra("due", intent.getStringExtra("due")))
        else if (intent.hasExtra("item")) sendBroadcast(Intent(this, WidgetClockReceiver::class.java).setAction(CalendarWidgets.ITEM).putExtra("itemNote", intent.getLongExtra("itemNote", 0)).putExtra("item", intent.getStringExtra("item")).putExtra("checked", intent.getBooleanExtra("checked", false)))
        else if (intent.hasExtra("configure")) startActivity(Intent(this, WidgetConfigurationActivity::class.java).setData(android.net.Uri.parse("luma://configure/${intent.getIntExtra("configure", 0)}")).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, intent.getIntExtra("configure", 0)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        else startActivity(Intent(this, MainActivity::class.java).setData(intent.data).putExtras(intent.extras ?: Bundle()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }
}
