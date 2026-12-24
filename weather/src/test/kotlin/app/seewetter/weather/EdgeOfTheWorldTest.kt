package app.seewetter.weather

import app.seewetter.scene.Card
import app.seewetter.scene.Condition
import app.seewetter.scene.LivingPicture
import app.seewetter.scene.SceneRenderer
import app.seewetter.scene.View
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Places and answers that no one in the family has, but the next holiday might. */
class EdgeOfTheWorldTest {
    private fun forecast(name: String): Forecast = OpenMeteo.parse(checkNotNull(javaClass.getResource("/$name.json")).readText(), Instant.EPOCH)

    @Test
    fun `every hour renders everywhere`() {
        for (name in listOf("tromso", "mcmurdo", "delhi", "kiritimati", "sea", "berlin")) {
            val f = forecast(name)
            val timeline = DayTimeline(f)
            val from = f.hours.first().time
            (0 until 119 * 2).toList().parallelStream().forEach { half ->
                val scene = timeline.scene(from.plus(Duration.ofMinutes(30L * half)))
                assertTrue(scene.hour in 0f..24f && scene.sunrise.isFinite() && scene.sunset >= scene.sunrise && scene.daylight in 0f..1f, "$name $half: $scene")
                assertTrue(SceneRenderer.landscape(scene).levels.data.all { it in 0..3 })
                assertTrue(Condition.text(scene).isNotBlank())
            }
        }
    }

    @Test
    fun `polar night has no sun and polar day no sunset`() {
        val north = DayTimeline(forecast("tromso"))
        val south = DayTimeline(forecast("mcmurdo"))
        val a = Instant.parse("2026-12-22T00:00:00Z")
        for (h in 0L..23L) {
            val dark = north.scene(a.plus(Duration.ofHours(h)))
            assertFalse(dark.sunRises)
            assertFalse("Sonne" in Condition.weather(dark), Condition.weather(dark))
            val light = south.scene(a.plus(Duration.ofHours(h)))
            assertTrue(light.sunRises && !light.sunChanges, "${light.sunrise} ${light.sunset}")
            assertFalse("Sonnenunter" in Condition.weather(light))
        }
        val noon = north.scene(Instant.parse("2026-12-22T11:00:00Z"))
        val midnight = north.scene(Instant.parse("2026-12-22T23:00:00Z"))
        assertTrue(noon.daylight > midnight.daylight + 0.3f)
    }

    @Test
    fun `half hour zones keep their own clock`() {
        val scene = DayTimeline(forecast("delhi")).scene(Instant.parse("2026-12-23T06:30:00Z"))
        assertEquals(12f, scene.hour)
        assertTrue(scene.sunrise in 7f..7.4f && scene.sunset in 17.3f..17.7f, "${scene.sunrise} ${scene.sunset}")
        // The guests follow the clock of the phone, here at a quarter past.
        val card = Card(scene, "Delhi", "Sonnig", 20, DayTimeline(forecast("delhi")).bars(scene.date), 12)
        LivingPicture.of(card, View.Whole, 0.25f)
    }

    @Test
    fun `any mixture of weather renders`() {
        val zone = ZoneId.of("Europe/Berlin")
        val start = Instant.parse("2026-02-10T23:00:00Z")
        val random = Random(7)
        val codes = (0..99).toList()
        repeat(60) { round ->
            val hours = List(120) { i ->
                Hour(start.plusSeconds(3600L * i), random.nextFloat() * 90 - 45, codes.random(random), random.nextFloat() * 30, random.nextFloat() * 100, if (random.nextBoolean()) null else random.nextFloat() * 50_000, random.nextFloat() * 180, random.nextFloat() * 250, random.nextFloat() * 360, random.nextFloat() * 3)
            }
            val day = start.plus(Duration.ofDays(3)).atZone(zone).toLocalDate()
            val f = Forecast(zone, hours, mapOf(day to Sun(day.atTime(7, 30).atZone(zone).toInstant(), day.atTime(17, 30).atZone(zone).toInstant())), start)
            val at = start.plusSeconds(random.nextLong(0, 119 * 3600))
            val scene = DayTimeline(f).scene(at)
            val card = Card(scene, "Ort", Condition.text(scene), Math.round(scene.temperature), DayTimeline(f).bars(scene.date), scene.hour.toInt(), range = -45..45)
            val living = LivingPicture.of(card, View.fitting(600 + random.nextInt(900), 400 + random.nextInt(1200), 3))
            assertTrue(living.at(random.nextInt(18_000)).data.all { it in 0..3 }, "round $round")
        }
    }

