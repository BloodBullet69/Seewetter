package app.seewetter

import android.graphics.Bitmap
import android.graphics.Paint
import android.icu.text.DateIntervalFormat
import android.icu.util.DateInterval
import android.icu.util.TimeZone
import android.icu.util.ULocale
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.seewetter.scene.say as told
import app.seewetter.scene.Word
import app.seewetter.scene.Tongue
import app.seewetter.scene.Align
import app.seewetter.scene.Card
import app.seewetter.scene.CardText
import app.seewetter.scene.Condition
import app.seewetter.scene.HourValue
import app.seewetter.scene.Lake
import app.seewetter.scene.Lakeside
import app.seewetter.scene.Levels
import app.seewetter.scene.Palette
import app.seewetter.scene.Palettes
import app.seewetter.scene.SceneState
import app.seewetter.scene.View
import app.seewetter.scene.total
import app.seewetter.weather.DayGlance
import app.seewetter.weather.DayTimeline
import app.seewetter.weather.Forecast
import app.seewetter.weather.HourGlance
import app.seewetter.weather.Outlook
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** The weather part of the app counts for itself while it grows; see docs/weather-page.md. */
const val WEATHER_VERSION = "0.3"

/** Seconds after which the weather is fetched again. */
private const val STALE = 900L

/** What the page is about: this moment, a [day], or one hour, given by the moment [at] which it begins. */
private data class Chosen(val day: LocalDate? = null, val at: Instant? = null) {
    val now: Boolean get() = day == null
}

/** Days as the language of the phone writes them, whatever it is. */
private fun LocalDate.weekday() = shaped("EEEE", this)
private fun LocalDate.short() = shaped("EE", this).removeSuffix(".")
/** "24.–30. Dez.", as the language of the phone writes it. */
private fun span(days: List<DayGlance>): String {
    // Across New Year the years would come along, and nobody needs them here.
    if (days.first().date.year != days.last().date.year) return shaped("dMMM", days.first().date) + " – " + shaped("dMMM", days.last().date)
    fun at(day: LocalDate) = day.atTime(12, 0).atZone(ZoneId.of("UTC")).toInstant().toEpochMilli()
    return DateIntervalFormat.getInstance("MMMd", ULocale.forLocale(Locale.getDefault()).setKeywordValue("calendar", "gregorian").setKeywordValue("numbers", "latn")).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(DateInterval(at(days.first().date), at(days.last().date)))
}
private fun weekBegins() = java.time.temporal.WeekFields.of(Locale.getDefault()).firstDayOfWeek
private fun signed(degrees: Int) = Tongue.whole("$degrees°".replace('-', '−'))

/**
 * The weather itself. The lake is the whole screen, and everything there is to know stands on its dark meadow. Pushed
 * up, the lake follows as far as the summit has room below the writing; then the rest slides under its bank. A day or
 * an hour that is tapped changes the light and the weather of the whole picture.
 */
