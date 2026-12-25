package app.seewetter

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.seewetter.scene.Tongue
import app.seewetter.scene.AmountInk
import app.seewetter.scene.Area
import app.seewetter.scene.Areas
import app.seewetter.scene.BarSize
import app.seewetter.scene.Clock
import app.seewetter.scene.Contrast
import app.seewetter.scene.DigitSize
import app.seewetter.scene.Feature
import app.seewetter.scene.FeltSpot
import app.seewetter.scene.Frequency
import app.seewetter.scene.HourBars
import app.seewetter.scene.Levels
import app.seewetter.scene.LivingPicture
import app.seewetter.scene.Look
import app.seewetter.scene.Mood
import app.seewetter.scene.NumberSize
import app.seewetter.scene.Outing
import app.seewetter.scene.Palette
import app.seewetter.scene.Period
import app.seewetter.scene.Preferences
import app.seewetter.scene.RainGap
import app.seewetter.scene.RainInfo
import app.seewetter.scene.RainTone
import app.seewetter.scene.Sign
import app.seewetter.scene.SignSpot
import app.seewetter.scene.Strip
import app.seewetter.scene.Weather
import app.seewetter.weather.OpenMeteo
import app.seewetter.weather.Place
import app.seewetter.weather.Source
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import android.app.LocaleManager
import app.seewetter.scene.RainUnit
import app.seewetter.scene.SnowUnit
import app.seewetter.scene.WindUnit
import android.app.LocaleConfig
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableFloatStateOf

// ---- Samples ---------------------------------------------------------------------------------------------------------

/** Which piece of a picture a sample shows: its upper left corner, given its height. */
private typealias Cut = (LivingPicture, Map<Area, Areas.Field>, Float) -> Pair<Float, Float>

/** The own widget once for every option, drawn one after the other while the page is already there. */
@Composable
fun <T> samples(session: Session, options: List<T>, width: Float, ratio: Float, example: Boolean = false, trial: (T) -> Painter.Trial? = { null }, cut: Cut, with: WidgetSettings.(T) -> WidgetSettings): Map<T, Sample> {
    val context = LocalContext.current.applicationContext
    val samples by produceState(emptyMap<T, Sample>(), session.settings, session.news) {
        // The large picture comes first.
        if (value.isNotEmpty()) delay(300)
        for (option in options) withContext(Dispatchers.Default) {
            val shot = shootOrNull(context, session.id, session.settings.with(option), session.forecast(), example, trial(option), still = true) ?: return@withContext null
            val view = shot.picture.view
            val wide = if (width <= 0f) view.width.toFloat() else minOf(width, view.width.toFloat())
            val high = wide / ratio
            if (width <= 0f) return@withContext Sample(shot.picture, shot.picture.bitmap(), view.left.toFloat(), view.top.toFloat(), view.width.toFloat(), view.height.toFloat())
            val (left, top) = cut(shot.picture, shot.areas, high)
            Sample(shot.picture, shot.picture.bitmap(), left.coerceIn(view.left.toFloat(), view.right + 1 - wide), if (high >= view.height) view.top - (high - view.height) / 2 else top.coerceIn(view.top.toFloat(), view.bottom + 1 - high), wide, high)
        }?.let { value = value + (option to it) }
    }
    return samples
}

private fun WidgetSettings.look(change: Look.() -> Look) = copy(preferences = preferences.copy(look = preferences.look.change()))

/** The strip from where it begins; what is too far to the right is moved back into the picture. */
private val stripCut: Cut = { picture, areas, high -> (if (Tongue.leftward) picture.view.right else picture.view.left).toFloat() to (areas[Area.STRIP]?.top?.minus(2f) ?: (picture.view.bottom + 1 - high)) }
private val houseCut: Cut = { picture, _, _ -> picture.view.right - 122f to 84f }

// ---- Common ----------------------------------------------------------------------------------------------------------

/** Two halves of a part that has much to offer. */
@Composable
private fun Halves(first: String, second: String, content: @Composable (Boolean) -> Unit) {
    var later by rememberSaveable { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).selectableGroup()) {
        for ((half, name) in listOf(false to first, true to second)) {
            val on = half == later
            val ink = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            Column(Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp).clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)).selectable(on, role = Role.Tab) { later = half }, Arrangement.Bottom, Alignment.CenterHorizontally) {
                Text(name, Modifier.padding(horizontal = 4.dp, vertical = 10.dp), color = ink, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
                Box(Modifier.fillMaxWidth().height(4.dp), contentAlignment = Alignment.BottomCenter) { Box(Modifier.fillMaxWidth().height(if (on) 4.dp else 1.dp).background(if (on) ink else MaterialTheme.colorScheme.outlineVariant)) }
            }
        }
    }
    content(later)
}

/** Back to how this part was delivered, offered only when it is different. */
@Composable
private fun Reset(session: Session, usual: WidgetSettings.() -> WidgetSettings) {
    if (session.settings.usual() != session.settings) Aside(say(R.string.reset_part), glyph = Glyph.UNDO) { session.change { it.usual() } }
}

private val fresh get() = usualSettings().preferences.look

// ---- Place and texts -------------------------------------------------------------------------------------------------

@Composable
fun PlacePanel(session: Session) = Halves(say(R.string.which_place), say(R.string.texts)) { texts -> if (texts) Texts(session) else Where(session) }

