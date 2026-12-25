package app.seewetter.weather

import app.seewetter.scene.Clock
import app.seewetter.scene.Condition
import app.seewetter.scene.SceneRenderer
import app.seewetter.scene.Sign
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WeatherTest {
    private val berlin = ZoneId.of("Europe/Berlin")
    private val sample = checkNotNull(javaClass.getResource("/berlin.json")).readText()
    private val noon = Instant.parse("2026-12-23T11:00:00Z")

    private fun hour(time: Instant, temperature: Float = 10f, code: Int = 0, cover: Float = 0f, wind: Float = 5f, from: Float = 270f, snow: Float = 0f, sight: Float? = if (code == 45 || code == 48) 400f else 20_000f) =
        Hour(time, temperature, code, 0f, cover, sight, wind, wind, from, snow)

    /** Hours around [day] in Berlin, sunrise at six and sunset at eight. */
    private fun forecast(day: LocalDate, make: (Instant) -> Hour): Forecast {
        val start = day.minusDays(3).atStartOfDay(berlin).toInstant()
        val end = day.plusDays(2).atStartOfDay(berlin).toInstant()
        val hours = generateSequence(start) { it.plusSeconds(3600) }.takeWhile { it < end }.map(make).toList()
        return Forecast(berlin, hours, (-3L..1L).associate { day.plusDays(it).let { d -> d to Sun(d.atTime(6, 0).atZone(berlin).toInstant(), d.atTime(20, 0).atZone(berlin).toInstant()) } }, start)
    }

    @Test
    fun `reads a real answer`() {
        val f = OpenMeteo.parse(sample, noon)
        assertEquals(120, f.hours.size)
        assertEquals(5, f.sun.size)
        assertEquals(berlin, f.zone)
        assertTrue(f.covers(noon))
        val scene = DayTimeline(f).scene(noon)
        assertEquals(12f, scene.hour)
        assertTrue(scene.sunrise in 8.1f..8.4f && scene.sunset in 15.7f..16.1f, "${scene.sunrise} ${scene.sunset}")
        assertTrue(scene.moonPhase in 0.46f..0.5f)
        assertEquals(24, DayTimeline(f).bars(scene.date).size)
        SceneRenderer.landscape(scene)
    }

    @Test
    fun `felt temperature falls back to the measured one`() {
        val old = OpenMeteo.parse(sample, noon)
        assertEquals(DayTimeline(old).scene(noon).temperature, DayTimeline(old).felt(noon), 0.01f)
        val times = Regex("\"time\":\\[[^]]*]").find(sample)!!.value.count { it == ',' } + 1
        val fresh = OpenMeteo.parse(sample.replaceFirst("\"temperature_2m\":[", "\"apparent_temperature\":[${List(times) { "-7.5" }.joinToString(",")}],\"temperature_2m\":["), noon)
        assertEquals(-7.5f, DayTimeline(fresh).felt(noon))
    }

    @Test
    fun `asks for the kilometre, not for the address`() {
        val url = OpenMeteo.forecastUrl(52.123456, 13.987654)
        assertTrue("latitude=52.12&longitude=13.99&" in url, url)
    }

    @Test
    fun `gaps and errors`() {
        val holes = sample.replaceFirst(Regex("\"temperature_2m\":\\[[^,]+,"), "\"temperature_2m\":[null,").replace(Regex("\"visibility\":\\[[^]]*]"), "\"visibility\":[]")
        val f = OpenMeteo.parse(holes, noon)
        assertEquals(119, f.hours.size)
        assertEquals(null, f.hours[5].visibility)
        assertFailsWith<IllegalStateException> { OpenMeteo.parse("""{"error":true,"reason":"too many requests"}""", noon) }
        assertEquals(emptyList(), OpenMeteo { """{"generationtime_ms":0.5}""" }.search("Xyzzy"))
        assertEquals(emptyList(), OpenMeteo { error("must not ask") }.search("  "))
    }

    @Test
    fun `finds places`() {
        val places = OpenMeteo { url -> assertTrue("name=Bad+T%C3%B6lz" in url, url); """{"results":[{"name":"Bad Tölz","latitude":47.76,"longitude":11.56,"admin1":"Bayern","country":"Deutschland"}]}""" }.search("Bad Tölz")
        assertEquals(Place("Bad Tölz", "Bayern, Deutschland", 47.76, 11.56), places.single())
    }

    @Test
    fun `every code gets its name`() {
        fun name(code: Int, cover: Float = 100f): String = LocalDate.of(2026, 5, 5).let { d -> Condition.text(DayTimeline(forecast(d) { hour(it, code = code, cover = cover) }).scene(d.atTime(12, 0).atZone(berlin).toInstant())) }
        val expected = mapOf(
            0 to "Sonnig", 1 to "Heiter", 2 to "Wolkig", 3 to "Bedeckt", 45 to "Nebel", 48 to "Nebel", 51 to "Nieselregen", 55 to "Nieselregen", 61 to "Leichter Regen", 63 to "Regen", 65 to "Starker Regen",
            71 to "Leichter Schneefall", 73 to "Schneefall", 75 to "Starker Schneefall", 81 to "Regen", 82 to "Starker Regen", 86 to "Starker Schneefall", 95 to "Gewitter", 99 to "Gewitter",
        )
        assertEquals(expected, expected.mapValues { name(it.key) })
        assertEquals("Schauer", name(80, 60f))
    }

    @Test
    fun `fog needs poor visibility`() {
        val at = LocalDate.of(2026, 11, 5).atTime(12, 0).atZone(berlin).toInstant()
        fun fog(code: Int, sight: Float?) = WeatherCodes.weather(hour(at, code = code, sight = sight)).fog
        assertEquals(1f, fog(45, 600f)); assertEquals(1f, fog(45, null)); assertEquals(1f, fog(3, 150f))
        assertTrue(fog(45, 8000f) in 0.2f..0.4f); assertEquals(0f, fog(3, 5000f)); assertEquals(0f, fog(63, 200f)); assertEquals(0f, fog(3, null))
    }

    @Test
    fun `days with 23 and 25 hours keep 24 bars`() {
        for (day in listOf(LocalDate.of(2026, 3, 29), LocalDate.of(2026, 10, 25), LocalDate.of(2026, 6, 1))) {
            val f = forecast(day) { t -> hour(t, temperature = t.atZone(berlin).hour.toFloat()) }
            val bars = DayTimeline(f).bars(day)
            assertEquals(24, bars.size)
            for (h in 3..23) assertEquals(h.toFloat(), bars[h].temperature, "$day $h")
            var at = day.atStartOfDay(berlin).toInstant()
            while (at.atZone(berlin).toLocalDate() == day) { val s = DayTimeline(f).scene(at); assertEquals(at.atZone(berlin).hour, s.hour.toInt()); at = at.plus(Duration.ofMinutes(20)) }
        }
    }

    /** The real sun keeps its time while clocks are changed, and in June it sets shortly before midnight. */
    @Test
    fun `a live lake knows neither midnight nor summer time`() {
        for (day in listOf(LocalDate.of(2026, 3, 29), LocalDate.of(2026, 10, 25), LocalDate.of(2026, 6, 20))) for ((rise, set) in listOf(5L to 18L, 1L to 22L)) {
            val known = forecast(day) { hour(it) }
            fun at(date: LocalDate, hour: Long) = date.atStartOfDay(ZoneOffset.UTC).toInstant() + Duration.ofHours(hour)
            val timeline = DayTimeline(Forecast(berlin, known.hours, known.sun.mapValues { (date, _) -> Sun(at(date, rise), at(date, set)) }, known.fetched))
            fun sinceNoon(minute: Long, live: Boolean) = (at(day, -4) + Duration.ofMinutes(minute)).let { if (live) timeline.live(it) else timeline.scene(it) }.let { it.hour - it.noon }
            val steps = (1L..60 * 26).map { minute -> sinceNoon(minute, true) - sinceNoon(minute - 1, true) }
            // One day of the sun ends twelve hours after noon and the next one begins twelve hours before it.
            assertEquals(1, steps.count { it < -23.9f })
            assertTrue(steps.all { abs(it - 1 / 60f) < 0.001f || abs(it - 1 / 60f + 24f) < 0.001f }, "$day: ${steps.max()}")
            if (day.monthValue != 6) assertTrue((1L..60 * 26).any { abs(sinceNoon(it, false) - sinceNoon(it - 1, false)) in 0.9f..1.1f }, "by the calendar the sun leaps on $day")
            val noon = at(day, 11)
            assertEquals(timeline.scene(noon).sunset, timeline.live(noon).sunset, 0.001f)
            assertEquals(timeline.scene(noon).sunrise, timeline.live(noon).sunrise, 0.001f)
        }
    }

    @Test
    fun `the lake freezes after days of frost and not in one night`() {
        val day = LocalDate.of(2027, 1, 20)
        val evening = day.atTime(20, 0).atZone(berlin).toInstant()
        assertEquals(1f, DayTimeline(forecast(day) { hour(it, -9f) }).scene(evening).ice)
        assertEquals(0f, DayTimeline(forecast(day) { hour(it, if (it > evening.minus(Duration.ofHours(8))) -8f else 3f) }).scene(evening).ice)
        assertTrue(DayTimeline(forecast(day) { hour(it, if (it.atZone(berlin).hour in 12..15) 1f else -8f) }).scene(day.atTime(14, 0).atZone(berlin).toInstant()).ice > 0.9f)
    }

    @Test
    fun `west wind blows to the left and storms are named`() {
        val day = LocalDate.of(2026, 5, 5)
        val at = day.atTime(12, 0).atZone(berlin).toInstant()
        fun scene(wind: Float, from: Float) = DayTimeline(forecast(day) { hour(it, wind = wind, from = from) }).scene(at)
        assertTrue(scene(20f, 270f).wind in -0.4f..-0.1f)
        assertTrue(scene(20f, 90f).wind > 0.1f)
        assertEquals("Windig", Condition.text(scene(45f, 250f)))
        assertEquals("Sturm", Condition.text(scene(75f, 250f)))
    }

    @Test
    fun `outside the forecast nothing breaks`() {
        val f = OpenMeteo.parse(sample, noon)
        assertFalse(f.covers(noon.plus(Duration.ofDays(9))))
        DayTimeline(f).scene(noon.plus(Duration.ofDays(9)))
        DayTimeline(f).scene(noon.minus(Duration.ofDays(9)))
    }

    @Test
    fun `the hours ahead run into tomorrow`() {
        for (day in listOf(LocalDate.of(2026, 3, 28), LocalDate.of(2026, 3, 29), LocalDate.of(2026, 10, 24), LocalDate.of(2026, 10, 25), LocalDate.of(2026, 6, 1))) for (hour in listOf(0, 1, 2, 11, 18, 22, 23)) {
            val f = forecast(day) { t -> t.atZone(berlin).let { hour(t, temperature = it.hour + if (it.toLocalDate() > day) 100f else 0f) } }
            val expected = List(24) { i -> (hour + 1 + i).let { it % 24 + if (it >= 24) 100f else 0f } }
            val ahead = checkNotNull(DayTimeline(f).ahead(day, hour, 24))
            // The hour that spring leaves out borrows from its neighbour.
            assertTrue(ahead.indices.count { ahead[it].temperature != expected[it] } <= 1 && ahead.size == 24, "$day $hour: ${ahead.map { it.temperature }}")
        }
    }

    @Test
    fun `an old forecast looks ahead as far as it can`() {
        val day = LocalDate.of(2026, 6, 1)
        val f = forecast(day) { hour(it, 5f) }
        val last = f.hours.last().time.atZone(berlin)
        assertEquals(12, DayTimeline(f).ahead(last.toLocalDate(), last.hour - 12, 24)?.size)
        assertEquals(null, DayTimeline(f).ahead(last.toLocalDate(), last.hour - 3, 24))
    }

    @Test
    fun `notes tell what is due and how much`() {
        val day = LocalDate.of(2026, 6, 1)
        fun at(h: Int, minute: Int = 0) = day.atTime(h, minute).atZone(berlin).toInstant()
        fun told(now: Instant, make: (Instant, Int) -> Hour) = DayTimeline(forecast(day) { t -> make(t, Duration.between(at(0), t).toHours().toInt()) }).notes(now).filter { it.sign != Sign.SUNRISE && it.sign != Sign.SUNSET }.map { "${it.sign} ${it.text(Clock.GERMAN)}" }
        assertEquals(emptyList(), told(at(13)) { t, _ -> hour(t) })
        assertEquals(listOf("RAIN 7 L ab 15 Uhr"), told(at(13, 20)) { t, h -> hour(t, code = if (h in 15..18) 63 else 3).copy(precipitation = if (h in 15..18) 1.75f else 0f) })
        // Half of the hour that has begun is over; a break of one hour does not end the rain.
        assertEquals(listOf("RAIN 2,5 L bis 17 Uhr"), told(at(13, 30)) { t, h -> hour(t, code = 61).copy(precipitation = if (h in listOf(13, 14, 16, 22)) 1f else 0f) })
        assertEquals(listOf("SNOW 6 cm bis 15 Uhr", "WIND 55 km/h ab 20 Uhr"), told(at(12)) { t, h -> hour(t, code = if (h in 12..14) 73 else 3).copy(precipitation = if (h in 12..14) 3f else 0f, freshSnow = if (h in 12..14) 2f else 0f, gusts = if (h == 20) 53f else 20f) })
        // Answers of version 1.0 know no fresh snow.
        assertEquals(listOf("SNOW 4 cm ab 14 Uhr"), told(at(12)) { t, h -> hour(t, code = if (h in 14..15) 73 else 3).copy(precipitation = if (h in 14..15) 3f else 0f) })
        assertEquals(listOf("THUNDER ab 17 Uhr", "RAIN 12 L ab 17 Uhr", "WIND 80 km/h"), told(at(12)) { t, h -> hour(t, code = if (h == 17) 95 else 3).copy(precipitation = if (h == 17) 12f else 0f, gusts = 81f) })
        // In the evening the night still counts, the day after tomorrow does not.
        assertEquals(listOf("RAIN 3 L ab 3 Uhr"), told(at(20)) { t, h -> hour(t, code = 61).copy(precipitation = if (h == 27 || h == 40) 3f else 0f) })
        assertEquals(emptyList(), told(at(13)) { t, h -> hour(t).copy(precipitation = if (h == 15) 0.1f else 0f) })
    }

    @Test
    fun `the next change of the sun and strong sunlight`() {
        val day = LocalDate.of(2026, 6, 1)
        fun notes(h: Int, uv: Float = 0f) = DayTimeline(forecast(day) { t -> hour(t).copy(uv = if (t.atZone(berlin).hour in 11..15) uv else 0f) }).notes(day.atTime(h, 0).atZone(berlin).toInstant()).map { "${it.sign} ${it.text(Clock.GERMAN)}" }
        assertEquals(listOf("SUNRISE 6:00"), notes(3)); assertEquals(listOf("SUNSET 20:00"), notes(12)); assertEquals(listOf("SUNRISE 6:00"), notes(22))
        assertEquals(listOf("UV UV 7 ab 11 Uhr", "SUNSET 20:00"), notes(8, 7.2f)); assertEquals(listOf("UV UV 6 bis 16 Uhr", "SUNSET 20:00"), notes(13, 5.6f)); assertEquals(listOf("SUNSET 20:00"), notes(13, 5.4f))
        assertEquals("8:05 pm", Clock.ENGLISH.exact(java.time.LocalTime.of(20, 5)))
    }

    @Test
    fun `the sign tells the same amount as the hours below`() {
        val day = LocalDate.of(2026, 6, 1)
        val f = forecast(day) { t -> t.atZone(berlin).hour.let { h -> hour(t, code = if (h in 13..16 || h == 22) 63 else 3).copy(precipitation = if (h in 13..16) 1.2f else if (h == 22) 4f else 0f) } }
        for ((h, minute, told) in listOf(Triple(10, 0, "4,8"), Triple(13, 30, "4,2"), Triple(18, 0, "4"))) {
            val now = day.atTime(h, minute).atZone(berlin).toInstant()
            val line = DayTimeline(f)
            val sign = line.notes(now).first { it.sign == Sign.RAIN }.text(Clock.GERMAN)
            val hours = checkNotNull(line.ahead(day, h, 20))
            val spell = (if (h == 13) checkNotNull(line.current(now)).litres else 0f) + hours.dropWhile { it.litres < 0.1f }.takeWhile { it.litres >= 0.1f }.sumOf { it.litres.toDouble() }.toFloat()
            assertTrue(sign.startsWith(app.seewetter.scene.total(spell) + " L"), "$h: $sign, below $spell, expected about $told")
        }
    }
}
