package app.seewetter.scene

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What is written and drawn has to agree with itself. */
class HonestCardTest {
    private val square = View.fitting(1284, 1413, 3)

    private fun card(place: String = "Ort", condition: String = "Klar", temperature: Int = 5, scene: SceneState = SceneState(12f), em: Float = 0.53f) =
        Card(scene, place, condition, temperature, List(24) { HourValue(5f, false) }, scene.hour.toInt(), measure = { text, size -> text.length * size * em })

    @Test
    fun `the marker shows a flake whenever the line says snow`() {
        fun marker(weather: Weather): List<Pair<Int, Int>> {
            val card = card(scene = SceneState(12f, weather = weather, temperature = -2f))
            val row = Row.of(card, square)
            val levels = Levels(square)
            HourBars.draw(levels, card)
            return (row.markerAt.toInt() - 9..row.markerAt.toInt() + 9).flatMap { y -> (Math.round(row.marker) - 9..Math.round(row.marker) + 9).map { it to y } }.filter { (x, y) -> levels[x, y].toInt() == 3 }
        }
        assertEquals(marker(Weather.HeavySnow), marker(Weather.LightSnow))
        assertEquals(marker(Weather.HeavySnow), marker(Weather.Snow))
        assertTrue(marker(Weather.LightRain) != marker(Weather.LightSnow) && marker(Weather.Overcast) != marker(Weather.LightSnow))
    }

    @Test
    fun `names are only cut when they really do not fit`() {
        for ((w, h) in listOf(1284 to 1413, 1012 to 1090, 714 to 926, 1284 to 680)) for (temperature in listOf(5, 12, -3, -12)) for (em in listOf(0.5f, 0.53f, 0.6f)) for (size in TextSize.entries) for (length in 3..40) {
            val view = View.fitting(w, h, 3)
            val name = "Bad Reichenhall an der Saalach unter Bergen".take(length).trim()
            val card = card(name, name, temperature, SceneState(12f, preferences = Preferences(look = Look(placeSize = size, conditionSize = size))), em)
            val room = PixelDigits.leftEdge(view, temperature, card.scene.preferences.look.digits) - view.textLeft
            for ((text, smallest) in card.sky(view).zip(listOf(if (view.narrow) 8.5f else 9.5f, 7.5f))) {
                val where = "$w x $h at $temperature with $em and $size: ${text.text}"
                if (text.text.endsWith("…")) assertTrue(text.size <= smallest * 1.001f && name.length * smallest * maxOf(em, 0.56f) > (if (view.narrow) view.right - view.margin - view.textLeft else room - 5) - 0.1f, "$where is cut although it would fit")
                if (!view.narrow) assertTrue(text.text.length * text.size * em <= room - 4f, "$where runs into the temperature")
            }
        }
    }

    @Test
    fun `numbers below the hours have the unit of their amount`() {
        // Rain that turns to snow: litres count for all of it.
        val hours = List(12) { i -> if (i in 2..4) HourValue(1f, true, false, 2f) else if (i in 5..7) HourValue(-1f, true, true, 4f, 2.8f) else HourValue(1f, false) }
        for (info in listOf(RainInfo.BAND, RainInfo.FULL)) {
            val card = Card(SceneState(18.5f, preferences = Preferences(look = Look(strip = Strip.HOURLY, period = Period.HALF, rainInfo = info))), "Ort", "Regen", 1, hours, 18, first = 19, current = HourValue(1f, false))
            val view = View.fitting(1284, 1900, 3, true, card::ground)
            val rain = Rain(card, view, Row.of(card, view))
            val numbers = rain.texts().map { it.text }
            assertEquals(listOf("2", "2", "2", "4", "4", "4"), numbers.filter { it.toIntOrNull() != null || ',' in it && ' ' !in it }, "$info: $numbers")
            assertTrue("18 L" in numbers || "Liter" in numbers, "$info: $numbers")
            // Drops hang as long as they are heavy, in the same measure.
            if (info == RainInfo.FULL) assertTrue(rain.length(6) > rain.length(3))
        }
    }

    @Test
    fun `numbers are never without a unit, even when it rains all the time`() {
        for (snow in listOf(false, true)) for ((w, h) in listOf(1284 to 1413, 1284 to 1900, 1012 to 1090)) {
            val value = HourValue(1f, true, snow, 1.2f, if (snow) 1.2f else 0f)
            val card = Card(SceneState(18.5f, preferences = Preferences(look = Look(strip = Strip.HOURLY, period = Period.HALF, rainInfo = RainInfo.BAND))), "Ort", "Regen", 1, List(12) { value }, 18, first = 19, current = value)
            val view = View.fitting(w, h, 3, true, card::ground)
            val texts = Rain(card, view, Row.of(card, view)).texts()
            assertTrue(texts.any { it.text in if (snow) listOf("cm") else listOf("Liter", "L") }, "$w x $h: ${texts.map { it.text }}")
            val spans = texts.map { it.x - card.measure(it.text, it.size) / 2 to it.x + card.measure(it.text, it.size) / 2 }.sortedBy { it.first }
            assertTrue(spans.zipWithNext().all { (a, b) -> a.second < b.first } && spans.first().first > view.left && spans.last().second < view.right, "$w x $h: $spans")
        }
    }

