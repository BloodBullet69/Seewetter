package app.seewetter.scene

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SceneRendererTest {
    private val weathers = listOf(Weather.Clear, Weather.Partly, Weather.Overcast, Weather.Fog, Weather.Drizzle, Weather.HeavyRain, Weather.Snow, Weather.Thunder)

    private fun card(temperature: Int, hour: Float = 12f) =
        Card(SceneState(hour), "Ort", "Sonnig", temperature, List(24) { HourValue(it.toFloat(), false) }, hour.toInt())

    private fun channels(argb: Int) = listOf(argb shr 16 and 255, argb shr 8 and 255, argb and 255)

    private fun luminance(argb: Int) = channels(argb).map { it / 255.0 }.map { if (it <= 0.04045) it / 12.92 else Math.pow((it + 0.055) / 1.055, 2.4) }
        .let { 0.2126 * it[0] + 0.7152 * it[1] + 0.0722 * it[2] }

    @Test
    fun `never more than four colours in any weather at any hour`() {
        for (weather in weathers) for (hour in 0..23 step 3) {
            assertTrue(SceneRenderer.landscape(SceneState(hour + 0.4f, weather = weather)).argb().toSet().size <= 4, "$weather at $hour")
        }
    }

    @Test
    fun `colours glide without jumps over a summer and a winter day`() {
        for ((rise, set) in listOf(5f to 21.6f, 8.3f to 16.3f)) for (minute in 0 until 1439) {
            val a = SceneState(minute / 60f, rise, set).light().palette
            val b = SceneState((minute + 1) / 60f, rise, set).light().palette
            for (level in 0..3) channels(a[level]).zip(channels(b[level])).forEach { (p, q) -> assertTrue(abs(p - q) <= 8, "minute $minute level $level: $p to $q") }
        }
    }

    @Test
    fun `midnight joins without a jump`() {
        assertEquals(SceneState(23.99f).light().palette.mid, SceneState(0f).light().palette.mid)
        val late = SceneState(23.99f).discs().single()
        val early = SceneState(0f).discs().single()
        assertTrue(abs(late.x - early.x) < 1f && abs(late.y - early.y) < 1f)
    }

    @Test
    fun `text stays readable on every palette`() {
        for (weather in weathers) for (step in 0 until 96) {
            val p = SceneState(step / 4f, weather = weather).light().palette
            fun contrast(a: Int, b: Int) = (maxOf(luminance(a), luminance(b)) + 0.05) / (minOf(luminance(a), luminance(b)) + 0.05)
            assertTrue(contrast(p.glow, p.mid) >= 3.0, "$weather at ${step / 4f}: ${contrast(p.glow, p.mid)}")
            assertTrue(contrast(p.light, p.dark) >= 3.0, "labels, $weather at ${step / 4f}: ${contrast(p.light, p.dark)}")
        }
    }

    @Test
    fun `same state gives the same picture`() {
        val state = SceneState(9.3f, weather = Weather.HeavyRain, tick = 17)
        assertContentEquals(SceneRenderer.landscape(state).levels.data, SceneRenderer.landscape(state).levels.data)
    }

    @Test
    fun `extreme temperatures and hours render`() {
        for (t in listOf(-25, -9, 0, 9, 41, 104)) SceneRenderer.card(card(t))
        for (h in listOf(0f, 23.99f)) SceneRenderer.card(card(5, h))
    }

    @Test
    fun `winter morning at seven is still dark`() {
        assertTrue(SceneState(7f, sunrise = 8.3f, sunset = 16.3f).daylight < 0.05f)
    }
}
