package app.seewetter.scene

import app.seewetter.scene.SceneRenderer.respected
import app.seewetter.scene.Wildlife.Moment
import app.seewetter.scene.Wildlife.Visitor
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.abs

/**
 * A moment at the lake in which one detail can really be seen; the living picture is to be played from [tick] of the
 * hour on. The [spot] is where to look, for some of them are small.
 */
class Encounter(val scene: SceneState, val tick: Int, val spot: Areas.Field? = null, val met: List<Feature> = emptyList())

/** The stops of the tour: hours of the year at which several details can be met together. In all they show every one of them. */
enum class Outing(val features: List<Feature>) {
    SPRING_MORNING(listOf(Feature.BALLOON, Feature.BIRDS, Feature.DUCKS)),
    SUMMER_DAY(listOf(Feature.BUTTERFLIES, Feature.LAUNDRY, Feature.CAT)),
    AFTER_RAIN(listOf(Feature.RAINBOW, Feature.DUCKS)),
    SUMMER_EVENING(listOf(Feature.HERON, Feature.FISH, Feature.AIRCRAFT)),
    SUMMER_NIGHT(listOf(Feature.BATS, Feature.FIREFLIES, Feature.SHOOTING_STARS)),
    MISTY_MORNING(listOf(Feature.DEER)),
    AUTUMN_EVENING(listOf(Feature.GEESE, Feature.SEASONS, Feature.WINDOW_LIGHTS)),
    WINTER_DAY(listOf(Feature.SNOWMAN, Feature.ICE, Feature.SMOKE)),
    WINTER_NIGHT(listOf(Feature.CONSTELLATIONS, Feature.OWL, Feature.WINDOW_LIGHTS)),
    CHRISTMAS(listOf(Feature.FESTIVE, Feature.HOLIDAY_NAMES)),
}

/** How the lake looks on the tour: wide and near, and nothing is written but what there is to see. */
object Tour {
    val view = View.fitting(276, 230, 1, bars = false)

    /** Only the colours are those of the [own] widget. */
    fun look(own: Look) = own.copy(digits = DigitSize.NONE, range = false, place = true, condition = true, placeSize = TextSize.NORMAL, conditionSize = TextSize.NORMAL, strip = Strip.NONE, signs = SignSpot.NONE)

    /** The card for a stop: its [title], and below it [sights]. */
    fun card(met: Encounter, title: String, sights: String, measure: (String, Float) -> Float) =
        Card(met.scene, title, sights, temperature = null, hours = List(24) { HourValue(0f, false) }, selected = met.scene.hour.toInt(), measure = measure)
}

/**
 * Whoever switches a detail on wants to see it now, not in October. Nothing is staged for that: out of days and minutes
 * that suit the detail, the first is taken at which the lake shows it by its own rules, in good view and clear of the
 * writing. The calendar here is fixed, so the same wish always leads to the same moment.
 */
object Encounters {
    /** Null when there is nothing to show in the picture. */
    fun with(feature: Feature, look: Look, view: View): Encounter? {
        if (feature == Feature.HOLIDAY_NAMES) return christmasEve(look)
        val enough = pixels(feature)
        var best: Encounter? = null
        var most = 0
        for (scene in scenes(feature).map { it.only(feature, look) }.filter { there(feature, it) }.take(CHOICES)) {
            val sight = Sight(feature, scene, view)
            for (tick in ticks(feature, scene)) {
                val seen = sight.seen(tick, most)
                if (seen > most) { most = seen; best = Encounter(scene, tick) }
                if (seen >= enough) return best?.let { Encounter(it.scene, it.tick, sight.spot(it.tick)) }
            }
        }
        return best?.takeIf { most * 3 >= enough }?.let { Encounter(it.scene, it.tick, Sight(feature, it.scene, view).spot(it.tick)) }
    }

