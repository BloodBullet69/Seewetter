package app.seewetter

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import app.seewetter.scene.Feature
import app.seewetter.scene.Look
import app.seewetter.scene.Outing
import app.seewetter.scene.Palette
import app.seewetter.scene.Preferences
import app.seewetter.weather.Forecast
import app.seewetter.weather.Place
import app.seewetter.weather.Source
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.app.LocaleManager
import android.os.LocaleList
import app.seewetter.scene.Clock

/** For work that has to finish even when the page is closed. */
private val lasting = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

/** Keeps what is being edited while the page is built anew, as when the phone is turned. */
class Sessions : ViewModel() {
    private val all = mutableMapOf<Int, Session>()

    /** The colours that the page wears. */
    var palette by mutableStateOf<Palette?>(null)

    fun of(context: Context, id: Int) = all.getOrPut(id) { Session(context.applicationContext, id) }
}

/** What the tour stops at: one detail, seen from near, or a scene in which several meet. */
sealed interface Stop {
    data class Near(val feature: Feature) : Stop
    data class Scene(val outing: Outing) : Stop
}

/** One widget while it is being edited. Every change is stored and shown on the home screen at once, and can be taken back. */
class Session(private val context: Context, val id: Int) {
    private val store = Store(context)

    var settings by mutableStateOf(store.settings(id))
        private set

    /** What went wrong last, in words for the page. */
    var problem by mutableStateOf<String?>(null)
    /** The phone could not be found; [problem] says why. */
    var lost by mutableStateOf(false)
        private set
    private var located: Instant? = null
    /** The last attempt went wrong, so the next visit is worth another one, however fresh the stored weather is. */
    @Volatile private var failed = false
    private var running by mutableIntStateOf(0)

    /** The search for the phone that is being waited for, or 0. Whoever chooses a town meanwhile waits no longer. */
    private var search by mutableIntStateOf(0)
    private var searches = 0
    val busy: Boolean get() = running > 0 || search != 0

    /** What there is to wait for, in words. */
    var waiting by mutableStateOf(WEATHER)
        private set

    /** Counts whatever may have changed besides the settings: new weather, a permission. */
    var news by mutableIntStateOf(0)

    /** What the page tries out, kept here so that it outlives turning the phone. */
    var trial by mutableStateOf<Painter.Trial?>(null)
    /** The last weather the page has shown and where, so that turning the phone does not empty it. */
    var shown: Pair<String, Forecast>? = null
    var tour by mutableStateOf(emptyList<Stop>())

    /** The tour begins by itself, but only once. */
    var toured: Boolean by store::toured

    private val past = mutableStateListOf<WidgetSettings>()
    val canUndo: Boolean get() = past.isNotEmpty()

    /** While the first questions of a new widget are open. */
    var guiding: Boolean
        get() = store.guiding(id) || settings.place == null
        set(on) {
            store.guide(id, on)
            // What was answered there is where the way back ends.
            if (!on) past.clear()
        }

    fun change(fetch: Boolean = false, change: (WidgetSettings) -> WidgetSettings) {
        val (before, after) = store.change(id, change)
        if (after != before) remember(before)
        put(after, fetch)
    }

    private fun remember(before: WidgetSettings) {
        past += before
        if (past.size > STEPS) past.removeAt(0)
    }

    fun preferences(change: Preferences.() -> Preferences) = change { it.copy(preferences = it.preferences.change()) }

    fun look(change: Look.() -> Look) = preferences { copy(look = look.change()) }

    fun undo() {
        val earlier = past.removeLastOrNull() ?: return
        // Whoever follows the phone stays where the phone is.
        val (now, after) = store.change(id) { if (earlier.follow && it.follow) earlier.copy(place = it.place) else earlier }
        put(after, fetch = after.place != now.place || after.felt && !now.felt)
    }

    /** Shows what has been stored, here and on the home screen. */
    private fun put(next: WidgetSettings, fetch: Boolean) {
        settings = next
        problem = null
        lost = false
        failed = false
        if (!next.follow) search = 0
        if (search == 0) waiting = WEATHER
        work { if (fetch) next.place?.let(::fetch) }
    }

    private fun fetch(place: Place) = runCatching { Downloads.fetch(store, place) }.onFailure {
        // Another place may have been chosen since.
        if (store.settings(id).place != place) return@onFailure
        fail(say(R.string.no_connection_later))
        FetchWorker.now(context)
    }

    private fun fail(why: String) {
        problem = why
        failed = true
    }

