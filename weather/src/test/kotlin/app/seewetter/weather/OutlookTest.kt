package app.seewetter.weather

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class OutlookTest {
    private val berlin = ZoneId.of("Europe/Berlin")
    private val day = LocalDate.of(2027, 4, 15)
    private fun at(hour: Int, days: Long = 0): Instant = day.plusDays(days).atTime(hour, 0).atZone(berlin).toInstant()

    /** Sixteen days from the day before on; [rain] by hours since the first midnight of [day]. */
    private fun forecast(rain: Map<Int, Float> = emptyMap(), code: Int = 61, cover: Float = 10f, gusts: Float = 20f, start: LocalDate = day): Forecast {
        val zero = start.atStartOfDay(berlin).toInstant()
        val hours = (-24 until 15 * 24).map { h -> Hour(zero.plusSeconds(h * 3600L), 10f + (h.mod(24)) / 4f, if (rain[h] != null) code else 0, rain[h] ?: 0f, cover, 20_000f, 10f, gusts, 250f, 0f) }
        return Forecast(berlin, hours, (-1L..14L).associate { start.plusDays(it).let { d -> d to Sun(d.atTime(6, 30).atZone(berlin).toInstant(), d.atTime(20, 10).atZone(berlin).toInstant()) } }, zero)
    }

    @Test
    fun `tells in a sentence when it rains`() {
        fun said(hour: Int, vararg wet: Int, code: Int = 61, litres: Float = 1f) = Outlook(forecast(wet.associateWith { litres }, code), at(hour)).sentence(day)
        assertEquals("Heute bleibt es trocken", said(9))
        assertEquals("Bis morgen früh bleibt es trocken", said(20))
        assertEquals("Regen von 18 bis 22 Uhr", said(9, 18, 19, 20, 21))
        assertEquals("Schauer von 18 bis 20 Uhr", said(9, 18, 19, code = 80))
        assertEquals("Regen bis 12 Uhr, danach trocken", said(9, 9, 10, 11))
        assertEquals("Regen bis 11 Uhr, später noch einmal", said(9, 9, 10, 18))
        assertEquals("Ab 11 Uhr immer wieder Regen", said(9, 11, 12, 18, 19))
        assertEquals("Gewitter von 16 bis 17 Uhr", said(9, 16, code = 95))
        assertEquals("Etwas Regen von 16 bis 17 Uhr", said(9, 16, litres = 0.3f))
        assertEquals("Ab 22 Uhr Regen", said(9, 22, 23))
        assertEquals("Regen, vorerst ohne Ende", said(20, *(20..40).toList().toIntArray()))
        assertEquals("Regen bis in die Nacht", said(9, *(9..30).toList().toIntArray()))
        // The coming night belongs to it, however early one asks.
        assertEquals("Regen von 2 bis 5 Uhr", said(13, 26, 27, 28))
        assertEquals("Bis morgen früh bleibt es trocken", said(13))
        // Three times a few drops make a wet day, once does not.
        val drops = Outlook(forecast(mapOf(32 to 0.1f, 35 to 0.1f, 38 to 0.1f, 60 to 0.1f)), at(9))
        assertEquals("Ab 8 Uhr immer wieder etwas Regen", drops.sentence(day.plusDays(1)))
        assertEquals("Etwas Regen", drops.days[1].sky)
        assertEquals("Den ganzen Tag trocken", drops.sentence(day.plusDays(2)))
        // What is over is of no interest any more.
        assertEquals("Heute bleibt es trocken", said(9, 5, 6))
        assertEquals("Heute bleibt es trocken, aber Böen bis 75 km/h", Outlook(forecast(gusts = 74f), at(9)).sentence(day))
        val tomorrow = Outlook(forecast((24 until 48).associateWith { 1f } + (55..57).associateWith { 1f }), at(9))
        assertEquals("Den ganzen Tag Regen", tomorrow.sentence(day.plusDays(1)))
        assertEquals("Regen von 7 bis 10 Uhr", tomorrow.sentence(day.plusDays(2)))
        assertEquals("Den ganzen Tag trocken", tomorrow.sentence(day.plusDays(3)))
        fun later(vararg wet: Int) = Outlook(forecast(wet.associate { it + 24 to 1f }), at(9)).sentence(day.plusDays(1))
        assertEquals("Nachts Regen, tagsüber trocken", later(0, 1, 2))
        assertEquals("Regen von 14 bis 16 Uhr", later(0, 1, 14, 15))
        assertEquals("Regen bis 9 Uhr, danach trocken", later(*(0..8).toList().toIntArray()))
        assertEquals("Ab 22 Uhr Regen", later(1, 22, 23))
    }

    @Test
    fun `days are named after what one will notice, and pictured by daylight`() {
        val all = Outlook(forecast(mapOf(26 to 2f, 38 to 3f, 50 to 0.1f)), at(9)).days
        assertEquals(14, all.size)
        assertEquals(listOf("Sonnig", "Regen", "Sonnig"), all.take(3).map { it.sky })
        assertEquals(at(14, 1), all[1].typical)
        assertTrue(all[1].wet && all[1].litres == 5f && !all[2].wet)
        assertEquals(List(14) { it >= 7 }, all.map { it.trend })
        assertTrue(all.all { it.typical.atZone(berlin).toLocalDate() == it.date && it.typical.atZone(berlin).hour in 7..19 })
        // Rain before dawn is told, but the day is named and pictured as one will see it.
        val early = Outlook(forecast(mapOf(26 to 2f, 27 to 1f)), at(9)).days[1]
        assertTrue(early.nightly && early.wet && early.sky == "Sonnig" && early.typical.atZone(berlin).hour in 10..16)
        // In the evening it is dark, but nobody would call that night.
        Outlook(forecast(mapOf(45 to 2f, 46 to 1f)), at(9)).days[1].let { assertTrue(!it.nightly && it.mixed, "it has to be said that this is rain") }
        assertTrue(!Outlook(forecast(mapOf(34 to 2f, 35 to 1f)), at(9)).days[1].mixed)
        // Snow is told in centimetres, unless most of it was rain.
        assertTrue(Outlook(forecast(mapOf(34 to 2f, 35 to 3f), code = 73), at(9)).days[1].snowy)
        assertTrue(!DayGlance(day, 0f, 3f, 24f, 2f, true, "Regen", at(12), false).snowy)
        assertEquals("Bedeckt", Outlook(forecast(cover = 95f), at(9)).days[4].sky)
    }

    @Test
    fun `hours begin with the one that has begun`() {
        val outlook = Outlook(forecast(), at(14).plusSeconds(1200))
        assertEquals(listOf(14, 15, 16), outlook.hours(day).take(3).map { it.clock })
        assertEquals(30, outlook.hours(day).size)
        assertEquals(DayTimeline(forecast()).scene(at(14).plusSeconds(1200)).temperature, outlook.hours(day).first().value.temperature)
        assertEquals((0..23).toList(), outlook.hours(day.plusDays(3)).map { it.clock })
        assertEquals(mapOf(6 to 0.5f, 20 to 1f / 6), outlook.hours(day.plusDays(3)).filter { it.sun != null }.associate { it.clock to it.sun })
        assertEquals((0..5).toSet() + (20..23), outlook.hours(day.plusDays(3)).filter { it.night }.map { it.clock }.toSet())
    }

    @Test
    fun `days on which the clock changes lose nothing`() {
        for ((date, count) in listOf(LocalDate.of(2027, 3, 28) to 23, LocalDate.of(2026, 10, 25) to 25)) {
            val outlook = Outlook(forecast(start = date.minusDays(2)), date.minusDays(2).atTime(9, 0).atZone(berlin).toInstant())
            assertEquals(count, outlook.hours(date).size)
            assertNotNull(outlook.days.firstOrNull { it.date == date })
            assertEquals("Den ganzen Tag trocken", outlook.sentence(date))
        }
    }

    @Test
    fun `a real answer over fifteen days`() {
        val now = Instant.ofEpochSecond(checkNotNull(javaClass.getResource("/berlin-15.now")).readText().trim().toLong())
        for (name in listOf("/berlin-15.json", "/berlin-15-together.json")) {
            val f = OpenMeteo.parse(checkNotNull(javaClass.getResource(name)).readText(), now)
            val outlook = Outlook(f, now)
            assertEquals(14, outlook.days.size, name)
            val facts = outlook.facts(now)
            assertTrue(facts.humidity!! in 10f..100f && facts.rise!! < facts.set!!)
            for (d in outlook.days) {
                val whole = outlook.facts(d.date)!!
                assertTrue(whole.felt <= whole.feltMost && whole.gusts >= outlook.facts(d.typical).gusts && whole.uv >= outlook.facts(d.typical).uv)
                assertTrue(d.low <= d.high && outlook.sentence(d.date).isNotBlank())
                DayTimeline(f).scene(d.typical)
            }
        }
        assertTrue("forecast_days=14" in OpenMeteo.outlookUrl(1.0, 2.0) && "forecast_days=3" in OpenMeteo.forecastUrl(1.0, 2.0) && "humidity" !in OpenMeteo.forecastUrl(1.0, 2.0))
    }
}
