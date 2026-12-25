package app.seewetter

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.unit.dp
import app.seewetter.scene.DigitSize
import app.seewetter.scene.LivingPicture
import app.seewetter.scene.Look
import app.seewetter.scene.Palette
import app.seewetter.scene.SignSpot
import app.seewetter.scene.Stills
import app.seewetter.scene.Strip
import app.seewetter.scene.View
import app.seewetter.weather.Forecast
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The lake without a word, as wide as the screen. Its dark shore runs into the page below. */
@Composable
private fun Lake(settings: WidgetSettings?, forecast: () -> Forecast?, news: Int, wear: (Palette) -> Unit, modifier: Modifier) = BoxWithConstraints(modifier) {
    val density = LocalDensity.current.density
    val wide = constraints.maxWidth
    val high = constraints.maxHeight
    val picture by produceState<LivingPicture?>(null, wide, high, settings?.place, news) {
        if (wide < 80 || high < 80) return@produceState
        val bare = (settings ?: WidgetSettings()).let { it.copy(felt = false, preferences = it.preferences.copy(look = Look(digits = DigitSize.NONE, place = false, condition = false, strip = Strip.NONE, signs = SignSpot.NONE, mood = it.preferences.look.mood, contrast = it.preferences.look.contrast))) }
        val view = View.fitting(wide, high, maxOf(2, Math.round(density * 1.1f)), false)
        // It is there at once and begins to move a moment later.
        suspend fun drawn(how: (app.seewetter.scene.Card) -> LivingPicture) = withContext(Dispatchers.Default) { runCatching { how(Painter.card(bare, forecast(), Instant.now())) }.getOrNull() }?.also { value = it }
        drawn { Stills.of(it, view) }?.let { wear(it.palette) }
        drawn { LivingPicture.of(it, view) }
    }
    val frame by frames(picture)
    val ground = MaterialTheme.colorScheme.background
    Canvas(Modifier.fillMaxSize().semantics { contentDescription = say(R.string.lake_now) }) {
        picture?.let { widget(it, frame, Lettering.PLAIN, maxOf(size.width / it.view.width, size.height / it.view.height), 0f, 0f, 0f) }
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, ground), size.height * 0.86f, size.height))
    }
}

/** Picture above, words below, what to do at the bottom, near the thumb; side by side when the phone lies on its side. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Sheet(lake: @Composable (Modifier) -> Unit, share: Float, act: @Composable ColumnScope.() -> Unit = {}, content: @Composable ColumnScope.() -> Unit) = BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
    val high = maxHeight
    val wide = maxWidth > 600.dp && maxWidth > high
    val writing = WindowInsets.isImeVisible
    val large = LocalDensity.current.fontScale > 1.4f
    @Composable
    fun Words(modifier: Modifier, sides: WindowInsetsSides) = BoxWithConstraints(modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(sides))) {
        val room = maxHeight
        val scroll = rememberScrollState()
        Column(Modifier.align(Alignment.TopCenter).widthIn(max = 560.dp).fillMaxWidth().scrollbar(scroll).verticalScroll(scroll).heightIn(min = room).padding(horizontal = 24.dp, vertical = 14.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
            Column(Modifier.padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = act)
        }
    }
    val shown = wide || !writing && share > 0f
    // One arrangement for both, or what has been typed would be lost when the phone is turned.
    Layout({
        Box { if (shown) lake(Modifier.fillMaxSize()) }
        Box { Words(Modifier.fillMaxSize(), WindowInsetsSides.Bottom + if (wide) WindowInsetsSides.Top + WindowInsetsSides.End else if (shown) WindowInsetsSides.Horizontal else WindowInsetsSides.Horizontal + WindowInsetsSides.Top) }
    }, Modifier.fillMaxSize()) { (picture, words), all ->
        val half = if (wide) all.maxWidth / 2 else all.maxWidth
        val above = if (wide) all.maxHeight else if (shown) (all.maxHeight * if (large) share * 0.6f else share).toInt() else 0
        val art = picture.measure(Constraints.fixed(half, above))
        val rest = words.measure(Constraints.fixed(half, if (wide) all.maxHeight else all.maxHeight - above))
        layout(all.maxWidth, all.maxHeight) { art.placeRelative(0, 0); rest.placeRelative(if (wide) half else 0, if (wide) 0 else above) }
    }
}

@Composable
private fun Headline(text: String) = Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)

@Composable
private fun Told(text: String) = Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** Nothing on the home screen yet: the app is only the door to it. */
@Composable
fun Welcome(wear: (Palette) -> Unit, missing: Boolean, add: () -> Boolean) {
    var unable by rememberSaveable { mutableStateOf(false) }
    Sheet({ Lake(null, { null }, 0, wear, it) }, 0.56f, { Main(say(R.string.put_on_home)) { unable = !add() } }) {
    Headline(say(R.string.welcome))
    Told(say(R.string.welcome_told))
    if (unable || missing) ByHand(missing)
    }
}

