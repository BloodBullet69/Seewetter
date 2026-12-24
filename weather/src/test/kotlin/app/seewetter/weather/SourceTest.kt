package app.seewetter.weather

import java.time.Instant
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SourceTest {
    private val start = Instant.parse("2026-12-20T23:00:00Z")

    /** An answer with a column for every service: values by service, the same for all hours unless told otherwise. */
    private fun answer(vararg voices: Pair<String, Map<String, (Int) -> Any?>>): Forecast {
        val hours = 0 until 144
        fun row(value: (Int) -> Any?) = hours.joinToString(",", "[", "]") { "${value(it)}" }
        val days = (0L..5L).map { start.epochSecond + it * 86_400 }
        val columns = voices.flatMap { (name, values) -> values.map { (key, value) -> "\"$key$name\":${row(value)}" } }
        val sun = voices.joinToString(",") { (name, _) -> "\"sunrise$name\":${days.map { it + 8 * 3600 }},\"sunset$name\":${days.map { it + 16 * 3600 }}" }
        return OpenMeteo.parse("""{"timezone":"Europe/Berlin","hourly":{"time":${row { start.epochSecond + it * 3600L }},${columns.joinToString(",")}},"daily":{"time":$days,$sun}}""", start)
    }

    private fun voice(temperature: Any?, code: Any?, litres: Any?, vararg more: Pair<String, Any?>) =
        (mapOf("temperature_2m" to temperature, "weather_code" to code, "precipitation" to litres) + more).mapValues { (_, value) -> { _: Int -> value } }

    @Test
    fun `asks for the chosen services and always for a spare one`() {
        assertFalse("models" in OpenMeteo.forecastUrl(53.0, 8.0))
        assertFalse("models" in OpenMeteo.forecastUrl(53.0, 8.0, Source.AUTO))
        assertTrue(OpenMeteo.forecastUrl(53.0, 8.0, Source.DWD).endsWith("&models=icon_seamless,best_match"))
        assertTrue(OpenMeteo.forecastUrl(53.0, 8.0, Source.TOGETHER).endsWith("&models=icon_seamless,ecmwf_ifs,ukmo_seamless,best_match"))
    }

    @Test
    fun `one service is taken at its word, the spare one only fills gaps`() {
        val f = answer("_icon_seamless" to voice(4.0, 61, 1.0, "visibility" to null, "uv_index" to null), "_best_match" to voice(9.0, 3, 0.0, "visibility" to 700, "uv_index" to 5.0))
        val hour = f.hours[10]
        assertEquals(4f, hour.temperature); assertEquals(61, hour.code); assertEquals(1f, hour.precipitation); assertEquals(700f, hour.visibility); assertEquals(5f, hour.uv)
        // A service that has nothing to say about this place does not leave the widget empty.
        assertEquals(9f, answer("_icon_seamless" to voice(null, null, null), "_best_match" to voice(9.0, 3, 0.0)).hours[10].temperature)
    }

    @Test
    fun `together they give the mean temperature and decide on rain by majority`() {
        fun three(a: Double, b: Double, c: Double) = answer(
            "_icon_seamless" to voice(4.0, if (a > 0) 61 else 2, a, "wind_gusts_10m" to 30.0), "_ecmwf_ifs" to voice(5.0, if (b > 0) 63 else 3, b, "wind_gusts_10m" to 60.0),
            "_ukmo_seamless" to voice(9.0, if (c > 0) 65 else 0, c, "wind_gusts_10m" to 45.0), "_best_match" to voice(-50.0, 95, 40.0, "wind_gusts_10m" to 200.0),
        ).hours[10]
        assertEquals(6f, three(0.0, 0.0, 0.0).temperature)
        assertEquals(45f, three(0.0, 0.0, 0.0).gusts)
        // One of three sees rain: it stays dry, and the sky is that of the first who says so.
        assertEquals(0f to 2, three(0.0, 0.0, 6.0).let { it.precipitation to it.code })
        assertEquals(0f to 3, three(6.0, 0.0, 0.0).let { it.precipitation to it.code })
        // Two of three: it rains as much as the one in the middle says, and what falls is told by the same.
        assertEquals(1.5f to 63, three(4.0, 1.5, 0.0).let { it.precipitation to it.code })
        assertEquals(2f to 61, three(2.0, 1.5, 9.0).let { it.precipitation to it.code })
    }

    @Test
    fun `snow and its amount come from the same service`() {
        fun values(t: Double, code: Int, litres: Double, snow: Double) = voice(t, code, litres, "snowfall" to snow)
        val hour = answer("_icon_seamless" to values(0.4, 61, 2.0, 0.0), "_ecmwf_ifs" to values(-0.2, 73, 1.8, 1.26), "_ukmo_seamless" to values(-0.5, 73, 1.2, 0.8), "_best_match" to values(0.0, 0, 0.0, 0.0)).hours[10]
        assertEquals(Triple(73, 1.8f, 1.26f), Triple(hour.code, hour.precipitation, hour.freshSnow))
    }

    @Test
    fun `a missing voice does not spoil the rest`() {
        val f = answer("_icon_seamless" to voice(4.0, 3, 0.0), "_ecmwf_ifs" to voice(6.0, 61, 1.0), "_ukmo_seamless" to voice(null, null, null), "_best_match" to voice(0.0, 0, 0.0))
        // Of two only what both see counts as rain.
        assertEquals(Triple(5f, 0f, 3), f.hours[10].let { Triple(it.temperature, it.precipitation, it.code) })
        assertEquals(ZoneId.of("Europe/Berlin"), f.zone)
        assertEquals(6, f.sun.size)
        DayTimeline(f).run { bars(start.plusSeconds(86_400).atZone(f.zone).toLocalDate()); notes(start.plusSeconds(100_000)) }
    }
}
