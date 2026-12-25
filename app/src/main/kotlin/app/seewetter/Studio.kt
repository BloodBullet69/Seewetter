package app.seewetter

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.seewetter.scene.Area
import app.seewetter.scene.Areas
import app.seewetter.scene.Encounters
import app.seewetter.scene.Feature
import app.seewetter.scene.Outing
import app.seewetter.scene.LivingPicture
import app.seewetter.scene.Palette
import app.seewetter.scene.Stills
import app.seewetter.scene.Tour
import app.seewetter.weather.Forecast
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the lower half of the page can be about: a part of the widget, or one of three things that concern all of it. */
enum class Page(val area: Area?, private val named: Int, val glyph: Glyph, val example: Boolean = false) {
    PLACE(Area.PLACE, 0, Area.PLACE.glyph), NUMBER(Area.NUMBER, 0, Area.NUMBER.glyph), SIGNS(Area.SIGNS, 0, Area.SIGNS.glyph, true),
    SCENE(Area.SCENE, 0, Area.SCENE.glyph), STRIP(Area.STRIP, 0, Area.STRIP.glyph), RAIN(Area.RAIN, R.string.rain_and_snow, Area.RAIN.glyph, true),
    LOOKS(null, R.string.presets, Glyph.LOOKS, true), TRY(null, R.string.try_weather, Glyph.TRY), MORE(null, R.string.more_settings, Glyph.MORE);

    val title: String get() = if (named != 0) say(named) else area!!.title

    companion object {
        fun of(area: Area) = entries.first { it.area == area }
    }
}

/** Draws the widget as it would be with [settings]; [still] is quick, for samples and while something is being dragged. */
fun shoot(context: Context, id: Int, settings: WidgetSettings, forecast: Forecast?, example: Boolean = false, trial: Painter.Trial? = null, still: Boolean = false): Shot {
    val now = trial?.hour?.let { Painter.today(forecast, it) } ?: Instant.now()
    val card = Painter.card(settings, forecast, now, example, trial)
    fun weather(card: app.seewetter.scene.Card) = card.notes.map { it.sign to it.amount } to card.hours.map { it.litres }
    val view = Painter.frame(context, id, card).view
    val picture = if (still || !settings.moving) Stills.of(card, view) else LivingPicture.of(card, view)
    return Shot(picture, Areas.of(card, view), example && weather(card) != weather(Painter.card(settings, forecast, now)))
}

/** Like [shoot], but what cannot be drawn is left out instead of closing the page. */
fun shootOrNull(context: Context, id: Int, settings: WidgetSettings, forecast: Forecast?, example: Boolean = false, trial: Painter.Trial? = null, still: Boolean = false): Shot? =
    runCatching { shoot(context, id, settings, forecast, example, trial, still) }.onFailure { android.util.Log.e(LakeWidget.TAG, "preview could not be drawn", it) }.getOrNull()

/** The lake in a moment in which one detail is really there. */
private fun meet(context: Context, id: Int, settings: WidgetSettings, forecast: Forecast?, stop: Stop): Shot? = runCatching {
    val look = settings.preferences.look
    when (stop) {
        is Stop.Near -> {
            fun card(trial: Painter.Trial?) = Painter.card(settings, forecast, Instant.now(), trial = trial)
            val view = Painter.frame(context, id, card(null)).view
            val moment = Encounters.with(stop.feature, look, view) ?: return null
            val card = card(Painter.Trial(scene = moment.scene))
            val areas = Areas.of(card, view)
            Shot(LivingPicture.of(card, view), areas, from = moment.tick, told = stop.feature.title, spot = moment.spot ?: areas[Area.PLACE], soft = true)
        }
        is Stop.Scene -> {
            val moment = Encounters.on(stop.outing, settings.preferences::shows, Tour.look(look), Tour.view) ?: return null
            val sights = moment.met.joinToString { it.short }
            Shot(LivingPicture.of(Tour.card(moment, stop.outing.title, sights, Painter.measure(settings.lettering)), Tour.view), emptyMap(), from = moment.tick, sights = "${stop.outing.title}: $sights", soft = true)
        }
    }
}.onFailure { android.util.Log.e(LakeWidget.TAG, "moment could not be drawn", it) }.getOrNull()

