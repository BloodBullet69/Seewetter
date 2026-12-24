package app.seewetter.scene

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.PI
import kotlin.math.sin

/** Real sky positions, good to a few hours for the moon's phase and to a few days for Venus. */
object Almanac {
    /** Moon phase from 0 (new) over 0.5 (full) to 1, from the moon's distance to the sun along the ecliptic. */
    fun moonPhase(epochSeconds: Long): Float {
        val d = (epochSeconds - 946_728_000L) / 86_400.0
        fun rad(degrees: Double) = degrees * PI / 180
        val elongation = 297.8502 + 12.19074912 * d
        val sun = rad(357.5291 + 0.98560028 * d)
        val moon = rad(134.9634 + 13.06499295 * d)
        val twice = rad(2 * elongation)
        val real = elongation + 6.289 * sin(moon) + 1.274 * sin(twice - moon) + 0.658 * sin(twice) - 2.1 * sin(sun)
        return ((real / 360) % 1.0).let { if (it < 0) it + 1 else it }.toFloat()
    }

    enum class Venus { MORNING, EVENING, HIDDEN }

    /** Venus returns to the same place beside the sun every 584 days. */
    fun venus(date: LocalDate): Venus {
        val days = Math.floorMod(ChronoUnit.DAYS.between(LocalDate.of(2025, 3, 23), date), 584L)
        return when (days) {
            in 18..225 -> Venus.MORNING
            in 355..562 -> Venus.EVENING
            else -> Venus.HIDDEN
        }
    }

    /** Share of the usual number of shooting stars, raised in the nights of the great meteor showers. */
    fun meteors(date: LocalDate): Float {
        fun near(month: Int, day: Int, width: Int, peak: Float): Float {
            val away = listOf(-1, 0, 1).minOf { kotlin.math.abs(ChronoUnit.DAYS.between(LocalDate.of(date.year + it, month, day), date)) }
            return peak * (1f - away / width.toFloat()).coerceAtLeast(0f)
        }
        return 1f + maxOf(near(8, 12, 7, 8f), near(12, 14, 4, 9f), near(1, 3, 2, 6f), near(10, 21, 4, 2f), near(4, 22, 3, 2f))
    }
}