@Composable
private fun Where(session: Session) {
    val settings = session.settings
    val context = LocalContext.current
    val activity = LocalActivity.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) session.locate() else session.problem = if (activity != null && Locator.refusedForGood(activity)) REFUSED else say(R.string.only_fixed)
    }
    LaunchedEffect(session.news) { if (session.problem == REFUSED && Locator.allowed(context)) session.locate() }
    fun follow() = if (Locator.allowed(context)) session.locate() else Locator.ask(permission)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Pixels(if (settings.follow) Glyph.HERE else Glyph.PLACE, tint = MaterialTheme.colorScheme.primary)
        Column {
            Text(settings.place?.name ?: say(R.string.no_place_yet), style = MaterialTheme.typography.titleMedium)
            Hint(if (session.busy) session.waiting else if (settings.follow) say(R.string.last_known_place) else if (settings.place == null) say(R.string.search_below) else settings.place.region.ifBlank { say(R.string.fixed_place) })
        }
    }
    session.problem?.let { Problem(it) }
    Question(say(R.string.search_other), hint = if (settings.follow) say(R.string.stays_here) else null) { var query by rememberSaveable { mutableStateOf("") }; PlaceSearch(query, { query = it }) { place -> session.change(fetch = true) { it.copy(place = place, follow = false) } } }
    Toggle(say(R.string.follow_me), settings.follow, say(R.string.rough_is_enough)) { on -> if (on) follow() else session.change { it.copy(follow = false) } }
    if (settings.follow && session.news >= 0) {
        if (!Locator.allowed(context)) Notice(say(R.string.not_allowed_any_more), say(R.string.until_then, settings.place?.name ?: say(R.string.your_last_place)), say(R.string.allow_location)) { follow() }
        else if (!Locator.allowedInBackground(context)) Always(session)
    }
    Question(say(R.string.own_name), hint = say(R.string.own_name_hint)) {
        var title by rememberSaveable(session.id) { mutableStateOf(settings.title) }
        // What this field has stored itself. Anything else comes from outside, as when a change is taken back.
        var kept by rememberSaveable(session.id) { mutableStateOf(settings.title) }
        val focus = LocalFocusManager.current
        fun keep() { title.trim().let { name -> if (name != session.settings.title) { kept = name; session.change { it.copy(title = name) } } } }
        LaunchedEffect(settings.title) { if (settings.title != kept) { kept = settings.title; title = settings.title } }
        // Like everything else here it counts at once: after a short pause, or when the page is left.
        LaunchedEffect(title) { delay(700); keep() }
        DisposableEffect(session) { onDispose { keep() } }
        OutlinedTextField(
            title, { title = it.take(40) }, Modifier.fillMaxWidth(), placeholder = { Text(settings.place?.name ?: say(R.string.name)) }, singleLine = true, shape = RoundedCornerShape(16.dp),
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.Words, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { focus.clearFocus(); keep() }),
        )
    }
}

private val REFUSED get() = say(R.string.refused)

/** For launchers that do not take widgets from apps. */
@Composable
fun ByHand(missing: Boolean = false) = Notice(say(if (missing) R.string.not_added else R.string.by_hand), say(R.string.by_hand_how))

/** Tells why the widget could not be drawn. Nothing is sent: whoever wants to report it takes the lines along. */
@Composable
fun Failure(why: String) {
    val context = LocalContext.current
    var open by rememberSaveable(why) { mutableStateOf(true) }
    val report = remember(why) { "Seewetter ${context.packageManager.getPackageInfo(context.packageName, 0).versionName}, Android ${android.os.Build.VERSION.RELEASE} (${android.os.Build.VERSION.SDK_INT_FULL}), ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}\n$why" }
    if (open) AlertDialog({ open = false }, title = { Text(say(R.string.not_drawn)) }, text = { Text(say(R.string.not_drawn_how) + "\n\n" + report, Modifier.verticalScroll(rememberScrollState())) },
        dismissButton = { TextButton({ open = false }) { Text(say(R.string.close)) } },
        confirmButton = { TextButton({ context.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("Seewetter", report)); if (context.visit(ISSUES)) open = false }) { Text(say(R.string.copy_and_report)) } })
}

/** Says what is wrong and, where only the system can help, leads there. */
@Composable
fun Problem(text: String) {
    val context = LocalContext.current
    if (text == REFUSED) Notice(say(R.string.location_blocked), text, say(R.string.open_settings)) { context.openAppSettings() } else Notice(text, null)
}

const val OPEN_METEO = "https://open-meteo.com/"
private const val ISSUES = "https://github.com/BloodBullet69/Seewetter/issues/new/choose"
private const val PIXEL_WEATHER = "https://chatcn.dev/docs/components/pixel-weather"

/** Opens a page in the browser; false if there is none. */
fun android.content.Context.visit(page: String): Boolean = runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(page)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess

fun android.content.Context.openAppSettings() = startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))

/** The way to a place that keeps up with the phone. The system answers on a page of its own, so it says what to tap there. */
@Composable
private fun Always(session: Session) {
    val context = LocalContext.current
    val always = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> session.news++; if (granted) session.refresh() else if (Locator.unasked) context.openAppSettings() }
    Notice(say(R.string.on_the_road, session.settings.place?.name ?: say(R.string.your_last_place)), say(R.string.on_the_road_how, context.packageManager.backgroundPermissionOptionLabel), say(R.string.open_setting)) { Locator.ask(always, always = true) }
}

/** Searches while one types. Only what is typed here leaves the phone. */
@Composable
fun PlaceSearch(query: String, type: (String) -> Unit, atOnce: Boolean = false, choose: (Place) -> Unit) {
    var found by remember { mutableStateOf<List<Place>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var again by remember { mutableStateOf(0) }
    // The search knows towns by their names only.
    val digits = query.trim().let { it.isNotEmpty() && it.all(Char::isDigit) }
    val focus = LocalFocusManager.current
    val field = remember { FocusRequester() }
    if (atOnce) LaunchedEffect(Unit) { field.requestFocus() }
    LaunchedEffect(query, again) {
        found = null
        failed = false
        if (query.trim().length < 2 || digits) return@LaunchedEffect
        delay(400)
        // Without a network it keeps trying.
        while (found == null) {
            val answer = withContext(Dispatchers.IO) { runCatching { OpenMeteo(Web::get).search(query.trim(), java.util.Locale.getDefault().language) } }
            failed = answer.isFailure
            found = answer.getOrNull()
            if (failed) delay(4000)
        }
    }
    OutlinedTextField(
        query, { type(it.take(60)) }, Modifier.fillMaxWidth().focusRequester(field), placeholder = { Text(say(R.string.place_name)) }, singleLine = true, shape = RoundedCornerShape(16.dp), leadingIcon = { Pixels(Glyph.SEARCH) },
        trailingIcon = if (query.isEmpty()) null else { { Box(Modifier.size(48.dp).clip(RoundedCornerShape(24.dp)).clickable(role = Role.Button) { type("") }.semantics { contentDescription = say(R.string.clear_input) }, contentAlignment = Alignment.Center) { Pixels(Glyph.CLOSE, pixel = 1.5.dp) } } },
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.Words, imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { focus.clearFocus(); again++ }),
    )
    if (digits) Hint(say(R.string.no_postcodes))
    val aloud = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
    if (failed) Hint(say(R.string.search_needs_net), aloud)
    found?.let { places ->
        if (places.isEmpty()) Hint(say(R.string.nothing_found), aloud)
        else Column(aloud.semantics { contentDescription = if (places.size == 1) say(R.string.one_found) else say(R.string.some_found, places.size) }.clip(RoundedCornerShape(16.dp)), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            for (place in places) Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(role = Role.Button) { focus.clearFocus(); type(""); choose(place) }.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) { Column(Modifier.weight(1f)) { Text(place.name); if (place.region.isNotBlank()) Hint(place.region) }; Pixels(Glyph.GO) }
        }
    }
}