/** Everything the stage is asked to show. */
private data class Wish(val settings: WidgetSettings, val news: Int, val example: Boolean, val trial: Painter.Trial?, val hurry: Boolean, val met: Stop?)

/**
 * The page to change a widget with: above the widget itself, whose parts can be tapped, below what can be done with the
 * chosen part. The picture stands still while one scrolls, and the bar at the bottom always leads to every other part.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Studio(session: Session, widgets: List<Int>, wear: (Palette) -> Unit, change: (Int) -> Unit, missing: Boolean, add: () -> Boolean, guide: () -> Unit, done: () -> Unit) {
    val context = LocalContext.current.applicationContext
    var page by rememberSaveable(session.id) { mutableStateOf<Page?>(null) }
    var hurry by remember { mutableStateOf(false) }
    var shot by remember(session) { mutableStateOf<Shot?>(null) }
    // Whoever switches a detail on sees for a moment what it is; on a tour they come one after the other.
    LaunchedEffect(page) { if (page != Page.SCENE) session.tour = emptyList() }
    LaunchedEffect(shot) { if (shot?.staged == true) { delay(if (session.tour.firstOrNull() is Stop.Scene) 5000 else 6000); session.tour = session.tour.drop(1) } }
    LaunchedEffect(page) { if (page != Page.TRY) { session.trial = null; hurry = false } }
    // Out of sight nothing is drawn, played or shown around.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { session.tour = emptyList() }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(session) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var living: Job? = null
            // The next stop is looked for while one still enjoys this one.
            val ahead = mutableMapOf<Stop, Deferred<Shot?>>()
            fun look(settings: WidgetSettings, stop: Stop) = async(Dispatchers.Default) { meet(context, session.id, settings, session.forecast(), stop) }
            snapshotFlow { Wish(session.settings, session.news, page?.example == true, session.trial.takeIf { page == Page.TRY }, hurry && page == Page.TRY, session.tour.firstOrNull()) }.conflate().collect { wish ->
                living?.cancel()
                if (wish.met == null) ahead.run { values.forEach { it.cancel() }; clear() }
                if (wish.met != null) {
                    (ahead.remove(wish.met) ?: look(wish.settings, wish.met)).await()?.let { shot = it; wear(it.picture.palette) } ?: run { session.tour = session.tour.drop(1) }
                    session.tour.getOrNull(1)?.let { next -> ahead.getOrPut(next) { look(wish.settings, next) } }
                    return@collect
                }
                withContext(Dispatchers.Default) { shootOrNull(context, session.id, wish.settings, session.forecast(), wish.example, wish.trial, still = true) }?.let { shot = if (shot?.staged != true) it else Shot(it.picture, it.areas, it.invented, soft = true) }
                shot?.let { wear(it.picture.palette) }
                if (!wish.hurry) living = launch {
                    delay(150)
                    withContext(Dispatchers.Default) { shootOrNull(context, session.id, wish.settings, session.forecast(), wish.example, wish.trial) }?.let { shot = it }
                }
            }
        }
    }
    BackHandler(page != null) { page = null }
    // Beside an open part "done" means that part; on the main page it means the widget.
    fun finish() {
        if (page != null) page = null else {
            Toast.makeText(context, say(R.string.saved), Toast.LENGTH_SHORT).show()
            done()
        }
    }

    @Composable
    fun Below(modifier: Modifier) = AnimatedContent(page, modifier, { (fadeIn() + slideInVertically { it / 12 }) togetherWith fadeOut() }, label = "page") { shown ->
        if (shown == null) Overview(session) { page = it }
        else Panel(shown, { page = null }) {
            when (shown) {
                Page.PLACE -> PlacePanel(session)
                Page.NUMBER -> NumberPanel(session)
                Page.SIGNS -> SignsPanel(session, shot)
                Page.SCENE -> ScenePanel(session, session.tour.firstOrNull() is Stop.Scene) { session.tour = it }
                Page.STRIP -> StripPanel(session, shot) { page = Page.RAIN }
                Page.RAIN -> RainPanel(session, shot) { page = Page.STRIP }
                Page.LOOKS -> LooksPanel(session, shot)
                Page.TRY -> TryPanel(session, shot, session.trial, { if (page == Page.TRY) session.trial = it }, { if (page == Page.TRY) hurry = it })
                Page.MORE -> MorePanel(session, widgets, missing, add, guide)
            }
        }
    }

    @Composable
    fun Show(modifier: Modifier) = Box(modifier) {
        // Where there is no rain below the hours yet, the strip is what one has to look at.
        val near = page?.area?.takeIf { session.tour.firstOrNull() !is Stop.Scene }?.let { if (it == Area.RAIN && shot?.areas?.containsKey(it) == false) Area.STRIP else it }
        Stage(shot, session.settings.lettering, near, page == null, Modifier.fillMaxSize()) { page = Page.of(it) }
        // Where it hides nothing of what the page is about.
        val told = shot?.told ?: if (shot?.invented == true && page?.area != null) say(R.string.example_rain) else null
        if (told != null) Text(told, Modifier.align(if (page == Page.RAIN) Alignment.TopCenter else Alignment.BottomCenter).padding(8.dp).clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.background.copy(alpha = 0.82f)).padding(horizontal = 12.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
        // Whoever has seen enough goes on with a tap.
        if (session.tour.isNotEmpty() && shot?.staged == true) Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, role = Role.Button, onClickLabel = say(R.string.next)) { session.tour = session.tour.drop(1) }.semantics { contentDescription = shot?.sights ?: shot?.told ?: "" })
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding()) {
        val room = maxWidth
        val high = maxHeight
        val wide = room > 600.dp && room > high
        val writing = WindowInsets.isImeVisible
        val scale = LocalDensity.current.fontScale
        val view = shot?.picture?.view
        // As high as the widget is, but never so high that nothing is left for the rest.
        val natural = if (view == null) 380.dp else (room - 24.dp) * (view.height / view.width.toFloat()) + 8.dp
        val stage: Dp = when {
            writing || page == Page.MORE -> 0.dp
            // In a small window the picture stays large enough to be tapped, and what is below it scrolls.
            page == null -> minOf(natural, maxOf(high - 56.dp - 68.dp - (176 * scale.coerceIn(1f, 1.7f)).dp, (high - 124.dp) * 0.62f))
            else -> minOf(natural, high * if (scale > 1.4f) 0.28f else if (page?.area == null || page == Page.SCENE) 0.38f else 0.33f)
        }
        val height by animateDpAsState(stage, label = "stage")
        // One arrangement for both, or everything half done would be lost when the phone is turned.
        Layout({
            Box { Top(session, widgets, change, ::finish) }
            Box { if (wide || height > 24.dp) Show(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 4.dp)) }
            Box { Below(Modifier.fillMaxSize()) }
            Box { if (wide || !writing) Parts(session, page) { page = it } }
        }, Modifier.fillMaxSize()) { (top, middle, below, parts), all ->
            val half = if (wide) all.maxWidth / 2 else all.maxWidth
            val line = Constraints(maxWidth = half, minWidth = half)
            fun block(high: Int) = Constraints.fixed(half, maxOf(high, 0))
            val head = top.measure(line)
            val foot = parts.measure(line)
            val picture = middle.measure(block(if (wide) all.maxHeight - head.height else height.roundToPx()))
            val rest = below.measure(block(all.maxHeight - foot.height - if (wide) 0 else head.height + picture.height))
            layout(all.maxWidth, all.maxHeight) {
                head.placeRelative(0, 0)
                picture.placeRelative(0, head.height)
                val side = if (wide) half else 0
                rest.placeRelative(side, if (wide) 0 else head.height + picture.height)
                foot.placeRelative(side, all.maxHeight - foot.height)
            }
        }
    }
}

/** Which widget this is, the way back from any change, and the way out. */
@Composable
private fun Top(session: Session, widgets: List<Int>, change: (Int) -> Unit, done: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 20.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
) {
    val context = LocalContext.current.applicationContext
    val store = remember { Store(context) }
    fun name(id: Int) = (if (id == session.id) session.settings else store.settings(id)).let { it.title.ifBlank { it.place?.name ?: say(R.string.without_place) } }
    var open by remember { mutableStateOf(false) }
    if (widgets.size < 2) Text("Seewetter", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge, maxLines = 1, softWrap = false, autoSize = TextAutoSize.StepBased(12.sp, 22.sp, 1.sp))
    else Box(Modifier.weight(1f)) {
        Row(Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).clickable(role = Role.DropdownList, onClickLabel = say(R.string.other_widget)) { open = true }.padding(end = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f, fill = false)) {
                Text(say(R.string.widget_of, widgets.indexOf(session.id) + 1, widgets.size), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(name(session.id), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Pixels(Glyph.DOWN)
        }
        DropdownMenu(open, { open = false }) {
            widgets.forEachIndexed { i, id -> DropdownMenuItem({ Text(say(R.string.widget_name, i + 1, name(id)), fontWeight = if (id == session.id) FontWeight.SemiBold else null) }, { open = false; change(id) }) }
        }
    }
    val roomy = LocalDensity.current.fontScale < 1.3f
    if (session.canUndo) Row(
        Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).clickable(role = Role.Button) { session.undo() }.padding(horizontal = 12.dp).semantics(mergeDescendants = true) { contentDescription = say(R.string.undo_last) },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Pixels(Glyph.UNDO, pixel = 1.5.dp, tint = MaterialTheme.colorScheme.primary)
        if (roomy) Text(say(R.string.undo), style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
    Button(done) { Text(say(R.string.done), maxLines = 1) }
}

/** What to do here, and the ways to what concerns the whole widget. */
@Composable
private fun Overview(session: Session, open: (Page) -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val high = maxHeight
    val large = LocalDensity.current.fontScale > 1.35f || maxWidth < 340.dp
    val scroll = rememberScrollState()
    Column(Modifier.fillMaxWidth().scrollbar(scroll).verticalScroll(scroll).heightIn(min = high).padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 10.dp), verticalArrangement = Arrangement.SpaceBetween) {
    val lost = session.settings.follow && !Locator.allowed(LocalContext.current) && session.news >= 0
    val told = session.problem ?: if (lost) say(R.string.location_not_allowed) else null
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)) {
        Pixels(Glyph.HAND, tint = MaterialTheme.colorScheme.primary)
        Text(say(R.string.tap_to_change), style = MaterialTheme.typography.titleMedium)
    }
    if (told != null) Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(role = Role.Button) { open(Page.PLACE) }.padding(12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) { Pixels(Glyph.PLACE, tint = MaterialTheme.colorScheme.primary); Text(told, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium); Pixels(Glyph.GO) }
    }
    @Composable
    fun Way(page: Page, name: String, modifier: Modifier) {
        val shape = RoundedCornerShape(18.dp)
        val frame = modifier.clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(role = Role.Button) { open(page) }.padding(horizontal = 8.dp, vertical = 12.dp)
        if (large) Row(frame, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) { Pixels(page.glyph, tint = MaterialTheme.colorScheme.primary); Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall); Pixels(Glyph.GO) }
        else Column(frame, Arrangement.spacedBy(8.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) { Pixels(page.glyph, tint = MaterialTheme.colorScheme.primary); Text(name, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center) }
    }
    val ways = listOf(Page.LOOKS to say(R.string.presets), Page.TRY to say(R.string.try_weather), Page.MORE to say(R.string.more_settings))
    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(say(R.string.for_whole_widget), Modifier.padding(start = 4.dp).semantics { heading() }, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (large) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { for ((page, name) in ways) Way(page, name, Modifier.fillMaxWidth()) }
    else Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) { for ((page, name) in ways) Way(page, name, Modifier.weight(1f).fillMaxHeight()) }
    }
} }

