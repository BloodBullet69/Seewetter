package app.seewetter

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import java.time.Instant
import java.util.concurrent.Executors
import java.util.concurrent.Future

/** The widget itself. Between two updates it lives in the launcher alone and this app does not run. */
class LakeWidget : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_REDRAW, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_LOCALE_CHANGED -> inBackground(context, LakeWidget.ids(context))
            else -> super.onReceive(context, intent)
        }
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        FetchWorker.schedule(context)
        // New, after a restart or an update of the app: the launcher has no picture any more.
        ids.forEach { Store(context).begin(it) }
        inBackground(context, ids.toList())
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = inBackground(context, listOf(id))

    override fun onDeleted(context: Context, ids: IntArray) = ids.forEach { Store(context).forget(it) }

    /** The last widget is gone: no alarm and no download may stay behind. */
    override fun onDisabled(context: Context) {
        context.getSystemService(AlarmManager::class.java).cancel(alarm(context))
        FetchWorker.cancel(context)
    }

    /** While a widget is being resized many requests arrive; each widget is drawn once for all that are waiting. */
    private fun inBackground(context: Context, ids: List<Int>) {
        val pending = goAsync()
        redraw(context.applicationContext, ids) { pending.finish() }
    }

    companion object {
        const val TAG = "Seewetter"
        private const val ACTION_REDRAW = "app.seewetter.REDRAW"
        private val worker = Executors.newSingleThreadExecutor()
        private val waiting: MutableSet<Int> = java.util.Collections.synchronizedSet(mutableSetOf())

        fun ids(context: Context): List<Int> = AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, LakeWidget::class.java)).toList()

        /**
         * The only way to draw: one after the other and always with the settings of the moment, so that an older
         * picture can never replace a newer one.
         */
        fun redraw(context: Context, ids: List<Int>, done: () -> Unit = {}): Future<*> {
            waiting += ids
            return worker.submit {
                try {
                    val due = synchronized(waiting) { waiting.toList().also { waiting.clear() } }
                    if (due.isNotEmpty()) {
                        SeewetterApp.app.listen()
                        Painter.draw(context, due.filter { it in ids(context) })
                    }
                } catch (e: Throwable) {
                    Log.e(TAG, "drawing failed", e)
                } finally {
                    // Whatever happened, the next quarter of an hour gets its chance.
                    runCatching { Painter.planNext(context) }
                    done()
                }
            }
        }

        fun alarm(context: Context): PendingIntent =
            PendingIntent.getBroadcast(context, 0, Intent(context, LakeWidget::class.java).setAction(ACTION_REDRAW), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

        /** Every quarter of an hour, but never waking the phone: while it sleeps the alarm waits for the next look. */
        fun nextQuarter(now: Instant): Instant = Instant.ofEpochSecond((now.epochSecond / 900 + 1) * 900 + 2)
    }
}
