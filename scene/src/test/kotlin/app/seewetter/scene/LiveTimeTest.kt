package app.seewetter.scene

import java.time.LocalDate
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Clocks that are set, summer time, and nights so short that they cross midnight: the live lake passes over all of it evenly. */
class LiveTimeTest {
    private val view = LiveBench.view
    private val start = Days.START

    /** So many pixels change from tick to tick while [clock] tells the time of day and the steady clock for each of them. */
    private fun changes(lake: LiveLake, ticks: IntRange, clock: (Int) -> Pair<Long, Long>): List<Int> = ticks.map { i ->
        val old = lake.levels.data.copyOf()
        clock(i).let { (now, steady) -> lake.draw(now, steady) }
        old.indices.count { old[it] != lake.levels.data[it] }
    }

    /** From clear to a covered sky within half an hour, and to frost. */
    private val changing = { now: Long ->
        val t = ((now - start) / 1_800_000f).coerceIn(0f, 1f)
        SceneState(9f + (now - start) / 3_600_000f, weather = Weather.Clear.towards(Weather.Overcast, t), ice = t, snowCover = t, wind = -0.3f - t * 0.4f, date = LocalDate.of(2026, 2, 3), sunrise = 7.6f, sunset = 17.2f, temperature = 2f)
    }

    @Test
    fun `a clock that is set moves nothing`() {
        // By a tick, some seconds, minutes; with a steady clock beside it also forward.
        val sets = listOf(-200L to false, -1700L to false, -90_000L to false, -400_000L to false, 90_000L to true, 400_000L to true, -400_000L to true)
        sets.parallelStream().forEach { (by, steady) ->
            val lake = LiveLake(view, changing)
            fun clock(i: Int) = (start + 600_000 + i * 200L).let { real -> (if (i < 400) real else real + by) to if (steady || i < 400) real else real + by }
            lake.draw(clock(0).first, clock(0).second)
            val usual = changes(lake, 1..399, ::clock)
            val after = changes(lake, 400..800, ::clock)
            assertTrue(after.max() <= usual.max() * 1.25, "$by: ${after.max()} pixels at once, usually up to ${usual.max()}")
            assertTrue(after.count { it == 0 } <= 1, "$by: the lake stands still")
            // It has caught up in the end.
            changes(lake, 801..2600, ::clock)
            assertEquals(changing(clock(2600).first).hour, lake.state.hour, 3f / 3600, "$by")
        }
    }

    @Test
    fun `after a break or a leap of the clock all is as it should be`() {
        for ((by, steady) in listOf(30_000L to 30_000L, 1_200_000L to 1_200_000L, -1_200_000L to -1_200_000L, 1_200_000L to 200L, -1_200_000L to 200L)) {
            val lake = LiveLake(view, changing)
            for (i in 0..50) lake.draw(start + 1_300_000 + i * 200L)
            val at = start + 1_310_000
            assertTrue(lake.draw(at + by, at + steady))
            assertEquals(changing(at + by).hour, lake.state.hour, 0.001f)
            assertEquals(changing(at + by).weather, lake.state.weather)
            assertTrue(lake.draw(at + by + 200, at + steady + 200))
            assertFalse(lake.draw(at + by + 300, at + steady + 300))
        }
    }

    /** A sky without clouds and wind in which only sun, moon and stars move. */
    private fun sky(sunrise: Float, sunset: Float, hour: Float, day: Long, moon: Float = 0.3f) =
        SceneState(hour, sunrise, sunset, Weather(clouds = 0f), moon, wind = -0.1f, date = LocalDate.of(2026, 6, 20).plusDays(day), temperature = 14f, preferences = Preferences(Frequency.NEVER))

