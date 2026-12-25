package app.seewetter.scene

import java.time.LocalDate
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Things at the house of a live lake are hung out, built up and put away; none of them is there from one moment to the next. */
class LiveYardTest {
    private val view = View(150, 90, 100, 70, false)
    private val start = 1_800_000_000_000L
    private val still = SceneState(12f, weather = Weather.Clear.copy(clouds = 0f), wind = 0f, date = LocalDate.of(2026, 5, 20), preferences = Preferences(Frequency.NEVER))

    private fun land(state: SceneState, yard: Yard?): Levels =
        SceneRenderer.tones(state, view, if (yard == null) Staging(guests = false) else Staging(guests = false, motion = Motion(yard = yard), pace = Pace(), memory = Memory(view))).levels()

    private fun differing(a: Levels, b: Levels) = a.data.indices.filter { a.data[it] != b.data[it] && it / view.width + view.top <= SHORE }

    @Test
    fun `everything grows by single pixels`() {
        val winter = still.copy(date = LocalDate.of(2026, 12, 8), temperature = -4f, snowCover = 0.8f, live = true)
        val ways = listOf<Triple<String, SceneState, (Float) -> Yard>>(
            Triple("washing", still, { Yard(washing = it) }), Triple("snowman", winter, { Yard(snowman = it) }), Triple("snowman at night", winter.copy(hour = 22f), { Yard(snowman = it) }),
            Triple("pumpkin", still.copy(hour = 13f), { Yard(pumpkin = it) }), Triple("fir", winter, { Yard(fir = it) }), Triple("fir at dusk", winter.copy(hour = 20.4f, snowCover = 0f), { Yard(fir = it) }), Triple("boat", winter.copy(hour = 3.5f), { Yard(ashore = it) }),
        )
        for ((name, state, yard) in ways) {
            var before = land(state, yard(0f))
            val first = before
            val steps = (1..300).map { i -> land(state, yard(i / 300f * 0.9999f)).let { now -> differing(before, now).size.also { before = now } } }
            println("$name: at most ${steps.max()} of ${differing(first, before).size} pixels at once")
            assertTrue(steps.max() <= 6 && differing(first, before).size >= 3, "$name: ${steps.max()} pixels at once")
        }
    }

    @Test
    fun `in the end they look as in the widget`() {
        val warm = generateSequence(still.copy(temperature = 20f, hour = 13f)) { it.copy(date = it.date.plusDays(1)) }.first { Household(it).laundry }
        val cold = generateSequence(still.copy(temperature = -4f, snowCover = 0.8f, date = LocalDate.of(2027, 1, 20))) { it.copy(date = it.date.plusDays(1)) }.first { Household(it).snowman == 1f }
        fun without(state: SceneState, feature: Feature) = state.copy(preferences = state.preferences.copy(hidden = setOf(feature)))
        for ((state, feature, yard) in listOf(Triple(warm, Feature.LAUNDRY, Yard(washing = 1f)), Triple(cold, Feature.SNOWMAN, Yard(snowman = 1f)), Triple(still.copy(date = LocalDate.of(2026, 10, 31)), Feature.FESTIVE, Yard(pumpkin = 1f)))) {
            val widget = land(state, null)
            val live = land(state, yard)
            val there = differing(widget, land(without(state, feature), null))
            assertTrue(there.size >= 3)
            assertEquals(there.map { widget.data[it] }, there.map { live.data[it] }, "$feature")
            assertEquals(there, differing(live, land(state, Yard())), "$feature")
        }
    }

    /** What the lake adds to the same one without the line changes by a pixel or two, on every day at another time. */
    @Test
    fun `washing is hung out piece by piece`() {
        val warm = still.copy(temperature = 20f, live = true)
        val days = generateSequence(warm) { it.copy(date = it.date.plusDays(1)) }.filter { Household(it).laundry }.take(6).toList()
        fun begins(day: SceneState) = (0..14 * 60).first { Household(day.copy(hour = 6f + it / 60f)).laundry } / 60f + 6f
        assertTrue(days.map(::begins).let { it.max() - it.min() > 0.5f && it.all { hour -> hour in 9.3f..11.7f } }, "${days.map(::begins)}")
        val from = begins(days[0]) - 0.02f
        val (with, without) = listOf(Preferences(Frequency.NEVER), Preferences(Frequency.NEVER, setOf(Feature.LAUNDRY))).map { likes -> LiveLake(view, LiveBench.running(days[0].copy(hour = from, preferences = likes), start)) }
        var last = emptySet<Int>()
        for (tick in 0..3000) {
            for (lake in listOf(with, without)) lake.draw(start + tick * 200L)
            val now = differing(with.levels, without.levels).toSet()
            assertTrue((now - last).size + (last - now).size <= 2, "${(now - last).size} pixels at once at tick $tick")
            last = now
        }
        assertTrue(last.size > 25, "${last.size} pixels of washing")
    }

    @Test
    fun `everything takes its time`() {
        val events = listOf<Triple<String, SceneState, (Yard) -> Float>>(
            Triple("snowman", still.copy(hour = 9f, temperature = -3f, snowCover = 0.2f, date = LocalDate.of(2027, 1, 20)), { it.snowman }),
            Triple("pumpkin", still.copy(hour = 23.8f, date = LocalDate.of(2026, 10, 24)), { it.pumpkin }),
            Triple("fir", still.copy(hour = 23.8f, date = LocalDate.of(2026, 11, 30)), { it.fir }),
            Triple("windows", still.copy(hour = 11f, temperature = 20f), { it.windows }),
        )
        val least = mapOf("snowman" to 0.95f, "pumpkin" to 0.95f, "fir" to 4.9f, "windows" to 0.06f)
        for ((name, first, value) in events) {
            val scene = LiveBench.running(first, 0)
            // Snow falls and it gets warmer, evenly.
            fun at(cycle: Int) = scene(cycle * 2000L).let { it.copy(snowCover = first.snowCover.let { snow -> if (snow > 0f) minOf(snow + cycle / 6000f, 0.8f) else 0f }, temperature = if (name == "windows") 20f + cycle / 1800f else it.temperature) }
            val tide = Tide()
            var state = tide.settle(at(0))
            var last = value(tide.drift(state, 0.0, true).yard)
            assertEquals(0f, last, name)
            val begun = ArrayList<Int>()
            for (cycle in 1..7 * 1800) {
                state = tide.follow(at(cycle), state, 1f / 1800)
                val now = value(tide.drift(state, 10.0, false).yard)
                assertTrue(abs(now - last) <= 0.01f, "$name leaps from $last to $now")
                if (now > 0f && now < 1f) begun += cycle
                last = now
            }
            assertEquals(1f, last, name)
            assertTrue(begun.size / 1800f >= least.getValue(name), "$name is there after ${begun.size / 1800f} hours")
        }
        // While nobody looks it is all done.
        assertEquals(1f, Tide().let { it.drift(it.settle(still.copy(date = LocalDate.of(2026, 12, 5))), 0.0, true) }.yard.fir)
    }

    @Test
    fun `leaves turn all through the day`() {
        val autumn = still.copy(live = true)
        for (day in 250L..340L) {
            val date = LocalDate.of(2026, 1, 1).plusDays(day)
            assertEquals(autumn.copy(hour = 23.999f, date = date).season(272, 325, 12), autumn.copy(hour = 0f, date = date.plusDays(1)).season(272, 325, 12), 0.001f)
        }
    }
}
