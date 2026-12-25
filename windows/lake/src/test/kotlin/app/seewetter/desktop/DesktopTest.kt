package app.seewetter.desktop

import app.seewetter.scene.Preferences
import app.seewetter.scene.Word
import app.seewetter.weather.OpenMeteo
import java.io.File
import java.time.LocalDate
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopTest {
    private val german = "place = Seeblick\nlanguage = de\nclock = 24\nstrip = 12 hours"

    private fun desktop(answer: Answer, hour: Double, settings: String = german) = Desktop(512, 288).also {
        assertEquals(0, it.settings(settings))
        assertEquals(0, it.forecast(answer.text, answer.at(hour), answer.offsets))
    }

    private fun Sheet.texts() = lines.map { it.text }

    @Test
    fun `words are those of the app`() {
        val folders = File("../../app/src/main/res").listFiles()!!.filter { File(it, "strings.xml").exists() && it.name != "values-ar" }
        // The desktop cannot write from right to left yet.
        assertEquals(Phrases.languages, folders.map { it.name.removePrefix("values").removePrefix("-").ifEmpty { "en" } }.toSet())
        for (folder in folders) {
            val texts = Regex("<string name=\"word_(\\w+)\">(.*?)</string>").findAll(File(folder, "strings.xml").readText()).associate { it.groupValues[1].uppercase() to it.groupValues[2].replace("\\'", "'") }
            val language = folder.name.removePrefix("values").removePrefix("-").ifEmpty { "en" }
            for (word in Phrases.words) assertEquals(texts[word.name], Phrases.of(language)[word], "$word in $language")
        }
    }

    @Test
    fun `temperature with place and weather, and twelve hours`() {
        val answer = Answer.rain()
        val (number, hours) = desktop(answer, 15.0).told(answer.at(15.0))!!
        assertEquals(0, number.what)
        assertEquals(listOf("Seeblick", "Starker Regen"), number.texts())
        assertEquals(1, hours.what)
        assertEquals(listOf("jetzt", "18 Uhr", "21 Uhr", "0 Uhr", "3 Uhr"), hours.lines.filter { it.baseline > hours.tileHeight }.map { it.text })
        // Thirteen bars stand on the last row but one: this hour and the twelve to come.
        val row = hours.tile.copyOfRange((hours.tileHeight - 8) * hours.tileWidth, (hours.tileHeight - 7) * hours.tileWidth)
        assertEquals(13, row.indices.count { row[it] >= 0 && (it == 0 || row[it - 1] < 0) })
        for (sheet in listOf(number, hours)) for (line in sheet.lines) {
            assertTrue(line.baseline in 0f..sheet.height.toFloat() && line.x in 0f..sheet.width.toFloat(), line.text)
            assertTrue(line.level in 2..3)
        }
    }

    @Test
    fun `settings change what is said`() {
        val answer = Answer.summer()
        fun said(settings: String) = desktop(answer, 12.4, settings).told(answer.at(12.4))!!
        assertEquals(1, said("strip = off").size)
        assertTrue("3 pm" in said("clock = 12")[1].texts())
        assertTrue("15:00" in said("clock = 24\nlanguage = fr\nstrip = 20 hours")[1].texts())
        assertTrue("15 Uhr" in said("clock = 24\nlanguage = de\nstrip = 20 hours")[1].texts())
        assertTrue("9 Uhr" in said("clock = 24\nlanguage = de\nstrip = day")[1].texts())
        assertTrue("72°" in said("degrees = fahrenheit")[1].texts())
        assertEquals("Mostly sunny", said("language = xx\nnonsense\n = \nanimals = many\nstrip = ?")[0].texts()[1])
        val long = said("place = Llanfairpwllgwyngyllgogerychwyrndrobwllllantysiliogogoch")[0]
        assertTrue(long.texts()[0].endsWith("…") && long.width < 140)
    }

    /** Whatever the hour, the weather and the length of the words: nothing moves. */
    @Test
    fun `the strip never moves`() {
        for (settings in Phrases.languages.map { "language = $it\nclock = 24" } + listOf("language = en\nclock = 12\ndegrees = fahrenheit", "language = de\nstrip = 20 hours", "language = es\nstrip = day")) {
            val seen = mutableSetOf<List<Int>>()
            for (answer in listOf(Answer.summer(), Answer.rain(), Answer.snow(), Answer("Europe/Berlin", LocalDate.of(2026, 3, 1), 7f, 18f) { Answer.Hourly(5f) })) {
                val desktop = desktop(answer, 0.0, settings)
                for (hour in 0..23) {
                    val strip = desktop.told(answer.at(hour + 0.3))!![1]
                    // The feet of all bars stand on the last row of the tile.
                    val feet = (strip.tileHeight - 5) * strip.tileWidth
                    val bars = (0 until strip.tileWidth).filter { strip.tile[feet + it] >= 0 }
                    seen += listOf(strip.width, strip.height, strip.tileHeight, bars.first(), bars.last())
                    for (line in strip.lines) {
                        val wide = line.text.length * line.size * 0.53f
                        assertTrue(line.x - wide / 2 >= -0.01f && line.x + wide / 2 <= strip.width + 0.01f, "${line.text} sticks out in: $settings")
                    }
                }
            }
            assertEquals(1, seen.size, "$settings: $seen")
        }
    }

    @Test
    fun `when the forecast runs out only the hours left are shown`() {
        val answer = Answer.summer()
        val desktop = desktop(answer, 12.0)
        fun bars(strip: Sheet) = ((strip.tileHeight - 5) * strip.tileWidth).let { feet -> (0 until strip.tileWidth).filter { strip.tile[feet + it] >= 0 && (it == 0 || strip.tile[feet + it - 1] < 0) } }
        val full = desktop.told(answer.at(12.0))!![1]
        // The last hour known is 23 o'clock two days later.
        for (left in 11 downTo 5) {
            val strip = desktop.told(answer.at(48 + 23.2 - left))!![1]
            assertEquals(bars(full).take(left + 1), bars(strip), "$left hours are left")
            assertEquals(listOf(full.width, full.height), listOf(strip.width, strip.height))
            assertTrue("jetzt" in strip.texts() && strip.texts().any { "Uhr" in it }, "${strip.texts()}")
        }
        for (left in 4 downTo 1) assertEquals(listOf(0), desktop.told(answer.at(48 + 23.2 - left))!!.map { it.what })
    }

    /** Bars and words, but neither drop nor sun nor flake beside them. */
    @Test
    fun `the strip of a day needs no signs`() {
        for (answer in listOf(Answer.summer(), Answer.rain(), Answer.snow())) for (hour in listOf(0.5, 6.4, 12.4, 17.5, 21.5, 23.6)) {
            val strip = desktop(answer, hour, "language = de\nclock = 24\nstrip = day").told(answer.at(hour))!![1]
            val gaps = (0 until strip.tileWidth).filter { x -> strip.tile[(strip.tileHeight - 5) * strip.tileWidth + x] < 0 }
            assertTrue((0 until strip.tileHeight).all { y -> gaps.all { x -> strip.tile[y * strip.tileWidth + x] < 0 } }, "something stands between the bars at $hour")
            assertEquals(1, strip.lines.count { it.text == "jetzt" && it.level == 3 })
            assertTrue(strip.lines.zipWithNext().none { (a, b) -> a.baseline == b.baseline && a.baseline > strip.tileHeight && abs(a.x - b.x) < (a.text.length * a.size + b.text.length * b.size) * 0.265f }, "${strip.texts()}")
        }
    }

    @Test
    fun `only news are told`() {
        val answer = Answer.summer()
        val desktop = desktop(answer, 12.0)
        val now = answer.at(12.0)
        val size = desktop.blocks(now, 0) { error("no room") }
        assertTrue(size < -100)
        assertEquals(size, desktop.blocks(now, -size - 1) { error("no room") })
        assertEquals(-size, desktop.blocks(now, -size) {})
        assertNull(desktop.told(now))
        assertNull(desktop.told(now + 59_000))
        // An hour later there is another first bar.
        assertNotNull(desktop.told(now + 3_600_000))
        desktop.settings(german.replace("Seeblick", "Anderswo"))
        assertEquals("Anderswo", desktop.told(now + 3_600_000)!![0].texts()[0])
        assertEquals("Anderswo 23° · Heiter", desktop.line(now + 3_600_000))
        assertNull(desktop.line(now + 3_600_000))
    }

    @Test
    fun `in the sky the hours have other colours`() {
        val answer = Answer.autumn()
        val desktop = desktop(answer, 18.4)
        val now = answer.at(18.4)
        val (number, hours) = desktop.told(now)!!
        fun area(sheet: Sheet, top: Int) = listOf(500 - sheet.width, top, 500, top + sheet.height)
        desktop.calm((area(number, 17) + area(hours, 288 - 13 - hours.height)).toIntArray())
        assertNull(desktop.told(now))
        desktop.calm((area(number, 17) + area(hours, 75)).toIntArray())
        val aloft = desktop.told(now)!![1]
        assertTrue(1.toByte() in hours.tile && 1.toByte() !in aloft.tile)
        assertTrue(aloft.lines.all { it.level == 3 })
        // Higher up, over the summit, and back on the meadow it is told anew; from one place in the sky to the next there is nothing to tell.
        desktop.calm((area(number, 20) + area(hours, 78)).toIntArray())
        assertNull(desktop.told(now))
        desktop.calm((area(number, 200) + area(hours, 2)).toIntArray())
        assertTrue(2.toByte() in desktop.told(now)!![1].tile)
        desktop.calm((area(number, 17) + area(hours, 288 - 13 - hours.height)).toIntArray())
        assertContentEquals(hours.tile, desktop.told(now)!![1].tile)
    }

    @Test
    fun `without weather nothing is claimed`() {
        val answer = Answer.rain()
        val desktop = Desktop(512, 288)
        desktop.settings(german)
        assertEquals(emptyList(), desktop.told(answer.at(9.0)))
        assertEquals("Seeblick", desktop.line(answer.at(9.0)))
        assertEquals(0, desktop.forecast(answer.text, answer.at(9.0), answer.offsets))
        assertEquals(2, desktop.told(answer.at(9.0))!!.size)
        // Three days later it is over.
        assertEquals(emptyList(), desktop.told(answer.at(9.0 + 72)))
        assertEquals(2, desktop.told(answer.at(9.0))!!.size)
        assertEquals(0, desktop.forecast("", 0, longArrayOf()))
        assertEquals(emptyList(), desktop.told(answer.at(9.0)))
    }

    @Test
    fun `the light does not jump when the forecast ends or is forgotten`() {
        val answer = Answer.autumn()
        val news = News.of(answer.text, 0, Offsets(answer.offsets))
        val end = answer.at(71.0)
        fun same(a: News, at: Long, b: News, then: Long) {
            val (one, other) = a.scene(at, Preferences()) to b.scene(then, Preferences())
            for ((x, y) in listOf(one.hour to other.hour, one.sunrise to other.sunrise, one.sunset to other.sunset, one.moonPhase to other.moonPhase)) assertEquals(x, y, 0.001f)
            assertEquals(one.date, other.date)
        }
        same(news, end, news, end + 1000)
        same(news, answer.at(17.3), news.forgotten(null), answer.at(17.3))
    }

    @Test
    fun `without a forecast the clock counts`() {
        val noon = LocalDate.of(2026, 7, 1).toEpochDay() * 86_400_000 + 12 * 3_600_000
        val clock = Offsets(longArrayOf(0, -5 * 3600, noon, -4 * 3600))
        val news = News().forgotten(clock)
        assertEquals(6.75f, news.scene(noon - 900_000, Preferences()).hour, 0.001f)
        assertEquals(8f, news.scene(noon, Preferences()).hour, 0.001f)
        assertEquals(LocalDate.of(2026, 6, 30), news.scene(noon - 10 * 3_600_000, Preferences()).date)
    }

    @Test
    fun `broken answers leave the last state`() {
        val answer = Answer.rain()
        val now = answer.at(15.0)
        val desktop = desktop(answer, 15.0)
        val before = desktop.told(now)!!
        val broken = listOf("{", "[]", "null", "Bad gateway", "{\"error\":true,\"reason\":\"no\"}", answer.text.dropLast(1), answer.text.take(4000), answer.text.replace("sunrise", "x"), answer.text.replace("temperature_2m", "x"),
            answer.text.replace("\"time\":[", "\"time\":[9999999999,"), answer.text.replace("\"temperature_2m\":[", "\"temperature_2m\":[1e30,"), "[".repeat(100_000))
        for (text in broken) assertEquals(Desktop.FAILED, desktop.forecast(text, now, answer.offsets), text.take(60))
        for (pairs in listOf(longArrayOf(0), longArrayOf(0, 100_000), longArrayOf(5, 0, 5, 0))) assertEquals(Desktop.FAILED, desktop.forecast(answer.text, now, pairs))
        assertNull(desktop.told(now))
        assertNull(desktop.told(now + 1000))
        assertTrue(desktop.draw(now) >= 0)
        assertEquals(before[0].texts(), listOf("Seeblick", "Starker Regen"))
        assertEquals(0, desktop.forecast(answer.text, now, longArrayOf()))
    }

    @Test
    fun `the first weather of a place is there at once, the next one glides`() {
        val now = Answer.rain().at(13.0)
        val sunny = Answer("Europe/Berlin", Answer.rain().day, 5.8f, 20.6f) { Answer.Hourly(14f) }
        fun changed(desktop: Desktop, act: () -> Unit): Int {
            desktop.draw(now)
            val before = desktop.levels.copyOf()
            act()
            for (tick in 1..25) desktop.draw(now + tick * 200)
            return before.indices.count { before[it] != desktop.levels[it] }
        }
        val gliding = desktop(sunny, 13.0)
        val little = changed(gliding) { gliding.forecast(Answer.rain().text, now, Answer.rain().offsets) }
        val strange = desktop(sunny, 13.0)
        val much = changed(strange) { strange.forecast("", 0, longArrayOf()); strange.forecast(Answer.rain().text, now, Answer.rain().offsets) }
        assertTrue(much > 5 * little, "$little and $much pixels")
    }

    /** After a long weekend the stored forecast has run out: fair weather made up for want of a better one must not linger. */
    @Test
    fun `after an old forecast the fresh one is there at once`() {
        val old = Answer.autumn()
        val fresh = Answer("Europe/Berlin", old.day.plusDays(6), 7.2f, 19.2f) { Answer.Hourly(-6f, code = 75, litres = 2f, snow = 2f, cover = 100, depth = 0.2f) }
        val now = fresh.at(13.0)
        fun lake(vararg answers: Answer) = Desktop(512, 288).also { desktop ->
            desktop.settings(german)
            for ((i, answer) in answers.withIndex()) {
                if (i > 0) for (tick in 0..20) desktop.draw(now + tick * 200)
                desktop.forecast(answer.text, if (answer === old) old.at(13.0) else now, answer.offsets)
            }
            desktop.draw(now + 5000)
        }
        val (late, early) = lake(old, fresh) to lake(fresh)
        assertEquals(List(4, early::colour), List(4, late::colour))
        // Clouds and flakes are elsewhere, but as much of the picture is bright.
        fun bright(desktop: Desktop) = desktop.levels.count { it > 1 }
        assertEquals(1.0, bright(late) / bright(early).toDouble(), 0.03)
    }

    @Test
    fun `asks as the app does`() {
        var address = ""
        val desktop = Desktop(512, 288)
        repeat(2) { assertTrue(desktop.address(-33.8688, 151.2093, 2000) { address = it.decodeToString() } > 0) }
        assertEquals(OpenMeteo.forecastUrl(-33.8688, 151.2093), address)
        assertEquals(Desktop.FAILED, desktop.address(Double.NaN, 8.0, 2000) {})
        assertEquals(Desktop.FAILED, desktop.address(91.0, 8.0, 2000) {})
    }

    @Test
    fun `any weather anywhere can be told`() {
        val zones = listOf("Europe/Berlin", "America/New_York", "Asia/Kolkata", "Australia/Lord_Howe", "America/St_Johns", "Pacific/Kiritimati")
        for (seed in 0 until 60) {
            val answer = Answer.random(seed, zones[seed % zones.size], LocalDate.of(2026, 1, 1).plusDays(seed * 11L))
            val desktop = Desktop(200, 200)
            desktop.settings("language = ${Phrases.languages.toList()[seed % 8]}\nstrip = ${listOf("12 hours", "20 hours", "day")[seed % 3]}\nclock = ${if (seed % 2 == 0) 12 else 24}\ndegrees = ${if (seed % 4 == 0) "fahrenheit" else "celsius"}")
            assertEquals(0, desktop.forecast(answer.text, 0, answer.offsets))
            for (hour in -71..70) desktop.told(answer.at(hour + 0.3))?.let { assertTrue(it.size == 2 || hour > 64 && it.size == 1) }
        }
    }

    @Test
    fun `offsets hold from their moment on`() {
        val offsets = Offsets(longArrayOf(1_000_000, 3600, 2_000_000, 7200))
        assertContentEquals(intArrayOf(3600, 3600, 3600, 7200, 7200), listOf(0L, 1000L, 1999L, 2000L, 9999L).map(offsets::at).toIntArray())
        assertTrue(abs(Offsets.UTC.at(5)) == 0)
        assertEquals(Word.EASTER, Phrases.words.last())
    }
}