    /** The moment of this [outing] at which most of the [wanted] details can be seen, or null when there is nothing to see. */
    fun on(outing: Outing, wanted: (Feature) -> Boolean, look: Look, view: View): Encounter? {
        val features = outing.features.filter(wanted)
        var best: Encounter? = null
        for (scene in scenes(outing).map { it.copy(preferences = Preferences(Frequency.ALWAYS, Feature.entries.filter { f -> f !in features && !(f in GROUNDWORK && wanted(f)) }.toSet(), look)) }.take(CHOICES)) {
            val sights = features.filter { it != Feature.HOLIDAY_NAMES }.associateWith { Sight(it, scene, view) }
            for (tick in ticks(outing, scene)) {
                val met = features.filter { f -> if (f == Feature.HOLIDAY_NAMES) look.condition && Condition.text(scene) != Condition.weather(scene) else (pixels(f) / 3).let { least -> sights.getValue(f).seen(tick, least - 1) >= least } }
                if (met.size > (best?.met?.size ?: 0)) best = Encounter(scene, tick, met = met)
                if (met.size == features.size) return best
            }
        }
        return best
    }

    private fun scenes(outing: Outing): Sequence<SceneState> = when (outing) {
        Outing.SPRING_MORNING -> day(5, 9, 7.45f, 5.6f, 20.9f, 11f, wind = -0.12f).around(3, 30, 6)
        Outing.SUMMER_DAY -> day(7, 4, 14.5f, 5.3f, 21.4f, 24f, wind = -0.4f).around(21)
        Outing.AFTER_RAIN -> day(7, 8, 18.9f, 5.3f, 21.4f, 16f, weather = Weather.Shower).around(4)
        Outing.SUMMER_EVENING -> day(6, 27, 20.8f, 5.1f, 21.5f, 19f, wind = -0.1f).around(8)
        Outing.SUMMER_NIGHT -> day(7, 10, 22.3f, 5.3f, 21.3f, 18f, wind = -0.05f).around(8)
        Outing.MISTY_MORNING -> day(10, 12, 8.3f, 7.6f, 18.6f, 4f, wind = -0.1f, weather = Weather.Fog).around(6)
        Outing.AUTUMN_EVENING -> day(10, 16, 18.55f, 7.7f, 18.4f, 6f, wind = -0.2f).around(8)
        Outing.WINTER_DAY -> day(1, 16, 11.5f, 8.1f, 16.8f, -9f, wind = -0.1f, snow = 0.9f, year = 2027).copy(ice = 1f).around(8)
        Outing.WINTER_NIGHT -> day(2, 4, 21.2f, 7.7f, 17.2f, 1f, wind = -0.05f, snow = 0.7f, year = 2027).around(8)
        Outing.CHRISTMAS -> day(12, 24, 17.25f, 8.2f, 16.3f, -1f, wind = -0.05f, weather = Weather.Partly, snow = 0.9f).around(1)
    }

    /** Short moments give the beat; two of them have to come close together. */
    private fun ticks(outing: Outing, scene: SceneState): List<Int> {
        val wild = Wildlife(scene)
        fun starts(moment: Moment) = wild.starts(moment, scene.now + LEAD, Loop.TICKS_PER_HOUR - moment.length).map { it.first }
        fun during(moment: Moment, ticks: List<Int>) = starts(moment).let { all -> ticks.sortedByDescending { t -> all.any { t - it in 30..moment.length - SHOWN } } }
        return when (outing) {
            Outing.SUMMER_EVENING -> during(Moment.PLANE, starts(Moment.FISH).map { it - LEAD }).take(3)
            Outing.SUMMER_NIGHT -> starts(Moment.SHOOTING_STAR).take(3).map { it - LEAD }
            Outing.AUTUMN_EVENING -> starts(Moment.GEESE).take(2).flatMap { start -> listOf(60, 120, 180).map { start + it } }
            Outing.WINTER_NIGHT -> starts(Moment.OWL).take(3).map { it - LEAD }
            Outing.SPRING_MORNING -> List(PLACES) { scene.now + it * Details.BIRDS_PERIOD / PLACES }
            Outing.SUMMER_DAY -> List(PLACES) { scene.now + it * Details.BUTTERFLY_PERIOD / PLACES }
            else -> listOf(scene.now)
        }.ifEmpty { listOf(scene.now) }
    }

    /** Scenes looked at more closely before the best one so far has to do. */
    private const val CHOICES = 8