@Composable
fun WeatherPage(session: Session, widgets: List<Int>, visits: Int, wear: (Palette) -> Unit, change: (Int) -> Unit, settled: () -> Unit, tune: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val store = remember { Store(context) }
    val owner = LocalLifecycleOwner.current
    val settings = session.settings
    val place = settings.place
    // A phone that moves a little is still at the same place.
    val spot = place?.let { "${Math.round(it.latitude * 100)},${Math.round(it.longitude * 100)}" }
    var forecast by remember(spot) { mutableStateOf(session.shown?.takeIf { it.first == "$spot ${session.source}" }?.second) }
    var loading by remember(spot) { mutableStateOf(true) }
    var failed by remember(spot) { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    var minute by remember { mutableLongStateOf(System.currentTimeMillis() / 60_000) }
    LaunchedEffect(Unit) { owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { while (true) { minute = System.currentTimeMillis() / 60_000; delay(60_000 - System.currentTimeMillis() % 60_000 + 50) } } }
    // Whoever leaves the page open gets new weather all the same; without a network it is tried again every quarter of an hour.
    var tried by remember(spot) { mutableStateOf<Long?>(null) }
    val quarter = forecast.let { f -> if (f == null) tried?.let { (minute - it) / 15 }?.takeIf { it > 0 } else if (minute * 60 - f.fetched.epochSecond > STALE) minute / 15 else null }
    LaunchedEffect(forecast) { forecast?.let { if (spot != null) session.shown = "$spot ${session.source}" to it } }
    var asked by remember(spot) { mutableIntStateOf(attempt) }
    LaunchedEffect(spot, visits, attempt, session.source, quarter) {
        if (place == null) return@LaunchedEffect
        loading = true
        // What is stored shows at once, whatever the network does.
        val stored = withContext(Dispatchers.IO) { store.outlook(place)?.takeIf { it.covers(Instant.now()) } ?: store.forecast(place)?.takeIf { it.covers(Instant.now()) } }
        val fresh = attempt == asked && stored != null && Outlook(stored, Instant.now()).days.size > 4 && stored.fetched.isAfter(Instant.now().minusSeconds(STALE))
        // The settings may have brought another service, or the widget of the same place newer weather.
        if (forecast == null || fresh) forecast = stored
        asked = attempt
        if (!fresh) withContext(Dispatchers.IO) { runCatching { Downloads.outlook(store, place) } }.onSuccess { forecast = it; failed = false }.onFailure { failed = true; if (tried == null) tried = System.currentTimeMillis() / 60_000; android.util.Log.w(LakeWidget.TAG, "no outlook: ${it.message}") }
        loading = false
        // The widget shall not tell anything else than this page. What is older than half an hour the session fetches anyway.
        if (!fresh && !failed) withContext(Dispatchers.IO) {
            val old = store.fetched(place)?.let { java.time.Duration.between(it, Instant.now()).seconds } ?: 0
            if (old in 300..1800) runCatching { Downloads.fetch(store, place); LakeWidget.redraw(context, widgets).get() }
        }
    }
    val now = Instant.ofEpochSecond(minute * 60)
    var savedDay by rememberSaveable(spot) { mutableStateOf<Long?>(null) }
    var savedHour by rememberSaveable(spot) { mutableStateOf<Long?>(null) }
    val chosen = Chosen(savedDay?.let(LocalDate::ofEpochDay), savedHour?.let(Instant::ofEpochSecond))
    fun choose(next: Chosen) { savedDay = next.day?.toEpochDay(); savedHour = next.at?.epochSecond }
    BackHandler(!chosen.now) { choose(Chosen()) }
    // A day or an hour that is over cannot stay chosen.
    LaunchedEffect(chosen, minute) { if (chosen.day?.isBefore(now.atZone(forecast?.zone ?: ZoneId.systemDefault()).toLocalDate()) == true || chosen.at?.plusSeconds(3600)?.isAfter(now) == false) choose(Chosen()) }
    val clock = settings.preferences.look.clock.label
    val outlook = remember(forecast, minute, clock) { forecast?.takeIf { it.covers(now) }?.let { Outlook(it, now, clock) } }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val wide = constraints.maxWidth
        val high = constraints.maxHeight
        val inset = WindowInsets.safeDrawing
        val top = inset.getTop(density)
        val bottom = with(density) { inset.getBottom(density).toDp() }
        val sides = with(density) { maxOf(inset.getLeft(density, LayoutDirection.Ltr), inset.getRight(density, LayoutDirection.Ltr)).toDp() }
        // Whole screen pixels per scene pixel, as in the widget; a wide window shows more forest instead of larger squares.
        val dot = maxOf(minOf(wide, high) / 262, (wide + 429) / 430, 1)
        val columns = (wide + dot - 1) / dot
        val rows = high / dot
        val strip = (top + dot - 1) / dot
        // On its side the phone is so low that the line on the bank needs its room first.
        val room = (high - inset.getBottom(density) - with(density) { 48.dp.roundToPx() }) / dot - strip
        val above = (rows / 2 - strip).coerceIn(150, 330).coerceAtMost(maxOf(room, 110))
        // So far the lake follows when the meadow is pushed up.
        val travel = maxOf(above - Lakeside.LEAST, strip + above - rows * 11 / 20, 0) * dot
        val view = remember(columns, above) { Lakeside.view(columns, above) }
        val bank = (strip + above) * dot

        var lake by remember { mutableStateOf<Lake?>(null) }
        val moment = chosen.at ?: chosen.day?.let { day -> outlook?.days?.firstOrNull { it.date == day }?.typical } ?: now
        // What is on the screen. When only the minute has changed, the still picture is not needed again.
        val drawn = remember { arrayOfNulls<Any>(1) }
        LaunchedEffect(view, settings, outlook, chosen, loading && forecast == null) {
            suspend fun draw(still: Boolean) = withContext(Dispatchers.Default) { runCatching { Lakeside.of(card(settings, forecast, outlook, chosen, moment, rows < 330), view, still, System.currentTimeMillis() % 3_600_000 / 3_600_000f) }.onFailure { if (it !is kotlinx.coroutines.CancellationException) android.util.Log.e(LakeWidget.TAG, "lake could not be drawn", it) }.getOrNull() }
            if (forecast == null && loading) return@LaunchedEffect
            val what = listOf(view, settings, chosen, forecast)
            if (!settings.moving || drawn[0] != what) {
                drawn[0] = null
                draw(true)?.let { lake = it; wear(it.picture.palette) }
                if (!settings.moving) return@LaunchedEffect
                delay(200)
            }
            draw(false)?.let { lake = it; wear(it.picture.palette); drawn[0] = what }
        }
        val number = outlook?.let { o -> forecast?.let { f -> (o.days.firstOrNull { it.date == chosen.day }?.takeIf { chosen.at == null }?.high ?: DayTimeline(f).scene(moment).temperature).let { Math.round(if (settings.fahrenheit) it * 1.8f + 32f else it) } } }
        val palette = lake?.picture?.palette ?: Palettes.Night
        val ground by animateColorAsState(Color(palette.dark), tween(360), label = "ground")
        val frame by frames(lake?.picture, soft = true)
        // Read outside the composition, or the whole page would be put together anew with every picture.
        LaunchedEffect(Unit) { snapshotFlow { frame != null }.first { it }; settled() }
        val scroll = rememberScrollState()

        // Across the lake one leafs from day to day; the strips of hours and days keep their own sideways movement.
        val leaf by rememberUpdatedState { on: Boolean ->
            val days = outlook?.days.orEmpty()
            val at = days.indexOfFirst { it.date == (chosen.day ?: outlook?.today) }.coerceAtLeast(0) + if (on) 1 else -1
            days.getOrNull(at)?.let { choose(if (at == 0) Chosen() else Chosen(it.date)) }
        }
        val far = with(density) { 48.dp.toPx() }
        val leafing = Modifier.pointerInput(Unit) {
            var gone = 0f
            detectHorizontalDragGestures(onDragStart = { gone = 0f }, onDragEnd = { if (abs(gone) > far) leaf((gone < 0) != Tongue.leftward) }) { change, by -> change.consume(); gone += by }
        }
        Box(Modifier.fillMaxSize().background(ground).then(leafing).scrollable(scroll, Orientation.Vertical, reverseDirection = true)) {
            Canvas(Modifier.fillMaxSize()) { frame?.let { lake(it, dot, strip, minOf(scroll.value, travel)) } }
            val side = Modifier.padding(horizontal = 20.dp + sides)
            // How tall the line on the bank is; with large letters it may take two rows.
            var line by remember { mutableIntStateOf(with(density) { 48.dp.roundToPx() }) }
            Meadow(scroll, bank, line, travel, Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxWidth()) {
                    // Whoever follows the phone has to know when that does not work.
                    val lost = say(R.string.not_to_be_found).takeIf { session.lost && session.problem == it } ?: if (settings.follow && session.news >= 0 && !Locator.allowed(context)) say(R.string.location_not_allowed) else null
                    if (lost != null) Text(lost, Modifier.clickable(role = Role.Button, onClick = tune).then(side).padding(vertical = 12.dp).fillMaxWidth(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.secondary)
                    if (outlook != null) Numbers(settings, outlook, chosen, moment, dot, palette, side, ::choose)
                    Foot(session, widgets, forecast, failed, loading, side.padding(bottom = bottom + 20.dp), { attempt++; session.refresh(force = true) }, change)
                }
            }
            val sentence = remember(outlook, chosen.day) { outlook?.sentence(chosen.day ?: outlook.today) }
            val told = sentence ?: if (loading || session.busy) say(R.string.fetching) else say(R.string.no_connection)
            Bank(told, chosen.now, side.offset { IntOffset(0, bank - minOf(scroll.value, travel)) }.onSizeChanged { line = it.height }) { if (chosen.now) tune() else choose(Chosen()) }
            // Above the meadow, or a screen reader would take it for hidden.
            lake?.let { Header(it, settings.lettering, dot, strip, spoken(it, number)) { minOf(scroll.value, travel) } }
            // What slides under the bank dissolves there.
            Canvas(Modifier.fillMaxSize()) {
                val deep = minOf((scroll.value - travel) / dot, SHADE)
                val from = (bank + line - travel).toFloat()
                for (y in 0 until deep) for (x in 0..columns) if (threshold(x, y) > (y - 1f) / deep) drawRect(ground, Offset(x * dot.toFloat(), from + y * dot), Size(dot.toFloat(), dot.toFloat()))
            }
        }
    }
}