@Composable
private fun Texts(session: Session) {
    val settings = session.settings
    val look = settings.preferences.look
    @Composable
    fun Line(name: String, on: Boolean, size: app.seewetter.scene.TextSize, hint: String? = null, change: Look.(Boolean, app.seewetter.scene.TextSize) -> Look) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Toggle(name, on, hint) { session.look { change(it, size) } }
        if (on) Sizes(textSizes, size, name) { session.look { change(true, it) } }
    }
    Line(say(R.string.place), look.place, look.placeSize) { on, size -> copy(place = on, placeSize = size) }
    Line(say(R.string.weather_in_words), look.condition, look.conditionSize, say(R.string.weather_in_words_hint)) { on, size -> copy(condition = on, conditionSize = size) }
    Line(say(R.string.high_and_low), look.range, look.rangeSize) { on, size -> copy(range = on, rangeSize = size) }
    Question(say(R.string.lettering), hint = say(R.string.lettering_hint)) {
        Choice(listOf(Lettering.PLAIN to say(R.string.normal), Lettering.BOLD to say(R.string.bold), Lettering.SERIF to say(R.string.serif), Lettering.TYPEWRITER to say(R.string.typewriter)), settings.lettering, style = {
            when (it) { Lettering.PLAIN -> TextStyle.Default; Lettering.BOLD -> TextStyle(fontWeight = FontWeight.Bold); Lettering.SERIF -> TextStyle(fontFamily = FontFamily.Serif); Lettering.TYPEWRITER -> TextStyle(fontFamily = FontFamily.Monospace) }
        }) { chosen -> session.change { it.copy(lettering = chosen) } }
    }
    Reset(session) { copy(lettering = Lettering.PLAIN).look { copy(place = fresh.place, placeSize = fresh.placeSize, condition = fresh.condition, conditionSize = fresh.conditionSize, range = fresh.range, rangeSize = fresh.rangeSize) } }
}

// ---- Temperature -----------------------------------------------------------------------------------------------------

@Composable
fun NumberPanel(session: Session) {
    val settings = session.settings
    val look = settings.preferences.look
    val sizes = listOf(DigitSize.LARGE to say(R.string.large), DigitSize.SMALL to say(R.string.small), DigitSize.NONE to say(R.string.off))
    Question(say(R.string.size)) {
        Pictures(sizes, look.digits, samples(session, sizes.map { it.first }, 150f, 1.35f, cut = { p, _, _ -> p.view.right.toFloat() to p.view.top.toFloat() }) { size -> look { copy(digits = size, signs = SignSpot.NONE) } }, settings.lettering, 3, 1.35f) { session.look { copy(digits = it) } }
    }
    Question(say(R.string.unit)) { Choice(listOf(false to Tongue.whole("°C"), true to Tongue.whole("°F")), settings.fahrenheit) { on -> session.change { it.copy(fahrenheit = on) } } }
    Question(say(R.string.felt_temperature)) {
        Choice(listOf(null to say(R.string.off), FeltSpot.LEFT to say(R.string.left), FeltSpot.NUMBER to say(R.string.below_number)), if (settings.felt) look.feltSpot else null) { spot -> session.change(fetch = spot != null && !settings.felt) { it.copy(felt = spot != null).look { copy(feltSpot = spot ?: feltSpot) } } }
        if (settings.felt) Sizes(textSizes, look.feltSize, say(R.string.felt_temperature)) { session.look { copy(feltSize = it) } }
    }
    Reset(session) { copy(fahrenheit = usualSettings().fahrenheit, felt = false).look { copy(digits = fresh.digits, feltSpot = fresh.feltSpot, feltSize = fresh.feltSize) } }
}

// ---- Signs -----------------------------------------------------------------------------------------------------------

private class Kind(val signs: Set<Sign>, val name: String, val hint: String?, val glyph: Glyph)

private val kinds get() = listOf(
    Kind(setOf(Sign.RAIN), say(R.string.rain), say(R.string.rain_hint), Glyph.DROP), Kind(setOf(Sign.SNOW), say(R.string.snow), say(R.string.snow_hint), Glyph.FLAKE), Kind(setOf(Sign.WIND), say(R.string.wind), say(R.string.gusts_hint, Tongue.speed(40f, gusts = true)), Glyph.GUST),
    Kind(setOf(Sign.THUNDER), say(R.string.thunderstorm), null, Glyph.BOLT), Kind(setOf(Sign.UV), say(R.string.sunburn), say(R.string.uv_hint), Glyph.BURN), Kind(setOf(Sign.SUNRISE, Sign.SUNSET), say(R.string.sun_up_and_down), say(R.string.next_time), Glyph.SUNRISE),
)

@Composable
fun SignsPanel(session: Session, shot: Shot?) {
    val look = session.settings.preferences.look
    Question(say(R.string.spot), hint = when (look.signs) {
        SignSpot.NONE -> say(R.string.spot_none)
        SignSpot.AUTO -> say(R.string.spot_auto)
        SignSpot.MIDDLE -> say(R.string.spot_middle)
        SignSpot.LEFT -> say(R.string.spot_left)
        SignSpot.BOTTOM -> say(R.string.spot_bottom)
    }) { Choice(listOf(SignSpot.NONE to say(R.string.off), SignSpot.AUTO to say(R.string.auto), SignSpot.MIDDLE to say(R.string.middle), SignSpot.LEFT to say(R.string.left), SignSpot.BOTTOM to say(R.string.bottom)), look.signs) { session.look { copy(signs = it) } } }
    if (look.signs != SignSpot.NONE) {
        if (shot != null && look.signKinds.isNotEmpty() && Area.SIGNS !in shot.areas && shot.picture.view.flat) Hint(say(R.string.no_room_for_signs))
        Question(say(R.string.size)) { Sizes(textSizes, look.signSize, say(R.string.signs)) { session.look { copy(signSize = it) } } }
        Question(say(R.string.which_signs), hint = say(R.string.which_signs_hint)) {
            for (kind in kinds) Toggle(kind.name, look.signKinds.containsAll(kind.signs), kind.hint, kind.glyph) { on -> session.look { copy(signKinds = if (on) signKinds + kind.signs else signKinds - kind.signs) } }
        }
    }
    Reset(session) { look { copy(signs = fresh.signs, signSize = fresh.signSize, signKinds = fresh.signKinds) } }
}