    /** Ticks before a short moment begins: time to look up, but still within the first second. */
    private const val LEAD = 3

    /** Points of a circling flight that are looked at. */
    private const val PLACES = 6

    /** Length of the preview in ticks. */
    private const val SHOWN = 36

    /** What belongs to season and house and would be missed if it were gone. */
    private val GROUNDWORK = setOf(Feature.SEASONS, Feature.ICE, Feature.WINDOW_LIGHTS)

    private fun SceneState.only(feature: Feature, look: Look) = copy(preferences = Preferences(Frequency.NORMAL, Feature.entries.toSet() - GROUNDWORK - feature, look))

    /** So many pixels that stand out are a good view of a detail; a third of them is the least that is worth showing. */
    private fun pixels(feature: Feature) = when (feature) {
        Feature.OWL -> 2
        Feature.BUTTERFLIES -> 8
        Feature.BATS, Feature.CAT -> 12
        Feature.SHOOTING_STARS -> 20
        Feature.FISH -> 38
        Feature.FIREFLIES, Feature.LAUNDRY, Feature.CONSTELLATIONS, Feature.FESTIVE -> 24
        Feature.AIRCRAFT -> 27
        Feature.BIRDS -> 32
        Feature.WINDOW_LIGHTS, Feature.HERON -> 45
        Feature.SNOWMAN, Feature.GEESE, Feature.DUCKS -> 60
        Feature.DEER, Feature.BALLOON -> 90
        Feature.SMOKE -> 130
        Feature.RAINBOW, Feature.SEASONS -> 900
        Feature.ICE -> 3000
        Feature.HOLIDAY_NAMES -> 0
    }

    // ---- When it may happen ----------------------------------------------------------------------------------------

    private fun day(month: Int, day: Int, hour: Float, sunrise: Float, sunset: Float, temperature: Float, wind: Float = -0.15f, weather: Weather = Weather.Clear, snow: Float = 0f, year: Int = 2026) =
        SceneState(hour, sunrise, sunset, weather, temperature = temperature, wind = wind, date = LocalDate.of(year, month, day), snowCover = snow, ice = 0f)

    /** This scene and the ones up to [minutes] later, on [days] days in a row, each with the moon it really has. */
    private fun SceneState.around(days: Int, minutes: Int = 1, step: Int = 3): Sequence<SceneState> = (0 until days).asSequence().flatMap { d ->
        val then = date.plusDays(d.toLong())
        val moon = Almanac.moonPhase(then.atStartOfDay().toEpochSecond(ZoneOffset.UTC) + (hour * 3600).toLong())
        (0 until minutes step step).asSequence().map { copy(date = then, hour = hour + it / 60f, moonPhase = moon) }
    }

