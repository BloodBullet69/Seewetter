package app.seewetter.scene

import java.time.LocalDate
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LivingPictureTest {
    private val square = View.fitting(1300, 1360, 3)

    private fun card(state: SceneState) = Card(state, "Ort", Condition.text(state), Math.round(state.temperature), List(24) { HourValue(it.toFloat(), it % 5 == 0) }, state.hour.toInt())

    private val scenes = mapOf(
        "day" to SceneState(12f), "night" to SceneState(23f), "rain" to SceneState(15f, weather = Weather.HeavyRain), "fog" to SceneState(8f, weather = Weather.Fog),
        "snow" to SceneState(16f, weather = Weather.HeavySnow, temperature = -1f), "thunder" to SceneState(17f, weather = Weather.Thunder), "ice" to SceneState(13f, temperature = -12f, snowCover = 1f),
        "storm" to SceneState(11f, wind = -0.95f, weather = Weather.Partly), "newyear" to SceneState(0.1f, 8.2f, 16.3f, date = LocalDate.of(2027, 1, 1), temperature = 1f),
        "summer" to SceneState(22.6f, 5f, 21.5f, date = LocalDate.of(2026, 7, 2), temperature = 21f, preferences = Preferences(Frequency.OFTEN)),
    )

    private fun differing(a: Levels, b: Levels) = a.data.indices.count { a.data[it] != b.data[it] }

    @Test
    fun `loops close without a jump`() {
        for ((name, state) in scenes) {
            val living = LivingPicture.of(card(state), square)
            val every = living.parts.first { it.name.startsWith("ambient") }.every
            val still = LivingPicture(living.view, living.palette, living.base, living.parts.filter { it.name.startsWith("ambient") }, emptyList(), living.front, emptyList())
            val steps = (0 until every).map { differing(still.at(it), still.at(it + 1)) }
            val usual = steps.dropLast(1).sorted()[steps.size * 3 / 4]
            assertTrue(steps.last() <= usual * 1.6f + 200, "$name: ${steps.last()} pixels change at the seam, usually $usual")
        }
    }

    @Test
    fun `an hour holds every loop a whole number of times`() {
        for ((name, state) in scenes) for (part in LivingPicture.of(card(state), View.Whole).parts) assertEquals(0, Loop.TICKS_PER_HOUR % part.every, "$name: ${part.name} repeats after ${part.every}")
    }

    @Test
    fun `the first frame is the picture itself`() {
        val state = SceneState(12f).copy(hour = 12f)
        val living = LivingPicture.of(card(state), View.Whole)
        val placed = state.copy(quiet = card(state).quiet(View.Whole))
        val direct = SceneRenderer.tones(placed.copy(tick = Loop.TICKS), View.Whole, Staging(falling = false, guests = false, loops = true)).levels()
        Writing(card(state), View.Whole, living.palette, Levels(View.Whole, direct.data.copyOf()), placed.discs()).calm(direct)
        HourBars.draw(direct, card(state))
        PixelDigits.draw(direct, 14, 14, 1f)
        val alone = LivingPicture(living.view, living.palette, living.base, living.parts.filter { it.name.startsWith("ambient") }, emptyList(), living.front, emptyList())
        assertEquals(0, differing(direct, alone.at(0)))
    }

    @Test
    fun `documents stay small`() {
        for ((name, state) in scenes) {
            val start = System.nanoTime()
            val living = LivingPicture.of(card(state), square)
            val drawn = (System.nanoTime() - start) / 1_000_000
            val atlases = living.parts.map { it.name to PngAtlas.of(it.frames, living.palette) } + living.falling.map { "falling" to PngAtlas.of(listOf(it.tile), living.palette) } + listOf("base" to PngAtlas.of(listOf(living.base), living.palette), "front" to PngAtlas.of(listOf(living.front), living.palette))
            val bytes = atlases.sumOf { it.second.png.size }
            val memory = atlases.sumOf { it.second.width * it.second.height * 4 }
            println("SIZE %-8s %4d KB, %5.1f MB decoded, %d ms, %s".format(name, bytes / 1024, memory / 1048576f, drawn, atlases.joinToString { "${it.first} ${it.second.png.size / 1024}" }))
            assertTrue(bytes < 700_000 && memory < 20_000_000, "$name needs $bytes bytes and $memory in memory")
            for ((_, a) in atlases) assertTrue(a.width <= 4096 && a.height <= 4096 && a.png.size < 4 * a.width * a.height + 10_000)
        }
    }

    @Test
    fun `atlas keeps every pixel`() {
        val living = LivingPicture.of(card(scenes.getValue("day")), square)
        val part = living.parts.maxBy { it.frames.size }
        val atlas = PngAtlas.of(part.frames, living.palette)
        val image = ImageIO.read(atlas.png.inputStream())
        assertEquals(atlas.width to atlas.height, image.width to image.height)
        for (n in listOf(0, 7, part.frames.lastIndex)) for (y in 0 until atlas.frameHeight) for (x in 0 until atlas.frameWidth) {
            val argb = image.getRGB(n % atlas.columns * atlas.frameWidth + x, n / atlas.columns * atlas.frameHeight + y)
            val level = part.frames[n].data[y * atlas.frameWidth + x]
            if (level == Levels.CLEAR) assertEquals(0, argb ushr 24) else assertEquals(living.palette[level.toInt()], argb)
        }
    }

    @Test
    fun `every guest gets its part`() {
        val seen = mutableSetOf<String>()
        val words = mapOf("BIRDS" to "birds", "DEER" to "", "CAT" to "cat", "DUCKS" to "ducks", "HERON" to "heron", "BATS" to "bats", "BUTTERFLIES" to "butterfly")
        for (day in 0L..364L step 3) for (hour in listOf(5.4f, 7f, 13f, 20.4f, 22.5f)) {
            val state = SceneState(hour, 5.6f, 20.2f, date = LocalDate.of(2026, 1, 1).plusDays(day), temperature = 19f, weather = if (day % 4 == 0L) Weather.Fog else Weather.Clear, preferences = Preferences(Frequency.OFTEN))
            // Only visitors not met before are worth a whole picture.
            val fresh = Wildlife(state).visitors.filter { it.name in words && it.name !in seen }.ifEmpty { continue }
            val names = LivingPicture.of(card(state), View.Whole).parts.map { it.name }
            for (v in fresh) { assertTrue(names.any { words.getValue(v.name) in it }, "$v missing in $names"); seen += v.name }
        }
        assertTrue(seen.size >= 6, "$seen")
    }

    @Test
    fun `any widget size works and stays readable`() {
        val sizes = listOf(1284 to 1413, 1012 to 1090, 714 to 926, 1284 to 926, 1284 to 680, 1284 to 440, 714 to 440, 714 to 680, 336 to 442, 520 to 442, 714 to 1700, 1284 to 1900, 300 to 270, 2400 to 1200)
        sizes.parallelStream().forEach { (w, h) ->
            for (temperature in listOf(16f, -12f)) {
                val view = View.fitting(w, h, 3)
                val scale = View.scale(w, h, 3)
                assertTrue(scale >= 3 && view.width * scale >= w && view.height * scale >= h, "$w x $h: ${view.width} x ${view.height} at $scale")
                val state = SceneState(10f, weather = Weather.Shower, temperature = temperature)
                val card = Card(state, "Garmisch-Partenkirchen", Condition.text(state), temperature.toInt(), List(24) { HourValue(it.toFloat(), it % 5 == 0) }, 10)
                val living = LivingPicture.of(card, view)
                assertTrue(living.at(77).data.all { it in 0..3 })
                val digits = living.front.view
                for (text in living.texts) {
                    val wide = text.text.length * text.size * 0.5f
                    val from = text.left(0.5f)
                    assertTrue(from >= view.left && from + wide <= view.right && text.baseline in view.top.toFloat()..view.bottom.toFloat(), "$w x $h: ${text.text} leaves the widget")
                    assertTrue(text.size * scale >= 21, "$w x $h: ${text.text} is too small")
                    assertTrue(from + wide <= digits.left || text.baseline - text.size > digits.bottom || text.baseline < digits.top, "$w x $h at $temperature: ${text.text} runs into the temperature")
                }
                assertTrue(digits.left >= view.left && digits.right <= view.right && digits.top >= view.top, "$w x $h: temperature leaves the widget")
            }
        }
    }

    @Test
    fun `every look stays readable and inside the widget`() {
        fun light(argb: Int) = listOf(16, 8, 0).map { (argb shr it and 255) / 255.0 }.map { if (it <= 0.04045) it / 12.92 else Math.pow((it + 0.055) / 1.055, 2.4) }.let { 0.2126 * it[0] + 0.7152 * it[1] + 0.0722 * it[2] }
        fun contrast(a: Int, b: Int) = (maxOf(light(a), light(b)) + 0.05) / (minOf(light(a), light(b)) + 0.05)
        for (mood in Mood.entries) for (contrast in Contrast.entries) for (hour in listOf(3f, 7f, 12f, 19.7f)) {
            val p = SceneState(hour, preferences = Preferences(look = Look(mood = mood, contrast = contrast))).light().palette
            assertTrue(contrast(p.glow, p.mid) >= 2.9 && contrast(p.light, p.dark) >= 3.0, "$mood $contrast at $hour")
        }
        val looks = DigitSize.entries.flatMap { d -> listOf(true, false).flatMap { b -> Clock.entries.map { c -> Look(digits = d, range = true, place = b, strip = if (b) Strip.SIMPLE else Strip.NONE, clock = c) } } } +
            DigitSize.entries.flatMap { d -> TextSize.entries.map { t -> Look(digits = d, range = true, placeSize = t, conditionSize = t, rangeSize = t, feltSize = t, feltSpot = if (d == DigitSize.SMALL || t == TextSize.LARGE) FeltSpot.NUMBER else FeltSpot.LEFT) } }
        looks.parallelStream().forEach { look ->
            for ((w, h) in listOf(1284 to 1413, 714 to 926, 714 to 440, 336 to 442)) for (temperature in listOf(104, -12, 5)) {
                val view = View.fitting(w, h, 3, look.bars)
                val state = SceneState(23.4f, preferences = Preferences(look = look))
                val living = LivingPicture.of(Card(state, "Garmisch-Partenkirchen", "Klare Nacht", temperature, List(24) { HourValue(it.toFloat(), false) }, 23, range = -12..104, felt = -19), view)
                val digits = living.front.view
                for (text in living.texts) {
                    val wide = text.text.length * text.size * 0.5f
                    val from = text.left(0.5f)
                    assertTrue(from >= view.left && from + wide <= view.right, "$look $w x $h: ${text.text} leaves the widget")
                    assertTrue(look.digits == DigitSize.NONE || from + wide <= digits.left || text.baseline - text.size * 0.8f > digits.bottom || text.baseline < digits.top, "$look $w x $h at $temperature: ${text.text} runs into the temperature")
                }
                assertEquals(look.bars && view.bars, living.texts.any { it.align == Align.CENTER && it.baseline > 200f })
                assertEquals(if (view.narrow && look.digits == DigitSize.NONE) 0 else 1, living.texts.count { it.text == "Gefühlt −19°" }, "$look $w x $h")
                val lines = living.texts.filter { it.align == Align.LEFT && it.baseline < 200f }.sortedBy { it.baseline }
                for ((a, b) in lines.zipWithNext()) assertTrue(b.baseline - b.size * 0.75f > a.baseline + a.size * 0.1f, "$look $w x $h: ${a.text} touches ${b.text}")
            }
        }
    }

    /** Temperatures that are awkward to write: long, equal, jumping, warm in Fahrenheit. */
    private val days = mapOf(
        "mild" to List(24) { 12f + 6f * kotlin.math.sin((it - 9) / 24f * 6.28f) }, "frost" to List(24) { -14f + 5f * kotlin.math.sin((it - 9) / 24f * 6.28f) }, "around zero" to List(24) { 3f - it % 12 * 0.6f },
        "even" to List(24) { 9f }, "jumps" to List(24) { if (it % 2 == 0) -12f else 31f }, "front" to List(24) { if (it < 15) 28f else 11f }, "hot in Fahrenheit" to List(24) { 96f + it % 9 },
    )

    private fun detailed(look: Look, hour: Float, day: List<Float>): Card {
        val first = if (look.ahead > 0) (hour.toInt() + 1) % 24 else null
        val hours = List(if (first == null) 24 else look.ahead) { HourValue(day[((first ?: 0) + it) % 24], it % 7 == 0) }
        return Card(SceneState(hour, temperature = day[hour.toInt()], preferences = Preferences(look = look)), "Ort", "Klar", Math.round(day[hour.toInt()]), hours, hour.toInt(), first = first)
    }

    @Test
    fun `numbers at the bars never touch anything`() {
        val looks = listOf(Strip.DETAILED, Strip.HOURLY).flatMap { s -> Period.entries.flatMap { p -> Clock.entries.flatMap { c -> NumberSize.entries.map { n -> Look(strip = s, period = p, clock = c, numberSize = n) } } } }
        val sizes = listOf(1284 to 1413, 1012 to 1090, 714 to 926, 560 to 1000, 480 to 1000, 1284 to 926, 714 to 1700, 1284 to 1900, 2400 to 1200)
        looks.parallelStream().forEach { look ->
            for ((w, h) in sizes) for ((name, day) in days) for (hour in listOf(0.2f, 6.9f, 12f, 17.5f, 23.9f)) {
                val view = View.fitting(w, h, 3)
                val texts = detailed(look, hour, day).texts(view).filter { it.align == Align.CENTER }
                val where = "$look ${w}x$h $name at $hour"
                assertTrue(texts.size >= 5, "$where: $texts")
                val boxes = texts.map { t -> (t.text.length * t.size * 0.5f).let { listOf(t.x - it / 2, t.baseline - t.size * 0.72f, t.x + it / 2, t.baseline) } }
                for ((i, a) in boxes.withIndex()) {
                    assertTrue(a[0] >= view.left + 2 && a[2] <= view.right - 2 && a[3] <= view.bottom, "$where: ${texts[i].text} leaves the widget")
                    assertTrue(texts[i].size >= 5f, "$where: ${texts[i].text} is too small")
                    for (j in 0 until i) { val b = boxes[j]; assertTrue(a[2] <= b[0] || b[2] <= a[0] || a[3] <= b[1] || b[3] <= a[1], "$where: ${texts[i].text} touches ${texts[j].text}") }
                }
            }
        }
    }

    @Test
    fun `twelve hours show every temperature with its hour`() {
        val day = days.getValue("mild")
        val texts = detailed(Look(strip = Strip.HOURLY, period = Period.HALF), 18.4f, day).texts(View.fitting(1284, 1413, 3))
        val hours = listOf(19, 20, 21, 22, 23, 0, 1, 2, 3, 4, 5, 6)
        assertEquals(listOf("jetzt") + hours.map { "$it" }, texts.filter { it.baseline == HOURS }.map { it.text })
        assertEquals((listOf(18) + hours).map { "${Math.round(day[it])}°" }, texts.filter { it.text.endsWith("°") }.sortedBy { it.x }.map { it.text })
    }

    @Test
    fun `five sizes can be told apart and none loses an hour`() {
        for (strip in listOf(Strip.DETAILED, Strip.HOURLY)) for (period in Period.entries) {
            val numbers = NumberSize.entries.map { n -> detailed(Look(strip = strip, period = period, numberSize = n), 18f, days.getValue("mild")).texts(View.fitting(1284, 1413, 3)).filter { it.align == Align.CENTER && it.size != Row.TIME && it.baseline != HOURS } }
            val sizes = numbers.map { it.minOf { t -> t.size } }
            assertTrue(sizes.zipWithNext().all { (a, b) -> b >= a * 1.04f }, "$strip $period: $sizes")
            // In a whole day small numbers get closer to the marker than large ones, on both sides.
            if (strip == Strip.HOURLY) numbers.map { it.size }.let { assertTrue(it.max() - it.min() <= if (period == Period.DAY) 2 else 0, "$period: $it") }
        }
    }

    @Test
    fun `at six in the evening the coming night can be read`() {
        val day = List(24) { if (it in 1..5) -1f else 5f }
        for (strip in listOf(Strip.DETAILED, Strip.HOURLY)) for (period in listOf(Period.HALF, Period.AHEAD)) {
            val texts = detailed(Look(strip = strip, period = period), 18f, day).texts()
            val cold = texts.filter { it.text.startsWith("\u22121") }
            assertTrue(cold.count { it.level == 3 } == 1 && cold.all { it.x > texts.first { t -> t.text == "jetzt" }.x }, "$strip $period: ${texts.map { it.text }}")
        }
        // The simple strip stays as it was.
        assertEquals(listOf("18 Uhr", "0 Uhr", "6 Uhr", "12 Uhr", "18 Uhr"), detailed(Look(), 18f, day).texts().drop(2).map { it.text })
    }

    private val notes = listOf(
        listOf(Note(Sign.RAIN, "7 L", from = 15)), listOf(Note(Sign.SNOW, "12 cm", until = 13), Note(Sign.WIND, "115 km/h", from = 22)),
        listOf(Note(Sign.THUNDER, null, from = 17), Note(Sign.SNOW, "0,3 cm", from = 23), Note(Sign.RAIN, "2,5 L", until = 18), Note(Sign.WIND, "55 km/h")),
        listOf(Note(Sign.RAIN, "7 L", from = 15), Note(Sign.WIND, "55 km/h"), Note(Sign.UV, "UV 11", until = 16), Note(Sign.SUNSET, null, at = java.time.LocalTime.of(20, 5))),
    )

    @Test
    fun `signs find a place of their own`() {
        val sizes = listOf(1284 to 1413, 1284 to 1310, 714 to 926, 480 to 1000, 1284 to 926, 1284 to 680, 714 to 440, 336 to 442, 1284 to 1900, 714 to 1700, 2400 to 1200)
        val looks = SignSpot.entries.filter { it != SignSpot.NONE }.flatMap { spot -> DigitSize.entries.flatMap { d -> listOf(Look(signs = spot, signKinds = Sign.entries.toSet(), digits = d, range = true, feltSpot = FeltSpot.NUMBER), Look(signs = spot, signKinds = Sign.entries.toSet(), digits = d, strip = Strip.HOURLY, period = Period.HALF, rainInfo = RainInfo.FULL, clock = Clock.ENGLISH), Look(signs = spot, signKinds = Sign.entries.toSet(), digits = d, strip = Strip.DETAILED, period = Period.DAY, place = false), Look(signs = spot, digits = d, range = true, signSize = TextSize.HUGE, placeSize = TextSize.HUGE, feltSize = TextSize.TINY), Look(signs = spot, digits = d, signSize = TextSize.TINY, conditionSize = TextSize.HUGE)) } }
        var above = 0
        looks.parallelStream().forEach { look ->
            for ((w, h) in sizes) for (hour in listOf(7.5f, 10f, 12.5f, 16f, 19f, 23f)) for (temperature in listOf(6, 28, -12)) for (now in notes) {
                val view = View.fitting(w, h, 3, look.bars)
                val state = SceneState(hour, preferences = Preferences(look = look))
                val hours = List(if (look.ahead > 0) look.ahead else 24) { HourValue(9f + it % 5, it in 2..6, false, 0.4f * (it % 7)) }
                val card = Card(state, "Bad Tölz", "Bedeckt", temperature, hours, hour.toInt(), range = -12..28, first = if (look.ahead > 0) (hour.toInt() + 1) % 24 else null, felt = temperature - 3, notes = now)
                val lines = card.lines(view)
                val signs = Signs.place(card, view, lines)
                val where = "$look ${w}x$h at $hour with $temperature: ${signs.map { it.text.text }}"
                if (view.bars) assertTrue(signs.isNotEmpty(), "$where nothing shown")
                if (signs.any { it.text.baseline < 150f }) synchronized(this) { above++ }
                fun CardText.box(before: Float = 0f) = (text.length * size * 0.5f).let { wide -> (left(0.5f) - before).let { listOf(it, baseline - size * 0.72f, it + wide + before, baseline) } }
                val boxes = signs.map { it.text.box(12f) } + lines.map { it.box() }
                for ((i, a) in boxes.withIndex().take(signs.size)) {
                    assertTrue(a[0] >= view.left && a[2] <= view.right - 1 && a[1] >= view.top && a[3] <= view.bottom, "$where leave the widget")
                    for ((j, b) in boxes.withIndex()) if (i != j) assertTrue(a[2] <= b[0] || b[2] <= a[0] || a[3] <= b[1] || b[3] <= a[1], "$where touch other text")
                    if (look.digits != DigitSize.NONE && !view.narrow) assertTrue(a[2] <= PixelDigits.leftEdge(view, temperature, look.digits) || a[1] > view.top + 80, "$where run into the temperature")
                    if (view.bars && !view.narrow) for (d in state.copy(quiet = card.quiet(view)).discs()) if (d.visible > 0.15f) assertTrue(kotlin.math.hypot(d.x - d.x.coerceIn(a[0], a[2]), d.y - d.y.coerceIn(a[1], a[3])) >= d.radius, "$where cover sun or moon")
                }
            }
        }
        assertTrue(above > 500, "only $above signs in the sky")
    }

    /** Rain in the given hours of the day, with [litres] in each; it is [hour] o'clock and a half. */
    private fun wet(look: Look, hour: Int, litres: Map<Int, Float>, snow: Boolean = false, notes: List<Note> = emptyList()): Card {
        fun value(h: Int, part: Float = 1f) = (litres[h % 24] ?: 0f).let { HourValue(5f + h % 6, it > 0f, snow, it * part, if (snow) it * part else 0f) }
        val first = if (look.ahead > 0) (hour + 1) % 24 else null
        return Card(SceneState(hour + 0.5f, preferences = Preferences(look = look)), "Ort", "Regen", 5, List(if (first == null) 24 else look.ahead) { value((first ?: 0) + it) }, hour, first = first, current = value(hour, 0.5f), notes = notes)
    }

    private fun rainTexts(card: Card, height: Int): Pair<View, List<String>> = View.fitting(1284, height, 3, true, card::ground).let { view -> view to Rain(card, view, Row.of(card, view)).texts().map { it.text } }

    @Test
    fun `rain hangs below its hours, longer when it is heavier and larger in tall widgets`() {
        val look = Look(strip = Strip.DETAILED, period = Period.AHEAD, rainInfo = RainInfo.FULL)
        val later = wet(look, 13, mapOf(15 to 0.4f, 16 to 1.8f, 17 to 3.2f, 18 to 0.9f, 19 to 0.7f, 23 to 0.9f))
        val lengths = listOf(1413, 1560, 1900).map { height ->
            val view = View.fitting(1284, height, 3, true, later::ground)
            val rain = Rain(later, view, Row.of(later, view))
            assertEquals(listOf(1..5, 9..9), rain.spells)
            assertEquals(3, (1..5).maxBy(rain::length))
            assertTrue(rain.length(1) in 2 until rain.length(2) && rain.length(0) == 0, "$height")
            rain.length(3)
        }
        assertTrue(lengths == lengths.sorted() && lengths.first() >= 5 && lengths.last() >= 24, "$lengths")
        assertEquals(setOf("7 L", "0,9 L"), rainTexts(later, 1900).second.toSet())
        // Only half of the hour that has begun is left, and the band begins below the marker.
        val now = wet(look, 15, mapOf(15 to 1f, 16 to 0.8f, 17 to 0.4f))
        assertEquals(listOf("1,7 L"), rainTexts(now, 1413).second)
        assertEquals(-1..1, Rain(now, View.Whole, Row.of(now, View.Whole)).spells.single())
        assertEquals(listOf("1,7 cm"), rainTexts(wet(look, 15, mapOf(15 to 1f, 16 to 0.8f, 17 to 0.4f), snow = true), 1900).second)
        // Twelve hours have a number at every bar as soon as there is room, and always in the band.
        val twelve = look.copy(strip = Strip.HOURLY, period = Period.HALF)
        val fall = mapOf(15 to 0.4f, 16 to 1.8f, 17 to 3.2f)
        assertEquals(listOf("5 L"), rainTexts(wet(twelve, 13, fall), 1413).second)
        assertEquals(listOf("5 L", "0,4", "1,8", "3,2"), rainTexts(wet(twelve, 13, fall), 1900).second)
        assertEquals(listOf("0,4", "1,8", "3,2", "Liter"), rainTexts(wet(twelve.copy(rainInfo = RainInfo.BAND), 13, fall), 1413).second)
        // A single dry hour does not end the rain.
        assertEquals(setOf("2 L"), rainTexts(wet(look.copy(period = Period.DAY), 12, mapOf(2 to 1f, 3 to 1f, 14 to 1f, 16 to 1f)), 1900).second.toSet())
    }

    @Test
    fun `there is air between the hours and the rain below them`() {
        for (height in listOf(1413, 1900)) for (info in RainInfo.entries.drop(1)) for (period in Period.entries) for (suns in listOf(false, true)) {
            val gaps = RainGap.entries.map { gap ->
                val card = wet(Look(strip = Strip.DETAILED, rainInfo = info, period = period, rainGap = gap, sunMarks = suns), 15, mapOf(15 to 1f, 16 to 0.4f))
                val view = View.fitting(1284, height, 3, true, card::ground)
                val rows = Row.of(card, view).rows
                val levels = Levels(view).also { HourBars.draw(it, card) }
                // A letter like the j in "jetzt" reaches two rows below the line.
                val band = (rows.hours.toInt()..view.bottom).first { y -> (view.left..view.right).any { levels[it, y] > 0 } }
                assertTrue(band == rows.rain && band - rows.hours >= 6.5f, "$info $height $period $gap: ${rows.hours} and $band")
                band - rows.hours
            }
            // Even a square widget gives the usual gap more air than the narrow one, a tall one tells all three apart.
            assertTrue(gaps[1] > gaps[0] && if (height == 1900) gaps[0] < 7.5f && gaps[1] >= 11f && gaps[2] >= 16f else gaps[2] >= gaps[1], "$info $height $period: $gaps")
        }
    }

    @Test
    fun `dry days leave as much air below the hours as beside the bars`() {
        for (info in RainInfo.entries) for ((width, height) in listOf(1284 to 1168, 1284 to 1413, 1284 to 1560, 1284 to 1900, 1284 to 926)) for (suns in listOf(false, true)) for (period in Period.entries) {
            val card = wet(Look(strip = Strip.DETAILED, rainInfo = info, sunMarks = suns, period = period), 13, emptyMap())
            val view = View.fitting(width, height, 3, true, card::ground)
            val row = Row.of(card, view)
            val left = (if (row.timed) row.left(0) else row.nowLeft) - view.left
            val right = view.right - (row.left(row.count - 1) + row.width - 1)
            val below = view.bottom - row.rows.hours
            val where = "$info $width x $height $suns $period: $left left, $right right, $below below"
            assertTrue(Rain(card, view, row).texts().isEmpty() && kotlin.math.abs(left - right) <= 1, where)
            assertTrue(below >= minOf(minOf(left, right) * 0.7f, 12f) && below in 10f..22f, where)
        }
        assertTrue(rainTexts(wet(Look(strip = Strip.DETAILED), 13, mapOf(15 to 2f)), 1900).second.isEmpty())
    }

    @Test
    fun `rain below the hours never touches anything nor stands below a foreign band`() {
        val falls = listOf(mapOf(15 to 0.4f), (0..23).associateWith { 0.3f + it % 5 }, (0..23 step 3).associateWith { 12.5f }, mapOf(0 to 3f, 3 to 0.2f, 7 to 9f, 8 to 9f, 9 to 9f, 23 to 0.5f))
        val looks = RainInfo.entries.drop(1).flatMap { info -> listOf(Strip.SIMPLE, Strip.DETAILED, Strip.HOURLY).flatMap { strip -> Period.entries.flatMap { period -> Clock.entries.map { Look(rainInfo = info, strip = strip, period = period, clock = it) } } } }
        looks.parallelStream().forEach { look ->
            for ((w, h) in listOf(1284 to 1413, 1284 to 1310, 714 to 926, 560 to 1000, 480 to 1300, 714 to 1700, 1284 to 1560, 1284 to 1900, 2400 to 1200)) for (fall in falls) for (hour in listOf(0, 7, 15, 23)) for (snow in listOf(false, true)) {
                val card = wet(look, hour, fall, snow)
                val view = View.fitting(w, h, 3, true, card::ground)
                val texts = card.texts(view).filter { it.baseline > Row.of(card, view).rows.base - 4 }
                val where = "$look ${w}x$h at $hour $fall"
                val boxes = texts.map { t -> (t.text.length * t.size * 0.48f).let { listOf(t.left(0.48f), t.baseline - t.size * 0.72f, t.left(0.48f) + it, t.baseline) } }
                for ((i, a) in boxes.withIndex()) {
                    assertTrue(a[0] >= view.left + 3 && a[2] <= view.right - 2 && a[3] <= view.bottom - 1, "$where: ${texts[i].text} leaves the widget")
                    for (j in 0 until i) { val b = boxes[j]; assertTrue(a[2] <= b[0] || b[2] <= a[0] || a[3] <= b[1] || b[3] <= a[1], "$where: ${texts[i].text} touches ${texts[j].text}") }
                }
                val row = Row.of(card, view)
                val rain = Rain(card, view, row)
                for (t in rain.texts()) {
                    val touched = rain.spells.count { s -> rain.band(s).let { b -> t.x - 7f < b.last && t.x + t.text.length * t.size * 0.45f > b.first } }
                    assertTrue(touched <= 1, "$where: ${t.text} stands below $touched bands")
                }
                val levels = Levels(view).also { HourBars.draw(it, card) }
                if (fall.size < 24 && rain.spells.isNotEmpty()) assertTrue((view.left..view.right).none { x -> rain.spells.none { x in rain.band(it) } && levels[x, row.rows.rain] > 0 }, "$where: rain where it is dry")
            }
        }
    }

    @Test
    fun `writing stands out from the sky in any weather`() {
        val weathers = listOf(Weather.Clear, Weather.Partly, Weather.Overcast, Weather.Fog, Weather.Snow, Weather.Rain)
        val looks = listOf(Look(range = true), Look(range = true, signs = SignSpot.LEFT, feltSpot = FeltSpot.NUMBER), Look(range = true, digits = DigitSize.SMALL, feltSpot = FeltSpot.NUMBER, strip = Strip.NONE))
        var dark = 0
        var crossed = 0
        listOf(1284 to 1413, 714 to 926, 1284 to 680, 1284 to 1900, 336 to 442).parallelStream().forEach { (w, h) ->
            for (look in looks) for (weather in weathers) for (hour in listOf(2f, 7.3f, 8.7f, 10f, 12.5f, 16f, 18.6f, 20f)) {
                val view = View.fitting(w, h, 3, look.bars)
                val state = SceneState(hour, weather = weather, preferences = Preferences(look = look))
                val card = Card(state, "Seeblick", Condition.text(state), 14, List(24) { HourValue(it.toFloat(), false) }, hour.toInt(), range = 8..17, felt = 12, notes = notes[1])
                val placed = state.copy(quiet = card.quiet(view))
                val picture = SceneRenderer.landscape(placed, view)
                val writing = Writing(card, view, picture.palette, Levels(view, picture.levels.data.copyOf()), placed.discs())
                writing.calm(picture.levels)
                for (text in writing.texts.filter { it.baseline < SHORE }) {
                    if (text.level == 0) synchronized(this) { dark++ }
                    if (text.cuts.isNotEmpty()) synchronized(this) { crossed++ }
                    var against = 0
                    var all = 0
                    for (y in (text.baseline - text.size * 0.7f).toInt()..text.baseline.toInt()) for (x in text.left().toInt()..(text.left() + text.text.length * text.size * 0.5f).toInt()) {
                        if (x to y !in view || text.cuts.any { it.row == y && x >= it.left && x < it.right }) continue
                        all++
                        if ((picture.levels[x, y] >= 2) == (text.level == 3)) against++
                    }
                    assertTrue(against <= all * 0.45f, "$look ${w}x$h $weather at $hour: ${text.text} in ${text.level} has $against of $all against it")
                }
            }
        }
        // Dark letters are for really bright skies only, but both cases have to have been looked at.
        assertTrue(dark > 20 && crossed > 10, "$dark dark, $crossed across a disc")
    }

    @Test
    fun `sun and moon keep their usual way when nothing is in it and never jump`() {
        val short = Card(SceneState(9f), "Ort", "Sonnig", 14, List(24) { HourValue(9f, false) }, 9).quiet(View.Whole)
        val full = Card(SceneState(9f, preferences = Preferences(look = Look(range = true, signs = SignSpot.LEFT))), "Garmisch-Partenkirchen", "Starker Regen", 6, List(24) { HourValue(9f, false) }, 9, range = -3..9, felt = 3, notes = notes[2]).quiet(View.Whole)
        for (minute in 0 until 24 * 60 step 5) for (phase in listOf(0.2f, 0.5f, 0.8f)) {
            fun discs(quiet: Quiet, at: Int) = SceneState(at / 60f, moonPhase = phase, quiet = quiet).discs()
            for (disc in discs(short, minute)) discs(Quiet.None, minute).first { it.moon == disc.moon }.let { assertTrue(kotlin.math.abs(it.x - disc.x) < 14f, "$minute: ${it.x} became ${disc.x}") }
            if (minute + 5 < 24 * 60) for (disc in discs(full, minute)) discs(full, minute + 5).firstOrNull { it.moon == disc.moon }?.let { assertTrue(kotlin.math.abs(it.x - disc.x) < 3f && kotlin.math.abs(it.y - disc.y) < 8f, "$minute at $phase: jumps from ${disc.x}, ${disc.y} to ${it.x}, ${it.y}") }
        }
    }

    @Test
    fun `the sun sinks behind the hills instead of vanishing`() {
        val y = (0..10).map { SceneState(20f + it * 0.08f, sunset = 20f).discs().first { d -> !d.moon }.y }
        assertTrue(y.zipWithNext().all { (a, b) -> b > a && b - a < 6f }, "$y")
    }

    @Test
    fun `half suns stand in every strip but only on request`() {
        fun suns(look: Look): Int {
            val card = detailed(look, 12f, days.getValue("mild"))
            val levels = Levels(View.Whole).also { HourBars.draw(it, card) }
            return Row.of(card, View.Whole).rows.suns.let { it..it + 3 }.sumOf { y -> (0 until SCENE_WIDTH).count { levels[it, y] >= 2 } }
        }
        for (strip in listOf(Strip.SIMPLE, Strip.DETAILED, Strip.HOURLY)) for (period in Period.entries) assertTrue(suns(Look(strip = strip, period = period, sunMarks = true)) >= suns(Look(strip = strip, period = period)) + 25, "$strip $period")
    }

    @Test
    fun `every amount stands exactly below the middle of its band`() {
        for ((w, h) in listOf(1284 to 1413, 1284 to 1900, 1012 to 1090, 714 to 926, 1284 to 926, 2400 to 1200)) for (info in RainInfo.entries.drop(1)) for (strip in listOf(Strip.SIMPLE, Strip.DETAILED, Strip.HOURLY)) for (period in Period.entries) for (hour in listOf(0, 9, 22)) for (rainy in 0..23) for (long in listOf(1, 3)) {
            val card = wet(Look(rainInfo = info, strip = strip, period = period), hour, (0 until long).associate { (rainy + it) % 24 to 0.3f })
            val view = View.fitting(w, h, 3, true, card::ground)
            val rain = Rain(card, view, Row.of(card, view))
            val where = "$info $strip $period ${w}x$h at $hour with rain from $rainy"
            for (label in rain.labels) {
                val end = label.text.x + label.text.text.length * label.text.size * 0.53f
                assertTrue(rain.spells.any { s -> rain.band(s).let { kotlin.math.abs(it.first + it.last + 1 - label.left - end) / 2 <= 0.6f } }, "$where: ${label.text.text} from ${label.left} to $end, bands ${rain.spells.map(rain::band)}")
            }
            assertEquals(if (info == RainInfo.BAND && rain.texts().isNotEmpty() && rain.labels.isEmpty()) 0 else rain.spells.size, rain.labels.size, "$where: an amount is missing")
        }
    }

    /** Every way to set up the strip, with the rarer choices spread over the common ones. */
    private val strips = listOf(Strip.SIMPLE, Strip.DETAILED, Strip.HOURLY).flatMap { strip -> Period.entries.flatMap { period -> BarSize.entries.flatMap { bars -> RainGap.entries.flatMap { gap -> TextSize.entries.flatMap { size -> listOf(true, false).map { suns ->
        val mixed = strip.ordinal + period.ordinal + bars.ordinal + gap.ordinal + size.ordinal
        Look(range = true, strip = strip, period = period, barSize = bars, rainGap = gap, amountSize = size, sunMarks = suns, rainInfo = RainInfo.entries[1 + mixed % 2], amountInk = AmountInk.entries[mixed % 3], numberSize = NumberSize.entries[mixed % 5], signs = if (mixed % 4 == 0) SignSpot.BOTTOM else SignSpot.AUTO, clock = Clock.entries[mixed % 3])
    } } } } } }

    /** Narrow, square, tall, wide, nearly square, and the smallest that has bars. */
    private val widgets = listOf(560 to 1000, 1284 to 1413, 1284 to 1900, 2400 to 1200, 714 to 926, 1284 to 1660, 480 to 750)

    private fun CardText.box() = (text.length * size * 0.48f).let { wide -> listOf(left(0.48f), baseline - size * 0.72f, left(0.48f) + wide, baseline) }

    private fun apart(a: List<Float>, b: List<Float>) = a[2] <= b[0] || b[2] <= a[0] || a[3] <= b[1] || b[3] <= a[1]

    @Test
    fun `no choice of sizes makes anything in the strip touch or leave the widget`() {
        val falls = listOf(emptyMap(), mapOf(14 to 0.4f, 15 to 0.6f), mapOf(23 to 0.2f, 0 to 6.4f, 1 to 3f, 9 to 0.5f, 13 to 1f))
        strips.parallelStream().forEach { look ->
            for ((w, h) in widgets) for (fall in falls) for (hour in listOf(0, 13, 22)) {
                val card = wet(look, hour, fall, snow = look.amountSize == TextSize.HUGE, notes = notes[1])
                val view = View.fitting(w, h, 3, true, card::ground)
                val where = "$look ${w}x$h at $hour $fall"
                val row = Row.of(card, view)
                val rows = row.rows
                val rain = Rain(card, view, row)
                val texts = card.texts(view).filter { it.baseline > SHORE + 50 }
                val boxes = texts.map { it.box() }
                for ((i, a) in boxes.withIndex()) {
                    assertTrue(a[0] >= view.left + 3 && a[2] <= view.right - 2 && a[3] <= view.bottom - 2, "$where: ${texts[i].text} leaves the widget")
                    for (j in 0 until i) assertTrue(apart(a, boxes[j]), "$where: ${texts[i].text} touches ${texts[j].text}")
                }
                // Bars, marker, half suns and drops never run into a text; only the glow around the marker may lie behind one.
                val levels = Levels(view).also { HourBars.draw(it, card) }
                val bands = texts.filter { rain.spells.isNotEmpty() && it.baseline > rows.rain && it.baseline < rows.rain + rows.band }
                for (t in texts - bands.toSet()) t.box().let { b ->
                    for (y in b[1].toInt() + 1 until b[3].toInt()) for (x in b[0].toInt() + 1 until b[2].toInt()) assertTrue(levels[x, y] <= if (y < rows.base) 1 else 0, "$where: something stands behind ${t.text}")
                }
                assertTrue((view.left..view.right).none { levels[it, view.bottom] > 0 || levels[it, view.bottom - 1] > 0 }, "$where: cut at the lower edge")
                assertTrue(rows.base - rows.tallest > SHORE + 60, "$where: bars in the lake")
                for (bar in 0 until row.count) assertTrue(row.pitch - row.width >= 1 && row.height(bar) <= rows.tallest, "$where: no gap between the bars")
                for (label in rain.labels) {
                    val end = label.text.x + label.text.text.length * label.text.size * 0.53f
                    // Only at the very edge of the narrowest widgets a wide amount may have to give way a little.
                    assertTrue(rain.spells.any { s -> rain.band(s).let { kotlin.math.abs(it.first + it.last + 1 - label.left - end) / 2 <= if (view.narrow) 3.5f else 0.6f } }, "$where: ${label.text.text} is not below the middle of its band: ${label.left} to $end of ${view.left}..${view.right}, ${label.shift}, ${rain.spells.map(rain::band)}, ${label.text.size}")
                    assertTrue(kotlin.math.abs(label.top + label.shape.size / 2f - label.text.baseline + label.text.size * 0.36f) <= 0.8f, "$where: the drop stands higher or lower than ${label.text.text}")
                }
            }
        }
    }

    @Test
    fun `zones hold what they are named after and hardly overlap`() {
        strips.filter { it.amountSize != TextSize.SMALL && it.amountSize != TextSize.NORMAL }.parallelStream().forEach { look ->
            for ((w, h) in widgets) for (fall in listOf(emptyMap(), mapOf(14 to 0.4f, 15 to 0.6f), mapOf(0 to 6.4f, 9 to 0.5f))) {
                val card = wet(look, 13, fall, notes = notes[1])
                val view = View.fitting(w, h, 3, true, card::ground)
                val zones = Areas.of(card, view)
                val where = "$look ${w}x$h $fall"
                val row = Row.of(card, view)
                val rain = Rain(card, view, row)
                fun Areas.Field.holds(b: List<Float>) = b[0] >= left - 0.5f && b[2] <= right + 0.5f && b[1] >= top - 0.5f && b[3] <= bottom + 0.5f
                assertEquals(rain.spells.isNotEmpty(), Area.RAIN in zones, where)
                val strip = zones.getValue(Area.STRIP)
                for (t in card.lines(view).filter { it.baseline > SHORE + 50 }) {
                    val zone = if (rain.spells.isNotEmpty() && t.baseline > row.rows.rain) zones.getValue(Area.RAIN) else strip
                    assertTrue(zone.holds(t.box()), "$where: ${t.text} is outside its zone")
                }
                assertTrue(strip.holds(listOf(row.left(0).toFloat(), row.rows.base - (0 until row.count).maxOf(row::height).toFloat(), row.left(row.count - 1) + row.width.toFloat(), row.rows.suns + 4f)), "$where: bars outside their zone")
                for (s in rain.spells) assertTrue(zones.getValue(Area.RAIN).holds(rain.band(s).let { listOf(it.first.toFloat(), row.rows.rain.toFloat(), it.last + 1f, row.rows.rain + row.rows.band + s.maxOf(rain::length).toFloat()) }), "$where: rain outside its zone")
                for (sign in Signs.place(card, view, card.lines(view))) assertTrue(zones.getValue(Area.SIGNS).holds(sign.text.box()), "$where: sign outside its zone")
                for ((a, one) in zones) for ((b, other) in zones) if (a < b) {
                    val wide = minOf(one.right, other.right) - maxOf(one.left, other.left)
                    val high = minOf(one.bottom, other.bottom) - maxOf(one.top, other.top)
                    if (b in setOf(Area.STRIP, Area.RAIN) || a in setOf(Area.STRIP, Area.RAIN)) assertTrue(wide <= 0f || high <= 4f, "$where: $a and $b share $wide x $high")
                }
            }
        }
    }

    @Test
    fun `three sizes of bars can be told apart, even on a flat day`() {
        for ((w, h) in widgets) for (period in Period.entries) for (day in listOf(days.getValue("mild"), days.getValue("even"))) {
            val filled = BarSize.entries.map { size ->
                val card = detailed(Look(strip = Strip.DETAILED, period = period, barSize = size), 1f, day)
                val view = View.fitting(w, h, 3, true, card::ground)
                Row.of(card, view).let { row -> (0 until row.count).sumOf { row.height(it) * row.width } }
            }
            assertTrue(filled[1] > filled[0] * 1.3f && filled[2] > filled[1] * 1.15f, "$period ${w}x$h: $filled")
        }
        fun rows(size: BarSize, width: Int, height: Int) = wet(Look(strip = Strip.DETAILED, barSize = size, rainInfo = RainInfo.FULL, sunMarks = true), 13, mapOf(15 to 3f)).let { card -> Row.of(card, View.fitting(width, height, 3, true, card::ground)).rows }
        assertEquals(listOf(28 to 5, 36 to 13, 46 to 16), BarSize.entries.map { rows(it, 1284, 1900).let { r -> r.tallest to r.shortest } })
        // A square widget with rain has less ground, but the largest bars stay the largest.
        assertTrue(BarSize.entries.map { rows(it, 1284, 1413).tallest }.zipWithNext().all { (a, b) -> a < b })
    }

    @Test
    fun `the strip leaves the sky to the picture`() {
        for (look in strips) for ((w, h) in widgets) for (fall in listOf(emptyMap(), mapOf(0 to 6.4f, 15 to 3f))) {
            val card = wet(look, 13, fall)
            val view = View.fitting(w, h, 3, true, card::ground)
            // The peak of the mountain stands at 50, the roof of the house at 104. Flat widgets have always shown less of the sky.
            if (view.height >= 283) assertTrue(view.top <= 29, "$look ${w}x$h: the picture begins at ${view.top}")
        }
    }

    @Test
    fun `amounts come in the wanted colour and white stays white`() {
        for ((ink, level) in mapOf(AmountInk.GLOW to 3, AmountInk.CALM to 2, AmountInk.WHITE to 5)) for (info in RainInfo.entries.drop(1)) {
            val card = wet(Look(strip = Strip.DETAILED, rainInfo = info, amountInk = ink), 13, mapOf(15 to 1.2f, 16 to 0.4f))
            val view = View.fitting(1284, 1660, 3, true, card::ground)
            val living = LivingPicture.of(card, view)
            val label = Rain(card, view, Row.of(card, view)).labels.single()
            assertEquals(level, living.texts.single { it.text == "1,6 L" }.level)
            val drop = (label.top until label.top + label.shape.size).flatMap { y -> (Math.round(label.left)..Math.round(label.left) + 4).map { x -> living.at(3)[x, y].toInt() } }
            assertEquals(setOf(0, level), drop.toSet(), "$ink $info")
            assertEquals(ink == AmountInk.WHITE, Levels.WHITE in living.base.data)
            val image = ImageIO.read(PngAtlas.of(listOf(living.base), living.palette).png.inputStream())
            for (y in 0 until view.height) for (x in 0 until view.width) living.base.data[y * view.width + x].let { assertEquals(if (it == Levels.WHITE) -1 else living.palette[it.toInt()], image.getRGB(x, y)) }
        }
        assertEquals(-1, Palettes.Night[Levels.WHITE.toInt()])
    }

    private companion object {
        /** Where the hours stand as long as there are no half suns above them. */
        const val HOURS = 277.5f
    }
}