    /** Follows the phone from now on; the last place stays in the picture until the new one has weather. */
    fun locate() {
        val (before, after) = store.change(id) { it.copy(follow = true) }
        if (!before.follow) remember(before)
        settings = after
        problem = null
        lost = false
        failed = false
        located = Instant.now()
        val mine = ++searches
        search = mine
        waiting = say(R.string.looking_for_you)
        work(mine) {
            // What comes of a search that has been given up is of no interest any more.
            runCatching { Downloads.follow(context, store, id, found = { waiting = WEATHER }, moved = { arrived(mine) }) }.onSuccess { found ->
                if (found || search != mine) return@onSuccess
                // Weather there shall be all the same, if only for the last place.
                after.place?.let(::fetch)
                if (search != mine) return@onSuccess
                lost = true
                fail(say(R.string.not_to_be_found))
            }.onFailure {
                if (search != mine) return@onFailure
                lost = true
                // Only a widget that has a place, or may look for one by itself, is tried again.
                fail(say(if (after.place == null && !Locator.allowedInBackground(context)) R.string.no_connection else R.string.no_connection_later))
                FetchWorker.now(context)
            }
        }
    }

    /**
     * Whoever opens the app wants to see today: what is older than half an hour is fetched again. A widget that may not
     * look for the phone by itself does so now, however fresh its weather is; and whatever failed is tried again.
     */
    fun refresh(force: Boolean = false) {
        settings = store.settings(id)
        news++
        val place = settings.place
        lasting.launch {
            val fresh = !force && !failed && place != null && store.fetched(place)?.isAfter(Instant.now().minusSeconds(1800)) == true
            if (settings.follow && Locator.allowed(context)) {
                val waited = located?.isBefore(Instant.now().minusSeconds(120)) != false
                if (!fresh || waited && !Locator.allowedInBackground(context)) locate()
            } else if (place != null && !fresh) put(settings, fetch = true)
        }
    }

    /** Where the weather of all widgets comes from. It is fetched from there at once. */
    var source by mutableStateOf(store.source)
        private set

    fun ask(chosen: Source) {
        if (chosen == source) return
        store.source = chosen
        source = chosen
        put(settings, fetch = true)
        // The other widgets follow in the background.
        FetchWorker.now(context)
    }

    /** Units hold for all widgets. */
    fun measure(change: Store.() -> Unit) {
        store.change()
        SeewetterApp.app.listen()
        settings = store.settings(id)
        news++
        lasting.launch(Dispatchers.IO) { LakeWidget.redraw(context, LakeWidget.ids(context)).get() }
    }

    /** The language of the app alone, or null for that of the phone. Android keeps it and builds the page anew. */
    fun speak(language: String?) {
        // Degrees Fahrenheit and "5 pm" would look odd in a German sentence. Both can be chosen again.
        if (language == "de") for (one in LakeWidget.ids(context)) store.change(one) { it.copy(fahrenheit = false, preferences = it.preferences.copy(look = it.preferences.look.let { look -> if (look.clock == Clock.ENGLISH) look.copy(clock = Clock.GERMAN) else look })) }
        context.getSystemService(LocaleManager::class.java).applicationLocales = if (language == null) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(language)
    }

    /** How often it is fetched while the app is closed. */
    var rhythm by mutableStateOf(store.rhythm)
        private set

    fun fetchEvery(chosen: Rhythm) {
        store.rhythm = chosen
        rhythm = chosen
        FetchWorker.schedule(context, anew = true)
    }

    /** The same look for every other widget; places and names stay. */
    fun share(others: List<Int>) {
        val mine = store.settings(id)
        for (other in others) store.change(other) { mine.copy(place = it.place, follow = it.follow, title = it.title) }
        lasting.launch(Dispatchers.IO) { LakeWidget.redraw(context, others).get() }
    }

    @Volatile private var known: Triple<Place, Int, Forecast?>? = null

    /** The stored weather of this place; read once and kept until there may be news. */
    fun forecast(): Forecast? {
        val place = settings.place ?: return null
        known?.let { (where, news, forecast) -> if (where == place && news == this.news) return forecast }
        return store.forecast(place).also { known = Triple(place, news, it) }
    }

    private fun work(finding: Int = 0, task: suspend () -> Unit) {
        if (finding == 0) running++
        lasting.launch {
            try {
                withContext(Dispatchers.IO) { task() }
            } finally {
                if (finding == 0) running--
                arrived(finding)
            }
            // The page does not wait for the widget to be drawn.
            LakeWidget.redraw(context, listOf(id))
            FetchWorker.schedule(context)
        }
    }

    /** Shows what is stored by now; the search called [finding], if any, is over. */
    private fun arrived(finding: Int) {
        lasting.launch {
            if (finding != 0 && search == finding) search = 0
            settings = store.settings(id)
            news++
        }
    }

    private companion object {
        val WEATHER get() = say(R.string.fetching)
        const val STEPS = 200
    }
}