// ---- Landscape -------------------------------------------------------------------------------------------------------

private val moodNames get() = listOf(
    Mood.DAWN to say(R.string.mood_dawn), Mood.VIOLET to say(R.string.mood_violet), Mood.TEAL to say(R.string.mood_teal), Mood.NOON to say(R.string.mood_noon), Mood.EVENING to say(R.string.mood_gold), Mood.SUNSET to say(R.string.mood_glow),
    Mood.DUSK to say(R.string.mood_dusk), Mood.NIGHT to say(R.string.mood_night), Mood.RAIN to say(R.string.rain), Mood.MOSS to say(R.string.mood_moss), Mood.SNOW to say(R.string.snow), Mood.FOG to say(R.string.fog),
)

private val groups get() = listOf(
    say(R.string.animals) to listOf(
        Feature.BIRDS to say(R.string.birds), Feature.DUCKS to say(R.string.ducks), Feature.HERON to say(R.string.heron), Feature.FISH to say(R.string.leaping_fish), Feature.DEER to say(R.string.deer), Feature.OWL to say(R.string.owl),
        Feature.CAT to say(R.string.white_cat), Feature.BATS to say(R.string.bats), Feature.BUTTERFLIES to say(R.string.butterflies), Feature.FIREFLIES to say(R.string.fireflies), Feature.GEESE to say(R.string.geese),
    ),
    say(R.string.sky) to listOf(
        Feature.BALLOON to say(R.string.balloon), Feature.AIRCRAFT to say(R.string.aircraft), Feature.SHOOTING_STARS to say(R.string.shooting_stars), Feature.CONSTELLATIONS to say(R.string.constellations), Feature.RAINBOW to say(R.string.rainbow),
    ),
    say(R.string.house_and_year) to listOf(
        Feature.SMOKE to say(R.string.smoke), Feature.WINDOW_LIGHTS to say(R.string.window_lights), Feature.LAUNDRY to say(R.string.laundry), Feature.SNOWMAN to say(R.string.snowman), Feature.SEASONS to say(R.string.seasons),
        Feature.ICE to say(R.string.lake_freezes), Feature.FESTIVE to say(R.string.festive), Feature.HOLIDAY_NAMES to say(R.string.holiday_names),
    ),
)

@Composable
fun ScenePanel(session: Session, touring: Boolean, meet: (List<Stop>) -> Unit) = Halves(say(R.string.colors), say(R.string.animals_and_more)) { life -> if (life) Life(session, touring, meet) else Colours(session) }

/** What it says below a detail that is being shown. */
val Feature.title: String
    get() = when (this) {
        Feature.OWL -> say(R.string.owl_where)
        Feature.AIRCRAFT -> say(R.string.plane)
        Feature.CONSTELLATIONS -> say(R.string.orion_long)
        Feature.FESTIVE -> say(R.string.christmas_tree)
        Feature.HOLIDAY_NAMES -> say(R.string.holiday_name)
        Feature.BUTTERFLIES -> say(R.string.butterfly)
        Feature.DEER -> say(R.string.stag)
        Feature.SEASONS -> say(R.string.autumn)
        else -> groups.flatMap { it.second }.first { it.first == this }.second
    }

/** In the line below a scene of the tour. */
val Feature.short: String
    get() = when (this) {
        Feature.BIRDS -> say(R.string.birds); Feature.DUCKS -> say(R.string.ducks); Feature.HERON -> say(R.string.heron); Feature.FISH -> say(R.string.short_fish); Feature.DEER -> say(R.string.stag); Feature.OWL -> say(R.string.short_owl)
        Feature.CAT -> say(R.string.short_cat); Feature.BATS -> say(R.string.bats); Feature.BUTTERFLIES -> say(R.string.butterfly); Feature.FIREFLIES -> say(R.string.fireflies); Feature.GEESE -> say(R.string.geese)
        Feature.BALLOON -> say(R.string.balloon); Feature.AIRCRAFT -> say(R.string.plane); Feature.SHOOTING_STARS -> say(R.string.short_star); Feature.CONSTELLATIONS -> say(R.string.orion); Feature.RAINBOW -> say(R.string.rainbow)
        Feature.SMOKE -> say(R.string.smoke); Feature.WINDOW_LIGHTS -> say(R.string.short_lights); Feature.LAUNDRY -> say(R.string.laundry); Feature.SNOWMAN -> say(R.string.snowman); Feature.SEASONS -> say(R.string.short_leaves)
        Feature.ICE -> say(R.string.short_ice); Feature.FESTIVE -> say(R.string.short_tree); Feature.HOLIDAY_NAMES -> say(R.string.holiday_name)
    }

val Outing.title: String
    get() = when (this) {
        Outing.SPRING_MORNING -> say(R.string.spring_morning); Outing.SUMMER_DAY -> say(R.string.summer_day); Outing.AFTER_RAIN -> say(R.string.after_rain); Outing.SUMMER_EVENING -> say(R.string.summer_evening); Outing.SUMMER_NIGHT -> say(R.string.summer_night)
        Outing.MISTY_MORNING -> say(R.string.misty_morning); Outing.AUTUMN_EVENING -> say(R.string.autumn_evening); Outing.WINTER_DAY -> say(R.string.winter_day); Outing.WINTER_NIGHT -> say(R.string.winter_night); Outing.CHRISTMAS -> say(R.string.christmas_eve)
    }

@Composable
private fun Colours(session: Session) {
    val settings = session.settings
    val look = settings.preferences.look
    Question(say(R.string.which_colors), hint = if (look.mood == Mood.AUTO) say(R.string.colors_hint) else null) {
        Choice(listOf(true to say(R.string.automatic), false to say(R.string.always_same)), look.mood == Mood.AUTO) { auto -> session.look { copy(mood = if (auto) Mood.AUTO else if (mood == Mood.AUTO) Mood.NOON else mood) } }
        if (look.mood != Mood.AUTO) {
            Hint(say(R.string.colors_lost))
            val plain = samples(session, listOf(Unit), 116f, 1.35f, cut = houseCut) { look { copy(mood = Mood.AUTO) } }[Unit]
            // The same picture twelve times in other colours.
            val all = remember(plain) { if (plain == null) emptyMap() else moodNames.associate { (mood, _) -> mood to plain.wearing(checkNotNull(mood.palette)) } }
            Pictures(moodNames, look.mood, all, settings.lettering, 3, 1.35f) { session.look { copy(mood = it) } }
        }
    }
    val contrasts = listOf(Contrast.SOFT to say(R.string.soft), Contrast.NORMAL to say(R.string.normal), Contrast.STRONG to say(R.string.strong))
    Question(say(R.string.contrast)) { Pictures(contrasts, look.contrast, samples(session, contrasts.map { it.first }, 116f, 1.35f, cut = houseCut) { look { copy(contrast = it) } }, settings.lettering, 3, 1.35f) { session.look { copy(contrast = it) } } }
    Toggle(say(R.string.picture_moves), settings.moving, say(R.string.picture_moves_hint)) { on -> session.change { it.copy(moving = on) } }
    Reset(session) { copy(moving = true).look { copy(mood = fresh.mood, contrast = fresh.contrast) } }
}

