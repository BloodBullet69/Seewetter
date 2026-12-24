package app.seewetter.preview

import app.seewetter.scene.AmountInk
import app.seewetter.scene.BarSize
import app.seewetter.scene.Card
import app.seewetter.scene.Clock
import app.seewetter.scene.RainTone
import app.seewetter.scene.Condition
import app.seewetter.scene.DigitSize
import app.seewetter.scene.Encounters
import app.seewetter.scene.Feature
import app.seewetter.scene.HourValue
import app.seewetter.scene.LivingPicture
import app.seewetter.scene.Look
import app.seewetter.scene.Note
import app.seewetter.scene.Period
import app.seewetter.scene.Preferences
import app.seewetter.scene.RainGap
import app.seewetter.scene.RainInfo
import app.seewetter.scene.SceneState
import app.seewetter.scene.Sign
import app.seewetter.scene.SignSpot
import app.seewetter.scene.Strip
import app.seewetter.scene.TextSize
import app.seewetter.scene.View
import app.seewetter.scene.Weather
import app.seewetter.scene.Wildlife
import app.seewetter.scene.Wildlife.Moment
import app.seewetter.scene.Wildlife.Visitor
import java.io.File
import java.time.LocalDate
import javax.imageio.ImageIO

private fun SceneState.card() = Card(this, if (app.seewetter.scene.Tongue.locale.language == "de") "Seeblick" else "Lakeside", Condition.text(this), Math.round(temperature), List(24) { h -> HourValue(temperature - kotlin.math.abs(h - 14) * 0.6f, weather.rain + weather.snow > 0.1f && kotlin.math.abs(h - hour) < 4, weather.snow > 0.1f) }, hour.toInt())

/** Every weather against every time of day: file names are row_column. */
internal fun combos(out: File, scale: Int) {
    val weathers = listOf(Weather.Clear to 14f, Weather.Shower to 13f, Weather.Overcast to 9f, Weather.HeavyRain to 8f, Weather.Thunder to 19f, Weather.Fog to 5f, Weather.Snow to -2f)
    val hours = listOf(2.5f, 6.4f, 7.4f, 11f, 16f, 19.7f, 20.5f)
    val all = weathers.flatMapIndexed { r, (w, t) -> hours.mapIndexed { c, h -> "%d_%d".format(r, c) to SceneState(h, weather = w, temperature = t, tick = 40, flash = w == Weather.Thunder && c % 2 == 0) } }
    all.parallelStream().forEach { (name, s) -> ImageIO.write(s.card().image(scale), "png", File(out, "$name.png")) }
}

private fun SceneState.at(moment: Moment, age: Int): SceneState = copy(tick = checkNotNull(Wildlife(this).next(moment, age)) { "$moment never happens" })

/** Finds the first day from [from] on which [wanted] is true, so that luck needs no switch in the scene itself. */
private fun SceneState.onDayWith(from: LocalDate, wanted: (SceneState) -> Boolean): SceneState = (0L..4000L).asSequence().map { copy(date = from.plusDays(it)) }.first(wanted)

private val summer = SceneState(12f, sunrise = 5.2f, sunset = 21.5f, date = LocalDate.of(2026, 7, 4), temperature = 27f, wind = -0.2f)
private val winterDay = SceneState(12f, sunrise = 8.2f, sunset = 16.3f, date = LocalDate.of(2027, 1, 16), temperature = -6f, wind = -0.05f, snowCover = 0.9f)
private val autumn = SceneState(15f, sunrise = 7.7f, sunset = 18.4f, date = LocalDate.of(2026, 10, 20), temperature = 11f, wind = -0.5f)

private fun SceneState.visitedBy(visitor: Visitor, months: IntRange, wanted: (SceneState) -> Boolean = { true }) =
    onDayWith(LocalDate.of(2026, months.first, 1)) { it.date.monthValue in months && visitor in Wildlife(it).visitors && wanted(it) }

internal val showcase: Map<String, SceneState> by lazy {
    fun home(s: SceneState) = app.seewetter.scene.Household(s)
    linkedMapOf(
        "ballon" to summer.copy(hour = 6.6f, temperature = 14f, wind = -0.15f, tick = 12).onDayWith(LocalDate.of(2026, 8, 1)) { it.date.monthValue in 5..9 && Wildlife(it).balloon != null },
        "enten" to summer.copy(hour = 8.2f, temperature = 16f, wind = -0.1f, tick = 38).visitedBy(Visitor.DUCKS, 6..6) { it.date.dayOfMonth in 12..18 },
        "bluete" to SceneState(9.5f, sunrise = 6.2f, sunset = 20.4f, date = LocalDate.of(2026, 4, 25), temperature = 12f, tick = 9).visitedBy(Visitor.BIRDS, 4..4) { it.date.dayOfMonth > 18 },
        "sommer" to summer.copy(hour = 15f, temperature = 29f, tick = 22).visitedBy(Visitor.CAT, 7..8) { home(it).laundry },
        "regenbogen" to summer.copy(hour = 19f, temperature = 17f, weather = Weather.Shower, tick = 15),
        "herbst" to autumn.copy(tick = 20).visitedBy(Visitor.GEESE, 10..10).at(Moment.GEESE, 150),
        "sturm" to autumn.copy(hour = 13f, wind = -0.95f, weather = Weather.Partly, tick = 11),
        "fisch" to summer.copy(hour = 20.9f, temperature = 20f, moonPhase = 0.2f).onDayWith(LocalDate.of(2026, 7, 1)) { Wildlife(it).run { visitors.isEmpty() && balloon == null } }.at(Moment.FISH, 5),
        "gluehwuermchen" to summer.copy(hour = 23f, temperature = 19f, wind = -0.05f, moonPhase = 0.03f, tick = 77).onDayWith(LocalDate.of(2026, 7, 1)) { Wildlife(it).fireflies > 0.8f },
        "sternschnuppe" to summer.copy(hour = 23.6f, temperature = 14f, moonPhase = 0.0f, date = LocalDate.of(2026, 8, 12)).at(Moment.SHOOTING_STAR, 5),
        "reiher" to autumn.copy(hour = 8.4f, temperature = 6f, wind = -0.1f, tick = 3).visitedBy(Visitor.HERON, 9..10),
        "fruehnebel" to autumn.copy(hour = 8.4f, temperature = 4f, wind = -0.1f, weather = Weather.Fog, tick = 3).visitedBy(Visitor.DEER, 10..11),
        "regen" to autumn.copy(hour = 17.2f, temperature = 7f, weather = Weather.Rain, tick = 8).visitedBy(Visitor.CAT, 10..11),
        "zufrieren" to winterDay.copy(hour = 9.2f, temperature = -4f, ice = 0.5f, snowCover = 0.4f, tick = 5),
        "eis" to winterDay.copy(temperature = -12f, ice = 1f, tick = 60).onDayWith(LocalDate.of(2027, 1, 16)) { home(it).snowman > 0.9f },
        "advent" to winterDay.copy(hour = 17f, temperature = 1f, weather = Weather.Snow, snowCover = 0.8f, ice = 0f, date = LocalDate.of(2026, 12, 23), tick = 14),
        "eisnacht" to winterDay.copy(hour = 21f, temperature = -12f, ice = 1f, moonPhase = 0.5f, tick = 30, date = LocalDate.of(2026, 12, 24)),
        "silvester" to winterDay.copy(hour = 0.1f, temperature = 0f, snowCover = 0.5f, ice = 0f, date = LocalDate.of(2027, 1, 1), moonPhase = 0.75f, tick = 107),
    )
}