    /** An answer as Open-Meteo gives it: every midnight counted with the one offset that holds when it is asked. */
    private fun answer(first: LocalDate, offset: Int): String {
        val midnights = List(5) { first.plusDays(it.toLong()).atStartOfDay(ZoneOffset.ofTotalSeconds(offset)).toEpochSecond() }
        val hours = List(120) { midnights[0] + 3600L * it }
        val sun = List(5) { first.plusDays(it.toLong()).let { d -> d.atTime(5, 0).toEpochSecond(ZoneOffset.UTC) to d.atTime(17, 30).toEpochSecond(ZoneOffset.UTC) } }
        fun flat(value: Any) = hours.joinToString(",", "[", "]") { "$value" }
        return """{"utc_offset_seconds":$offset,"timezone":"Europe/Berlin","hourly":{"time":$hours,"temperature_2m":${flat(9.0)},"weather_code":${flat(0)},"cloud_cover":${flat(0)}},
            "daily":{"time":$midnights,"sunrise":${sun.map { it.first }},"sunset":${sun.map { it.second }}}}"""
    }

    @Test
    fun `the bar for now is as warm as the large number`() {
        val f = OpenMeteo.parse(checkNotNull(javaClass.getResource("/berlin.json")).readText(), Instant.EPOCH)
        for (minutes in listOf(0L, 20L, 48L)) {
            val now = f.hours[80].time.plusSeconds(minutes * 60)
            assertEquals(DayTimeline(f).scene(now).temperature, checkNotNull(DayTimeline(f).current(now)).temperature)
        }
    }

    @Test
    fun `no hour is missing where the clock is half an hour off`() {
        val text = checkNotNull(javaClass.getResource("/delhi.json")).readText()
        val f = OpenMeteo.parse(text, Instant.EPOCH)
        val slot = f.hours[80].time
        for (minutes in listOf(5L, 35L, 55L)) {
            val now = slot.plusSeconds(minutes * 60)
            val line = DayTimeline(f)
            val here = now.atZone(f.zone)
            val next = checkNotNull(line.ahead(here.toLocalDate(), line.begun(now), 12)).first()
            assertEquals(f.hours[81].temperature, next.temperature, "$minutes minutes after ${slot.atZone(f.zone)}")
        }
    }

    @Test
    fun `days on which the clock changes have a sun`() {
        val berlin = ZoneId.of("Europe/Berlin")
        for (day in listOf(LocalDate.of(2027, 3, 28), LocalDate.of(2026, 10, 25))) for (offset in listOf(3600, 7200)) for (asked in 0L..2L) {
            val f = OpenMeteo.parse(answer(day.minusDays(4 - asked), offset), Instant.EPOCH)
            for (d in listOf(day.minusDays(1), day, day.plusDays(1))) {
                if (d > day.minusDays(4 - asked).plusDays(4)) continue
                val noon = d.atTime(12, 0).atZone(berlin).toInstant()
                val scene = DayTimeline(f).scene(noon)
                assertTrue(scene.daylight == 1f && scene.sunrise in 5.9f..7.1f && scene.sunset in 18.4f..19.6f, "$d with offset $offset: ${scene.sunrise} ${scene.sunset}")
                // In 2027 one of them is Easter Sunday.
                assertEquals("Sonnig", Condition.text(scene).substringBefore(" ·"))
                assertEquals(24, DayTimeline(f).bars(d).size)
            }
        }
    }
}
