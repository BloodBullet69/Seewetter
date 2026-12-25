package app.seewetter.scene

import java.time.MonthDay

/**
 * The house by the lake. Nobody is ever seen, only the traces of a life there. Everything follows from clock, weather, temperature and date, so the house
 * tells something true: smoke means it is cold, open windows mean it is warm.
 */
class Household(private val state: SceneState) {
    private val hour = state.hour
    private val t = state.temperature
    private val weather = state.weather
    private val likes = state.preferences
    private val dry = weather.rain < 0.08f && weather.snow < 0.08f
    private val monthDay = MonthDay.from(state.date)

    private val wake = (if (state.weekend) 7.7f else 6f) + jitter(1)
    private val sleep = (if (state.weekend) 23.4f else 22.7f) + jitter(2)

    private fun jitter(what: Int) = (Noise.hash(state.date.toEpochDay().toInt(), what, 910) - 0.5f) * 0.7f

    private fun during(from: Float, to: Float, fade: Float = 0.15f) = smooth(from - fade, from + fade, hour) * (1f - smooth(to - fade, to + fade, hour))

    /** 0 = cold hearth, 1 = blazing. Below freezing or in snow the fire never goes out; from about 16 degrees on it stays off. */
    val fire: Float = run {
        val felt = t - weather.rain * 3f - weather.snow * 4f - state.breeze * 1.5f
        val cold = 1f - smooth(1f, 16f, felt)
        val home = maxOf(during(wake, wake + 2.5f, 0.3f) * 0.75f, during(16.8f, sleep, 0.4f), during(wake, sleep, 0.3f) * 0.45f)
        val always = 1f - smooth(-1f, 3f, felt)
        (smooth(0.62f, 0.95f, cold + home * 0.65f) * (0.35f + 0.65f * cold) * lerp(0.45f, 1f, home)).coerceAtLeast(always * lerp(0.4f, 0.85f, home)) * if (likes.shows(Feature.SMOKE)) 1f else 0f
    }

    /** Just lit in the morning: thick, dark smoke for the first half hour. */
    val kindling: Float = if (t > -1f) during(wake + 0.1f, wake + 0.6f) else 0f

    private val gloom = maxOf(1f - state.daylight, smooth(0.5f, 1f, weather.rain) * 0.9f, weather.thunder)
    private val dark = smooth(0.25f, 0.6f, gloom)

    /** Light in the rooms, 0..1: attic, parlour, living room, kitchen. */
    val lamps: FloatArray = floatArrayOf(
        maxOf(during(18.7f, sleep + if (state.luck(3, 0.14f)) 2f else 0.35f), during(0f, if (yesterdayLate()) 1.6f else 0f, 0.05f)),
        maxOf(during(18f, sleep - 0.9f), during(wake + 0.4f, wake + 1.5f)),
        maxOf(during(16f, sleep), during(wake + 0.9f, 16.5f) * if (weather.rain > 0.5f) 1f else 0f),
        maxOf(during(wake, wake + 1.7f), during(17.2f, sleep - 0.4f)),
    ).also { for (i in it.indices) it[i] = if (likes.shows(Feature.WINDOW_LIGHTS)) it[i] * dark else 0f }

    private fun yesterdayLate() = state.copy(date = state.date.minusDays(1)).luck(3, 0.14f)

    /** The lamp on the jetty burns all night, so that the lake is never quite dark. */
    val lantern: Float = smooth(0.45f, 0.75f, 1f - state.daylight + weather.fog * 0.25f)

    val openWindows: Boolean = t >= (if (state.daylight > 0.5f) 21f else 18.5f) && dry && state.breeze < 0.6f && weather.fog < 0.3f && hour in wake..sleep + 1f

    /** At a live lake nobody hangs it out by the clock. */
    private val washing = if (state.live) 10.5f + jitter(3) * 3f..17f + jitter(4) * 3f else 10f..17.5f
    val laundry: Boolean = likes.shows(Feature.LAUNDRY) && t > 11f && dry && weather.fog < 0.2f && weather.cover < 0.9f && hour in washing && state.luck(5, if (state.weekend) 0.45f else 0.2f)

    /** Stands as long as the snow does and shrinks when it thaws. */
    val snowman: Float = if (likes.shows(Feature.SNOWMAN) && state.snowCover > 0.3f && Noise.hash((state.date.toEpochDay() / 6).toInt(), 11, 900) < 0.8f) 1f - smooth(1f, 6f, t) else 0f

    /** From the first of December to Epiphany the fir beside the house is a Christmas tree, a little taller than usual. */
    val tree: Boolean = likes.shows(Feature.FESTIVE) && (monthDay >= MonthDay.of(12, 1) || monthDay <= MonthDay.of(1, 6))

    /** Its lights burn in the dark until everyone sleeps, and over the holidays by day and by night. */
    val treeLights: Float = when {
        !tree -> 0f
        monthDay >= MonthDay.of(12, 24) && monthDay <= MonthDay.of(12, 26) -> 1f
        else -> smooth(0.4f, 0.7f, gloom) * maxOf(during(15f, sleep + 0.5f), during(wake - 0.2f, 9.5f))
    }

    val pumpkin: Boolean = likes.shows(Feature.FESTIVE) && monthDay >= MonthDay.of(10, 25) && monthDay <= MonthDay.of(11, 1)

    /** Midnight at New Year, fading out after half an hour. */
    val fireworks: Float = when {
        weather.fog > 0.7f || !likes.shows(Feature.FESTIVE) -> 0f
        monthDay == MonthDay.of(1, 1) && hour < 0.7f -> 1f - smooth(0.35f, 0.7f, hour)
        monthDay == MonthDay.of(12, 31) && hour > 23.9f -> 0.5f
        else -> 0f
    }
}
