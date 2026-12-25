package app.seewetter.desktop

import java.awt.Color
import java.awt.Font
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/** Whole desktops of 2560 x 1440 as PNG, to look at. Made by the task of the same name; the argument is the folder. */
object Pictures {
    private const val WIDTH = 512
    private const val HEIGHT = 288
    private const val SCALE = 5

    /** Corner of a block, from the right and from the top or the bottom of the picture. */
    private class Spot(val right: Int, val top: Int? = null, val bottom: Int? = null)

    private val usual = listOf(Spot(8, top = 17), Spot(8, bottom = 13))

    private fun picture(answer: Answer, hour: Double, settings: String, spots: List<Spot> = usual): BufferedImage {
        val desktop = Desktop(WIDTH, HEIGHT)
        val now = answer.at(hour)
        desktop.settings("place = Seeblick\n$settings")
        check(desktop.forecast(answer.text, now, answer.offsets) == 0)
        fun left(sheet: Sheet) = WIDTH - spots[sheet.what].right - sheet.width
        fun top(sheet: Sheet) = spots[sheet.what].run { top ?: (HEIGHT - bottom!! - sheet.height) }
        val first = desktop.told(now)!!
        desktop.calm(first.flatMap { listOf(left(it), top(it), left(it) + it.width, top(it) + it.height) }.toIntArray())
        // In the sky the hours have other colours.
        val sheets = desktop.told(now) ?: first
        for (tick in 0..30) desktop.draw(now + tick * 200)
        val colours = List(4) { Color(desktop.colour(it)) }
        val image = BufferedImage(WIDTH * SCALE, HEIGHT * SCALE, BufferedImage.TYPE_INT_RGB)
        image.createGraphics().run {
            fun dot(x: Int, y: Int, level: Int) { color = colours[level]; fillRect(x * SCALE, y * SCALE, SCALE, SCALE) }
            desktop.levels.forEachIndexed { i, level -> dot(i % WIDTH, i / WIDTH, level.toInt()) }
            setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            for (sheet in sheets) {
                sheet.tile.forEachIndexed { i, level -> if (level >= 0) dot(left(sheet) + i % sheet.tileWidth, top(sheet) + i / sheet.tileWidth, level.toInt()) }
                for (line in sheet.lines) {
                    font = Font("Segoe UI", Font.PLAIN, 10).deriveFont(line.size * SCALE)
                    color = colours[line.level]
                    drawString(line.text, (left(sheet) + line.x) * SCALE - fontMetrics.stringWidth(line.text) * line.align / 2f, (top(sheet) + line.baseline) * SCALE)
                }
            }
            dispose()
        }
        return image
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val sky = listOf(Spot(8, top = 17), Spot(8, top = 75))
        mapOf(
            "noon" to { picture(Answer.summer(), 12.4, "language = de\nclock = 24") },
            "evening" to { picture(Answer.autumn(), 18.4, "language = de\nclock = 24") },
            "rain" to { picture(Answer.rain(), 15.0, "language = de\nclock = 24") },
            "snow-night" to { picture(Answer.snow(), 21.5, "language = de\nclock = 24") },
            "noon-20" to { picture(Answer.summer(), 11.4, "language = en\nclock = 12\nstrip = 20 hours\ndegrees = fahrenheit") },
            "evening-day" to { picture(Answer.autumn(), 18.4, "language = fr\nclock = 24\nstrip = day") },
            "evening-sky" to { picture(Answer.autumn(), 18.4, "language = de\nclock = 24", sky) },
            "noon-sky" to { picture(Answer.summer(), 12.4, "language = de\nclock = 24", sky) },
            "evening-high" to { picture(Answer.autumn(), 18.4, "language = de\nclock = 24", listOf(Spot(8, top = 17), Spot(100, top = 4))) },
            // Writing in the way of sun and moon.
            "sun-hours" to { picture(Answer.summer(), 14.0, "language = de\nclock = 24", listOf(Spot(8, top = 17), Spot(200, top = 15))) },
            "sun-number" to { picture(Answer.summer(), 12.4, "language = de\nclock = 24", listOf(Spot(270, top = 25), Spot(8, bottom = 13))) },
            "moon-number" to { picture(Answer.autumn(), 20.6, "language = de\nclock = 24", listOf(Spot(250, top = 28), Spot(8, bottom = 13))) },
            "rain-sky-day" to { picture(Answer.rain(), 15.0, "language = pl\nclock = 24\nstrip = day", sky) },
        ).forEach { (name, image) -> ImageIO.write(image(), "png", File(args[0], "$name.png")) }
    }
}
