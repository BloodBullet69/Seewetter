package app.seewetter.scene

import kotlin.math.abs

/**
 * Which animals and sky sights are about, and why. The lake is meant to be quiet: every visitor keeps a timetable of its
 * own with visits of different length, and most of them do not take place. Now and then two happen to meet. Everything
 * follows from date and time, so that the picture is the same whenever it is drawn again.
 */
class Wildlife(private val state: SceneState) {
    private val hour = state.hour
    private val t = state.temperature
    private val weather = state.weather
    private val dry = weather.rain < 0.08f && weather.snow < 0.08f
    private val clear = weather.cover < 0.5f && weather.fog < 0.4f
    private val night = state.daylight < 0.15f
    private val dawn = 1f - smooth(0.6f, 1.6f, abs(hour - state.sunrise))
    private val dusk = 1f - smooth(0.6f, 1.6f, abs(hour - state.sunset))
    private val open = state.ice < 0.15f
    private val likes = state.preferences
    private val often = likes.frequency.factor
    private val keen = if (often > 2.3f && often < 40f) minOf(often / 2.2f, 1.6f) else 1f
    private val calm = weather.thunder < 0.1f && state.breeze < 0.65f

    /**
     * [weight]: how often a visitor comes compared with the others, provided that season, hour and weather suit it.
     * [minutes]: length of a visit; the odd numbers keep the timetables from falling into step.
     */
    enum class Visitor(internal val weight: Float, internal val minutes: Int, internal val feature: Feature) {
        BIRDS(3f, 17, Feature.BIRDS), DUCKS(2.4f, 26, Feature.DUCKS), CAT(1.6f, 31, Feature.CAT), HERON(2f, 37, Feature.HERON),
        GEESE(2.2f, 11, Feature.GEESE), BATS(2f, 13, Feature.BATS), BUTTERFLIES(1.5f, 14, Feature.BUTTERFLIES), DRAGONFLY(1f, 12, Feature.BUTTERFLIES),
        DEER(1.3f, 19, Feature.DEER), OWL(1.2f, 23, Feature.OWL), PLANE(1f, 9, Feature.AIRCRAFT), SATELLITE(1f, 8, Feature.AIRCRAFT),
    }

    internal fun suits(visitor: Visitor): Boolean = when (visitor) {
        Visitor.BIRDS -> dry && clear && calm && state.daylight > 0.5f
        Visitor.DUCKS -> open && calm && state.daylight > 0.35f
        // In the sun when it is mild, behind the glass when it is wet or cold.
        Visitor.CAT -> hour in 7f..22f && (catInside || weather.fog < 0.4f && state.daylight > 0.6f && t < 31f)
        // Fishes in shallow, quiet water early and late.
        Visitor.HERON -> open && calm && weather.rain < 0.6f && state.daylight > 0.12f && (dawn > 0.1f || dusk > 0.1f || weather.fog > 0.5f)
        Visitor.GEESE -> weather.rain < 0.3f && weather.fog < 0.4f && state.daylight > 0.3f && maxOf(state.season(60, 85), state.season(275, 318)) > 0.5f
        Visitor.BATS -> dry && calm && t > 9f && state.season(110, 280) > 0.5f && hour in state.sunset + 0.2f..state.sunset + 1.3f
        Visitor.BUTTERFLIES -> dry && clear && t > 17f && state.breeze < 0.5f && state.daylight > 0.9f && state.season(120, 250) > 0.5f
        Visitor.DRAGONFLY -> dry && t > 18f && state.breeze < 0.5f && state.daylight > 0.8f && state.season(150, 255) > 0.5f
        // Comes to drink when it is quiet.
        Visitor.DEER -> weather.rain < 0.08f && calm && state.daylight in 0.1f..0.95f && (dawn > 0.2f || dusk > 0.2f) || weather.fog > 0.6f && state.daylight > 0.3f
        Visitor.OWL -> night && calm && weather.rain < 0.4f
        Visitor.PLANE -> clear && dry && state.daylight > 0.3f
        // Only sunlit satellites are seen: in the first and last hours of the night.
        Visitor.SATELLITE -> night && clear && (hour in state.sunset..state.sunset + 3f || hour in state.sunrise - 3f..state.sunrise)
    }

    /** Hot-air balloons need calm, clear and cool air: the hours after sunrise and before sunset. Progress 0..1 or null. */
    val balloon: Float? = run {
        if (!dry || !clear || state.breeze > 0.42f || t !in 2f..27f || !likes.shows(Feature.BALLOON)) return@run null
        val morning = (hour - state.sunrise - 0.5f) / 1.9f
        val evening = (hour - state.sunset + 2.6f) / 2.2f
        val chance = (if (state.weekend) 0.16f else 0.05f) * often
        if (morning in 0f..1f && state.luck(37, chance)) morning else if (evening in 0f..1f && state.luck(38, chance)) evening else null
    }

    private val catInside get() = !dry || t < 9f

    val visitors: Set<Visitor> = run {
        val guests = Visitor.entries.filter { likes.shows(it.feature) && suits(it) }
        val weights = guests.sumOf { it.weight.toDouble() }.toFloat()
        val minute = state.date.toEpochDay().toInt() * 1440 + (hour * 60f).toInt()
        val present = guests.filter {
            val visit = Math.floorDiv(minute + it.ordinal * 7, it.minutes)
            Noise.hash(visit, it.ordinal, 930) < VISITED * often * it.weight / weights
            // Where many want to come, not always the same ones may.
        }.let { all -> if (all.size <= 3) all else all.sortedBy { Noise.hash(Math.floorDiv(minute + it.ordinal * 7, it.minutes), it.ordinal, 931) } }
        // Some do not go together: deer are shy, and the air belongs to one flock at a time.
        present.filterIndexed { i, one -> present.take(i).none { setOf(it, one) in APART } }.take(3).toSet()
    }

