package app.seewetter

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import app.seewetter.scene.Palette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Opens when a widget is added or tapped, and from the app list: first the weather, and from there the settings. Every change is saved and shown at once. */
class SetupActivity : ComponentActivity() {
    private var widgetId by mutableIntStateOf(AppWidgetManager.INVALID_APPWIDGET_ID)
    private var visits by mutableIntStateOf(0)

    /** Whether the settings are open instead of the weather. */
    private var tuning by mutableStateOf(false)
    private val sessions by viewModels<Sessions>()

    /** While the launcher is asked for another widget: those that were there before. */
    private var awaited: List<Int>? = null

    /** The launcher was asked, but no widget has come. */
    private var missing by mutableStateOf(false)

    /** The launcher itself has chosen the spot for this widget. */
    private var placed by mutableIntStateOf(AppWidgetManager.INVALID_APPWIDGET_ID)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Opened again from the list of recent apps: what was once asked for is long done.
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) intent = Intent(Intent.ACTION_MAIN)
        // The language may have been changed in the settings of the phone while no page was open.
        SeewetterApp.app.relearn()
        // The page is always dark, whatever the phone is set to.
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        widgetId = savedInstanceState?.getInt(WIDGET)?.takeIf { it in LakeWidget.ids(this) } ?: idFrom(intent)
        tuning = savedInstanceState?.getBoolean(TUNING) ?: (intent.action == AppWidgetManager.ACTION_APPWIDGET_CONFIGURE)
        // A launcher that remembers this page from before 1.7.1 still waits for an answer, or it removes the widget.
        if (tuning && callingActivity != null) setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        // The icon stays until there is a picture to show, but nobody shall wait for the network.
        val patience = SystemClock.uptimeMillis() + 1500
        findViewById<View>(android.R.id.content).let { page ->
            page.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    if (!settled && SystemClock.uptimeMillis() < patience) { page.postInvalidateDelayed(16); return false }
                    page.viewTreeObserver.removeOnPreDrawListener(this)
                    return true
                }
            })
        }
        setContent {
            Dress(sessions.palette) {
                Surface(Modifier.fillMaxSize()) {
                    if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID || sessions.of(this, widgetId).guiding) settled = true
                    if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) Welcome(::wear, missing, ::addWidget) else key(widgetId) {
                        val session = remember { sessions.of(this, widgetId) }
                        LaunchedEffect(visits) { session.refresh() }
                        var guided by rememberSaveable { mutableStateOf(session.guiding) }
                        var again by rememberSaveable { mutableStateOf(false) }
                        if (guided) Wizard(session, again, placed == widgetId, ::wear, { guided = false; tuning = true }, ::finish)
                        else {
                            val widgets = remember(visits, session.news) { LakeWidget.ids(this) }
                            // Whoever came from the launcher to change a widget goes back there.
                            val adding = intent.action == AppWidgetManager.ACTION_APPWIDGET_CONFIGURE
                            BackHandler(tuning && !adding) { tuning = false }
                            if (tuning) Studio(session, widgets, ::wear, { widgetId = it }, missing, ::addWidget, { again = true; guided = true }) { if (adding) finish() else tuning = false }
                            else WeatherPage(session, widgets, visits, ::wear, { widgetId = it }, { settled = true }) { tuning = true }
                        }
                        remember(visits, session.news) { Store(this).failure(widgetId) }?.let { Failure(it) }
                    }
                }
            }
        }
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putInt(WIDGET, widgetId)
        out.putBoolean(TUNING, tuning)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        missing = false
        tuning = intent.action == AppWidgetManager.ACTION_APPWIDGET_CONFIGURE
        widgetId = idFrom(intent)
    }

    override fun onResume() {
        super.onResume()
        // The widget may have been removed or replaced while this page was in the background.
        if (widgetId !in LakeWidget.ids(this)) widgetId = idFrom(intent)
        visits++
        if (awaited != null) lifecycleScope.launch {
            // The launcher may need a moment to report the widget it has just been given.
            repeat(12) {
                val known = awaited ?: return@launch
                LakeWidget.ids(this@SetupActivity).firstOrNull { it !in known }?.let { widgetId = it; placed = it; awaited = null; visits++; return@launch }
                delay(400)
            }
            awaited = null
            missing = true
        }
    }

    private fun idFrom(intent: Intent): Int {
        val asked = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val ids = LakeWidget.ids(this)
        // From the app list: whichever is being edited, else one whose questions are still open.
        return if (asked in ids) asked else widgetId.takeIf { it in ids } ?: Store(this).let { store -> ids.firstOrNull { store.guiding(it) || store.settings(it).place == null } } ?: ids.firstOrNull() ?: AppWidgetManager.INVALID_APPWIDGET_ID
    }

    /** Whether there is something to look at. */
    private var settled = false

    private fun wear(palette: Palette) {
        sessions.palette = palette
        // The weather page says itself when its lake is there.
        if (tuning) settled = true
    }

    /** False when the launcher does not take widgets from apps. */
    private fun addWidget(): Boolean = AppWidgetManager.getInstance(this).run {
        awaited = LakeWidget.ids(this@SetupActivity)
        missing = false
        isRequestPinAppWidgetSupported && requestPinAppWidget(ComponentName(this@SetupActivity, LakeWidget::class.java), null, null)
    }

    private companion object {
        const val WIDGET = "widget"
        const val TUNING = "tuning"
    }
}