private fun Sample.wearing(palette: Palette): Sample {
    val other = LivingPicture(picture.view, palette, picture.base, emptyList(), emptyList(), picture.front, emptyList())
    return Sample(other, other.bitmap(), left, top, width, height)
}

@Composable
private fun Life(session: Session, touring: Boolean, meet: (List<Stop>) -> Unit) {
    val preferences = session.settings.preferences
    val all = Outing.entries.filter { it.features.any(preferences::shows) }.map { Stop.Scene(it) }
    // What there may be to see says more than any list; so the tour begins by itself, once.
    LaunchedEffect(session) { if (!session.toured) { session.toured = true; meet(all) } }
    if (all.isNotEmpty()) {
        Aside(if (touring) say(R.string.end_tour) else say(R.string.start_tour), glyph = if (touring) Glyph.CLOSE else Glyph.SCENE) { meet(if (touring) emptyList() else all) }
        if (touring) Hint(say(R.string.tour_ten).takeIf { all.size == 10 } ?: say(R.string.tour_some))
    }
    Question(say(R.string.how_often_animals), hint = say(R.string.how_often_animals_hint)) { Often(preferences.frequency) { session.preferences { copy(frequency = it) } } }
    for ((name, features) in groups) Question(name, hint = if (name == groups.first().first) say(R.string.switch_on_hint) else null) { Chips(features, preferences::shows) { feature, on -> session.preferences { copy(hidden = if (on) hidden - feature else hidden + feature) }; meet(if (on) listOf(Stop.Near(feature)) else emptyList()) } }
    Reset(session) { copy(preferences = Preferences(look = preferences.look)) }
}

/** From never to very often; the choice counts when the finger lets go. A tap ends before anything is composed again, so the end reads [at] itself. */
@Composable
private fun Often(chosen: Frequency, choose: (Frequency) -> Unit) {
    var at by remember(chosen) { mutableFloatStateOf(chosen.percent.toFloat()) }
    fun percent() = Math.round(at / 5f) * 5
    val percent = percent()
    val word = when { percent == 0 -> say(R.string.never); percent <= 30 -> say(R.string.rare); percent <= 50 -> say(R.string.normal); percent <= 75 -> say(R.string.often); else -> say(R.string.very_often) }
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { Text(word, style = MaterialTheme.typography.titleMedium); Text(inPercent(percent), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    val name = say(R.string.how_often_animals)
    Slider(at, { at = it }, Modifier.fillMaxWidth().semantics { contentDescription = name; stateDescription = "$word, ${inPercent(percent)}" }, valueRange = 0f..100f, onValueChangeFinished = { choose(Frequency(percent())) })
}

// ---- Strip -----------------------------------------------------------------------------------------------------------

@Composable
fun StripPanel(session: Session, shot: Shot?, toRain: () -> Unit) {
    val settings = session.settings
    val look = settings.preferences.look
    val view = shot?.picture?.view
    if (look.bars && view?.bars == false) Notice(say(R.string.too_small_strip), say(R.string.make_larger))
    val kinds = listOf(Strip.NONE to say(R.string.off), Strip.SIMPLE to say(R.string.only_bars), Strip.DETAILED to say(R.string.some_numbers), Strip.HOURLY to say(R.string.all_numbers))
    Question(say(R.string.kind_of_strip), hint = when (look.strip) {
        Strip.NONE -> say(R.string.strip_none)
        Strip.SIMPLE -> say(R.string.strip_simple)
        Strip.DETAILED -> say(R.string.strip_some)
        Strip.HOURLY -> say(R.string.strip_all)
    }) { Pictures(kinds, look.strip, samples(session, kinds.map { it.first }, 168f, 1.9f, cut = stripCut) { look { copy(strip = it, rainInfo = RainInfo.NONE) } }, settings.lettering) { session.look { copy(strip = it) } } }
    if (look.bars) {
        shot?.picture?.palette?.let { palette -> Question(say(R.string.how_to_read)) { Legend(look.numbers, look.ahead > 0, look.sunMarks, palette) } }
        if (look.numbers) Question(say(R.string.which_hours), hint = when (look.period) {
            Period.HALF -> say(R.string.hours_12_hint)
            Period.AHEAD -> if ((view?.width ?: 300) < 240) say(R.string.hours_narrow_hint) else say(R.string.hours_20_hint)
            Period.DAY -> say(R.string.hours_day_hint)
        }) { Choice(listOf(Period.HALF to say(R.string.hours_12), Period.AHEAD to say(R.string.hours_20), Period.DAY to say(R.string.whole_day)), look.period) { session.look { copy(period = it) } } }
        Question(say(R.string.bar_size)) { Choice(listOf(BarSize.SMALL to say(R.string.small), BarSize.MEDIUM to say(R.string.medium), BarSize.LARGE to say(R.string.large)), look.barSize) { session.look { copy(barSize = it) } } }
        if (look.numbers) Question(say(R.string.number_size)) { Sizes(NumberSize.entries, look.numberSize, say(R.string.temperatures)) { session.look { copy(numberSize = it) } } }
        Question(say(R.string.time)) { Choice(clocks(), look.clock) { session.look { copy(clock = it) } } }
        Toggle(say(R.string.sun_up_and_down), look.sunMarks, say(R.string.sun_marks_hint)) { session.look { copy(sunMarks = it) } }
        Aside(say(R.string.rain_below_hours), glyph = Glyph.RAIN, act = toRain)
    }
    Reset(session) { look { copy(strip = fresh.strip, period = fresh.period, barSize = fresh.barSize, numberSize = fresh.numberSize, clock = fresh.clock, sunMarks = fresh.sunMarks) } }
}

/** Explains the strip with pieces of itself. */
@Composable
private fun Legend(numbers: Boolean, ahead: Boolean, suns: Boolean, palette: Palette) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    if (ahead) Entry(HourBars.nowSample(), say(R.string.legend_now), palette)
    for ((left, right) in listOf(
        (HourBars.sample(true, 14) to say(R.string.legend_warm)) to (HourBars.sample(true, 5) to say(R.string.legend_cold)),
        (HourBars.sample(true) to if (numbers) say(R.string.legend_day) else say(R.string.legend_over)) to (HourBars.sample(false) to if (numbers) say(R.string.legend_night) else say(R.string.legend_coming)),
        (HourBars.sample(true, wet = true) to say(R.string.legend_rain)) to (HourBars.sample(true, wet = true, snow = true) to say(R.string.legend_snow)),
    )) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Entry(left.first, left.second, palette, Modifier.weight(1f)); Entry(right.first, right.second, palette, Modifier.weight(1f)) }
    if (suns) Entry(HourBars.sunSample(), say(R.string.legend_sun), palette)
}