/** The card of a moment: today it tells about now, on another day about the day, and about an hour once that is chosen. */
private fun card(settings: WidgetSettings, forecast: Forecast?, outlook: Outlook?, chosen: Chosen, moment: Instant, low: Boolean): Card {
    val preferences = settings.preferences.copy(look = Lakeside.look(settings.preferences.look, low))
    val name = settings.title.ifBlank { null } ?: settings.place?.name ?: "Seewetter"
    val nothing = List(24) { HourValue(0f, false) }
    val measure = Painter.measure(settings.lettering)
    if (forecast == null || outlook == null) {
        val clock = moment.atZone(ZoneId.systemDefault())
        return Card(SceneState(clock.hour + clock.minute / 60f, date = clock.toLocalDate(), sunrise = 7f, sunset = 19f, preferences = preferences), name, say(R.string.no_weather_yet), null, nothing, clock.hour, measure = measure)
    }
    fun shown(celsius: Float) = Math.round(if (settings.fahrenheit) celsius * 1.8f + 32f else celsius)
    val scene = DayTimeline(forecast).scene(moment, preferences)
    val glance = outlook.days.firstOrNull { it.date == scene.date } ?: outlook.days.firstOrNull()
    val day = chosen.day
    val whole = day != null && chosen.at == null
    val degrees = shown(if (whole && glance != null) glance.high else scene.temperature)
    // Beside a number of three signs a whole weekday has no room.
    val named = if (abs(degrees) > 99 || degrees < -9) "EEEdMMMM" else "EEEEdMMMM"
    val title = when {
        day == null -> name
        whole -> shaped(named, day)
        else -> (if (scene.date == outlook.today) say(R.string.today) else scene.date.weekday()) + ", " + preferences.look.clock.label(scene.hour.toInt())
    }
    val sky = if (whole && glance != null) listOfNotNull(glance.sky, named(glance, Tongue.unit(true) == Tongue.unit(false)).ifEmpty { null }?.let { if (glance.nightly) say(R.string.at_night, it) else it }).joinToString(", ") else Condition.text(scene)
    return Card(scene, title, sky, degrees, nothing, scene.hour.toInt(), range = glance?.let { shown(it.low)..shown(it.high) }, measure = measure, degrees = ::shown)
}

private fun amount(day: DayGlance): String = when {
    !day.wet -> ""
    day.snowy -> Tongue.measured(total(day.fresh, true), true)
    day.litres >= 0.1f -> Tongue.measured(total(day.litres), false)
    else -> ""
}

/** The amount, with a word for what it is where the name of the day speaks of something else: "Regen, Schnee 5 cm". At night centimetres say it themselves, [inches] do not. */
private fun named(day: DayGlance, inches: Boolean = true): String = amount(day).let { if (it.isEmpty() || !day.mixed || day.nightly && !inches) it else say(if (day.snowy) R.string.said_snow else R.string.said_rain, it) }

private fun spoken(lake: Lake, degrees: Int?): String = (listOfNotNull(degrees?.let { say(R.string.degrees, it) }) + lake.picture.texts.map { it.text.replace("↑", say(R.string.highest)).replace("↓", say(R.string.lowest)) }).joinToString(", ")