internal fun details(out: File, scale: Int) =
    showcase.entries.parallelStream().forEach { (name, s) -> ImageIO.write(s.card().image(scale), "png", File(out, "$name.png")) }

/** Four seconds of every showcase at the pace of the widget, one frame per tick. */
internal fun clips(out: File, scale: Int) {
    val ticks = 27
    showcase.entries.flatMapIndexed { c, (name, s) ->
        val lead = if (name == "fisch" || name == "sternschnuppe") 14 else 0
        (0 until ticks).map { t -> c * ticks + t to s.copy(tick = s.tick - lead + t).card() }
    }.parallelStream().forEach { (frame, card) -> ImageIO.write(card.image(scale), "png", File(out, "%04d.png".format(frame))) }
}

/** The same summer and winter day every twenty minutes, exactly as chance has it: how calm is it really? */
internal fun ordinary(out: File, scale: Int) {
    val day = LocalDate.of(2026, 6, 17)
    (0 until 36).toList().parallelStream().forEach { i ->
        val hour = 5.1f + i / 2f
        val s = SceneState(hour, sunrise = 5f, sunset = 21.6f, date = day, temperature = 13f + 10f * kotlin.math.sin((hour - 6f) / 18f * 3.14f), moonPhase = 0.1f, tick = i * 1237)
        ImageIO.write(s.card().image(scale), "png", File(out, "%02d.png".format(i)))
    }
}

/** Plays living pictures exactly as the widget does: one folder of frames per scene. */
internal fun widget(out: File, scale: Int) {
    for (name in listOf("enten", "regen", "advent", "gluehwuermchen", "ballon")) {
        val card = showcase.getValue(name).card()
        val living = app.seewetter.scene.LivingPicture.of(card, app.seewetter.scene.View.fitting(1300, 1360, 3))
        val folder = File(out, name).apply { mkdirs() }
        val from = (card.scene.hour % 1f * app.seewetter.scene.Loop.TICKS_PER_HOUR).toInt()
        (0 until 60).toList().parallelStream().forEach { t -> ImageIO.write(image(living.at(from + t), living.palette, living.texts, scale), "png", File(folder, "%03d.png".format(t))) }
    }
    // Picture for the widget list and the icon of the app.
    val clock = if (app.seewetter.scene.Tongue.locale.language == "de") Clock.GERMAN else Clock.COLON
    val sunset = showcase.getValue("fisch").copy(hour = 20.6f, tick = 0, preferences = Preferences(look = Look(clock = clock))).card()
    ImageIO.write(sunset.image(3), "png", File(out, "widget_preview.png"))
    val icon = app.seewetter.scene.SceneRenderer.landscape(SceneState(19.1f, tick = 0)).argb()
    val cut = java.awt.image.BufferedImage(108, 108, java.awt.image.BufferedImage.TYPE_INT_RGB)
    for (y in 0 until 108) for (x in 0 until 108) cut.setRGB(x, y, icon[(y + 66) * 276 + x + 72])
    val big = java.awt.image.BufferedImage(432, 432, java.awt.image.BufferedImage.TYPE_INT_RGB)
    for (y in 0 until 432) for (x in 0 until 432) big.setRGB(x, y, cut.getRGB(x / 4, y / 4))
    ImageIO.write(big, "png", File(out, "ic_app_back.png"))
}

/** The same moment in the sizes a home screen allows, in real screen pixels. */
internal fun sizes(out: File) {
    val card = showcase.getValue("enten").card()
    for ((w, h) in listOf(1284 to 1413, 714 to 926, 1284 to 926, 1284 to 680, 1284 to 440, 714 to 440, 714 to 680, 336 to 442, 520 to 442, 714 to 1700, 1284 to 1900)) {
        val view = app.seewetter.scene.View.fitting(w, h, 3)
        val living = app.seewetter.scene.LivingPicture.of(card, view)
        val picture = image(living.at(5), living.palette, living.texts, app.seewetter.scene.View.scale(w, h, 3))
        val cut = java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB)
        cut.createGraphics().run { drawImage(picture, 0, 0, null); dispose() }
        ImageIO.write(cut, "png", File(out, "%04dx%04d.png".format(w, h)))
        println("$w x $h: view ${view.width} x ${view.height} at ${app.seewetter.scene.View.scale(w, h, 3)}")
    }
}

/** A few ways to make the widget one's own. */
internal fun looks(out: File, scale: Int) {
    fun show(name: String, scene: String, look: app.seewetter.scene.Look) {
        val s = showcase.getValue(scene).let { it.copy(preferences = it.preferences.copy(look = look)) }
        val c = s.card()
        val card = Card(s, c.place, c.condition, c.temperature, c.hours, c.selected, range = (c.temperature!! - 6)..(c.temperature!! + 3))
        val living = app.seewetter.scene.LivingPicture.of(card, app.seewetter.scene.View.whole(look))
        ImageIO.write(image(living.at(7), living.palette, living.texts, scale), "png", File(out, "$name.png"))
    }
    val usual = app.seewetter.scene.Look()
    show("1", "enten", usual.copy(range = true, clock = app.seewetter.scene.Clock.COLON))
    show("2", "enten", usual.copy(digits = app.seewetter.scene.DigitSize.SMALL, range = true))
    show("3", "enten", usual.copy(strip = app.seewetter.scene.Strip.NONE))
    show("4", "enten", usual.copy(digits = app.seewetter.scene.DigitSize.NONE, strip = app.seewetter.scene.Strip.NONE, condition = false))
    show("5", "regen", usual.copy(mood = app.seewetter.scene.Mood.SUNSET))
    show("6", "enten", usual.copy(mood = app.seewetter.scene.Mood.VIOLET, contrast = app.seewetter.scene.Contrast.STRONG))
    show("7", "enten", usual.copy(contrast = app.seewetter.scene.Contrast.SOFT, place = false, range = true))
    show("8", "eisnacht", usual.copy(mood = app.seewetter.scene.Mood.MOSS, clock = app.seewetter.scene.Clock.ENGLISH))
}