    /** Cool days are preferred where they are as likely: one figure leaves more of the sky than two. */
    private fun scenes(feature: Feature): Sequence<SceneState> = when (feature) {
        Feature.BIRDS -> day(4, 22, 9.4f, 6.2f, 20.4f, 9f).around(10, 30, 10)
        Feature.DUCKS -> day(5, 6, 8.9f, 5.7f, 20.8f, 9f, wind = -0.1f).around(15, 50, 2)
        Feature.HERON -> day(9, 12, 18.4f, 6.8f, 19.6f, 9f, wind = -0.1f).around(20, 40, 6)
        Feature.FISH -> day(7, 1, 20.7f, 5.2f, 21.4f, 19f, wind = -0.1f).around(6)
        Feature.DEER -> day(10, 12, 8.3f, 7.6f, 18.6f, 4f, wind = -0.1f, weather = Weather.Fog).around(10, 30, 6) + day(10, 12, 8.3f, 7.6f, 18.6f, 6f, wind = -0.1f).around(10, 30, 6)
        Feature.OWL -> day(2, 18, 21f, 7.3f, 17.8f, 3f, wind = -0.1f).around(12, 40, 8)
        Feature.CAT -> day(9, 10, 9.9f, 6.8f, 19.8f, 14f).around(12, 50, 8)
        Feature.BATS -> day(8, 20, 20.75f, 6.3f, 20.4f, 17f, wind = -0.1f).around(14, 12, 6)
        Feature.BUTTERFLIES -> day(6, 20, 15.2f, 5.1f, 21.5f, 23f, wind = -0.2f).around(12, 40, 10)
        Feature.FIREFLIES -> day(6, 10, 23f, 5.1f, 21.4f, 18f, wind = -0.05f).around(10)
        Feature.GEESE -> day(10, 12, 16.1f, 7.6f, 18.6f, 9f, wind = -0.3f).around(12, 40, 5)
        Feature.BALLOON -> day(9, 1, 7.2f, 6.6f, 20f, 9f, wind = -0.12f).around(30, 90, 6)
        Feature.AIRCRAFT -> day(3, 8, 18.6f, 6.7f, 18.4f, 8f).around(20, 6, 3)
        Feature.SHOOTING_STARS -> day(8, 11, 23.1f, 6.1f, 20.7f, 9f, wind = -0.05f).around(4)
        Feature.CONSTELLATIONS -> day(2, 4, 22.2f, 7.7f, 17.2f, 1f, wind = -0.05f, snow = 0.7f, year = 2027).around(1, 100, 20)
        Feature.RAINBOW -> sequenceOf(day(7, 8, 18.9f, 5.3f, 21.4f, 16f, weather = Weather.Shower), day(7, 8, 8.2f, 5.3f, 21.4f, 9f, weather = Weather.Shower)).flatMap { it.around(1) }
        Feature.SMOKE -> listOf(-0.08f, -0.3f, -0.45f, -0.6f).asSequence().flatMap { day(2, 8, 8.4f, 7.6f, 17.5f, 1f, wind = it, snow = 0.5f).around(1) }
        Feature.WINDOW_LIGHTS -> day(10, 16, 19.45f, 7.7f, 18.5f, 9f).around(1)
        Feature.LAUNDRY -> day(7, 4, 14.5f, 5.3f, 21.4f, 24f, wind = -0.4f).around(21)
        Feature.SNOWMAN -> day(1, 16, 11.5f, 8.1f, 16.8f, -2f, snow = 0.9f, year = 2027).around(24)
        Feature.SEASONS -> day(10, 20, 17.1f, 7.8f, 18.4f, 9f).around(1)
        Feature.ICE -> day(1, 20, 13f, 8.1f, 16.9f, -9f, snow = 0.6f, year = 2027).copy(ice = 1f).around(1)
        Feature.FESTIVE -> day(12, 19, 17.25f, 8.2f, 16.3f, -1f, wind = -0.05f, snow = 0.9f).around(1)
        Feature.HOLIDAY_NAMES -> emptySequence()
    }

    private fun there(feature: Feature, scene: SceneState): Boolean = when (val visitor = VISITORS[feature]) {
        null -> when (feature) {
            Feature.BALLOON -> Wildlife(scene).balloon != null
            Feature.FIREFLIES -> Wildlife(scene).fireflies > 0.8f
            Feature.LAUNDRY -> Household(scene).laundry
            Feature.SNOWMAN -> Household(scene).snowman > 0.9f
            else -> true
        }
        else -> visitor in Wildlife(scene).visitors
    }

    private val VISITORS = mapOf(
        Feature.BIRDS to Visitor.BIRDS, Feature.DUCKS to Visitor.DUCKS, Feature.HERON to Visitor.HERON, Feature.DEER to Visitor.DEER, Feature.OWL to Visitor.OWL, Feature.CAT to Visitor.CAT,
        Feature.BATS to Visitor.BATS, Feature.BUTTERFLIES to Visitor.BUTTERFLIES, Feature.GEESE to Visitor.GEESE, Feature.AIRCRAFT to Visitor.PLANE,
    )

    /** The line under the place is all there is to see, provided that it is wanted and has room for the day. */
    private fun christmasEve(look: Look): Encounter? {
        val scene = day(12, 24, 14.2f, 8.2f, 16.4f, 1f, weather = Weather.Partly, snow = 0.8f).around(1).first().only(Feature.HOLIDAY_NAMES, look)
        return if (look.condition && Condition.text(scene) != Condition.weather(scene)) Encounter(scene, scene.now) else null
    }

    // ---- From which tick on ----------------------------------------------------------------------------------------