/** The lake, moved up by [shift] pixels. What lies behind the status bar mirrors the sky below it. */
private fun DrawScope.lake(frame: Bitmap, dot: Int, strip: Int, shift: Int) {
    val image = frame.asImageBitmap()
    val size = IntSize(frame.width * dot, frame.height * dot)
    val top = strip * dot - shift
    drawImage(image, dstOffset = IntOffset(0, top), dstSize = size, filterQuality = FilterQuality.None)
    if (top > 0) scale(1f, -1f, Offset(0f, top.toFloat())) { drawImage(image, srcSize = IntSize(frame.width, minOf(strip, frame.height)), dstOffset = IntOffset(0, top), dstSize = IntSize(size.width, minOf(strip, frame.height) * dot), filterQuality = FilterQuality.None) }
}

/** Place, weather and the large number stay where they are while the lake moves. */
@Composable
private fun Header(lake: Lake, lettering: Lettering, dot: Int, strip: Int, spoken: String, shift: () -> Int) {
    val picture = lake.picture
    // From one number to the next the digits roll, in a few steps, as befits pixels.
    var last by remember { mutableStateOf(lake.number) }
    val roll = remember(lake.number) { Animatable(0f) }
    LaunchedEffect(roll) {
        if (last != lake.number) roll.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
        last = lake.number
    }
    val step = if (last == lake.number) ROLL else (roll.value * ROLL).toInt()
    val digits = remember(lake, step) {
        val layer = lake.digits(last, step / ROLL.toFloat())
        Bitmap.createBitmap(IntArray(layer.data.size) { i -> layer.data[i].let { if (it == Levels.CLEAR) 0 else picture.palette[it.toInt()] } }, layer.view.width, layer.view.height, Bitmap.Config.ARGB_8888).asImageBitmap()
    }
    val high = with(LocalDensity.current) { ((strip + 84) * dot).toDp() }
    Canvas(Modifier.fillMaxWidth().height(high).semantics { contentDescription = spoken; heading(); traversalIndex = -2f }) {
        drawImage(digits, dstOffset = IntOffset(0, strip * dot), dstSize = IntSize(digits.width * dot, digits.height * dot), filterQuality = FilterQuality.None)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = lettering.typeface }
        drawIntoCanvas { canvas ->
            fun write(level: (CardText) -> Int) {
                for (text in picture.texts) {
                    paint.textSize = text.size * dot
                    paint.color = picture.palette[level(text)]
                    paint.textAlign = if (text.align == Align.RIGHT) Paint.Align.RIGHT else Paint.Align.LEFT
                    canvas.nativeCanvas.drawText(text.drawn, (text.x - picture.view.left) * dot, (text.baseline - picture.view.top + strip) * dot, paint)
                }
            }
            write { it.level }
            // Where the sun passes behind the letters, they turn dark.
            for (disc in lake.discs) {
                val (left, top) = (disc.left - picture.view.left) * dot to (disc.top - picture.view.top + strip) * dot - shift()
                canvas.save()
                canvas.clipPath(Path().apply { addOval(Rect(left, top, left + (disc.right - disc.left) * dot, top + (disc.bottom - disc.top) * dot)) })
                write { 0 }
                canvas.restore()
            }
        }
    }
}

/** Steps in which the digits roll. */
private const val ROLL = 16

/** Scrolls its content from below the [line] on the [bank] on; what is pushed up further than the lake follows disappears below the bank, and cannot be tapped there. */
@Composable
private fun Meadow(scroll: ScrollState, bank: Int, line: Int, travel: Int, modifier: Modifier, content: @Composable () -> Unit) {
    val padding = with(LocalDensity.current) { (bank + line).toDp() }
    Box(modifier.graphicsLayer {
        clip = true
        shape = Below((bank + line - minOf(scroll.value, travel)).toFloat())
    }.verticalScroll(scroll).padding(top = padding)) { content() }
}

private data class Below(val top: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) = Outline.Rectangle(Rect(0f, minOf(top, size.height), size.width, size.height))
}