/** The detailed strip through the day, in the seasons and in small and large widgets. */
internal fun strips(out: File, scale: Int) {
    val mild = listOf(8, 7, 7, 7, 6, 6, 6, 7, 9, 11, 13, 15, 17, 18, 18, 14, 13, 15, 14, 11, 10, 9, 8, 8)
    val cold = listOf(1, 0, 0, -1, -1, -2, -2, -1, 0, 2, 4, 6, 7, 8, 8, 7, 6, 5, 5, 4, 3, 2, 1, 1)
    val frost = listOf(-3, -3, -4, -4, -5, -5, -5, -4, -4, -3, -2, -1, 0, 0, 0, -1, -2, -3, -4, -6, -8, -9, -11, -12)
    val hot = listOf(21, 20, 19, 19, 18, 18, 19, 21, 24, 26, 28, 30, 31, 33, 33, 34, 34, 33, 31, 28, 26, 24, 23, 22)
    val even = List(24) { 9 }
    class Case(val name: String, val day: List<Int>, val state: SceneState, val wet: IntRange = 99..99, val period: app.seewetter.scene.Period = app.seewetter.scene.Period.AHEAD, val clock: app.seewetter.scene.Clock = app.seewetter.scene.Clock.GERMAN, val size: Pair<Int, Int>? = null, val strip: app.seewetter.scene.Strip = app.seewetter.scene.Strip.DETAILED, val numbers: app.seewetter.scene.NumberSize = app.seewetter.scene.NumberSize.MEDIUM)
    val evening = SceneState(18f, sunrise = 7.6f, sunset = 17.2f, date = LocalDate.of(2026, 11, 3), temperature = 5f)
    val today = app.seewetter.scene.Period.DAY
    val half = app.seewetter.scene.Period.HALF
    val hourly = app.seewetter.scene.Strip.HOURLY
    val cases = listOf(
        Case("a", cold, evening), Case("b", cold, evening, period = today), Case("c", mild, SceneState(8.4f), 15..16),
        Case("d", mild, SceneState(15f, weather = Weather.HeavyRain), 15..16, period = today), Case("e", frost, SceneState(23.3f, 8.2f, 16.3f, weather = Weather.Snow, date = LocalDate.of(2027, 1, 10)), 0..3),
        Case("f", hot, summer.copy(hour = 12.7f), clock = app.seewetter.scene.Clock.COLON), Case("g", even, SceneState(3.2f), clock = app.seewetter.scene.Clock.ENGLISH), Case("h", cold, SceneState(0.2f, 7.6f, 17.2f), period = today),
        Case("i", cold, evening, size = 714 to 926), Case("j", mild, SceneState(19.6f), size = 1284 to 926), Case("k", frost, evening.copy(hour = 21.8f), size = 560 to 1000), Case("l", cold, evening.copy(hour = 6.5f), size = 1284 to 1900),
        Case("m", cold, evening, strip = hourly), Case("n", cold, evening, strip = hourly, period = half), Case("o", mild, SceneState(8.4f), 15..16, strip = hourly), Case("p", mild, SceneState(10.4f), 15..16, strip = hourly, period = half),
        Case("q", frost, SceneState(17.3f, 8.2f, 16.3f, date = LocalDate.of(2027, 1, 10)), strip = hourly), Case("r", frost, SceneState(17.3f, 8.2f, 16.3f, date = LocalDate.of(2027, 1, 10)), strip = hourly, period = half),
        Case("s", cold, evening, strip = hourly, period = today), Case("t", hot, summer.copy(hour = 12.7f), strip = hourly, period = half, clock = app.seewetter.scene.Clock.ENGLISH),
        Case("u", cold, evening, size = 714 to 926, strip = hourly), Case("v", mild, SceneState(19.6f), size = 1284 to 926, strip = hourly), Case("w", frost, evening.copy(hour = 21.8f), size = 560 to 1000, strip = hourly, period = half), Case("x", cold, evening.copy(hour = 6.5f), size = 1284 to 1900, strip = hourly, period = half),
    ) + app.seewetter.scene.NumberSize.entries.flatMapIndexed { i, n -> listOf(
        Case("z${i}a", cold, evening, numbers = n), Case("z${i}b", cold, evening, strip = hourly, numbers = n), Case("z${i}c", cold, evening, strip = hourly, period = half, numbers = n),
        Case("z${i}d", mild, SceneState(8.4f), 15..16, strip = hourly, numbers = n),
    ) }
    cases.parallelStream().forEach { c ->
        val look = app.seewetter.scene.Look(numberSize = c.numbers, strip = c.strip, period = c.period, clock = c.clock)
        val s = c.state.copy(preferences = app.seewetter.scene.Preferences(look = look), temperature = c.day[c.state.hour.toInt()].toFloat())
        val first = if (look.ahead > 0) (s.hour.toInt() + 1) % 24 else null
        val card = Card(s, "Seeblick", Condition.text(s), Math.round(s.temperature), List(if (first == null) 24 else look.ahead) { i -> (((first ?: 0) + i) % 24).let { HourValue(c.day[it].toFloat(), it in c.wet, s.weather.snow > 0.1f) } }, s.hour.toInt(), first = first)
        val view = c.size?.let { (w, h) -> app.seewetter.scene.View.fitting(w, h, 3) } ?: app.seewetter.scene.View.Whole
        val living = app.seewetter.scene.LivingPicture.of(card, view)
        ImageIO.write(image(living.at(7), living.palette, living.texts, scale), "png", File(out, "${c.name}.png"))
    }
}