@Composable
private fun Entry(piece: Levels, name: String, palette: Palette, modifier: Modifier = Modifier) = Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    val picture = remember(piece.data.contentHashCode(), palette) { Bitmap.createBitmap(IntArray(piece.data.size) { palette[piece.data[it].toInt()] }, piece.view.width, piece.view.height, Bitmap.Config.ARGB_8888).asImageBitmap() }
    Canvas(Modifier.size((piece.view.width * 2.5f).dp, (piece.view.height * 2.5f).dp).clip(RoundedCornerShape(8.dp))) { drawImage(picture, dstSize = IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.None) }
    Text(name, style = MaterialTheme.typography.bodyMedium)
}

// ---- Rain ------------------------------------------------------------------------------------------------------------

@Composable
fun RainPanel(session: Session, shot: Shot?, toStrip: () -> Unit) {
    val settings = session.settings
    val look = settings.preferences.look
    if (!look.bars) return Notice(say(R.string.needs_strip), say(R.string.needs_strip_why), say(R.string.strip_on)) { session.look { copy(strip = Strip.DETAILED, rainInfo = RainInfo.FULL) } }
    if (shot?.picture?.view?.bars == false) return Notice(say(R.string.too_small), say(R.string.make_larger))
    val kinds = listOf(RainInfo.NONE to say(R.string.off), RainInfo.LINE to say(R.string.line), RainInfo.BAND to say(R.string.band), RainInfo.FULL to say(R.string.graph))
    Question(say(R.string.below_hours), hint = when (look.rainInfo) {
        RainInfo.NONE -> say(R.string.rain_none_hint)
        RainInfo.LINE -> say(R.string.rain_line_hint)
        RainInfo.BAND -> say(R.string.rain_band_hint)
        RainInfo.FULL -> say(R.string.rain_graph_hint)
    }) {
        // The full picture comes first: where it has rain, that is where all of them look.
        val spot = remember(session.id) { floatArrayOf(Float.NaN) }
        Pictures(kinds, look.rainInfo, samples(session, kinds.map { it.first }.reversed(), 160f, 1.9f, true, cut = { p, areas, high ->
            areas[Area.RAIN]?.let { spot[0] = if (Tongue.leftward) it.right - 40f else it.left + 40f }
            (if (spot[0].isNaN()) p.view.left + 20f else spot[0] - 80f) to (areas[Area.STRIP]?.bottom ?: p.view.bottom.toFloat()) - high * 0.46f
        }) { look { copy(rainInfo = it) } }, settings.lettering, 2, 1.9f) { session.look { copy(rainInfo = it) } }
    }
    if (look.rainInfo != RainInfo.NONE) {
        Question(say(R.string.how_strong)) { Choice(listOf(RainTone.SOFT to say(R.string.delicate), RainTone.NORMAL to say(R.string.normal)), look.rainTone) { session.look { copy(rainTone = it) } } }
        Question(say(R.string.gap)) { Choice(listOf(RainGap.NARROW to say(R.string.narrow), RainGap.NORMAL to say(R.string.normal), RainGap.WIDE to say(R.string.wide)), look.rainGap) { session.look { copy(rainGap = it) } } }
        Question(say(R.string.amount_size)) { Sizes(textSizes, look.amountSize, say(R.string.amount)) { session.look { copy(amountSize = it) } } }
        Question(say(R.string.amount_color), hint = say(R.string.amount_hint)) { Choice(listOf(AmountInk.GLOW to say(R.string.bright), AmountInk.WHITE to say(R.string.white), AmountInk.CALM to say(R.string.muted)), look.amountInk) { session.look { copy(amountInk = it) } } }
    }
    Aside(say(R.string.to_strip), glyph = Glyph.STRIP, act = toStrip)
    Reset(session) { look { copy(rainInfo = fresh.rainInfo, rainTone = fresh.rainTone, rainGap = fresh.rainGap, amountSize = fresh.amountSize, amountInk = fresh.amountInk) } }
}

// ---- Looks -----------------------------------------------------------------------------------------------------------

/** How much the widget tells. Sizes, colours and lettering stay as they are. */
enum class Amount(private val name1: Int, private val name2: Int, val dress: Look.() -> Look) {
    CALM(R.string.calm, R.string.calm_told, { copy(digits = DigitSize.LARGE, place = true, condition = true, range = false, strip = Strip.NONE, signs = SignSpot.NONE, rainInfo = RainInfo.NONE, sunMarks = false) }),
    MIDDLE(R.string.medium, R.string.medium_told, { copy(digits = DigitSize.LARGE, place = true, condition = true, range = false, strip = Strip.SIMPLE, signs = SignSpot.AUTO, rainInfo = RainInfo.NONE, sunMarks = false) }),
    ALL(R.string.everything, R.string.everything_told, { copy(digits = DigitSize.SMALL, place = true, condition = true, range = true, strip = Strip.DETAILED, period = Period.AHEAD, signs = SignSpot.AUTO, signKinds = signKinds + Sign.usual, rainInfo = RainInfo.FULL, sunMarks = true) });

    val title: String get() = say(name1)
    val told: String get() = say(name2)
}

@Composable
fun Amounts(session: Session) {
    val settings = session.settings
    val view = remember(session.id) { mutableStateOf(1f) }
    val pictures = samples(session, Amount.entries, 0f, view.value, true, cut = { p, _, _ -> view.value = p.view.width / p.view.height.toFloat(); p.view.left.toFloat() to p.view.top.toFloat() }) { look(it.dress) }
    Pictures(Amount.entries.map { it to it.title }, Amount.entries.firstOrNull { it.dress(settings.preferences.look) == settings.preferences.look }, pictures, settings.lettering, 3, view.value) { session.look(it.dress) }
}