    /** Tick of the hour at which the living picture of this scene begins. */
    private val SceneState.now get() = (hour % 1f * Loop.TICKS_PER_HOUR).toInt()

    private fun moment(feature: Feature): Moment? = when (feature) {
        Feature.FISH -> Moment.FISH
        Feature.SHOOTING_STARS -> Moment.SHOOTING_STAR
        Feature.GEESE -> Moment.GEESE
        Feature.AIRCRAFT -> Moment.PLANE
        Feature.OWL -> Moment.OWL
        else -> null
    }

    private fun ticks(feature: Feature, scene: SceneState): List<Int> {
        // Whatever circles is met at different places of its round, which always begins anew with the minute.
        val round = when (feature) { Feature.BIRDS -> Details.BIRDS_PERIOD; Feature.BATS -> Details.BATS_PERIOD; Feature.BUTTERFLIES -> Details.BUTTERFLY_PERIOD; else -> 0 }
        val moment = moment(feature) ?: return if (round == 0) listOf(scene.now) else List(PLACES) { scene.now + it * round / PLACES }
        // Long flights are joined on the way, when they are well inside the picture.
        val ages = when (moment) { Moment.GEESE, Moment.PLANE -> 40..moment.length - SHOWN step 30; else -> -LEAD..-LEAD }
        // The living picture plans only a few of the next moments.
        val starts = Wildlife(scene).starts(moment, scene.now + LEAD, Loop.TICKS_PER_HOUR - moment.length).take(2)
        return starts.flatMap { (start, _) -> ages.map { start + it } }
    }

    // ---- How much of it can be seen --------------------------------------------------------------------------------

    /** Looks at a scene the way the living picture will show it, without drawing all of that. */
    private class Sight(private val feature: Feature, scene: SceneState, private val view: View) {
        private val card = Card(scene, PLACE, Condition.text(scene), Math.round(scene.temperature), List(24) { HourValue(scene.temperature, true, litres = 5f) }, scene.hour.toInt())
        private val state = scene.respected().copy(quiet = card.quiet(view))
        private val covered = Areas.of(card, view).filterKeys { it != Area.SCENE }.values
        private val light = state.light()
        private val discs = state.discs()
        private val wild = Wildlife(state)

        /** Nobody looks for something at the very edge, and what crosses the picture is best met in the middle. */
        private val edge = if (feature == Feature.DUCKS || feature == Feature.AIRCRAFT) view.width / 5 else 8

        /** Fireflies are strewn over all of the stage, so it has to be as wide as that of the living picture. */
        private val stage = Stage.of(view)
        private var openSky = BooleanArray(0)

        /** Only shooting stars pass behind mountain and trees. */
        private fun hiddenByMountain(x: Int, y: Int) = feature == Feature.SHOOTING_STARS && behind.let { !openSky[(y - view.top) * view.width + x - view.left] }

        private val behind: Levels by lazy { SceneRenderer.tones(state, view, STILL) { openSky = it }.levels() }

        /**
         * The least that stands out of it at two moments of the preview; of something short, at its height. The landscape
         * behind it is only drawn if that can be more than [most].
         */
        fun seen(tick: Int, most: Int): Int = when (feature) {
            Feature.FISH, Feature.SHOOTING_STARS, Feature.OWL -> guests(listOf(tick + LEAD + 5), most)
            // Butterflies open their wings in every fourth tick.
            in LIVING -> guests(listOf(tick + 7, tick + SHOWN - 1).map { it / 4 * 4 }, most)
            else -> difference(tick)
        }

        private fun guests(ticks: List<Int>, most: Int): Int {
            var least = Int.MAX_VALUE
            for (tick in ticks) {
                val guest = ToneMap.empty(stage).also { Details(it, state.copy(tick = tick), light, discs, Staging()).draw(tick) }.levels()
                // Four levels lie at most three steps apart, and two steps make one pixel.
                if (sum { x, y -> if (guest[x, y] == Levels.CLEAR) 0 else 3 } / 2 <= most) return 0
                least = minOf(least, sum { x, y -> if (guest[x, y] == Levels.CLEAR || hiddenByMountain(x, y)) 0 else abs(guest[x, y] - behind[x, y]) } / 2)
                if (least <= most) return 0
            }
            return least
        }