/** Three sizes for every line, and the felt temperature under and over everything the sky can hold. */
internal fun writing(out: File, scale: Int) {
    fun show(name: String, s: SceneState, look: app.seewetter.scene.Look, t: Int, felt: Int?, place: String = "Seeblick", size: Pair<Int, Int>? = null) {
        val state = s.copy(preferences = app.seewetter.scene.Preferences(look = look), temperature = t.toFloat())
        val card = Card(state, place, Condition.text(state), t, List(24) { HourValue(t - kotlin.math.abs(it - 14) * 0.6f, false) }, state.hour.toInt(), range = t - 6..t + 3, felt = felt)
        val living = app.seewetter.scene.LivingPicture.of(card, size?.let { app.seewetter.scene.View.fitting(it.first, it.second, 3) } ?: app.seewetter.scene.View.Whole)
        ImageIO.write(image(living.at(7), living.palette, living.texts, scale), "png", File(out, "$name.png"))
    }
    val sizes = app.seewetter.scene.TextSize.entries
    for ((i, n) in sizes.withIndex()) show("s$i", SceneState(8.4f), app.seewetter.scene.Look(range = true, placeSize = n, conditionSize = n, rangeSize = n), 9, 7)
    show("s3", SceneState(16f, weather = Weather.Partly), app.seewetter.scene.Look(range = true, placeSize = sizes[0], conditionSize = sizes[1], rangeSize = sizes[2]), -12, -19, "Garmisch-Partenkirchen")
    val usual = app.seewetter.scene.Look(range = true)
    show("f0", SceneState(12.5f, weather = Weather.Partly), usual, 21, 23)
    show("f1", SceneState(13f, weather = Weather.Snow), usual, -4, -10)
    show("f2", SceneState(9f, weather = Weather.Fog), usual, 5, 2)
    show("f3", SceneState(18.6f), usual, 14, 13)
    show("f4", SceneState(23f), usual.copy(digits = app.seewetter.scene.DigitSize.SMALL), 8, 6)
    show("f5", SceneState(9.2f), usual.copy(digits = app.seewetter.scene.DigitSize.NONE), 8, 6)
    show("f6", SceneState(17.6f), usual, 28, 31)
    show("f7", SceneState(15f, weather = Weather.HeavyRain), usual, 11, 7)
    for ((i, size) in listOf(1284 to 680, 1284 to 440, 714 to 926, 480 to 900, 336 to 442).withIndex()) show("k$i", SceneState(15f, weather = Weather.Partly), usual.copy(placeSize = sizes[i % 3], conditionSize = sizes[i % 3]), 11, 7, size = size)
}

/** Signs for rain, snow, wind and thunder wherever they may find room, and the amounts below the hours. */
internal fun signs(out: File, scale: Int) {
    val rain = app.seewetter.scene.Note(app.seewetter.scene.Sign.RAIN, "7 L", from = 15); val wind = app.seewetter.scene.Note(app.seewetter.scene.Sign.WIND, "55 km/h"); val snow = app.seewetter.scene.Note(app.seewetter.scene.Sign.SNOW, "6 cm", until = 13)
    val bolt = app.seewetter.scene.Note(app.seewetter.scene.Sign.THUNDER, null, from = 17)
    val autumn = SceneState(13.3f, 7.0f, 18.6f, weather = Weather.Partly, date = LocalDate.of(2026, 10, 8), wind = -0.55f)
    val dusk = SceneState(17.2f, 8.2f, 16.2f, weather = Weather.Rain, date = LocalDate.of(2026, 12, 9), wind = -0.6f)
    val white = SceneState(10.6f, 8.1f, 16.4f, weather = Weather.Snow, date = LocalDate.of(2027, 1, 14), wind = -0.6f, snowCover = 0.8f)
    val usual = app.seewetter.scene.Look(range = true, strip = app.seewetter.scene.Strip.HOURLY, period = app.seewetter.scene.Period.HALF, rainInfo = app.seewetter.scene.RainInfo.FULL)
    val large = 1284 to 1413; val tall = 1284 to 1900
    class Case(val name: String, val state: SceneState, val t: Int, val felt: Int?, val notes: List<app.seewetter.scene.Note>, val size: Pair<Int, Int>, val look: app.seewetter.scene.Look = usual)
    val low = usual.copy(signs = app.seewetter.scene.SignSpot.BOTTOM)
    listOf(
        Case("a", dusk, 6, 2, listOf(bolt, rain, wind), large), Case("b", autumn, 15, 12, listOf(rain, wind), large), Case("c", white, -4, -10, listOf(snow, wind), large), Case("d", autumn, 15, 12, listOf(bolt, rain, wind), tall),
        Case("e", white, -4, -10, listOf(snow, wind), tall, usual.copy(range = false)), Case("f", summer.copy(hour = 15.3f, weather = Weather.Partly), 28, 31, listOf(bolt), large, low.copy(strip = app.seewetter.scene.Strip.SIMPLE)),
        Case("g", autumn, 9, 7, listOf(bolt, rain, wind), 1284 to 680), Case("h", autumn, 15, 12, listOf(bolt, rain, wind), 714 to 926, usual.copy(rainInfo = app.seewetter.scene.RainInfo.NONE)), Case("i", autumn, 15, 12, listOf(rain, wind), 480 to 1000), Case("j", autumn, 15, null, listOf(rain, wind), 714 to 440),
        Case("k", dusk, 6, 2, listOf(rain, wind), 1284 to 926, usual.copy(strip = app.seewetter.scene.Strip.DETAILED, period = app.seewetter.scene.Period.AHEAD)), Case("l", white, -4, -10, listOf(snow, wind), large, usual.copy(digits = app.seewetter.scene.DigitSize.SMALL)),
        Case("o", white, -4, -10, listOf(snow, wind), large, usual.copy(signs = app.seewetter.scene.SignSpot.LEFT, feltSpot = app.seewetter.scene.FeltSpot.NUMBER)), Case("p", autumn, 15, 12, listOf(rain, wind), large, usual.copy(signs = app.seewetter.scene.SignSpot.LEFT, feltSpot = app.seewetter.scene.FeltSpot.NUMBER)),
        Case("q", dusk, 6, 2, listOf(rain, wind), large, usual.copy(signs = app.seewetter.scene.SignSpot.MIDDLE, feltSpot = app.seewetter.scene.FeltSpot.NUMBER)), Case("r", dusk, 6, 2, listOf(rain, wind), large, usual.copy(signs = app.seewetter.scene.SignSpot.BOTTOM)),
        Case("s", summer.copy(hour = 10.4f), 24, 25, listOf(app.seewetter.scene.Note(app.seewetter.scene.Sign.UV, "UV 8", until = 17), app.seewetter.scene.Note(app.seewetter.scene.Sign.SUNSET, null, at = java.time.LocalTime.of(21, 32))), tall, usual.copy(signKinds = app.seewetter.scene.Sign.entries.toSet(), rainInfo = app.seewetter.scene.RainInfo.NONE)),
        Case("t", dusk.copy(hour = 6.2f), 3, -1, listOf(wind, app.seewetter.scene.Note(app.seewetter.scene.Sign.SUNRISE, null, at = java.time.LocalTime.of(8, 12))), large, usual.copy(signKinds = app.seewetter.scene.Sign.entries.toSet(), rainInfo = app.seewetter.scene.RainInfo.NONE)),
        Case("u", autumn, 15, 12, listOf(rain, wind), large, usual.copy(sunMarks = true)), Case("v", dusk.copy(hour = 5.2f), 3, null, listOf(wind), large, usual.copy(sunMarks = true, strip = app.seewetter.scene.Strip.DETAILED, period = app.seewetter.scene.Period.AHEAD)), Case("w", autumn, 15, null, emptyList(), large, usual.copy(sunMarks = true, strip = app.seewetter.scene.Strip.SIMPLE)),
        Case("m", autumn, 15, 12, emptyList(), large), Case("n", dusk, 6, 2, listOf(bolt, rain, wind), tall, low.copy(strip = app.seewetter.scene.Strip.HOURLY, period = app.seewetter.scene.Period.DAY)),
    ).parallelStream().forEach { c ->
        val state = c.state.copy(preferences = app.seewetter.scene.Preferences(look = c.look), temperature = c.t.toFloat())
        val snowy = state.weather.snow > 0.1f
        val fall = if (c.notes.isEmpty()) emptyMap() else if (snowy) mapOf(11 to 1.5f, 12 to 0.8f, 17 to 0.6f, 18 to 1.1f) else mapOf(15 to 0.4f, 16 to 1.8f, 17 to 3.2f, 18 to 0.9f, 19 to 0.7f, 23 to 0.3f, 0 to 0.6f)
        val first = if (c.look.ahead > 0) (state.hour.toInt() + 1) % 24 else null
        val hours = List(if (first == null) 24 else c.look.ahead) { i -> (((first ?: 0) + i) % 24).let { HourValue(c.t - kotlin.math.abs(it - 14) * 0.5f, it in fall, snowy, fall[it] ?: 0f, if (snowy) fall[it] ?: 0f else 0f) } }
        val card = Card(state, "Seeblick", Condition.text(state), c.t, hours, state.hour.toInt(), range = c.t - 5..c.t + 2, first = first, felt = c.felt, notes = c.notes)
        val living = app.seewetter.scene.LivingPicture.of(card, app.seewetter.scene.View.fitting(c.size.first, c.size.second, 3, c.look.bars, card::ground))
        ImageIO.write(image(living.at(7), living.palette, living.texts, scale), "png", File(out, "${c.name}.png"))
    }
}