/** The same three, larger and with words, for whoever sees them for the first time. */
@Composable
fun AmountCards(session: Session) {
    val settings = session.settings
    val shape = remember(session.id) { mutableStateOf(0.9f) }
    val pictures = samples(session, Amount.entries, 0f, shape.value, true, cut = { p, _, _ -> shape.value = p.view.width / p.view.height.toFloat(); p.view.left.toFloat() to p.view.top.toFloat() }) { look(it.dress) }
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (amount in Amount.entries) {
            val on = amount.dress(settings.preferences.look) == settings.preferences.look
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).border(if (on) 3.dp else 0.dp, if (on) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(20.dp))
                    .selectable(on, role = Role.RadioButton) { session.look(amount.dress) }.padding(10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Whatever its shape, a picture takes the same room.
                Canvas(Modifier.size(132.dp, (132 / shape.value).coerceIn(80f, 176f).dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainer)) {
                    pictures[amount]?.let { it -> minOf(size.width / it.picture.view.width, size.height / it.picture.view.height).let { scale -> widget(it.picture, it.bitmap, settings.lettering, scale, (size.width - it.picture.view.width * scale) / 2, (size.height - it.picture.view.height * scale) / 2, 12f) } }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { Text(amount.title, style = MaterialTheme.typography.titleLarge); if (on) Pixels(Glyph.CHECK, tint = MaterialTheme.colorScheme.primary) }
                    Hint(amount.told)
                }
            }
        }
    }
}

@Composable
fun LooksPanel(session: Session, shot: Shot?) = Question(say(R.string.how_much), hint = (if (shot?.invented == true) say(R.string.rain_is_example) + " " else "") + (Amount.entries.firstOrNull { it.dress(session.settings.preferences.look) == session.settings.preferences.look }?.told?.plus(". " + say(R.string.rest_stays)) ?: say(R.string.own_mix))) { Amounts(session) }

// ---- Trying out ------------------------------------------------------------------------------------------------------

private val skies get() = listOf(null to say(R.string.real), Weather.Clear.copy(clouds = 0f) to say(R.string.clear), Weather.Partly to say(R.string.cloudy), Weather.Overcast to say(R.string.overcast), Weather.Rain to say(R.string.rain), Weather.Thunder to say(R.string.thunderstorm), Weather.Snow to say(R.string.snow), Weather.Fog to say(R.string.fog))

@Composable
fun TryPanel(session: Session, shot: Shot?, trial: Painter.Trial?, change: (Painter.Trial?) -> Unit, hurry: (Boolean) -> Unit) {
    val now = remember { LocalTime.now().let { it.hour + it.minute / 60f } }
    val hour = trial?.hour ?: now
    val clock = session.settings.preferences.look.clock.exact(LocalTime.of(hour.toInt(), (hour % 1f * 4).toInt() * 15))
    var playing by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { playing = false; hurry(false) }
    LaunchedEffect(playing) {
        if (!playing) return@LaunchedEffect
        hurry(true)
        val from = hour
        val weather = trial?.weather
        for (step in 0..240) { if (!playing) break; change(Painter.Trial((from + step * 0.1f) % 24f, weather)); delay(60) }
        playing = false
        hurry(false)
    }
    Question(say(R.string.time_of_day)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Slider(hour, { playing = false; hurry(true); change(Painter.Trial(it, trial?.weather)) }, Modifier.weight(1f).semantics { contentDescription = say(R.string.time_of_day); stateDescription = clock }, valueRange = 0f..23.9f, onValueChangeFinished = { hurry(false) })
            Text(clock, Modifier.heightIn(min = 24.dp), style = MaterialTheme.typography.titleMedium)
        }
        Aside(if (playing) say(R.string.stop) else say(R.string.play_day), glyph = Glyph.TRY) { if (playing) { playing = false; hurry(false) } else playing = true }
    }
    if (session.settings.place != null) Question(say(R.string.weather)) {
        val seen = samples(session, skies.map { it.first }, 92f, 1.15f, trial = { sky -> sky?.let { Painter.Trial(12.5f, it, flash = it.thunder > 0f) } }, cut = { p, _, _ -> p.view.right - 124f to 62f }) { look { copy(digits = DigitSize.NONE, signs = SignSpot.NONE) } }
        Pictures(skies, trial?.weather, seen, session.settings.lettering, 4, 1.15f) { playing = false; hurry(false); change(Painter.Trial(trial?.hour, it)) }
    }
    Hint(say(R.string.only_looking))
    if (trial != null) Aside(say(R.string.back_to_now), glyph = Glyph.UNDO) { playing = false; hurry(false); change(null) }
}

// ---- Everything else -------------------------------------------------------------------------------------------------

