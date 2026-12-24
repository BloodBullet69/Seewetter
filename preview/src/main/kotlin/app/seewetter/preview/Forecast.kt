package app.seewetter.preview

import app.seewetter.scene.Card
import app.seewetter.scene.DigitSize
import app.seewetter.scene.HourValue
import app.seewetter.scene.Look
import app.seewetter.scene.Preferences
import app.seewetter.scene.ScenePicture
import app.seewetter.scene.SceneRenderer
import app.seewetter.scene.SceneState
import app.seewetter.scene.SignSpot
import app.seewetter.scene.Strip
import app.seewetter.scene.View
import app.seewetter.scene.Weather
import java.awt.image.BufferedImage
import java.io.File
import java.time.LocalDate
import javax.imageio.ImageIO

/** Landscapes for the drafts of the forecast pages, one image pixel per scene pixel. */
internal fun forecast(out: File) {
    val look = Look(digits = DigitSize.LARGE, range = true, strip = Strip.NONE, signs = SignSpot.NONE)
    fun state(day: Int, hour: Float, weather: Weather, t: Float) = SceneState(hour, 6.5f, 20.2f, weather, temperature = t, tick = 40, wind = -0.2f, date = LocalDate.of(2027, 4, day), moonPhase = 0.4f, preferences = Preferences(look = look))
    val colours = StringBuilder()
    fun save(name: String, p: ScenePicture, v: View) {
        ImageIO.write(BufferedImage(v.width, v.height, BufferedImage.TYPE_INT_RGB).apply { setRGB(0, 0, v.width, v.height, p.argb(), 0, v.width) }, "png", File(out, "$name.png"))
        colours.append("\"$name\":[${(0..3).joinToString { "\"#%06x\"".format(p.palette[it] and 0xffffff) }}],\n")
    }
    val now = state(15, 14.2f, Weather.Partly, 17f)
    for ((name, v) in listOf("heldA" to View(0, -52, 275, 252, false), "heldB" to View(0, -110, 275, 500, false), "heldC" to View(0, -40, 275, 190, false))) {
        val card = Card(now, "Schwarzenbach", "Wolkig", 17, List(24) { HourValue(0f, false) }, 14, range = 7..18)
        save(name, SceneRenderer.card(card, v), v)
    }
    val days = listOf(
        state(15, 16.5f, Weather.Shower, 18f), state(16, 9.2f, Weather.Clear, 19f), state(17, 15.8f, Weather.Clear, 22f), state(18, 13.5f, Weather.Partly, 20f),
        state(19, 13f, Weather.Rain, 13f), state(20, 16f, Weather.Thunder, 15f).copy(flash = true), state(21, 10f, Weather.Fog, 9f), state(22, 12f, Weather.Snow, 1f),
    )
    for ((i, s) in days.withIndex()) {
        for ((name, v) in listOf("band" to View(-60, 52, 275, 96, false))) save("$name$i", SceneRenderer.landscape(s, v), v)
    }
    val hours = listOf(14f, 9.2f, 12.9f, 16.5f, 13f, 16f, 10f)
    val slice = View(0, -72, 275, 292, false)
    for ((i, h) in hours.withIndex()) save("slice$i", SceneRenderer.landscape(days[i].copy(hour = h, flash = false), slice), slice)
    val part = View(0, 28, 275, 118, false)
    fun tell(name: String, s: SceneState, title: String, text: String, v: View = part, digits: DigitSize = DigitSize.SMALL) {
        val card = Card(s.copy(preferences = Preferences(look = look.copy(digits = digits, range = false))), title, text, Math.round(s.temperature), List(24) { HourValue(0f, false) }, 12, measure = ::measured)
        val living = app.seewetter.scene.LivingPicture.of(card, v)
        ImageIO.write(image(living.at(40), living.palette, living.texts, 3, 0f), "png", File(out, "$name.png"))
    }
    tell("teil0", now, "Schwarzenbach", "Wolkig, gefühlt 16°", View(0, -40, 275, 190, false), DigitSize.LARGE)
    tell("teil1", state(15, 19f, Weather.Rain.copy(cover = 0.9f, rain = 0.5f), 13f), "18 bis 22 Uhr", "Schauer, 2,5 L")
    tell("teil2", state(16, 1f, Weather.Clear, 7f), "Nachts", "Klar, windstill")
    tell("teil3", state(16, 7.4f, Weather.Clear, 9f), "Morgen früh", "Sonnig ab 6:26")
    tell("teil4", state(16, 12.5f, Weather.Clear, 18f), "Morgen Mittag", "Sonnig")
    val meadow = View(0, -76, 275, 594, false)
    for ((name, scene, title) in listOf(Triple("voll1", now, "Schwarzenbach"), Triple("voll3", state(19, 13f, Weather.Rain, 13f), "Montag, 19. April"), Triple("voll4", state(15, 19.75f, Weather.Clear, 12f), "Schwarzenbach"))) {
        val card = Card(scene, title, "Regen, 11 Liter", Math.round(scene.temperature), List(24) { HourValue(0f, false) }, 14, range = 7..18, measure = ::measured)
        save(name, SceneRenderer.card(card, meadow), meadow)
    }
    // Pulled up: the lake stays, seen from a little further down.
    val low = View(0, 14, 275, 594, false)
    save("voll2", SceneRenderer.card(Card(now, "Schwarzenbach", "Wolkig", 17, List(24) { HourValue(0f, false) }, 14, measure = ::measured).let { Card(now.copy(preferences = Preferences(look = look.copy(digits = DigitSize.SMALL, range = false))), it.place, it.condition, 17, it.hours, 14, measure = ::measured) }, low), low)
    File(out, "farben.js").writeText("const F={\n$colours};")
}