/** The line that always stays on the bank: what the weather does, and one button. It leads to the settings, or back to this moment. */
@Composable
private fun Bank(told: String, now: Boolean, modifier: Modifier, act: () -> Unit) {
    // Read right after the place, not after everything on the meadow.
    val first = modifier.fillMaxWidth().semantics { isTraversalGroup = true; traversalIndex = -1f }
    // Large letters: the longer button gets a row of its own, or nothing would be left for the sentence.
    if (!now && LocalDensity.current.fontScale >= 1.3f) Column(first) {
        Text(told, style = MaterialTheme.typography.bodyLarge)
        Way(false, Modifier.align(Alignment.End), act)
    } else Row(first.heightIn(min = 48.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Text(told, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Way(now, Modifier, act)
    }
}

@Composable
private fun Way(now: Boolean, modifier: Modifier, act: () -> Unit) =
    Row(modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = act).padding(start = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Pixels(if (now) Glyph.MORE else Glyph.UNDO, pixel = 1.5.dp, tint = MaterialTheme.colorScheme.primary)
        Text(if (now) say(R.string.adjust) else say(R.string.back_to_now), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    }

@Composable
private fun Title(text: String, side: Modifier, more: String? = null) = Row(side.padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(text, Modifier.alignByBaseline().semantics { heading() }, style = MaterialTheme.typography.titleMedium)
    if (more != null) Text(more, Modifier.alignByBaseline(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.secondary)
}

@Composable
private fun Numbers(settings: WidgetSettings, outlook: Outlook, chosen: Chosen, moment: Instant, dot: Int, palette: Palette, side: Modifier, choose: (Chosen) -> Unit) {
    fun shown(celsius: Float) = Math.round(if (settings.fahrenheit) celsius * 1.8f + 32f else celsius)
    val day = chosen.day ?: outlook.today
    // While the colours change, all this is composed again and again.
    val hours = remember(outlook, day) { outlook.hours(day) }
    Ledge(1, dot, palette) { Hours(hours, chosen, day == outlook.today, outlook.zone, dot, palette, side, settings.preferences.look.clock.label, ::shown) { choose(if (day == outlook.today && it == hours.first().time) Chosen() else Chosen(day, it)) } }
    val (sure, trend) = remember(outlook) { outlook.days.partition { !it.trend } }
    Ledge(2, dot, palette) {
        Title(say(R.string.next_days, sure.size), side, remember(sure) { span(sure) })
        Days(sure, chosen.day ?: outlook.today, outlook.today, dot, palette, side, ::shown) { choose(if (it == outlook.today) Chosen() else Chosen(it)) }
    }
    if (trend.isNotEmpty()) Ledge(3, dot, palette) {
        Title(say(R.string.up_to_days, outlook.days.size), side, say(R.string.only_trend, remember(trend) { span(trend) }))
        Days(trend, chosen.day, outlook.today, dot, palette, side, ::shown) { choose(Chosen(it)) }
    }
    // About a day one wants to know all of it, not some hour.
    val whole = chosen.day.takeIf { chosen.at == null }
    val facts = remember(outlook, whole, moment) { whole?.let(outlook::facts) ?: outlook.facts(moment) }
    val clock = settings.preferences.look.clock
    val hour = clock.label(moment.atZone(outlook.zone).hour)
    val all = listOfNotNull(
        say(R.string.feels) to if (shown(facts.felt) == shown(facts.feltMost)) signed(shown(facts.felt)) else say(R.string.from_to, signed(shown(facts.felt)), signed(shown(facts.feltMost))), (if (whole != null) say(R.string.wind_up_to) else say(R.string.wind)) to "${Tongue.speed(facts.wind)} ${facts.from}",
        facts.humidity?.let { say(R.string.humidity) to "${Math.round(it)} %" }, say(R.string.gusts_up_to) to Tongue.speed(facts.gusts),
        say(R.string.uv_index) to say(when { facts.uv < 3 -> R.string.uv_low; facts.uv < 6 -> R.string.uv_moderate; facts.uv < 8 -> R.string.uv_high; else -> R.string.uv_very_high }, facts.uv),
        facts.visibility?.let { (if (whole != null) say(R.string.visibility_from) else say(R.string.visibility)) to Tongue.distance(it) },
        facts.rise?.let { say(R.string.sun_up) to clock.exact(it) }, facts.set?.let { say(R.string.sun_down) to clock.exact(it) },
    )
    @Composable
    fun Fact(fact: Pair<String, String>, modifier: Modifier) = Row(modifier.padding(vertical = 7.dp).semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(fact.first, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.secondary)
        Text(fact.second, style = MaterialTheme.typography.bodyMedium)
    }
    Ledge(4, dot, palette) { Column(side) {
        Title(if (chosen.now) say(R.string.right_now) else if (whole != null) say(R.string.day_whole, whole.weekday()) else "${moment.atZone(outlook.zone).toLocalDate().weekday()}, $hour", Modifier)
        if (LocalDensity.current.fontScale > 1.2f) for (fact in all) Fact(fact, Modifier.fillMaxWidth())
        else for (pair in all.chunked(2)) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(26.dp)) { for (fact in pair) Fact(fact, Modifier.weight(1f)); if (pair.size == 1) Spacer(Modifier.weight(1f)) }
    } }
}

/** One step of the meadow: hardly lighter than the ground, with blades of grass for an upper edge, and dissolving into the ground further down. */
@Composable
private fun Ledge(seed: Int, dot: Int, palette: Palette, content: @Composable () -> Unit) = BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 14.dp)) {
    val columns = constraints.maxWidth / dot + 1
    val tone = faint(palette, STEP)
    fun picture(high: Int, there: (Int, Int) -> Boolean) = Bitmap.createBitmap(IntArray(columns * high) { if (there(it % columns, it / columns)) tone else 0 }, columns, high, Bitmap.Config.ARGB_8888).asImageBitmap()
    val grass = remember(columns, tone) {
        // Gentle ground, and on it tufts of thin blades, now and then a tall one.
        val chance = java.util.Random(seed * 7919L)
        val swell = seed * 1.7f
        val tops = IntArray(columns) { x -> (GRASS - 4 - 2.2f * kotlin.math.sin(x * 0.021f + swell) - 1.3f * kotlin.math.sin(x * 0.063f + swell * 2f)).toInt() }
        for (x in tops.indices) { val tuft = kotlin.math.sin(x * 0.11f + swell * 3f) > 0.1f; if (chance.nextFloat() < if (tuft) 0.45f else 0.14f) tops[x] -= 1 + chance.nextInt(if (tuft) 5 else 2) }
        picture(GRASS) { x, y -> y >= tops[x] }
    }
    val fade = remember(columns, tone) { picture(FADE) { x, y -> threshold(x, y) > (y + 1f) / (FADE + 1f) } }
    Canvas(Modifier.matchParentSize()) {
        fun strip(image: androidx.compose.ui.graphics.ImageBitmap, y: Int) = drawImage(image, dstOffset = IntOffset(0, y), dstSize = IntSize(image.width * dot, image.height * dot), filterQuality = FilterQuality.None)
        val end = (size.height.toInt() / dot - FADE) * dot
        strip(grass, 0)
        if (end > GRASS * dot) drawRect(Color(tone), Offset(0f, (GRASS * dot).toFloat()), Size(size.width, (end - GRASS * dot).toFloat()))
        strip(fade, maxOf(end, GRASS * dot))
    }
    val (over, under) = with(LocalDensity.current) { (GRASS * dot).toDp() + 8.dp to (FADE * dot / 2).toDp() }
    Column(Modifier.fillMaxWidth().padding(top = over, bottom = under)) { content() }
}

/** Rows of grass at the upper edge of a step, and rows in which it dissolves at the lower one. */
private const val GRASS = 14
private const val FADE = 16

/** Rows below the bank in which what is pushed up dissolves. */
private const val SHADE = 12

/** So much brighter is a step of the meadow. */
private const val STEP = 0.17f

/** The ground with a little of the next brighter colour. */
private fun faint(palette: Palette, part: Float): Int {
    fun mix(shift: Int) = ((palette.dark shr shift and 255) * (1 - part) + (palette.mid shr shift and 255) * part).toInt() shl shift
    return 0xFF shl 24 or mix(16) or mix(8) or mix(0)
}

/** Dotted lines at the given heights in scene pixels, for the eye to hold on to; the last one may be the ground on which bars stand. */
private fun DrawScope.lines(rows: List<Int>, ground: Int?, dot: Int, palette: Palette) {
    val colour = Color(faint(palette, LINE))
    val columns = size.width.toInt() / dot
    val points = rows.flatMap { y -> (0 until columns step 3).map { Offset((it + 0.5f) * dot, (y + 0.5f) * dot) } }
    drawPoints(points, PointMode.Points, colour, dot.toFloat())
    if (ground != null) drawRect(colour, Offset(0f, ground * dot.toFloat()), Size(columns * dot.toFloat(), dot.toFloat()))
}

/** A dotted line down the edge where the day begins; it is denser where a week begins. */
private fun DrawScope.fence(week: Boolean, dot: Int, palette: Palette) =
    drawPoints((0 until (size.height / dot).toInt() step if (week) 2 else 4).map { Offset(if (Tongue.leftward) size.width - dot / 2f else dot / 2f, (it + 0.5f) * dot) }, PointMode.Points, Color(faint(palette, if (week) LINE else LINE * 0.7f)), dot.toFloat())

/** How far the lines stand out from the ground. */
private const val LINE = 0.85f

/** Every fifth degree between the two. */
private fun fives(low: Float, high: Float): List<Float> = (kotlin.math.ceil(low / 5f).toInt()..kotlin.math.floor(high / 5f).toInt()).map { it * 5f }

private val SUN = listOf("..#####..", ".#######.", "#########", "#########")

/** The raster in which the lake is drawn. */
private val raster = intArrayOf(0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5)
private fun threshold(x: Int, y: Int) = (raster[(y and 3) * 4 + (x and 3)] + 0.5f) / 16f

/** A bar of scene pixels; [colour] is null where the meadow shows through. */
@Composable
private fun Bar(wide: Int, high: Int, dot: Int, key: Any, colour: (Int, Int) -> Int?) {
    val image = remember(wide, high, key) { Bitmap.createBitmap(IntArray(wide * high) { colour(it % wide, it / wide) ?: 0 }, wide, high, Bitmap.Config.ARGB_8888).asImageBitmap() }
    val (w, h) = with(LocalDensity.current) { (wide * dot).toDp() to (high * dot).toDp() }
    Canvas(Modifier.size(w, h)) { drawImage(image, dstSize = IntSize(wide * dot, high * dot), filterQuality = FilterQuality.None) }
}

@Composable
private fun Small(text: String, color: Color = Color.Unspecified, bold: Boolean = false, size: Float = 13.5f, plate: Color = Color.Transparent) =
    // No line runs through a number.
    Text(text, Modifier.background(plate), color = color, fontSize = size.sp, lineHeight = (size + 4).sp, fontWeight = if (bold) FontWeight.Bold else null, maxLines = 1, softWrap = false, textAlign = TextAlign.Center)

/** How much falls: it hangs from a line that all share, and below it stands the amount with its sign. */
@Composable
private fun Fall(part: Float, text: String, snow: Boolean, wide: Int, dot: Int, palette: Palette, bold: Boolean) = Column(horizontalAlignment = Alignment.CenterHorizontally) {
    val long = 2 + Math.round(part.coerceIn(0f, 1f) * (HANG - 2))
    Bar(wide, long, dot, palette) { _, y -> palette[if (y == long - 1) 2 else 1] }
    Row(Modifier.padding(top = 3.dp), Arrangement.spacedBy(3.dp), Alignment.CenterVertically) {
        Pixels(if (snow) Glyph.FLAKE else Glyph.DROP, pixel = 1.dp, tint = MaterialTheme.colorScheme.secondary)
        // "0.4 mm" is longer than "0,4 L".
        Small(text, bold = bold, size = if (text.length > (if (Tongue.leftward) 7 else 5) || "mm" in text) 10.5f else 12.5f)
    }
}

/** Longest bar of rain, in scene pixels. */
private const val HANG = 11

@Composable
private fun hanging(dot: Int): Dp = with(LocalDensity.current) { (HANG * dot).toDp() + 17.sp.toDp() + 5.dp }

/** A bar for every hour, as in the widget: bright by day, dark at night, hatched when it rains, and the rain hangs down below. */
@Composable
private fun Hours(hours: List<HourGlance>, chosen: Chosen, today: Boolean, zone: ZoneId, dot: Int, palette: Palette, side: Modifier, label: (Int) -> String, shown: (Float) -> Int, choose: (Instant) -> Unit) {
    if (hours.isEmpty()) return
    val density = LocalDensity.current
    val pitch: Dp = 50.dp * density.fontScale.coerceIn(1f, 2f)
    val wide = with(density) { (pitch.roundToPx() / dot) - 3 }
    val low = hours.minOf { it.value.temperature }
    val span = maxOf(hours.maxOf { it.value.temperature } - low, 8f)
    val falls = hours.any { it.value.wet }
    val quiet = MaterialTheme.colorScheme.secondary
    fun tall(celsius: Float) = 9 + Math.round((celsius - low) / span * 30f)
    // Only as much room as the tallest bar needs.
    val room = with(density) { (tall(hours.maxOf { it.value.temperature }) * dot).toDp() + 20.sp.toDp() }
    val first = hours.first().time
    val scroll = remember(first.atZone(ZoneId.of("UTC")).toLocalDate(), today) { ScrollState(0) }
    // At another day one begins to look in the morning, not at midnight.
    val start = with(density) { pitch.roundToPx() * 6 }
    LaunchedEffect(scroll) { if (!today) { snapshotFlow { scroll.maxValue }.collectLatest { if (it in 1 until Int.MAX_VALUE) { scroll.scrollTo(minOf(start, it)); return@collectLatest } } } }
    val warm = hours.maxOf { it.value.temperature }
    val head = with(density) { 20.sp.roundToPx() }
    val plate = Color(faint(palette, STEP))
    // The line from which the rain hangs, below suns and hours.
    val sky = with(density) { 24.sp.roundToPx() / dot } + 6
    Row(Modifier.fillMaxWidth().drawBehind { translate(top = head.toFloat()) { val base = tall(warm); lines(fives(low, warm).map { base - tall(it) }, base, dot, palette); if (falls) lines(emptyList(), base + sky, dot, palette) } }.horizontalScroll(scroll).then(side)) {
        hours.forEachIndexed { i, hour ->
            val current = today && i == 0
            val picked = if (chosen.at != null) chosen.at == hour.time else current && chosen.now
            val value = hour.value
            val rain = if (value.snow) value.fresh else value.litres
            val said = listOfNotNull(if (current) Word.NOW.told() else label(hour.clock), say(R.string.degrees, shown(value.temperature)), if (value.wet && rain >= 0.05f) (if (value.snow) say(R.string.said_snow, total(rain, true) + " " + Tongue.unit(true)) else say(R.string.said_rain, total(rain) + " " + Tongue.spoken(false))) else null).joinToString()
            Column(Modifier.width(pitch).clickable(remember { MutableInteractionSource() }, null, role = Role.Button) { choose(hour.time) }.clearAndSetSemantics { contentDescription = said; selected = picked }, horizontalAlignment = Alignment.CenterHorizontally) {
                Column(Modifier.height(room), Arrangement.Bottom, Alignment.CenterHorizontally) {
                    Small(signed(shown(value.temperature)), bold = picked, size = 14f, plate = plate)
                    val high = tall(value.temperature)
                    Bar(wide, high, dot, listOf(palette, picked, hour.night, value.wet)) { x, y ->
                        val f = (high - y) / 9f
                        when {
                            y == 0 -> palette[if (hour.night && !picked) 2 else 3]
                            value.wet && Math.floorMod(x + y, 4) >= 2 -> null
                            picked -> palette[if (f < 1f && threshold(x, y) > f) 2 else 3]
                            !value.wet && f < 0.8f && threshold(x, y) > f + 0.15f -> null
                            else -> palette[if (hour.night) 1 else 2]
                        }
                    }
                }
                // Half a sun on the ground where it rises or sets, as in the widget.
                Canvas(Modifier.fillMaxWidth().height(with(density) { (5 * dot).toDp() })) {
                    hour.sun?.let { if (Tongue.leftward) 1f - it else it }?.let { part ->
                        val from = ((size.width / dot * part).toInt() - 4).coerceIn(0, (size.width / dot).toInt() - 9)
                        SUN.forEachIndexed { y, row -> row.forEachIndexed { x, c -> if (c == '#') drawRect(Color(palette.glow), Offset((from + x) * dot.toFloat(), (y + 1) * dot.toFloat()), Size(dot.toFloat(), dot.toFloat())) } }
                    }
                }
                // At midnight the new day introduces itself.
                val newDay = today && i > 0 && hour.clock < hours[i - 1].clock
                Box(Modifier.height(with(density) { ((sky - 4) * dot).toDp() }), Alignment.TopCenter) { Small(if (current) Word.NOW.told() else if (newDay) hour.time.atZone(zone).toLocalDate().short() else label(hour.clock), if (picked || newDay) Color.Unspecified else quiet, picked || newDay, 12f) }
                if (falls) Box(Modifier.height(hanging(dot)), Alignment.TopCenter) { if (rain >= 0.05f) Fall(rain / 1.5f, Tongue.measured(total(rain, value.snow), value.snow), value.snow, wide, dot, palette, picked) }
            }
        }
    }
}

/** A week: from the lowest to the highest temperature of each day, all on one scale, and below a line what falls. */
@Composable
private fun Days(days: List<DayGlance>, chosen: LocalDate?, today: LocalDate, dot: Int, palette: Palette, side: Modifier, shown: (Float) -> Int, choose: (LocalDate) -> Unit) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val density = LocalDensity.current
    val roomy = maxWidth - 40.dp - with(density) { WindowInsets.safeDrawing.let { maxOf(it.getLeft(this, LayoutDirection.Ltr), it.getRight(this, LayoutDirection.Ltr)) }.toDp() } * 2
    val pitch = maxOf(roomy / 7, 46.dp * density.fontScale.coerceAtMost(2f))
    val wide = with(density) { minOf(pitch.roundToPx() / 2, 34.dp.roundToPx()) / dot }
    val top = days.maxOf { it.high }
    val low = days.minOf { it.low }
    val span = maxOf(top - low, 14f)
    fun row(celsius: Float) = Math.round((top - celsius) / span * 32f)
    val quiet = MaterialTheme.colorScheme.secondary
    val plate = Color(faint(palette, STEP))
    val firstDay = remember { weekBegins() }
    // Name and date, then the highest temperature, the bars, the lowest one, and the line for rain and snow.
    val names = with(density) { 18.sp.roundToPx() * 2 + 6.dp.roundToPx() }
    val head = names + with(density) { 18.sp.roundToPx() + 2.dp.roundToPx() }
    val field = with(density) { (maxOf(row(low), 4) * dot) + 18.sp.roundToPx() * 2 + 8.dp.roundToPx() } / dot * dot
    val falls = days.any { amount(it).isNotEmpty() }
    Row(Modifier.fillMaxWidth().drawBehind { translate(top = head.toFloat()) { lines(fives(low - 1f, top + 1f).map(::row).filter { it >= 0 }, null, dot, palette) }; if (falls) translate(top = (names + field).toFloat()) { lines(emptyList(), 0, dot, palette) } }.horizontalScroll(rememberScrollState()).then(side)) {
        days.forEachIndexed { i, day ->
            val picked = day.date == chosen
            val colour = if (picked) Color.Unspecified else quiet
            val said = listOfNotNull(if (day.date == today) say(R.string.today) else null, shaped("EEEEdMMMM", day.date), day.sky, say(R.string.said_range, shown(day.low), shown(day.high)), named(day).ifEmpty { null }).joinToString()
            Column(Modifier.width(pitch).drawBehind { if (i > 0) fence(day.date.dayOfWeek == firstDay, dot, palette) }.clickable(remember { MutableInteractionSource() }, null, role = Role.Button) { choose(day.date) }.clearAndSetSemantics { contentDescription = said; selected = picked }, horizontalAlignment = Alignment.CenterHorizontally) {
                Column(Modifier.height(with(density) { names.toDp() }), horizontalAlignment = Alignment.CenterHorizontally) {
                    Small(if (day.date == today) say(R.string.today_short) else day.date.short(), colour, picked)
                    Small("${day.date.dayOfMonth}", colour, picked, 12.5f)
                }
                Column(Modifier.height(with(density) { field.toDp() }), horizontalAlignment = Alignment.CenterHorizontally) {
                    val from = row(day.high)
                    val high = maxOf(row(day.low) - from, 2)
                    Spacer(Modifier.height(with(density) { (from * dot).toDp() } + 2.dp))
                    Small(signed(shown(day.high)), bold = picked, size = 14f, plate = plate)
                    // The further away, the paler: nobody knows yet.
                    val full = if (day.trend) 0.86f - i * 0.075f else 1f
                    Bar(wide, high, dot, listOf(palette, picked, day.wet, full)) { x, y ->
                        when {
                            day.trend && threshold(x, y) > full -> null
                            y == 0 && !day.trend -> palette[3]
                            day.wet && Math.floorMod(x + y, 4) >= 2 -> null
                            else -> palette[if (picked) 3 else 2]
                        }
                    }
                    Small(signed(shown(day.low)), colour, plate = plate)
                }
                if (falls) Box(Modifier.height(hanging(dot)), Alignment.TopCenter) { if (amount(day).isNotEmpty()) Fall((if (day.snowy) day.fresh else day.litres) / 10f, amount(day), day.snowy, wide, dot, palette, picked) }
            }
        }
    }
}