@Composable
fun MorePanel(session: Session, widgets: List<Int>, missing: Boolean, add: () -> Boolean, guide: () -> Unit) {
    val context = LocalContext.current
    val settings = session.settings
    if (settings.follow && session.news >= 0 && !Locator.allowedInBackground(context) && Locator.allowed(context)) Always(session)
    Toggle(say(R.string.tap_opens), settings.opensOnTap, if (settings.opensOnTap) null else say(R.string.tap_opens_hint)) { on -> session.change { it.copy(opensOnTap = on) } }
    Question(say(R.string.weather_data)) {
        val fetched by produceState<Instant?>(null, session.news, settings.place) { value = withContext(Dispatchers.IO) { session.forecast()?.fetched } }
        Text(if (session.busy) say(R.string.being_fetched) else fetched?.let { say(R.string.last_fetched, dated(it, settings.preferences.look.clock)) } ?: say(R.string.no_data_yet), style = MaterialTheme.typography.bodyLarge)
        session.problem?.let { Problem(it) }
        if (settings.place != null || settings.follow) Aside(say(R.string.update_now)) { if (!session.busy) session.refresh(force = true) }
        Hint(say(R.string.if_stuck) + " " + if (android.os.Build.MANUFACTURER.equals("samsung", true)) say(R.string.stuck_samsung) else say(R.string.stuck_other))
    }
    Question(say(R.string.language), hint = say(R.string.language_hint)) {
        Languages(context.getSystemService(LocaleManager::class.java).applicationLocales.let { if (it.isEmpty) null else it[0].language }) { session.speak(it) }
    }
    Question(say(R.string.units), hint = say(R.string.for_all_widgets)) {
        val seen = remember(session.news, settings.fahrenheit) { Triple(Tongue.rain, Tongue.snow, Tongue.wind) }
        Text(say(R.string.temperature), style = MaterialTheme.typography.bodyMedium)
        Choice(listOf(false to Tongue.whole("°C"), true to Tongue.whole("°F")), settings.fahrenheit) { warm -> session.measure { for (one in LakeWidget.ids(context)) change(one) { it.copy(fahrenheit = warm) } } }
        Text(say(R.string.rain), style = MaterialTheme.typography.bodyMedium)
        Choice(listOf(RainUnit.LITRES to say(R.string.unit_litres), RainUnit.MILLIMETRES to "mm", RainUnit.INCHES to say(R.string.unit_inches)), seen.first) { session.measure { rain = it } }
        Text(say(R.string.snow), style = MaterialTheme.typography.bodyMedium)
        Choice(listOf(SnowUnit.CENTIMETRES to "cm", SnowUnit.INCHES to say(R.string.unit_inches)), seen.second) { session.measure { snow = it } }
        Text(say(R.string.wind), style = MaterialTheme.typography.bodyMedium)
        Choice(listOf(WindUnit.KMH to "km/h", WindUnit.MS to "m/s", WindUnit.MPH to "mph"), seen.third) { session.measure { wind = it } }
        Hint(say(R.string.litre_hint))
    }
    Question(say(R.string.who_predicts), hint = say(R.string.for_all_widgets)) {
        Voices(session.source) { session.ask(it) }
    }
    Question(say(R.string.how_often_fetched), hint = say(R.string.how_often_fetched_hint) + if (settings.follow) " " + say(R.string.also_looks_for_you) else "") {
        Choice(listOf(Rhythm.HALF_HOUR to say(R.string.minutes_30), Rhythm.HOUR to say(R.string.hour_1), Rhythm.THREE_HOURS to say(R.string.hours_3), Rhythm.SIX_HOURS to say(R.string.hours_6)), session.rhythm) { session.fetchEvery(it) }
    }
    Question(say(R.string.widgets)) {
        var unable by remember { mutableStateOf(false) }
        Aside(say(R.string.add_widget)) { unable = !add() }
        if (unable || missing) ByHand(missing)
        if (widgets.size > 1) {
            var shared by remember(settings) { mutableStateOf(false) }
            var asking by remember { mutableStateOf(false) }
            Aside(if (shared) say(R.string.shared_done) else say(R.string.share_look), glyph = if (shared) Glyph.CHECK else null) { if (!shared) asking = true }
            // The one thing here that cannot be undone.
            if (asking) AlertDialog({ asking = false }, title = { Text(say(R.string.share_ask)) }, text = { Text(say(R.string.share_explain)) }, dismissButton = { TextButton({ asking = false }) { Text(say(R.string.cancel)) } }, confirmButton = { TextButton({ asking = false; session.share(widgets - session.id); shared = true }) { Text(say(R.string.apply)) } })
        }
        Aside(say(R.string.setup_again), act = guide)
        if (settings.usual() != settings) Aside(say(R.string.reset_look), glyph = Glyph.UNDO) { session.change { it.usual() } }
    }
    // Android takes permissions away from apps that are not opened for months, and a widget is mostly just looked at.
    if (settings.follow && session.news >= 0 && Locator.allowedInBackground(context) && !context.packageManager.isAutoRevokeWhitelisted) Notice(say(R.string.keep_allowed), say(R.string.keep_allowed_how), say(R.string.open_settings)) { context.openAppSettings() }
    Aside(say(R.string.data_by)) { context.visit(OPEN_METEO) }
    Aside(say(R.string.design_by)) { context.visit(PIXEL_WEATHER) }
    Hint(say(R.string.about, remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.orEmpty()))
}

/** Every language for which there is a file of texts; each calls itself by its own name. */
@Composable
private fun Languages(chosen: String?, choose: (String?) -> Unit) {
    val context = LocalContext.current
    val all = remember { LocaleConfig(context).supportedLocales?.let { all -> List(all.size()) { all[it] } }.orEmpty().distinctBy { it.language }.map { it.language to it.getDisplayLanguage(it).replaceFirstChar { c -> c.titlecase(it) } }.sortedBy { it.second } }
    val options = listOf(null to say(R.string.as_phone)) + all
    var open by remember { mutableStateOf(false) }
    Aside(options.firstOrNull { it.first == chosen }?.second ?: options.first().second) { open = true }
    if (open) AlertDialog({ open = false }, title = { Text(say(R.string.language)) }, confirmButton = {}, dismissButton = { TextButton({ open = false }) { Text(say(R.string.cancel)) } }, text = {
        val scroll = rememberScrollState()
        Column(Modifier.scrollbar(scroll).verticalScroll(scroll).selectableGroup()) {
            for ((language, name) in options) Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).selectable(language == chosen, role = Role.RadioButton) { open = false; if (language != chosen) choose(language) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Pixels(Glyph.CHECK, tint = if (language == chosen) MaterialTheme.colorScheme.primary else Color.Transparent)
                Text(name, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            }
        }
    })
}

/** The weather services, one below the other, each with a line about it. */
@Composable
private fun Voices(chosen: Source, choose: (Source) -> Unit) = Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).selectableGroup(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
    for ((source, name, about) in listOf(
        Triple(Source.AUTO, say(R.string.automatic), say(R.string.source_auto)),
        Triple(Source.DWD, say(R.string.dwd), say(R.string.dwd_about)),
        Triple(Source.ECMWF, say(R.string.ecmwf), say(R.string.ecmwf_about)),
        Triple(Source.MET_OFFICE, say(R.string.met_office), say(R.string.met_office_about)),
        Triple(Source.TOGETHER, say(R.string.all_three), say(R.string.all_three_about)),
    )) {
        val on = source == chosen
        Row(
            Modifier.fillMaxWidth().heightIn(min = 60.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh).selectable(on, role = Role.RadioButton) { choose(source) }.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) { Text(name, style = MaterialTheme.typography.bodyLarge, fontWeight = if (on) FontWeight.SemiBold else null, color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface); Hint(about) }
            Pixels(Glyph.CHECK, tint = if (on) MaterialTheme.colorScheme.primary else Color.Transparent)
        }
    }
}

private fun WidgetSettings.usual() = usualSettings().copy(place = place, follow = follow, title = title)