    val ducklings: Int = if (Visitor.DUCKS in visitors) Math.round(4 * state.season(125, 175, 6)) else 0
    val catInWindow: Boolean = Visitor.CAT in visitors && catInside
    val catOnJetty: Boolean = Visitor.CAT in visitors && !catInside

    /** Midsummer nights only, and not every one of them. */
    val fireflies: Float = if (dry && weather.fog < 0.3f && likes.shows(Feature.FIREFLIES) && state.luck(40, 0.5f * often)) state.season(155, 200, 10) * smooth(12f, 17f, t) * (1f - smooth(0.4f, 0.7f, state.breeze)) * smooth(0.6f, 0.95f, 1f - state.daylight) * (1f - smooth(1f, 2.5f, if (hour < 12f) hour else 0f)) else 0f

    enum class Moment(internal val period: Int, internal val length: Int) {
        FISH(600, 30), SHOOTING_STAR(1200, 9), PLANE(1500, 420), SATELLITE(1400, 330), GEESE(1300, 330), OWL(500, 90), DRAGONFLY(400, 90)
    }

    /** [age] counts ticks since it began; [seed] varies place and direction. */
    class Occurrence(val age: Int, val seed: Int)

    /** Chance per period of the moment. A period of 300 ticks lasts one minute. */
    private fun chance(moment: Moment): Float = chances[moment.ordinal].let { known -> if (known.isNaN()) estimate(moment).also { chances[moment.ordinal] = it } else known }

    private val chances = FloatArray(Moment.entries.size) { Float.NaN }

    private fun estimate(moment: Moment): Float = when (moment) {
        // Fish rise after insects: at dusk and dawn, in the warm half of the year, hardly ever in a downpour.
        Moment.FISH -> if (!open || weather.rain > 0.6f || !likes.shows(Feature.FISH)) 0f else (0.04f + 0.23f * maxOf(dawn, dusk)) * lerp(0.25f, 1f, smooth(4f, 14f, t)) * often
        Moment.SHOOTING_STAR -> if (night && clear && likes.shows(Feature.SHOOTING_STARS)) (0.09f * often * Almanac.meteors(state.date)).coerceAtMost(0.8f) else 0f
        // Those who are here show themselves the more willingly.
        Moment.PLANE -> if (Visitor.PLANE in visitors) 0.6f * keen else 0f
        Moment.SATELLITE -> if (Visitor.SATELLITE in visitors) 0.6f * keen else 0f
        Moment.GEESE -> if (Visitor.GEESE in visitors) 0.6f * keen else 0f
        Moment.OWL -> if (Visitor.OWL in visitors) 0.5f * keen else 0f
        Moment.DRAGONFLY -> if (Visitor.DRAGONFLY in visitors) 0.6f * keen else 0f
    }

    fun now(moment: Moment, tick: Int = state.tick): Occurrence? {
        val (start, seed) = begin(moment, Math.floorDiv(tick + moment.ordinal * 97, moment.period)) ?: return null
        val age = tick - start
        return if (age in 0 until moment.length) Occurrence(age, seed) else null
    }

    /** Start and seed of the moment in one of its periods, if it takes place there. */
    private fun begin(moment: Moment, slot: Int): Pair<Int, Int>? {
        val seed = slot * 31 + state.date.dayOfYear * 7 + hour.toInt()
        if (Noise.hash(seed, moment.ordinal, 920) >= chance(moment)) return null
        return slot * moment.period - moment.ordinal * 97 + (Noise.hash(seed, moment.ordinal, 921) * (moment.period - moment.length)).toInt() to seed
    }

    /** Every start of [moment] between two ticks, with its seed. */
    fun starts(moment: Moment, from: Int, until: Int): List<Pair<Int, Int>> =
        (Math.floorDiv(from + moment.ordinal * 97, moment.period)..Math.floorDiv(until + moment.ordinal * 97, moment.period)).mapNotNull { begin(moment, it) }.filter { it.first in from until until }

    /** Minutes since the current visit began. */
    fun minutesHere(visitor: Visitor): Float = (state.date.toEpochDay().toInt() * 1440 + visitor.ordinal * 7).let { Math.floorMod(it, visitor.minutes) + hour * 60f } % visitor.minutes

    /** First tick from [from] on at which [moment] has lasted for [age] ticks, or null within two hundred periods. */
    fun next(moment: Moment, age: Int = 0, from: Int = 0): Int? = (from until from + moment.period * 200).firstOrNull { now(moment, it)?.age == age }

    companion object {
        /** Sum of the chances of all visitors that could be there at a given moment. */
        private const val VISITED = 0.29f

        private val APART = listOf(
            Visitor.BIRDS to Visitor.GEESE, Visitor.BIRDS to Visitor.BATS, Visitor.GEESE to Visitor.BATS, Visitor.DEER to Visitor.CAT, Visitor.DEER to Visitor.DUCKS, Visitor.PLANE to Visitor.GEESE,
        ).map { setOf(it.first, it.second) }
    }
}