private enum class Step { WHERE, ALWAYS, AMOUNT }

/**
 * Three questions for a new widget, one at a time. Every answer counts at once, so whoever leaves in between comes back
 * to the first question that is still open. With [elsewhere], the widget may not be on the page of the home screen that is seen first.
 */
@Composable
fun Wizard(session: Session, again: Boolean, elsewhere: Boolean, wear: (Palette) -> Unit, tune: () -> Unit, done: () -> Unit) {
    // Until the last question is answered, the widget comes back here.
    LaunchedEffect(session) { if (!again) session.guiding = true }
    val context = LocalContext.current
    val settings = session.settings
    fun after() = if (session.settings.follow && Locator.allowed(context) && !Locator.allowedInBackground(context)) Step.ALWAYS else Step.AMOUNT
    var step by rememberSaveable(session.id) { mutableStateOf(if (again || settings.place == null) Step.WHERE else after()) }
    var asked by rememberSaveable(session.id) { mutableStateOf(false) }
    // On as soon as there is a place; without a position the question stays open, even if there was a place before.
    LaunchedEffect(asked, session.busy, settings.place) { if (asked && !session.busy && settings.place != null && !session.lost) { asked = false; if (step == Step.WHERE) step = after() } }
    BackHandler(step != Step.WHERE || again) { if (step == Step.WHERE) tune() else step = Step.WHERE }
    val lake = @Composable { modifier: Modifier -> Lake(settings, session::forecast, session.news, wear, modifier) }
    AnimatedContent(step, transitionSpec = { (fadeIn() + slideInHorizontally { if (targetState > initialState) it / 8 else -it / 8 }) togetherWith fadeOut() }, label = "step") { shown ->
        when (shown) {
            Step.WHERE -> Where(session, lake, asked && settings.place != null && !session.lost || shown != step, {
                asked = false
                // Following has just failed, or was not waited for: then the place really stays.
                if (session.settings.follow && (session.lost || session.busy)) session.change { it.copy(follow = false) }
                step = after()
            }) { asked = it }
            Step.ALWAYS -> Always(session, lake) { step = Step.AMOUNT }
            Step.AMOUNT -> Sheet(lake, 0f, { Main(say(R.string.done)) { session.guiding = false; done() }; Aside(say(R.string.fine_tune)) { session.guiding = false; tune() } }) {
                Progress(3)
                Headline(say(R.string.how_much))
                session.problem?.let { Problem(it) }
                AmountCards(session)
                Hint(say(if (elsewhere) R.string.look_on_pages else R.string.change_later))
            }
        }
    }
}

@Composable
private fun Progress(step: Int) = Row(Modifier.semantics(mergeDescendants = true) { contentDescription = say(R.string.step_of, step) }, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    for (i in 1..3) Box(Modifier.size(if (i == step) 30.dp else 10.dp, 8.dp).background(if (i <= step) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.7f), RoundedCornerShape(2.dp)))
}

