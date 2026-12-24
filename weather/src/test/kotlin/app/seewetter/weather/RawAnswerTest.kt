package app.seewetter.weather

import app.seewetter.scene.Clock
import app.seewetter.scene.Condition
import app.seewetter.scene.Sign
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Answers in the form in which Open-Meteo gives them: rain, snow, thunder, gusts and sunlight at 14:00 tell what
 * happened from 13:00 to 14:00, while temperature, clouds and fog are those of 14:00 itself.
 */
class RawAnswerTest {
    private val berlin = ZoneId.of("Europe/Berlin")
    private val day = LocalDate.of(2026, 12, 24)
    private fun at(hour: Int, minute: Int = 0) = day.atStartOfDay(berlin).plusHours(hour.toLong()).plusMinutes(minute.toLong()).toInstant()

    /** [code] and the other columns by the hour of the day at which the answer lists them; from 24 on it is tomorrow. */
    private fun answer(temperature: Float = 5f, cover: Int = 100, code: (Int) -> Int = { 3 }, litres: (Int) -> Double = { 0.0 }, snow: ((Int) -> Double)? = { 0.0 }, gusts: (Int) -> Double = { 10.0 }, uv: (Int) -> Double = { 0.0 }): Forecast {
        val hours = -72 until 72
        fun row(value: (Int) -> Any) = hours.joinToString(",", "[", "]") { "${value(it)}" }
        val days = (-3..2).map { day.plusDays(it.toLong()) }
        fun sun(hour: Int) = days.map { it.atTime(hour, 0).atZone(berlin).toEpochSecond() }
        return OpenMeteo.parse(
            """{"timezone":"Europe/Berlin","hourly":{"time":${row { at(it).epochSecond }},"temperature_2m":${row { temperature }},"weather_code":${row(code)},"precipitation":${row(litres)},"cloud_cover":${row { cover }},
                "wind_speed_10m":${row { 5 }},"wind_gusts_10m":${row(gusts)},"uv_index":${row(uv)}${if (snow == null) "" else ",\"snowfall\":${row(snow)}"}},
                "daily":{"time":${sun(0)},"sunrise":${sun(8)},"sunset":${sun(16)}}}""", at(0),
        )
    }

    private fun Forecast.told(now: Instant) = DayTimeline(this).notes(now).filter { it.sign != Sign.SUNRISE && it.sign != Sign.SUNSET }.map { "${it.sign} ${it.text(Clock.GERMAN)}" }
    private fun Forecast.words(now: Instant) = Condition.weather(DayTimeline(this).scene(now))

    @Test
    fun `the picture rains in the hour in which it rains`() {
        // It rains from 13 to 15 o'clock, so the answer has it at 14 and 15.
        val f = answer(code = { if (it in 14..15) 63 else 3 }, litres = { if (it in 14..15) 2.0 else 0.0 })
        assertEquals(listOf("Bedeckt", "Regen", "Regen", "Bedeckt"), listOf(at(12, 20), at(13, 20), at(14, 20), at(15, 20)).map { f.words(it) })
        assertEquals(listOf("RAIN 4 L ab 13 Uhr"), f.told(at(11)))
        assertEquals(listOf(13, 14), DayTimeline(f).bars(day).withIndex().filter { it.value.wet }.map { it.index })
    }

    @Test
    fun `clouds and fog keep their hour`() {
        val f = answer(cover = 20, code = { if (it == 13) 3 else 0 })
        assertEquals("Bedeckt", f.words(at(13)))
        assertEquals("Sonnig", f.words(at(12)))
        // Between the last rain and the next full hour nothing is known of the sky but how much of it is covered.
        assertEquals("Sonnig", answer(cover = 10, code = { if (it == 12) 61 else 0 }, litres = { if (it == 12) 1.0 else 0.0 }).words(at(12, 10)))
    }