        private fun Details.draw(tick: Int) {
            fun during(moment: Moment, draw: (Wildlife.Occurrence) -> Unit) { this@Sight.wild.now(moment, tick)?.let(draw) }
            when (feature) {
                Feature.BIRDS -> birds()
                Feature.DUCKS -> ducks(0f)
                Feature.HERON -> heron()
                Feature.DEER -> if (state.weather.fog < 0.4f) deer() else stag()
                Feature.CAT -> if (wild.catInWindow) catInWindow() else catOnJetty()
                Feature.BATS -> bats()
                Feature.BUTTERFLIES -> butterflies()
                Feature.FIREFLIES -> fireflies()
                Feature.BALLOON -> wild.balloon?.let { balloon(it) }
                Feature.FISH -> during(Moment.FISH) { fish(it) }
                Feature.SHOOTING_STARS -> during(Moment.SHOOTING_STAR) { shootingStar(it) }
                Feature.OWL -> during(Moment.OWL) { owl(it.age) }
                Feature.GEESE -> during(Moment.GEESE) { geese(it.age * Details.GEESE_SPEED) }
                Feature.AIRCRAFT -> during(Moment.PLANE) { plane(it.age, it.seed) }
                else -> error("$feature is part of the landscape")
            }
        }

        /** What belongs to the landscape shows by what is missing without it. */
        private fun difference(tick: Int): Int {
            val (shown, hidden) = both(tick)
            return sum { x, y -> if (shown[x, y] != hidden[x, y]) 1 else 0 }
        }

        private fun both(tick: Int): Pair<Levels, Levels> {
            fun picture(of: SceneState) = SceneRenderer.tones(of.copy(tick = tick), view, STILL).levels()
            val shown = picture(state)
            val hidden = picture(state.copy(preferences = state.preferences.copy(hidden = state.preferences.hidden + feature)).let { if (feature == Feature.ICE) it.respected() else it })
            return shown to hidden
        }

        /** What the detail covers while it is shown, but for a few stray pixels. */
        fun spot(tick: Int): Areas.Field? {
            val columns = mutableListOf<Int>()
            val rows = mutableListOf<Int>()
            fun mark(x: Int, y: Int) { columns += x; rows += y }
            if (feature in LIVING || feature == Feature.FISH || feature == Feature.SHOOTING_STARS) {
                val moments = if (feature == Feature.FISH || feature == Feature.SHOOTING_STARS || feature == Feature.OWL) listOf(tick + LEAD + 3, tick + LEAD + 6) else (4..SHOWN step 8).map { tick + it }
                for (at in moments) ToneMap.empty(stage).also { Details(it, state.copy(tick = at), light, discs, Staging()).draw(at) }.levels().let { guest -> sum { x, y -> if (guest[x, y] == Levels.CLEAR) 0 else 1.also { mark(x, y) } } }
            } else {
                val (shown, hidden) = both(tick)
                sum { x, y -> if (shown[x, y] == hidden[x, y]) 0 else 1.also { mark(x, y) } }
            }
            if (columns.isEmpty()) return null
            fun List<Int>.most() = sorted().let { it[it.size / 25] to it[it.lastIndex - it.size / 25] }
            val (left, right) = columns.most()
            val (top, bottom) = rows.most()
            return Areas.Field(left.toFloat(), top.toFloat(), right + 1f, bottom + 1f)
        }

        private inline fun sum(worth: (Int, Int) -> Int): Int {
            var n = 0
            for (y in view.top..view.bottom) for (x in view.left + edge..view.right - edge) {
                val more = worth(x, y)
                if (more > 0 && covered.none { x >= it.left && x <= it.right && y >= it.top && y <= it.bottom }) n += more
            }
            return n
        }

        private companion object {
            /** As long as most names of places are. */
            const val PLACE = "Seeblick am See"

            val STILL = Staging(falling = false, guests = false, loops = true)
            val LIVING = VISITORS.keys + setOf(Feature.BALLOON, Feature.FIREFLIES)
        }
    }
}