/** One clear day and one night with every line of text switched on: how sun and moon find their way. */
internal fun ways(out: File, scale: Int) = (0 until 24).toList().parallelStream().forEach { i ->
    val hour = 6.2f + i * 0.98f
    val look = app.seewetter.scene.Look(range = true)
    val s = SceneState(hour % 24f, sunrise = 6.6f, sunset = 19.6f, weather = if (i % 2 == 0) Weather.Partly else Weather.Clear, moonPhase = 0.5f, date = LocalDate.of(2026, 9, 20), preferences = app.seewetter.scene.Preferences(look = look))
    val card = Card(s, "Seeblick", Condition.text(s), 15, List(24) { HourValue(10f + it % 9, false) }, s.hour.toInt(), range = 10..17, felt = 12)
    val living = app.seewetter.scene.LivingPicture.of(card, app.seewetter.scene.View.fitting(1284, 1413, 3))
    ImageIO.write(image(living.at(7), living.palette, living.texts, scale), "png", File(out, "%02d.png".format(i)))
}

/** How long a widget takes to draw: the median of many rounds, after warming up. */
internal fun pace() {
    val look = app.seewetter.scene.Look(range = true)
    val states = listOf(SceneState(10f, weather = Weather.Partly), SceneState(23f), SceneState(15f, weather = Weather.Rain), SceneState(12f, weather = Weather.Snow))
    val cards = states.map { val s = it.copy(preferences = app.seewetter.scene.Preferences(look = look)); Card(s, "Seeblick", Condition.text(s), 15, List(24) { h -> HourValue(10f + h % 9, false) }, s.hour.toInt(), range = 10..17) }
    val view = app.seewetter.scene.View.fitting(1284, 1413, 3)
    val times = (0 until 60).map { i -> System.nanoTime().let { t -> app.seewetter.scene.LivingPicture.of(cards[i % 4], view); (System.nanoTime() - t) / 1e6 } }.drop(20).sorted()
    println("PACE median %.0f ms".format(times[times.size / 2]))
}

/** Rain below the hours: few and many hours, square and tall widgets, now and later. */
internal fun rain(out: File, scale: Int) {
    val autumn = SceneState(13.3f, 7.0f, 18.6f, weather = Weather.Partly, date = LocalDate.of(2026, 10, 8), wind = -0.55f)
    val wetNow = SceneState(15.4f, 8.0f, 16.6f, weather = Weather.Rain, date = LocalDate.of(2026, 11, 20), wind = -0.3f)
    val white = SceneState(10.6f, 8.1f, 16.4f, weather = Weather.Snow, date = LocalDate.of(2027, 1, 14), wind = -0.6f, snowCover = 0.8f)
    val later = mapOf(15 to 0.4f, 16 to 1.8f, 17 to 3.2f, 18 to 0.9f, 19 to 0.7f, 23 to 0.3f, 0 to 0.6f)
    val steady = mapOf(15 to 1.1f, 16 to 0.8f, 17 to 0.4f, 21 to 2.4f, 22 to 5.1f, 23 to 1.2f, 6 to 0.2f)
    val flakes = mapOf(10 to 1.2f, 11 to 1.5f, 12 to 0.8f, 17 to 0.6f, 18 to 1.1f)
    val full = app.seewetter.scene.Look(range = true, rainInfo = app.seewetter.scene.RainInfo.FULL, strip = app.seewetter.scene.Strip.DETAILED, period = app.seewetter.scene.Period.AHEAD)
    val twelve = full.copy(strip = app.seewetter.scene.Strip.HOURLY, period = app.seewetter.scene.Period.HALF); val day = full.copy(period = app.seewetter.scene.Period.DAY); val simple = full.copy(strip = app.seewetter.scene.Strip.SIMPLE)
    for ((n, s) in listOf("later" to autumn, "now" to wetNow, "snow" to white).withIndex()) for ((l, look) in listOf("20" to full, "12" to twelve, "day" to day, "simple" to simple, "band" to twelve.copy(rainInfo = app.seewetter.scene.RainInfo.BAND), "band20" to full.copy(rainInfo = app.seewetter.scene.RainInfo.BAND))) for ((z, size) in listOf("a" to (1284 to 1413), "b" to (1284 to 1560), "c" to (1284 to 1900))) {
        val fall = listOf(later, steady, flakes)[n]
        val state = s.second.copy(preferences = app.seewetter.scene.Preferences(look = look), temperature = listOf(15f, 7f, -4f)[n])
        val first = if (look.ahead > 0) (state.hour.toInt() + 1) % 24 else null
        fun value(h: Int, part: Float = 1f) = HourValue(state.temperature - kotlin.math.abs(h - 14) * 0.4f, h in fall, n == 2, (fall[h] ?: 0f) * part, if (n == 2) (fall[h] ?: 0f) * part else 0f)
        val card = Card(state, "Seeblick", Condition.text(state), Math.round(state.temperature), List(if (first == null) 24 else look.ahead) { value(((first ?: 0) + it) % 24) }, state.hour.toInt(), range = 3..12, first = first, current = value(state.hour.toInt(), 1f - state.hour % 1f))
        val living = app.seewetter.scene.LivingPicture.of(card, app.seewetter.scene.View.fitting(size.first, size.second, 3, true, card::ground))
        ImageIO.write(image(living.at(7), living.palette, living.texts, scale), "png", File(out, "${s.first}_${l}_$z.png"))
    }
}