/** The other places, the way to the settings, and how old all this is. */
@Composable
private fun Foot(session: Session, widgets: List<Int>, forecast: Forecast?, failed: Boolean, loading: Boolean, side: Modifier, again: () -> Unit, change: (Int) -> Unit) = Column(side.fillMaxWidth().padding(top = 18.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
    val context = LocalContext.current.applicationContext
    val store = remember { Store(context) }
    val others = remember(widgets, session.id) { widgets.filter { it != session.id }.mapNotNull { id -> store.settings(id).let { s -> s.place?.let { Triple(id, s.title.ifBlank { it.name }, it) } } }.filter { it.third != session.settings.place }.distinctBy { it.third } }
    for ((id, name) in others) OutlinedButton({ change(id) }, Modifier.fillMaxWidth()) { Text(say(R.string.weather_in, name)) }
    if (failed && !loading) OutlinedButton(again, Modifier.fillMaxWidth()) { Text(say(R.string.try_again)) }
    if (forecast != null) {
        Text(say(if (failed) R.string.offline_as_of else R.string.as_of, dated(forecast.fetched, session.settings.preferences.look.clock)), Modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button) { context.visit(OPEN_METEO) }.padding(horizontal = 12.dp, vertical = 14.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary, textAlign = TextAlign.Center)
    }
}
