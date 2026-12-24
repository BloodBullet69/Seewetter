package app.seewetter.preview

import app.seewetter.scene.Align
import app.seewetter.scene.Card
import app.seewetter.scene.Condition
import app.seewetter.scene.HourValue
import app.seewetter.scene.CardText
import app.seewetter.scene.Levels
import app.seewetter.scene.Palette
import app.seewetter.scene.ScenePicture
import app.seewetter.scene.SceneRenderer
import app.seewetter.scene.SceneState
import app.seewetter.scene.Weather
import java.awt.AlphaComposite
import java.awt.Color
import java.awt.Font
import java.awt.RenderingHints
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

private val spring = listOf(8, 7, 7, 7, 6, 6, 6, 7, 9, 11, 13, 15, 17, 18, 18, 14, 13, 15, 14, 11, 10, 9, 8, 8)
private val winter = listOf(-3, -3, -4, -4, -5, -5, -5, -4, -4, -3, -2, -1, 0, 0, 0, -1, -2, -3, -4, -6, -8, -9, -11, -12)

internal fun card(hour: Float, weather: Weather, condition: String, temperatures: List<Int> = spring, wet: IntRange = 15..16, state: SceneState = SceneState(hour, weather = weather, temperature = temperatures[hour.toInt() % 24].toFloat())) = Card(
    scene = state, place = "Seeblick", condition = condition, temperature = temperatures[hour.toInt() % 24], selected = hour.toInt() % 24,
    hours = temperatures.mapIndexed { h, t -> HourValue(t.toFloat(), h in wet, weather.snow > 0.1f) },
)

private val cards = linkedMapOf(
    "h07" to card(7f, Weather.Clear, "Morgendunst"),
    "h08" to card(8.4f, Weather.Clear, "Sonnig"),
    "h10" to card(10f, Weather.Clear, "Sonnig"),
    "h12" to card(12.4f, Weather.Clear, "Sonnig"),
    "h15" to card(15f, Weather.HeavyRain, "Starker Regen"),
    "h18" to card(18.2f, Weather.Clear, "Heiter"),
    "h19" to card(19.2f, Weather.Clear, "Sonnenuntergang 20:00"),
    "h20" to card(20.3f, Weather.Clear, "Dämmerung"),
    "h22" to card(22f, Weather.Clear, "Klare Nacht"),
    "gewitter" to card(16f, Weather.Thunder, "Gewitter", state = SceneState(16f, weather = Weather.Thunder, flash = true)),
    "wolkig" to card(13f, Weather.Partly, "Wolkig"),
    "bedeckt" to card(13f, Weather.Overcast, "Bedeckt"),
    "nebel" to card(9f, Weather.Fog, "Nebel"),
    "niesel" to card(16f, Weather.Drizzle, "Nieselregen"),
    "schnee" to card(13f, Weather.Snow, "Schneefall", winter, 11..15),
    "schneenacht" to card(23f, Weather.Snow, "Schneefall", winter, 20..23),
    "regennacht" to card(23f, Weather.HeavyRain, "Regen", wet = 21..23),
    "mondsichel" to card(23.5f, Weather.Clear, "Klare Nacht", state = SceneState(23.5f, moonPhase = 0.15f)),
)

internal fun Card.image(scale: Int): BufferedImage = SceneRenderer.card(this).let { image(it.levels, it.palette, texts(), scale) }

internal fun image(levels: Levels, palette: Palette, texts: List<CardText>, scale: Int, round: Float = 32f): BufferedImage {
    val view = levels.view
    val small = BufferedImage(view.width, view.height, BufferedImage.TYPE_INT_RGB)
    small.setRGB(0, 0, view.width, view.height, ScenePicture(levels, palette).argb(), 0, view.width)
    val w = view.width * scale
    val h = view.height * scale
    val full = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
    full.createGraphics().run {
        setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR)
        drawImage(small, 0, 0, w, h, null)
        setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        for (t in texts) {
            font = Font("Segoe UI", Font.PLAIN, 10).deriveFont(t.size * scale)
            val x = (t.x - view.left) * scale - fontMetrics.stringWidth(t.text) * when (t.align) { Align.LEFT -> 0f; Align.CENTER -> 0.5f; Align.RIGHT -> 1f }
            val y = (t.baseline - view.top) * scale
            color = Color(palette[t.level])
            drawString(t.text, x, y)
            color = Color(palette[t.other])
            for (c in t.cuts) { setClip((c.left - view.left) * scale, (c.row - view.top) * scale, (c.right - c.left) * scale, scale); drawString(t.text, x, y) }
            clip = null
        }
        composite = AlphaComposite.DstIn
        fill(RoundRectangle2D.Float(0f, 0f, w.toFloat(), h.toFloat(), round * scale, round * scale))
        dispose()
    }
    return full
}