/** The night of the picture that was marked: light rain until five, wind, a widget nearly square. */
internal fun marked(out: File, scale: Int) {
    val fall = mapOf(1 to 1.3f, 2 to 0.2f, 3 to 0.2f, 4 to 0.1f, 19 to 0.2f, 20 to 0.4f, 21 to 0.4f)
    for (hours in listOf(app.seewetter.scene.Period.AHEAD, app.seewetter.scene.Period.HALF)) {
        val look = app.seewetter.scene.Look(strip = app.seewetter.scene.Strip.DETAILED, period = hours, rainInfo = app.seewetter.scene.RainInfo.FULL)
        val state = SceneState(1.38f, 8.6f, 16.03f, weather = Weather.LightRain, temperature = 9f, wind = -0.6f, date = LocalDate.of(2026, 12, 24), preferences = app.seewetter.scene.Preferences(look = look))
        fun value(h: Int, part: Float = 1f) = HourValue(9f + (if (h in 2..5) 0.8f else 0f) - (if (h > 16) 0.9f else 0f), h in fall, litres = (fall[h] ?: 0f) * part)
        val notes = listOf(app.seewetter.scene.Note(app.seewetter.scene.Sign.RAIN, "1,3 L", until = 5), app.seewetter.scene.Note(app.seewetter.scene.Sign.WIND, "50 km/h", until = 9))
        val card = Card(state, "Hamburg", Condition.text(state), 9, List(look.ahead) { value((2 + it) % 24) }, 1, first = 2, current = value(1, 0.62f), notes = notes)
        val living = app.seewetter.scene.LivingPicture.of(card, app.seewetter.scene.View.fitting(979, 1094, 3, true, card::ground))
        ImageIO.write(image(living.at(7), living.palette, living.texts, scale), "png", File(out, "marked_${hours.hours}.png"))
    }
}

private val face = java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 100)
private val sheet = java.awt.font.FontRenderContext(null, true, true)

/** The real width of a text, as the app measures it. */
internal fun measured(text: String, size: Float) = face.getStringBounds(text, sheet).width.toFloat() * size / 100f

/**
 * The strip in all its sizes, on days that are hard for it: hot and dry, cold and flat, a thunderstorm, snow, a wet
 * night. File names are day, widget and what was changed.
 */