/** A part and what can be done with it. */
@Composable
private fun Panel(page: Page, close: () -> Unit, content: @Composable () -> Unit) = Column(Modifier.fillMaxSize().clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)).background(MaterialTheme.colorScheme.surfaceContainer)) {
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = 20.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Pixels(page.glyph, tint = MaterialTheme.colorScheme.primary)
        Text(page.title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge, maxLines = 2)
        Box(Modifier.size(48.dp).clip(RoundedCornerShape(24.dp)).clickable(role = Role.Button, onClick = close).semantics { contentDescription = say(R.string.close) }, contentAlignment = Alignment.Center) { Pixels(Glyph.CLOSE) }
    }
    key(page) {
        val scroll = rememberScrollState()
        Column(Modifier.weight(1f).scrollbar(scroll).fading(scroll).verticalScroll(scroll).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(26.dp)) { content(); Spacer(Modifier.height(8.dp)) }
    }
}

/** Where there is more above or below, the page dissolves instead of being cut off. */
private fun Modifier.fading(scroll: ScrollState) = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    val reach = 22.dp.toPx()
    val above = minOf(scroll.value.toFloat(), reach)
    val below = minOf((scroll.maxValue - scroll.value).toFloat(), reach)
    if (above > 0f) drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black), 0f, above), size = Size(size.width, above), blendMode = BlendMode.DstIn)
    if (below > 0f) drawRect(Brush.verticalGradient(listOf(Color.Black, Color.Transparent), size.height - below, size.height), Offset(0f, size.height - below), Size(size.width, below), blendMode = BlendMode.DstIn)
}