    @Test
    fun `summer time begins and ends without a jump`() {
        // At two or three the clock changes, and with it the hours at which the sun rises and sets; some tell only the
        // hours of the whole day, which are right for its larger part.
        for ((by, whole) in listOf(1 to false, -1 to false, 1 to true, -1 to true)) {
            val change = start + 3_600_000L
            val lake = LiveLake(view) { now ->
                val past = (now - start) / 3_600_000f
                val summer = if (now < change) 0 else by
                (if (whole) by else summer).let { sky(6.9f + it, 18.4f + it, 1.5f + past + summer, 0, 0.45f) }
            }
            lake.draw(change - 120_000)
            val all = changes(lake, 1..1200) { i -> (change - 120_000 + i * 200L).let { it to it } }
            assertTrue(all.max() <= 1.3 * all.take(590).max(), "$by hours: ${all.max()} pixels at once, usually up to ${all.take(590).max()}")
        }
    }

    /** Sunrise and sunset by the calendar, as the forecast tells them: before and after midnight they belong to two days. */
    private val nights = mapOf(
        "long" to (7.5f to 16.5f), "sunset at half past ten" to (4f to 22.5f), "sunset at eleven" to (3.4f to 23f), "white" to (2.6f to 23.8f), "sunset after midnight" to (2.2f to 24.6f), "without darkness" to (1.4f to 25f), "sun at midnight" to (0f to 24f),
        "no sun" to (12f to 12f),
    )

    @Test
    fun `light runs evenly through every night`() {
        for ((name, sun) in nights) {
            fun at(i: Int) = (12f + i / 1800f).let { sky(sun.first, sun.second, it % 24f, (it / 24f).toLong()) }
            val tide = Tide()
            var last = tide.settle(at(0))
            var before = last.light()
            for (i in 1..24 * 1800) {
                val now = tide.follow(at(i), last, 1f / 1800)
                val light = now.light()
                fun check(what: String, a: Float, b: Float, most: Float) = assertTrue(abs(a - b) <= most, "$name: $what goes from $a to $b at ${now.hour}")
                check("the upper sky", before.skyTop, light.skyTop, 0.012f)
                check("the lower sky", before.skyLow, light.skyLow, 0.012f)
                check("the forest", before.forest, light.forest, 0.012f)
                check("stars", before.stars, light.stars, 0.012f)
                check("daylight", last.daylight, now.daylight, 0.004f)
                check("twilight", last.twilight, now.twilight, 0.004f)
                for (c in 0..3) for (part in 0..16 step 8) check("colour $c", (before.palette[c] shr part and 255).toFloat(), (light.palette[c] shr part and 255).toFloat(), 2f)
                fun shine(state: SceneState, moon: Boolean) = state.discs().firstOrNull { it.moon == moon }?.let { it.visible * it.glow } ?: 0f
                check("the sun", shine(last, false), shine(now, false), 0.005f)
                check("the moon", shine(last, true), shine(now, true), 0.02f)
                last = now; before = light
            }
        }
    }

    @Test
    fun `no picture jumps at midnight in summer`() {
        (nights - "long" - "sunset at half past ten").entries.toList().parallelStream().forEach { (name, sun) ->
            val lake = LiveLake(view) { now -> (22f + (now - start) / 3_600_000f).let { sky(sun.first, sun.second, it % 24f, (it / 24f).toLong(), 0.05f) } }
            // Six minutes around midnight by the clock, and a quarter of an hour around the lowest sun.
            val lowest = (sun.first + sun.second) / 2 + 12f - 22f
            for ((from, ticks) in listOf(1.95f to 1800, lowest - 0.12f to 4500)) {
                val begin = start + (from * 3_600_000).toLong() / 200 * 200
                lake.draw(begin)
                val all = changes(lake, 1..ticks) { i -> (begin + i * 200L).let { it to it } }
                for (i in 40 until all.size - 40) assertTrue(all[i] <= all.subList(i - 40, i + 40).sorted()[40] * 1.6 + 400, "$name: ${all[i]} pixels at tick $i after $from, usually ${all.subList(i - 40, i + 40).sorted()[40]}")
            }
        }
    }
}
