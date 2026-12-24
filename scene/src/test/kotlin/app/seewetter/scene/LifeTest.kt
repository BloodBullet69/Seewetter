package app.seewetter.scene

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LifeTest {
    private val year = (0L..364L).map { LocalDate.of(2026, 1, 1).plusDays(it) }

    private fun phase(y: Int, m: Int, d: Int, h: Int, min: Int) = Almanac.moonPhase(LocalDateTime.of(y, m, d, h, min).toEpochSecond(ZoneOffset.UTC))

    @Test
    fun `moon phase matches known eclipses and full moons`() {
        assertEquals(0.5f, phase(2025, 3, 14, 6, 55), 0.006f)
        assertEquals(0.5f, phase(2026, 12, 24, 1, 28), 0.006f)
        assertTrue(phase(2026, 8, 12, 17, 37).let { minOf(it, 1 - it) } < 0.006f)
    }

    @Test
    fun `full moon shines at midnight, a young moon has set`() {
        assertTrue(SceneState(0.5f, moonPhase = 0.5f).discs().any { it.moon })
        assertTrue(SceneState(1f, moonPhase = 0.08f).discs().none { it.moon })
        assertTrue(SceneState(21.3f, moonPhase = 0.12f).discs().any { it.moon })
    }

    @Test
    fun `the hearth burns in frost and snow at any hour and never in summer`() {
        for (h in 0..23) {
            assertTrue(Household(SceneState(h + 0.5f, temperature = -12f)).fire > 0.3f, "frost at $h")
            assertTrue(Household(SceneState(h + 0.5f, temperature = 0f, weather = Weather.Snow)).fire > 0.3f, "snow at $h")
            assertTrue(Household(SceneState(h + 0.5f, temperature = 22f, weather = Weather.HeavyRain)).fire < 0.1f, "summer at $h")
        }
        assertTrue(Household(SceneState(20f, temperature = 7f)).fire > Household(SceneState(13f, temperature = 7f)).fire)
    }

    @Test
    fun `windows open only in dry warmth`() {
        assertTrue(Household(SceneState(14f, temperature = 25f)).openWindows)
        assertFalse(Household(SceneState(14f, temperature = 25f, weather = Weather.HeavyRain)).openWindows)
        assertFalse(Household(SceneState(14f, temperature = 12f)).openWindows)
        assertFalse(Household(SceneState(3.5f, temperature = 25f)).openWindows)
    }

    @Test
    fun `no water animals on a frozen lake`() {
        for (date in year) for (h in 6..20) {
            val w = Wildlife(SceneState(h.toFloat(), date = date, temperature = -12f))
            assertTrue(Wildlife.Visitor.DUCKS !in w.visitors && Wildlife.Visitor.HERON !in w.visitors)
            if (h == 8) assertNull(w.next(Wildlife.Moment.FISH))
        }
    }

    @Test
    fun `most glances find the lake at rest`() {
        val seen = mutableMapOf<Wildlife.Visitor, Int>()
        val crowd = IntArray(4)
        fun walk(frequency: Frequency, note: (Set<Wildlife.Visitor>) -> Unit) {
            for (date in year) for (slot in 85..275) {
                val length = 12f + 4.2f * kotlin.math.sin(2 * Math.PI.toFloat() * (date.dayOfYear - 80) / 365f)
                val hour = slot / 12f
                val warmth = 9f - 9f * kotlin.math.cos(2 * Math.PI.toFloat() * (date.dayOfYear - 15) / 365f) + 4f * kotlin.math.sin((hour - 9f) / 12f * 3.14f)
                note(Wildlife(SceneState(hour, 13f - length / 2, 13f + length / 2, if (date.dayOfYear % 3 == 0) Weather.Overcast else Weather.Clear, date = date, temperature = warmth, preferences = Preferences(frequency))).visitors)
            }
        }
        walk(Frequency.NORMAL) { v -> crowd[v.size]++; v.forEach { seen.merge(it, 1, Int::plus) } }
        val total = crowd.sum()
        fun share(n: Int) = "%.1f%%".format(n * 100f / total)
        println("GLANCES none/one/two/three: " + crowd.joinToString { share(it) })
        println("GLANCES " + seen.entries.sortedByDescending { it.value }.joinToString { "${it.key} ${share(it.value)}" })
        assertTrue(crowd[0] > total * 0.7f && crowd[2] in total / 200..total / 20 && crowd[3] < total / 200)
        for (v in Wildlife.Visitor.entries) assertTrue((seen[v] ?: 0) in 1..total / 10, "$v ${seen[v]}")
        // Every step of the slider brings more life, and its end keeps its word.
        val calm = (0..100 step 20).map { percent -> var none = 0; val met = mutableSetOf<Wildlife.Visitor>(); walk(Frequency(percent)) { if (it.isEmpty()) none++; met += it }; println("GLANCES calm at $percent%: ${share(none)}, ${met.size} kinds"); none.toFloat() / total }
        assertEquals(1f, calm.first())
        assertTrue(calm.zipWithNext().all { (less, more) -> more < less - 0.05f }, "$calm")
        assertTrue(calm.last() < 0.12f, "$calm")
    }

    @Test
    fun `every switch really switches off`() {
        val all = Preferences(Frequency.OFTEN)
        for (date in year) for (h in listOf(1f, 6.5f, 13f, 19.8f, 22f)) for (t in listOf(-10f, 20f)) {
            val s = SceneState(h, date = date, temperature = t, snowCover = if (t < 0) 1f else 0f, preferences = all)
            for (v in Wildlife.Visitor.entries) assertTrue(v !in Wildlife(s.copy(preferences = all.copy(hidden = setOf(v.feature)))).visitors)
            val bare = s.copy(preferences = Preferences(Frequency.OFTEN, Feature.entries.toSet()))
            val home = Household(bare)
            assertTrue(home.fire == 0f && home.lamps.all { it == 0f } && !home.laundry && home.snowman == 0f && home.treeLights == 0f && !home.pumpkin && home.fireworks == 0f)
            val wild = Wildlife(bare)
            assertTrue(wild.visitors.isEmpty() && wild.balloon == null && wild.fireflies == 0f)
        }
        val bare = SceneState(20f, preferences = Preferences(hidden = Feature.entries.toSet()))
        assertNull(Wildlife(bare).next(Wildlife.Moment.FISH))
        for (hour in 0..23) Condition.text(SceneState(hour + 0.4f, 8.4f, 16.1f, weather = Weather.Partly, date = LocalDate.of(2026, 12, 24))).let { assertTrue(it.endsWith("Heiligabend") || it.startsWith("Sonnen"), "$it at $hour") }
        assertEquals("Sonnig", Condition.text(SceneState(12f, date = LocalDate.of(2026, 4, 5), moonPhase = 0f, preferences = Preferences(hidden = setOf(Feature.HOLIDAY_NAMES)))))
    }

    @Test
    fun `rare moments stay rare`() {
        fun perHour(moment: Wildlife.Moment, state: (LocalDate) -> SceneState) = year.sumOf { d -> val w = Wildlife(state(d)); (0 until Loop.TICKS_PER_HOUR).count { w.now(moment, it)?.age == 0 } } / 365f
        val evening = perHour(Wildlife.Moment.FISH) { SceneState(20f, date = it) }
        val noon = perHour(Wildlife.Moment.FISH) { SceneState(13f, date = it) }
        println("GLANCES fish per hour: noon $noon, evening $evening")
        assertTrue(noon < 3f && evening in 4f..12f, "fish $noon at noon, $evening in the evening")
        fun stars(date: LocalDate) = (0..5).sumOf { h -> val w = Wildlife(SceneState(h * 0.7f, date = date)); (0 until Loop.TICKS_PER_HOUR).count { w.now(Wildlife.Moment.SHOOTING_STAR, it)?.age == 0 } } / 6f
        println("GLANCES shooting stars per hour: ${stars(LocalDate.of(2026, 3, 1))} usually, ${stars(LocalDate.of(2026, 8, 12))} in August")
        assertTrue(stars(LocalDate.of(2026, 3, 1)) < 5f && stars(LocalDate.of(2026, 8, 12)) > 9f)
        assertNull(Wildlife(SceneState(13f)).next(Wildlife.Moment.SHOOTING_STAR))
        assertNull(Wildlife(SceneState(1f, weather = Weather.Overcast)).next(Wildlife.Moment.SHOOTING_STAR))
    }

    @Test
    fun `the line under the place names the weather`() {
        fun line(hour: Float, weather: Weather = Weather.Clear, date: LocalDate = LocalDate.of(2026, 5, 5), wind: Float = 0f, moon: Float = 0f) = Condition.text(SceneState(hour, weather = weather, date = date, wind = wind, moonPhase = moon))
        assertEquals("Sonnig", line(12f))
        assertEquals("Klare Nacht", line(23f))
        assertEquals("Sonnenuntergang 20:00", line(19.5f))
        assertEquals("Sonnenaufgang 6:36", line(6.5f))
        assertEquals("Nebel", line(19.5f, Weather.Fog))
        assertEquals("Starker Regen", line(12f, Weather.HeavyRain))
        assertEquals("Sturm und Regen", line(12f, Weather.HeavyRain, wind = -0.9f))
        assertEquals("Sturm", line(12f, wind = 0.9f))
        assertEquals("Gewitter", line(12f, Weather.Thunder, wind = 0.9f))
        assertEquals("Klare Nacht · Neujahr", line(0.2f, date = LocalDate.of(2027, 1, 1)))
        assertEquals("Schneefall", line(12f, Weather.Snow))
        assertEquals("Schneefall · Neujahr", line(12f, Weather.Snow, LocalDate.of(2027, 1, 1)))
        assertEquals("Starker Schneefall", line(12f, Weather.HeavySnow, LocalDate.of(2027, 1, 1)))
    }

    @Test
    fun `easter falls on the known sundays`() {
        for (d in listOf(LocalDate.of(2024, 3, 31), LocalDate.of(2025, 4, 20), LocalDate.of(2026, 4, 5), LocalDate.of(2027, 3, 28), LocalDate.of(2038, 4, 25))) assertEquals(d, Condition.easter(d.year))
    }

    @Test
    fun `seasons wrap around the year`() {
        assertEquals(1f, SceneState(12f, date = LocalDate.of(2027, 1, 5)).season(320, 60))
        assertEquals(1f, SceneState(12f, date = LocalDate.of(2026, 12, 10)).season(320, 60))
        assertEquals(0f, SceneState(12f, date = LocalDate.of(2026, 7, 1)).season(320, 60))
    }

    @Test
    fun `tree lights, pumpkin and fireworks keep their dates`() {
        assertTrue(Household(SceneState(19f, 8f, 16.3f, date = LocalDate.of(2026, 12, 23))).treeLights > 0.5f)
        assertEquals(0f, Household(SceneState(22f, date = LocalDate.of(2026, 7, 1))).treeLights)
        // Over the holidays the tree shines by day and by night, before and after them only on dark evenings and mornings.
        for (hour in 0..23) for (day in 24..26) assertEquals(1f, Household(SceneState(hour + 0.5f, 8.4f, 16.1f, date = LocalDate.of(2026, 12, day))).treeLights)
        for (date in listOf(LocalDate.of(2026, 12, 23), LocalDate.of(2026, 12, 27))) for (hour in listOf(3f, 12f)) assertEquals(0f, Household(SceneState(hour, 8.4f, 16.1f, date = date)).treeLights)
        assertTrue(Household(SceneState(12f, date = LocalDate.of(2026, 12, 5))).tree && !Household(SceneState(12f, date = LocalDate.of(2027, 1, 7))).tree)
        assertTrue(Household(SceneState(0.1f, date = LocalDate.of(2027, 1, 1))).fireworks > 0.5f)
        assertEquals(0f, Household(SceneState(0.1f, date = LocalDate.of(2027, 1, 2))).fireworks)
        assertTrue(Household(SceneState(19f, date = LocalDate.of(2026, 10, 31))).pumpkin)
    }

    @Test
    fun `every kind of day renders with four levels`() {
        val weathers = listOf(Weather.Clear, Weather.Shower, Weather.Fog, Weather.Thunder, Weather.Snow)
        val states = (0 until 240).map { i ->
            SceneState((i * 7 % 240) / 10f, 5f + i % 4, 16.2f + i % 6, weathers[i % 5], (i % 29) / 29f, i * 37, i % 3 == 0, -20f + i % 60, (i % 21 - 10) / 10f, year[i * 13 % 365], (i % 4) / 3f, (i % 5) / 4f)
        }
        states.parallelStream().forEach { s -> assertTrue(SceneRenderer.landscape(s).levels.data.all { it in 0..3 }, "$s") }
    }

    @Test
    fun `moon glides through the night without jumps`() {
        for (p in listOf(0.1f, 0.3f, 0.5f, 0.8f)) for (m in 0 until 1439) {
            val a = SceneState(m / 60f, moonPhase = p).discs().firstOrNull { it.moon }
            val b = SceneState((m + 1) / 60f, moonPhase = p).discs().firstOrNull { it.moon }
            if (a != null && b != null) assertTrue(abs(a.x - b.x) < 2f && abs(a.y - b.y) < 3f, "phase $p minute $m")
        }
        assertNotNull(SceneState(1f).discs().firstOrNull { it.moon })
    }

    @Test
    fun `settings of older versions keep their meaning`() {
        assertEquals(listOf(0f, 0.4545f, 1f, 2.2f), listOf("NEVER", "RARE", "NORMAL", "OFTEN").map { Math.round(checkNotNull(Frequency.of(it)).factor * 10000) / 10000f })
        assertEquals(Frequency(75), Frequency.of("75")); assertEquals(Frequency(100), Frequency.of("900")); assertNull(Frequency.of("SOMETIMES")); assertNull(Frequency.of(null))
    }
}