    @Test
    fun `thunder, gusts and burning sun begin when they begin`() {
        val f = answer(code = { if (it == 17) 95 else 3 }, litres = { if (it == 17) 6.0 else 0.0 }, gusts = { if (it == 17) 72.0 else 20.0 })
        assertEquals(listOf("THUNDER ab 16 Uhr", "RAIN 6 L ab 16 Uhr", "WIND 70 km/h ab 16 Uhr"), f.told(at(12)))
        assertEquals(listOf("UV UV 7 ab 11 Uhr"), answer(uv = { if (it in 12..15) 7.0 else 0.0 }).told(at(9)))
    }

    @Test
    fun `snow is told in centimetres from its first hour on`() {
        val f = answer(-4f, code = { if (it in 20..23) 73 else 3 }, litres = { if (it in 20..23) 1.9 else 0.0 }, snow = { if (it in 20..23) 1.33 else 0.0 })
        assertEquals(listOf("SNOW 5 cm ab 19 Uhr"), f.told(at(12)))
        // What fell as snow is snow, whatever the code says; and without any the code decides.
        assertEquals(listOf("SNOW 2,7 cm ab 19 Uhr"), answer(-3f, code = { if (it in 20..21) 61 else 3 }, litres = { if (it in 20..21) 1.9 else 0.0 }, snow = { if (it in 20..21) 1.33 else 0.0 }).told(at(12)))
        assertEquals("Schneefall", answer(-3f, code = { if (it in 20..21) 63 else 3 }, litres = { if (it in 20..21) 1.9 else 0.0 }, snow = { if (it in 20..21) 1.33 else 0.0 }).words(at(19, 10)))
        assertEquals(listOf("RAIN 4 L ab 19 Uhr"), answer(2f, code = { if (it in 20..21) 61 else 3 }, litres = { if (it in 20..21) 2.0 else 0.0 }, snow = { if (it in 20..21) 0.07 else 0.0 }).told(at(12)))
        // Answers of version 1.0 have no such column.
        assertEquals(listOf("SNOW 4 cm ab 19 Uhr"), answer(-4f, code = { if (it in 20..21) 73 else 3 }, litres = { if (it in 20..21) 3.0 else 0.0 }, snow = null).told(at(12)))
    }

    @Test
    fun `until five never means the five after next`() {
        // It snows from now until the day after tomorrow at five.
        val f = answer(-4f, code = { if (it in 9..53) 73 else 3 }, litres = { if (it in 9..53) 1.4 else 0.0 }, snow = { if (it in 9..53) 1.0 else 0.0 })
        val told = f.told(at(11)).single()
        assertTrue("bis" !in told && "ab" !in told, told)
        assertEquals("SNOW 21 cm", told)
        // Until tomorrow morning there is only one five o'clock.
        assertEquals(listOf("RAIN 18 L bis 5 Uhr"), answer(code = { if (it in 9..29) 61 else 3 }, litres = { if (it in 9..29) 1.0 else 0.0 }).told(at(11)))
        // At nine, "until nine" would be now.
        assertEquals(listOf("RAIN 21 L"), answer(code = { if (it in 9..33) 61 else 3 }, litres = { if (it in 9..33) 1.0 else 0.0 }).told(at(9)))
        // Late rain of today counts, however far away it is.
        assertEquals(listOf("RAIN 5 L ab 22 Uhr"), answer(code = { if (it == 23) 63 else 3 }, litres = { if (it == 23) 5.0 else 0.0 }).told(at(0, 10)))
    }

    @Test
    fun `the sign and the twenty hours below it agree on long rain`() {
        val f = answer(code = { 61 }, litres = { 1.0 })
        for (hour in listOf(0, 7, 11, 18, 23)) {
            val line = DayTimeline(f)
            val strip = checkNotNull(line.current(at(hour))).litres + checkNotNull(line.ahead(day, hour, 20)).sumOf { it.litres.toDouble() }.toFloat()
            assertEquals("RAIN ${Math.round(strip)} L", f.told(at(hour)).single(), "at $hour")
        }
    }
}