internal fun bars(out: File, scale: Int) {
    class Day(val name: String, val state: SceneState, val fall: Map<Int, Float>, val drizzle: Set<Int> = emptySet(), val snow: Boolean = false, val degrees: (Int) -> Float)
    val july = LocalDate.of(2026, 7, 6)
    val december = LocalDate.of(2026, 12, 24)
    fun warm(h: Int) = 26f - 9f * kotlin.math.cos((h - 4) / 24f * 6.28f)
    val storm = mapOf(17 to 1.2f, 18 to 6.4f, 19 to 3.1f, 20 to 0.4f)
    val days = listOf(
        Day("hot", SceneState(10.4f, 5.4f, 21.3f, weather = Weather.Clear, temperature = 27f, wind = -0.1f, date = july), emptyMap(), degrees = ::warm),
        Day("flat", SceneState(1.5f, 8.23f, 16.4f, weather = Weather.Overcast, temperature = 5f, wind = -0.7f, date = december), mapOf(10 to 0.3f, 11 to 0.4f, 12 to 0.4f, 13 to 0.4f, 14 to 0.8f, 15 to 0.4f), setOf(3, 4, 6, 7, 8, 16)) { if (it in 9..23) 6f else 5.1f },
        Day("storm", SceneState(14.4f, 5.4f, 21.3f, weather = Weather.Partly, temperature = 33f, wind = -0.3f, date = july), storm) { warm(it) - if (it in 18..23) 4f else 0f },
        Day("snow", SceneState(10.6f, 8.1f, 16.4f, weather = Weather.Snow, temperature = -4f, wind = -0.6f, date = LocalDate.of(2027, 1, 14), snowCover = 0.8f), mapOf(10 to 1.2f, 11 to 1.5f, 12 to 0.8f, 17 to 0.6f, 18 to 2.6f, 2 to 0.4f), snow = true) { -4f - kotlin.math.abs(it - 14) * 0.5f },
        Day("night", SceneState(22.3f, 7f, 18.6f, weather = Weather.Rain, temperature = 9f, wind = -0.5f, date = LocalDate.of(2026, 10, 8)), mapOf(22 to 1.4f, 23 to 0.8f, 0 to 0.2f, 5 to 0.3f, 9 to 2.1f, 10 to 0.6f)) { 11f - kotlin.math.abs(it - 15) * 0.45f },
    )
    val usual = Look(range = true, digits = DigitSize.SMALL, placeSize = TextSize.LARGE, conditionSize = TextSize.LARGE, rangeSize = TextSize.LARGE, strip = Strip.DETAILED, rainInfo = RainInfo.FULL, sunMarks = true, signKinds = Sign.entries.toSet())
    val twelve = usual.copy(strip = Strip.HOURLY, period = Period.HALF, sunMarks = false)
    val changes = BarSize.entries.map { "bars_$it" to usual.copy(barSize = it) } + RainGap.entries.map { "gap_$it" to usual.copy(rainGap = it) } + TextSize.entries.map { "amount_$it" to usual.copy(amountSize = it) } + AmountInk.entries.map { "ink_$it" to usual.copy(amountInk = it) } +
        BarSize.entries.flatMap { b -> listOf("twelve_$b" to twelve.copy(barSize = b), "day_$b" to usual.copy(barSize = b, period = Period.DAY), "simple_$b" to usual.copy(barSize = b, strip = Strip.SIMPLE), "all_$b" to usual.copy(barSize = b, strip = Strip.HOURLY, sunMarks = false, digits = DigitSize.LARGE)) } +
        listOf("band" to usual.copy(rainInfo = RainInfo.BAND), "bandtwelve" to twelve.copy(rainInfo = RainInfo.BAND), "below" to usual.copy(signs = SignSpot.BOTTOM, barSize = BarSize.LARGE), "digits" to usual.copy(digits = DigitSize.LARGE, sunMarks = false), "most" to usual.copy(barSize = BarSize.LARGE, rainGap = RainGap.WIDE, amountSize = TextSize.HUGE, amountInk = AmountInk.WHITE))
    val widgets = listOf("square" to (1284 to 1413), "owner" to (1284 to 1660), "tall" to (1284 to 1900), "narrow" to (560 to 1000), "small" to (480 to 756), "wide" to (2400 to 1200))
    for (day in days) for ((widget, size) in widgets) changes.parallelStream().forEach { (change, look) ->
        val now = day.state.hour.toInt()
        val state = day.state.copy(preferences = Preferences(look = look))
        fun value(h: Int, part: Float = 1f) = (day.fall[h] ?: 0f).let { HourValue(day.degrees(h), it > 0f || h in day.drizzle, day.snow, it * part, if (day.snow) it * part else 0f) }
        val first = if (look.ahead > 0) (now + 1) % 24 else null
        val notes = if (day.fall.isEmpty()) listOf(Note(Sign.UV, "UV 8", until = 17)) else listOf(Note(if (day.snow) Sign.SNOW else Sign.RAIN, if (day.snow) "7 cm" else "2,7 L", from = 10), Note(Sign.WIND, "65 km/h", until = 3))
        val card = Card(state, "Seeblick", Condition.text(state), Math.round(state.temperature), List(if (first == null) 24 else look.ahead) { value(((first ?: 0) + it) % 24) }, now, range = (0..23).map { Math.round(day.degrees(it)) }.let { it.min()..it.max() }, first = first, current = value(now, 1f - state.hour % 1f), notes = notes, measure = ::measured)
        val view = View.fitting(size.first, size.second, 3, look.bars, card::ground)
        val living = LivingPicture.of(card, view)
        ImageIO.write(image(living.at(7), living.palette, living.texts, scale), "png", File(out, "${day.name}_${widget}_$change.png"))
    }
}

/** What the settings show when a detail is switched on: after one second and after five, in three views; prints how long the search takes. */
internal fun encounters(out: File, scale: Int) {
    val plain = Look()
    val rich = Look(strip = Strip.DETAILED, rainInfo = RainInfo.FULL)
    val views = listOf(Triple("a", plain, View.fitting(257 * 5, 283 * 5, 3)), Triple("b", rich, View.fitting(257 * 5, 283 * 5, 3) { _, _ -> 20 }), Triple("c", plain, View.fitting(180 * 3, 283 * 3, 3)))
    for (feature in Feature.entries) for ((name, look, view) in views) {
        val start = System.nanoTime()
        val met = Encounters.with(feature, look, view)
        println("%-14s %s %4d ms  %s".format(feature, name, (System.nanoTime() - start) / 1_000_000, met?.let { "${it.scene.date} ${it.scene.hour} tick ${it.tick}" } ?: "nothing to show"))
        val living = LivingPicture.of((met ?: continue).scene.card(), view)
        for (n in listOf(8, 28)) ImageIO.write(image(living.at(met.tick + n), living.palette, living.texts, scale), "png", File(out, "%s_%02d_%02d.png".format(name, feature.ordinal, n)))
    }
}

internal fun jetzt(out: File, scale: Int) {
    class Day(val name: String, val state: SceneState, val fall: Map<Int, Float>, val snow: Boolean = false, val degrees: (Int) -> Float)
    fun mild(h: Int) = 14f + 7f * kotlin.math.sin((h - 9) / 24f * 6.28f)
    val rich = Look(strip = Strip.DETAILED, period = Period.AHEAD, rainInfo = RainInfo.FULL, digits = DigitSize.SMALL)
    for (day in listOf(
        Day("mittag", SceneState(13.4f, 6.2f, 20.4f, weather = Weather.Partly, date = LocalDate.of(2026, 5, 6)), mapOf(17 to 0.4f, 18 to 1.9f, 19 to 2.6f, 20 to 0.5f), degrees = ::mild),
        Day("regen", SceneState(18.4f, 6.2f, 20.4f, weather = Weather.Rain, date = LocalDate.of(2026, 5, 6)), mapOf(18 to 1.9f, 19 to 2.6f, 20 to 0.5f), degrees = ::mild),
        Day("schnee", SceneState(10.6f, 8.1f, 16.4f, weather = Weather.Snow, wind = -0.4f, date = LocalDate.of(2027, 1, 14), snowCover = 0.8f), mapOf(10 to 1.2f, 11 to 1.5f, 12 to 0.8f, 17 to 0.6f), true) { -4f - kotlin.math.abs(it - 14) * 0.6f },
        Day("nacht", SceneState(23.3f, 8.5f, 16.0f, weather = Weather.Overcast, date = LocalDate.of(2026, 12, 24)), emptyMap()) { 9f },
    )) for ((name, look) in listOf("zwanzig" to rich, "zwoelf" to rich.copy(strip = Strip.HOURLY, period = Period.HALF), "alle" to rich.copy(strip = Strip.HOURLY), "gross" to rich.copy(barSize = BarSize.LARGE, sunMarks = true), "band" to rich.copy(strip = Strip.HOURLY, period = Period.HALF, rainInfo = RainInfo.BAND)))
        for ((form, size) in listOf("q" to (1284 to 1413), "s" to (714 to 926))) {
            val now = day.state.hour.toInt()
            fun value(h: Int, part: Float = 1f) = (day.fall[h] ?: 0f).let { HourValue(day.degrees(h), it > 0f, day.snow && it > 0f, it * part, if (day.snow) it * part else 0f) }
            val s = day.state.copy(preferences = Preferences(look = look), temperature = day.degrees(now))
            val card = Card(s, "Seeblick", Condition.text(s), Math.round(s.temperature), List(look.ahead) { value((now + 1 + it) % 24) }, now, first = (now + 1) % 24, current = value(now, 0.6f), measure = ::measured)
            val living = LivingPicture.of(card, View.fitting(size.first, size.second, 3, true, card::ground))
            ImageIO.write(image(living.at(7), living.palette, living.texts, scale), "png", File(out, "${day.name}_${name}_$form.png"))
        }
}