/** Once it is [settled], the page that waited keeps its look until it is gone, instead of showing the search again. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Where(session: Session, lake: @Composable (Modifier) -> Unit, settled: Boolean, stay: () -> Unit, asked: (Boolean) -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    BackHandler(searching) { searching = false }
    var refused by rememberSaveable { mutableStateOf(false) }
    // Finding the phone may take half a minute; nobody has to sit that out.
    var impatient by rememberSaveable { mutableStateOf(false) }
    var waited by remember { mutableStateOf(false) }
    val waiting = !impatient && (session.busy || waited && settled)
    SideEffect { waited = waiting }
    fun here() { asked(true); impatient = false; session.locate() }
    // Back from the settings of the phone, where it has been allowed.
    LaunchedEffect(session.news) { if (refused && Locator.allowed(context)) { refused = false; here() } }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) here() else { searching = true; refused = activity != null && Locator.refusedForGood(activity) }
    }
    Sheet(lake, 0.5f, {
        if (waiting) Aside(say(R.string.rather_search), glyph = Glyph.SEARCH) { asked(false); impatient = true; searching = true }
        else if (searching) Aside(if (refused) say(R.string.allow_in_settings) else say(R.string.rather_locate), glyph = Glyph.HERE) { if (Locator.allowed(context)) here() else if (refused) context.openAppSettings() else Locator.ask(permission) }
        else {
            val known = session.settings.place?.name
            if (known != null) Main(say(R.string.stay_with, known), act = stay)
            if (known != null) Aside(say(R.string.use_location), glyph = Glyph.HERE) { if (Locator.allowed(context)) here() else Locator.ask(permission) }
            else Main(say(R.string.use_location), glyph = Glyph.HERE) { if (Locator.allowed(context)) here() else Locator.ask(permission) }
            Aside(say(R.string.rather_search), glyph = Glyph.SEARCH) { searching = true }
        }
    }) {
        // On its side the phone has no room for more than the search beside the keyboard.
        val tight = WindowInsets.isImeVisible && LocalWindowInfo.current.containerDpSize.height < 480.dp
        if (!tight) Progress(1)
        if (!tight) Headline(say(R.string.weather_for))
        // Always there, so that a screen reader tells when something changes in it.
        Column(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(16.dp)) {
            if (waiting) { Told(session.waiting); LinearProgressIndicator(Modifier.fillMaxWidth()) }
            else {
                session.problem?.let { Problem(it) }
                if (!tight) Told(if (!searching) say(R.string.why_location) else say(R.string.type_name))
            }
        }
        if (!waiting) {
            if (searching) PlaceSearch(query, { query = it }, atOnce = !refused) { place -> asked(true); impatient = false; session.change(fetch = true) { it.copy(place = place, follow = false) } }
        }
    }
}

/** The system asks on a page of its own, where the right answer is easily missed: so it is shown here beforehand. */
@Composable
private fun Always(session: Session, lake: @Composable (Modifier) -> Unit, on: () -> Unit) {
    val context = LocalContext.current
    val option = context.packageManager.backgroundPermissionOptionLabel.toString()
    var tried by rememberSaveable { mutableStateOf(false) }
    val always = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> tried = true; session.news++; if (!granted && Locator.unasked) context.openAppSettings() }
    val allowed = session.news.let { Locator.allowedInBackground(context) }
    val lost = session.news.let { !Locator.allowed(context) }
    // Whoever chose "never" there is not asked again; the way back leads through the settings of the app.
    fun ask() = if (lost) context.openAppSettings() else Locator.ask(always, always = true)
    LaunchedEffect(allowed) { if (allowed) on() }
    Sheet(lake, 0.3f, { Main(say(R.string.open_setting), act = ::ask); Aside(if (lost) say(R.string.go_without) else say(R.string.only_when_open), act = on) }) {
    Progress(2)
    Headline(say(R.string.come_along))
    Told(if (lost) say(R.string.come_along_lost, option) else if (tried) say(R.string.come_along_tried, option) else say(R.string.come_along_ask, option))
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainer).clickable(role = Role.Button, onClick = ::ask).padding(16.dp).semantics(mergeDescendants = true) { contentDescription = say(R.string.choose_next_page, option) }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for ((name, right) in listOf(option to true, say(R.string.while_using) to false, say(R.string.ask_every_time) to false)) Row(
            Modifier.fillMaxWidth().heightIn(min = 40.dp).then(if (right) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp)) else Modifier).padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.size(20.dp).border(2.dp, if (right) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape), contentAlignment = Alignment.Center) { if (right) Box(Modifier.size(10.dp).background(MaterialTheme.colorScheme.primary, CircleShape)) }
            Text(name, Modifier.weight(1f), color = if (right) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
            if (right) Pixels(Glyph.HAND, pixel = 1.5.dp, tint = MaterialTheme.colorScheme.primary)
        }
    }
    Hint(say(R.string.then_arrow))
    }
}