internal fun lerped(values: List<Int>, hour: Float) = values[hour.toInt() % 24].let { it + (values[(hour.toInt() + 1) % 24] - it) * (hour % 1f) }

/** One whole day as single frames: clear, clouding over, a thunderstorm in the afternoon, clearing, night. */
internal fun film(out: File, scale: Int) {
    val frames = 480
    val plan = List(25) { h ->
        when (h) {
            13 -> Weather.Partly
            14 -> Weather.Overcast
            15 -> Weather.Thunder
            16 -> Weather.HeavyRain
            17 -> Weather.Drizzle
            else -> Weather.Clear
        }
    }
    (0 until frames).toList().parallelStream().forEach { f ->
        val hour = 5f + f * 18.9f / frames
        val h = hour.toInt()
        val tick = f / 3
        val weather = plan[h].towards(plan[h + 1], hour - h)
        val flash = weather.thunder > 0.5f && tick % 9 in 0..1
        val state = SceneState(hour, weather = weather, tick = tick, flash = flash, temperature = lerped(spring, hour))
        val card = Card(
            state, "Seeblick", Condition.text(state), spring[h], spring.mapIndexed { i, t -> HourValue(t.toFloat(), i in 15..17) }, h,
            previous = spring[maxOf(h - 1, 0)], roll = ((hour - h) * 3f).coerceAtMost(1f),
        )
        ImageIO.write(card.image(scale), "png", File(out, "%04d.png".format(f)))
    }
}

/** Arguments: target folder, optional scale. */
fun main(args: Array<String>) {
    // SEEWETTER_WORDS may name the texts of another language, for example app/src/main/res/values/strings.xml.
    System.getenv("SEEWETTER_WORDS")?.let { speak(File(it)) }
    val out = File(args[0]).apply { mkdirs() }
    val scale = args.getOrNull(1)?.toInt() ?: 4
    if (args.getOrNull(2) == "day") {
        // One clear day in even steps, to judge how smoothly it glides.
        val steps = 24
        (0 until steps).toList().parallelStream().forEach { i -> ImageIO.write(card(5f + i * 0.75f, Weather.Clear, "Verlauf").image(scale), "png", File(out, "%02d.png".format(i))) }
        return
    }
    if (args.getOrNull(2) == "film") {
        film(out, scale)
        return
    }
    if (args.getOrNull(2) == "combos") return combos(out, scale)
    if (args.getOrNull(2) == "widget") return widget(out, scale)
    if (args.getOrNull(2) == "looks") return looks(out, scale)
    if (args.getOrNull(2) == "sizes") return sizes(out)
    if (args.getOrNull(2) == "strips") return strips(out, scale)
    if (args.getOrNull(2) == "pace") return pace()
    if (args.getOrNull(2) == "ways") return ways(out, scale)
    if (args.getOrNull(2) == "rain") return rain(out, scale)
    if (args.getOrNull(2) == "now") return jetzt(out, scale)
    if (args.getOrNull(2) == "shapes") return shapes(out, scale)
    if (args.getOrNull(2) == "outings") return outings(out, scale)
    if (args.getOrNull(2) == "forecast") return forecast(out)
    if (args.getOrNull(2) == "bars") return bars(out, scale)
    if (args.getOrNull(2) == "marked") return marked(out, scale)
    if (args.getOrNull(2) == "signs") return signs(out, scale)
    if (args.getOrNull(2) == "writing") return writing(out, scale)
    if (args.getOrNull(2) == "live") return live(out, scale, args[3].toDouble(), args[4].toDouble())
    if (args.getOrNull(2) == "ordinary") return ordinary(out, scale)
    if (args.getOrNull(2) == "clips") return clips(out, scale)
    if (args.getOrNull(2) == "encounters") return encounters(out, scale)
    if (args.getOrNull(2) == "details") return details(out, scale)
    cards.entries.parallelStream().forEach { (name, card) -> ImageIO.write(card.image(scale), "png", File(out, "$name.png")) }
}

private fun speak(texts: File) {
    val words = Regex("<string name=\"word_(\\w+)\">(.*?)</string>").findAll(texts.readText()).associate { it.groupValues[1].uppercase() to it.groupValues[2].replace("\\'", "'") }
    app.seewetter.scene.Tongue.translate = { word, about -> words.getValue(word.name).format(*about) }
    app.seewetter.scene.Tongue.locale = java.util.Locale.US
    app.seewetter.scene.Tongue.rain = app.seewetter.scene.RainUnit.MILLIMETRES
}