    @Test
    fun `no night while the sun can be seen`() {
        for (minute in 0..180 step 5) {
            val state = SceneState(20f + minute / 60f)
            val line = Condition.weather(state)
            assertTrue("Nacht" !in line || state.discs().none { !it.moon }, "$minute minutes after sunset: $line")
            assertTrue(minute < 10 || "Sonnig" != line, "$minute minutes after sunset: $line")
        }
        assertEquals("Klare Nacht", Condition.weather(SceneState(23f)))
    }
}

/** The bar for now, with which the hours to come begin. */
class NowTest {
    private fun card(look: Look, now: Float, hours: List<Float>, current: HourValue? = HourValue(now, false)) =
        Card(SceneState(13.4f, temperature = now, preferences = Preferences(look = look)), "Ort", "Klar", Math.round(now), hours.map { HourValue(it, false) }, 13, first = 14, current = current)

    private val looks = listOf(Strip.DETAILED, Strip.HOURLY).flatMap { s -> listOf(Period.AHEAD, Period.HALF).flatMap { p -> BarSize.entries.map { b -> Look(strip = s, period = p, barSize = b) } } }

    @Test
    fun `now is the first bar, in the same measure as the others and close to them`() {
        for (look in looks) for ((w, h) in listOf(1284 to 1413, 714 to 926, 1284 to 1900, 2400 to 1200)) for ((now, later) in listOf(20f to 10f, 5f to 15f, 12f to 12f)) {
            val card = card(look, now, List(look.ahead) { if (it == 0) now else later })
            val view = View.fitting(w, h, 3)
            val row = Row.of(card, view)
            val where = "$look $w x $h, $now then $later"
            assertEquals(row.height(0), row.height(-1), "$where: the next hour is as warm")
            assertTrue(if (now > later) row.height(-1) > row.height(3) else if (now < later) row.height(-1) < row.height(3) else row.height(-1) == row.height(3), where)
            assertEquals(row.pitch, row.left(0) - row.left(-1), "$where: a gap after now")
            assertTrue(row.nowLeft >= view.left + 4 && row.nowLeft + row.nowWidth < row.left(0), "$where: ${row.nowLeft} to ${row.nowLeft + row.nowWidth}, next ${row.left(0)}")
            assertTrue(row.left(row.count - 1) + row.width <= view.right - 3, where)
        }
    }

    @Test
    fun `it shines brighter than all others and says so`() {
        for (look in looks) {
            val card = card(look, 14f, List(look.ahead) { 14f })
            val view = View.fitting(1284, 1413, 3)
            val row = Row.of(card, view)
            val levels = Levels(view).also { HourBars.draw(it, card) }
            fun light(left: Int, width: Int) = (left until left + width).sumOf { x -> (row.rows.base - row.height(0) until row.rows.base).sumOf { y -> levels[x, y].toInt() } }.toDouble() / width
            assertTrue((0 until row.count).all { light(row.nowLeft, row.nowWidth) > 1.2 * light(row.left(it), row.width) }, "$look")
            val texts = card.texts(view)
            val said = texts.single { it.text == "jetzt" }
            assertTrue(kotlin.math.abs(said.x - (row.nowLeft + row.nowWidth / 2f)) < 4f && said.level == 3, "$look")
            // "jetzt 15 Uhr" would be taken for the time.
            assertTrue(texts.none { " Uhr" in it.text && it.baseline == said.baseline && it.left(0.53f) < said.x + 2.5f * 8f * 0.53f + 8f }, "$look: ${texts.map { it.text }}")
            assertTrue(texts.none { it.text == "13 Uhr" } && texts.any { it.text in listOf("14°", "14") && it.level == 3 }, "$look: ${texts.map { it.text }}")
        }
    }

    @Test
    fun `rain and snow show in it, and the ground around it stays dark`() {
        val look = Look(strip = Strip.HOURLY, period = Period.HALF)
        val view = View.fitting(1284, 1413, 3)
        fun drawn(value: HourValue) = card(look, 14f, List(12) { 14f }, value).let { card -> Row.of(card, view) to Levels(view).also { HourBars.draw(it, card) } }
        fun inside(value: HourValue) = drawn(value).let { (row, levels) -> (row.nowLeft until row.nowLeft + row.nowWidth).flatMap { x -> (row.rows.base - row.height(-1) until row.rows.base).map { y -> levels[x, y] } } }
        val dry = inside(HourValue(14f, false))
        assertTrue(dry != inside(HourValue(14f, true, litres = 1f)) && dry != inside(HourValue(14f, true, true, 1f, 1f)))
        val (row, levels) = drawn(HourValue(14f, false))
        // No glow: neither behind the number above it nor beside it.
        for (y in row.rows.base - row.height(-1) - 12 until row.rows.base + 4) for (x in view.left until row.left(0)) if (y < row.rows.base - row.height(-1) || y >= row.rows.base || x !in row.nowLeft until row.nowLeft + row.nowWidth) assertEquals(0, levels[x, y].toInt(), "$x $y")
    }
}

