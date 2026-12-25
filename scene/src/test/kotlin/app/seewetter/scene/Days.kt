package app.seewetter.scene

import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.cos
import kotlin.random.Random

/**
 * Days with changing weather, as [app.seewetter.weather.DayTimeline] tells them: wind and temperature glide from hour to
 * hour, the weather changes in the last twenty minutes of an hour, ice and the day's sunrise change in steps.
 */
class Days(private val date: LocalDate, private val start: Long, seed: Int, days: Int = 1, private val mild: Float = 10f, private val span: Float = 12f, private val fickle: Float = 0.45f, private val preferences: Preferences = Preferences(Frequency.OFTEN)) : (Long) -> SceneState {
    private val random = Random(seed)
    private val kinds = listOf(Weather.Clear, Weather.Partly, Weather.Shower, Weather.Overcast, Weather.Fog, Weather.Drizzle, Weather.LightRain, Weather.HeavyRain, Weather.Thunder, Weather.Clear, Weather.Partly) +
        if (mild < 3f) listOf(Weather.LightSnow, Weather.Snow, Weather.HeavySnow) else emptyList()
    private val hours = days * 24 + 2
    private val weather = buildList { var now = kinds.random(random); repeat(hours) { if (random.nextFloat() < fickle) now = kinds.random(random); add(now) } }
    private val wind = List(hours) { random.nextFloat().let { it * it } * if (random.nextInt(4) == 0) 1f else -1f }
    private val cold = List(hours) { random.nextFloat() }

    override fun invoke(now: Long): SceneState {
        val since = (now - start) / 3_600_000.0
        val h = since.toInt().coerceIn(0, hours - 2)
        val t = (since - h).toFloat()
        val day = date.plusDays((since / 24).toLong())
        val hour = (since % 24).toFloat()
        val longer = (since / 24).toInt() * 0.05f
        fun mix(all: List<Float>) = all[h] + (all[h + 1] - all[h]) * t
        return SceneState(
            hour = hour, sunrise = 12.7f - (span + longer) / 2, sunset = 12.7f + (span + longer) / 2, weather = weather[h].towards(weather[h + 1], ((t - 0.67f) / 0.33f).coerceIn(0f, 1f)),
            moonPhase = ((0.4 + since / 24 / 29.53) % 1).toFloat(), temperature = mild - 5f * cos((hour - 3f) / 12f * PI.toFloat()) + mix(cold) * 3f, wind = mix(wind), date = day,
            snowCover = if (mild < 3f) (0.2f + 0.05f * h * (if (h % 24 > 12) 0.5f else 1f)).coerceAtMost(1f).let { a -> a + 0.03f * t } else 0f, ice = if (mild < 3f) (0.05f * h).coerceAtMost(1f) else 0f, preferences = preferences,
        )
    }

    companion object {
        const val START = 1_800_000_000_000L
        fun spring(days: Int = 1, seed: Int = 1) = Days(LocalDate.of(2026, 4, 20), START, seed, days)
        fun summer(days: Int = 1, seed: Int = 2) = Days(LocalDate.of(2026, 7, 2), START, seed, days, mild = 21f, span = 16f, fickle = 0.25f)
        fun autumn(days: Int = 1, seed: Int = 3) = Days(LocalDate.of(2026, 10, 30), START, seed, days, mild = 7f, span = 9.8f)
        fun winter(days: Int = 1, seed: Int = 4) = Days(LocalDate.of(2026, 12, 20), START, seed, days, mild = -4f, span = 7.8f)

        /** Far in the north dusk and dawn meet around midnight. */
        fun north(days: Int = 1, seed: Int = 5) = Days(LocalDate.of(2026, 6, 20), START, seed, days, mild = 12f, span = 21.2f)
        val all = listOf("spring" to { d: Int -> spring(d) }, "summer" to { d: Int -> summer(d) }, "autumn" to { d: Int -> autumn(d) }, "winter" to { d: Int -> winter(d) })
    }
}