/** A widget as it is really used, in four shapes: a day of rain, the strip without any, and the way of the sun around the hints. */
internal fun shapes(out: File, scale: Int) {
    val usual = Look(range = true, digits = DigitSize.SMALL, conditionSize = TextSize.LARGE, rangeSize = TextSize.LARGE, sunMarks = true, strip = Strip.DETAILED, period = Period.AHEAD, rainInfo = RainInfo.FULL, rainGap = RainGap.NARROW, amountSize = TextSize.NORMAL, amountInk = AmountInk.CALM, clock = Clock.COLON, signKinds = Sign.usual + Sign.SUNSET + Sign.SUNRISE)
    val day = usual.copy(period = Period.DAY, strip = Strip.SIMPLE)
    val sizes = listOf("hoch" to (1284 to 1656), "mittel" to (1284 to 1413), "breit" to (1284 to 1168), "flach" to (1284 to 926))
    val drizzle = mapOf(7 to 0.2f, 8 to 0.2f, 9 to 0.3f, 10 to 0.6f, 11 to 1.1f, 12 to 0.7f, 13 to 0.9f, 14 to 1.2f, 15 to 1f, 16 to 1f, 17 to 0.6f)
    fun draw(name: String, look: Look, state: SceneState, fall: Map<Int, Float>, notes: List<Note>, form: String, size: Pair<Int, Int>) {
        val s = state.copy(preferences = Preferences(look = look))
        val now = s.hour.toInt()
        fun value(h: Int, part: Float = 1f) = HourValue(s.temperature - kotlin.math.abs(h - 14) * 0.25f, h in fall, litres = (fall[h] ?: 0f) * part)
        val first = if (look.ahead > 0) (now + 1) % 24 else null
        val card = Card(s, "Schwarzenbach", Condition.text(s), Math.round(s.temperature), List(if (first == null) 24 else look.ahead) { value(((first ?: 0) + it) % 24) }, now, range = 4..6, first = first, current = value(now, 0.6f), notes = notes, measure = ::measured)
        val living = LivingPicture.of(card, View.fitting(size.first, size.second, 3, look.bars, card::ground))
        ImageIO.write(image(living.at(7), living.palette, living.texts, scale), "png", File(out, "${name}_$form.png"))
    }
    val wet = SceneState(11.3f, 8.2f, 16.4f, weather = Weather.Drizzle, temperature = 6f, date = LocalDate.of(2026, 12, 24), wind = -0.4f)
    val rain = listOf(Note(Sign.RAIN, "6 L", until = 18), Note(Sign.WIND, "55 km/h", until = 0), Note(Sign.SUNSET, null, at = java.time.LocalTime.of(16, 25)))
    val styles = listOf("aus" to usual.copy(rainInfo = RainInfo.NONE), "linie" to usual.copy(rainInfo = RainInfo.LINE), "streifen" to usual.copy(rainInfo = RainInfo.BAND), "grafik" to usual, "zart" to usual.copy(rainTone = RainTone.SOFT), "streifenzart" to usual.copy(rainInfo = RainInfo.BAND, rainTone = RainTone.SOFT))
    for ((form, size) in sizes) {
        for ((name, look) in styles) draw("ab_$name", look, wet, drizzle, rain, form, size)
        for ((name, look) in styles) draw("tag_$name", day.copy(rainInfo = look.rainInfo, rainTone = look.rainTone), wet, drizzle, rain, form, size)
        for (hour in listOf(7, 9, 11, 13, 15, 17, 19)) draw("sonne_%02d".format(hour), usual.copy(rainInfo = RainInfo.NONE), SceneState(hour + 0.4f, 6.4f, 20.2f, weather = Weather.Partly, temperature = 17f, date = LocalDate.of(2026, 5, 6), wind = -0.2f), emptyMap(), listOf(Note(Sign.RAIN, "2 L", from = 22), Note(Sign.WIND, "45 km/h", from = 18), Note(Sign.SUNSET, null, at = java.time.LocalTime.of(20, 12))), form, size)
    }
}

/** Every stop of the tour in three widgets, with what is met there and how long the search takes. */
internal fun outings(out: File, scale: Int) {
    val rich = Look(range = true, digits = DigitSize.SMALL, strip = Strip.DETAILED, rainInfo = RainInfo.FULL)
    for ((name, look, size) in listOf(Triple("a", rich, 1284 to 1656), Triple("b", Look(), 1284 to 1413), Triple("c", rich, 1284 to 1168))) for (outing in app.seewetter.scene.Outing.entries) {
        val view = View.fitting(size.first, size.second, 3)
        val start = System.nanoTime()
        val met = Encounters.on(outing, { true }, look, view)
        println("%-16s %s %5d ms %s of %s %s".format(outing, name, (System.nanoTime() - start) / 1_000_000, met?.met, outing.features, met?.let { "${it.scene.date} ${it.scene.hour} ${it.tick}" }))
        if (met == null) continue
        val card = Card(met.scene, "Seeblick", Condition.text(met.scene), Math.round(met.scene.temperature), List(20) { HourValue(met.scene.temperature, false) }, met.scene.hour.toInt(), first = if (look.ahead > 0) (met.scene.hour.toInt() + 1) % 24 else null, current = HourValue(met.scene.temperature, false), range = 3..12, measure = ::measured).let { if (look.ahead > 0) it else Card(met.scene, "Seeblick", Condition.text(met.scene), Math.round(met.scene.temperature), List(24) { HourValue(met.scene.temperature, false) }, met.scene.hour.toInt(), measure = ::measured) }
        val living = LivingPicture.of(card, view)
        ImageIO.write(image(living.at(met.tick + 9), living.palette, living.texts, scale), "png", File(out, "${outing}_$name.png"))
    }
}