/** The signs keep their place all day, and the sun keeps clear of them. */
class StayTest {
    private val notes = listOf(Note(Sign.RAIN, "2 L", from = 22), Note(Sign.WIND, "45 km/h", from = 18), Note(Sign.SUNSET, null, at = java.time.LocalTime.of(20, 12)))

    @Test
    fun `no hour of the day moves the signs`() {
        for (digits in DigitSize.entries) for (spot in listOf(SignSpot.AUTO, SignSpot.MIDDLE)) for (rain in listOf(RainInfo.NONE, RainInfo.FULL)) for ((w, h) in listOf(1284 to 1656, 1284 to 1413, 1284 to 1168, 1284 to 926, 960 to 1413)) for (kinds in listOf(Sign.usual, Sign.entries.toSet())) {
            val look = Look(range = true, digits = digits, signs = spot, signKinds = kinds, strip = Strip.DETAILED, rainInfo = rain, conditionSize = TextSize.LARGE)
            val places = (0..47).map { half ->
                val state = SceneState(half / 2f + 0.2f, 6.4f, 20.2f, weather = Weather.Partly, temperature = 17f, preferences = Preferences(look = look))
                val hours = List(20) { HourValue(14f, it == 6, litres = if (it == 6) 2f else 0f) }
                val card = Card(state, "Schwarzenbach", Condition.text(state), 17, hours, state.hour.toInt(), range = 9..18, first = (state.hour.toInt() + 1) % 24, current = HourValue(14f, false), notes = notes)
                val view = View.fitting(w, h, 3, true, card::ground)
                val signs = Signs.place(card, view, card.lines(view))
                val where = "$digits $spot $rain $w x $h at ${state.hour}"
                for (disc in state.copy(quiet = card.quiet(view)).discs()) for (sign in signs) if (sign.text.baseline < SHORE) {
                    val left = sign.text.x - Signs.INDENT
                    val right = sign.text.x + card.measure(sign.text.text, sign.text.size)
                    assertTrue(kotlin.math.hypot(disc.x - disc.x.coerceIn(left, right), disc.y - disc.y.coerceIn(sign.text.baseline - 7f, sign.text.baseline)) >= disc.radius, "$where: ${sign.text.text} in front of ${if (disc.moon) "the moon" else "the sun"}")
                    if (!disc.moon && state.hour in 8.6f..18f) {
                        val whole = (-20..20).flatMap { x -> (-20..20).filter { y -> kotlin.math.hypot(x.toFloat(), y.toFloat()) < disc.radius }.map { disc.x + x to disc.y + it } }
                        assertTrue(whole.count { (x, y) -> y < Landscape.RIDGE[x] } > whole.size / 2, "$where: the mountain hides more than half of the sun at ${disc.x} ${disc.y}")
                    }
                }
                signs.map { it.sign to Math.round(it.text.baseline - view.top) }
            }
            assertEquals(1, places.toSet().size, "$digits $spot $rain $w x $h: ${places.toSet()}")
        }
    }
}

class PatchTest {
    @Test
    fun `no letters stand on a bright patch of their own`() {
        for (weather in listOf(Weather.Clear, Weather.Partly, Weather.Overcast, Weather.Rain, Weather.Fog, Weather.Snow)) for (contrast in Contrast.entries) for (quarter in 0 until 96) {
            val state = SceneState(quarter / 4f, 5.6f, 20.9f, weather = weather, temperature = 11f, preferences = Preferences(look = Look(contrast = contrast)))
            val card = Card(state, "Schwarzenbach", Condition.text(state), 11, List(24) { HourValue(11f, false) }, quarter / 4)
            val placed = state.copy(quiet = card.quiet(View.Whole))
            val picture = SceneRenderer.landscape(placed)
            val before = picture.levels.data.copyOf()
            val writing = Writing(card, View.Whole, picture.palette, Levels(View.Whole, before.copyOf()), placed.discs())
            writing.calm(picture.levels)
            val lit = before.indices.count { before[it] < 2 && picture.levels.data[it] >= 2 }
            val area = writing.texts.filter { it.level == 0 }.sumOf { (it.text.length * it.size * 0.52 * it.size).toDouble() }
            assertTrue(lit <= area * 0.5, "$weather $contrast at ${quarter / 4f}: $lit of $area")
        }
    }
}
