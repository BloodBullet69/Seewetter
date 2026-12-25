package app.seewetter.scene

import kotlin.math.ceil
import kotlin.math.floor

/** A picture on a clear ground, just as large as what is on it, with the lines that belong to it. Counts from its upper left corner. */
class Block(val levels: Levels, val texts: List<CardText>)

/** Number and strip of a [Card] by themselves, for a picture so large that they may stand anywhere on it. */
object Blocks {
    private const val ROWS = SCENE_HEIGHT
    private const val COLUMNS = 200

    /** Columns beside the outer bars into which the words below them reach, and the size of the largest of these. */
    private const val BESIDE = 6f
    private const val LETTER = 8f

    /** The temperature in half-size digits, with [below] it flush right: distance from the tops of the digits, size and text of every line. */
    fun number(temperature: Int, below: List<Triple<Float, Float, String>>, measure: (String, Float) -> Float): Block {
        val levels = clear(COLUMNS, false)
        PixelDigits.draw(levels, temperature, temperature, 1f, DigitSize.SMALL)
        val field = PixelDigits.field(levels.view, temperature, DigitSize.SMALL)!!
        // Flush with the ring, not with its lower edge.
        val right = levels.view.right - levels.view.margin
        return cut(levels, below.map { (row, size, text) -> CardText(text, right.toFloat(), field.top + 1 + row, size, 3, Align.RIGHT) }, measure)
    }

    /**
     * The strip as it is in a widget [columns] wide; its writing may be smaller by the factor [letters], since here nobody holds it in the hand.
     * The block is as large at any hour and in any weather, and every bar has its place in it, whatever is written there.
     */
    fun hours(card: Card, columns: Int, letters: Float): Block {
        val levels = clear(columns, true)
        HourBars.draw(levels, card)
        val row = Row.of(card, levels.view)
        val frame = Areas.Field(row.across.first - BESIDE, row.top, row.across.last + 1 + BESIDE, row.rows.hours + LETTER * letters * 0.24f)
        return cut(levels, card.lines(levels.view).filter { it.baseline > SHORE }.map { CardText(it.text, it.x, it.baseline, it.size * letters, it.level, it.align) }, card.measure, frame)
    }

    private fun clear(columns: Int, bars: Boolean) = Levels(View(0, 0, columns, ROWS, bars)).also { it.data.fill(Levels.CLEAR) }

    /** Leaves out all around what is empty, but nothing of the [frame] if there is one. */
    private fun cut(all: Levels, texts: List<CardText>, measure: (String, Float) -> Float, frame: Areas.Field? = null): Block {
        val view = all.view
        var left = Float.MAX_VALUE
        var top = Float.MAX_VALUE
        var right = 0f
        var bottom = 0f
        fun hold(x0: Float, y0: Float, x1: Float, y1: Float) { left = minOf(left, x0); top = minOf(top, y0); right = maxOf(right, x1); bottom = maxOf(bottom, y1) }
        frame?.let { hold(it.left, it.top, it.right, it.bottom) }
        for (y in 0 until view.height) for (x in 0 until view.width) if (all[x, y] != Levels.CLEAR) hold(x.toFloat(), y.toFloat(), x + 1f, y + 1f)
        for (text in texts) {
            val wide = measure(text.text, text.size)
            val from = text.x - wide * when (text.align) { Align.LEFT -> 0f; Align.CENTER -> 0.5f; Align.RIGHT -> 1f }
            hold(from, text.baseline - text.size * 0.76f, from + wide, text.baseline + text.size * 0.24f)
        }
        val x0 = floor(left).toInt()
        val y0 = floor(top).toInt()
        val levels = Levels(View(0, 0, ceil(right).toInt() - x0, ceil(bottom).toInt() - y0, false))
        for (y in 0 until levels.view.height) for (x in 0 until levels.view.width) levels.data[y * levels.view.width + x] = if (x + x0 in 0 until view.width && y + y0 in 0 until view.height) all[x + x0, y + y0] else Levels.CLEAR
        return Block(levels, texts.map { CardText(it.text, it.x - x0, it.baseline - y0, it.size, it.level, it.align) })
    }
}
