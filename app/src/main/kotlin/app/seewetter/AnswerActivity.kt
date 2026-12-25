package app.seewetter

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log

/**
 * What the launcher opens when a widget is added or changed. The launcher throws a new widget away if this page is left
 * with the home button. So it gets its answer at once, and the setup opens in a window of its own.
 */
class AnswerActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
        val app = applicationContext
        val page = Intent(app, SetupActivity::class.java).setAction(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // Where the page may not open any more, the widget itself asks to be tapped.
        fun open() = runCatching { app.startActivity(page) }.onFailure { Log.w(LakeWidget.TAG, "the page did not open", it) }
        val new = Store(app).run { guiding(id) || settings(id).place == null }
        if (!new) open()
        finish()
        // The launcher hears the answer only once it is in front again; until then nothing may cover it.
        if (new) Handler(Looper.getMainLooper()).postDelayed({ open() }, PATIENCE)
    }

    private companion object {
        const val PATIENCE = 800L
    }
}