/** Every part of the widget, also those that cannot be seen at the moment. */
@Composable
private fun Parts(session: Session, page: Page?, open: (Page) -> Unit) {
    val look = session.settings.preferences.look
    fun off(area: Area) = when (area) {
        Area.PLACE -> !look.place && !look.condition && !look.range
        Area.NUMBER -> look.digits == app.seewetter.scene.DigitSize.NONE
        Area.SIGNS -> look.signs == app.seewetter.scene.SignSpot.NONE || look.signKinds.isEmpty()
        Area.SCENE -> false
        Area.STRIP -> !look.bars
        Area.RAIN -> !look.bars || look.rainInfo == app.seewetter.scene.RainInfo.NONE
    }
    val density = LocalDensity.current
    // Six names side by side only fit as long as the writing does not get larger than this; the names are read out in full.
    CompositionLocalProvider(LocalDensity provides Density(density.density, minOf(density.fontScale, 1.15f))) {
        Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(horizontal = 4.dp, vertical = 4.dp).selectableGroup()) {
            for (area in Area.entries) {
                val on = page?.area == area
                val ink = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                Column(
                    Modifier.weight(1f).heightIn(min = 60.dp).clip(RoundedCornerShape(16.dp)).selectable(on, role = Role.Tab) { open(Page.of(area)) }.semantics(mergeDescendants = true) { contentDescription = area.title + if (off(area)) ", " + say(R.string.switched_off) else "" },
                    Arrangement.spacedBy(3.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.clip(RoundedCornerShape(14.dp)).background(if (on) MaterialTheme.colorScheme.primary else Color.Transparent).padding(horizontal = 13.dp, vertical = 5.dp).height(20.dp), contentAlignment = Alignment.Center) {
                        Pixels(area.glyph, pixel = 1.65.dp, tint = if (off(area) && !on) ink.copy(alpha = 0.45f) else ink)
                    }
                    Text(area.brief, Modifier.clearAndSetSemantics { }.padding(horizontal = 2.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (off(area) && !on) 0.62f else 1f), fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, maxLines = 1, softWrap = false, autoSize = TextAutoSize.StepBased(7.5.sp, 11.sp, 0.5.sp))
                }
            }
        }
    }
}
