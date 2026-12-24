package app.seewetter.scene

import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Brings writing and picture together. A block of text in the sky has one colour for all its lines: the glow of the
 * palette, or the darkest tone when the ground is really bright. What does not fit that ground, such as the edge of a cloud,
 * thins out softly behind the letters. Sun and moon stay whole; letters in front of them change their colour.
 */
internal class Writing(private val card: Card, private val view: View, private val palette: Palette, private val base: Levels, discs: List<Disc>) {
    private class Box(val left: Float, val top: Float, val right: Float, val bottom: Float) {
        fun away(x: Int, y: Int): Float = hypot(maxOf(left - x, x + 1 - right, 0f), maxOf(top - y, y + 1 - bottom, 0f))
    }

    private val discs = discs.filter { it.visible > 0.15f }

    /** Above 0 where the picture gives way to glowing letters, below 0 where it does so for dark ones. */
    private val yielding = FloatArray(view.width * view.height)
    private val lines = card.lines(view)
    private val signs = Signs.place(card, view, lines)
    private val inks: Map<CardText, CardText>

    init {
        val sky = lines.filter { it.baseline < SHORE }
        // All that stands on the left is one block, whatever it tells.
        val blocks = listOf(sky.filter { it.align == Align.LEFT } + signs.map { it.text }.filter { it.baseline < SHORE }, sky.filter { it.align == Align.RIGHT })
        inks = blocks.filter { it.isNotEmpty() }.flatMap { block ->
            val boxes = block.map { box(it, if (signs.any { s -> s.text === it }) Signs.INDENT else 0f) }
            val level = if (dark(boxes)) 0 else 3
            for (box in boxes) give(box, level)
            block.map { it to it.inked(level, if (level == 3) cuts(it) else emptyList()) }
        }.toMap()
        // The last waves and the snow on the bank make room for the signs on the meadow.
        for (sign in signs) if (sign.text.baseline >= SHORE) give(box(sign.text, Signs.INDENT), 3)
    }

    val texts: List<CardText> = (lines + signs.map { it.text }).map { inks[it] ?: it }

    private fun box(text: CardText, before: Float): Box {
        val left = text.left()
        return Box(left - before, text.baseline - text.size * 0.76f, left + text.text.length * text.size * 0.52f, text.baseline + text.size * 0.08f)
    }

    private inline fun around(box: Box, by: Int, visit: (Int, Int) -> Unit) {
        for (y in maxOf(box.top.toInt() - by, view.top)..minOf(box.bottom.toInt() + by, view.bottom)) for (x in maxOf(box.left.toInt() - by, view.left)..minOf(box.right.toInt() + by, view.right)) visit(x, y)
    }

    private fun Disc.holds(x: Int, y: Int, rim: Float = 0f) = hypot(x + 0.5f - this.x, y + 0.5f - this.y) < radius + rim

    private fun light(argb: Int): Double = listOf(16, 8, 0).map { (argb shr it and 255) / 255.0 }.map { if (it <= 0.04045) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }.let { 0.2126 * it[0] + 0.7152 * it[1] + 0.0722 * it[2] }

    /**
     * Whether most of the ground is so bright that dark letters are easier to read on it. A single cloud does not decide,
     * and neither does a sky in the second tone, on which both can be read: it would have to give way to dark letters
     * everywhere, and they would stand on a bright patch.
     */
    private fun dark(boxes: List<Box>): Boolean {
        val lights = List(4) { light(palette[it]) + 0.05 }
        val darkIsBetter = lights.mapIndexed { level, it -> level >= 2 && it / lights[0] > 1.1 * lights[3] / it }
        var better = 0
        var count = 0
        for (box in boxes) around(box, 1) { x, y -> if (discs.none { it.holds(x, y, 1f) }) { if (darkIsBetter[base[x, y].toInt()]) better++; count++ } }
        return better > count * 0.6f
    }

    private fun give(box: Box, level: Int) = around(box, REACH + 2) { x, y ->
        val strength = 1f - smooth(1.5f, REACH + 1.5f, box.away(x, y))
        val i = (y - view.top) * view.width + x - view.left
        if (strength > kotlin.math.abs(yielding[i]) && !(base[x, y] >= 2 && discs.any { it.holds(x, y) })) yielding[i] = if (level == 3) strength else -strength
    }

    /** The rows in which a disc really shines behind the letters. */
    private fun cuts(text: CardText): List<Cut> {
        val box = box(text, 0f)
        return discs.flatMap { disc ->
            ((text.baseline - text.size).toInt()..(text.baseline + text.size * 0.3f).toInt()).mapNotNull { y ->
                val half = (disc.radius * disc.radius - (y + 0.5f - disc.y).pow(2)).let { if (it <= 0f) return@mapNotNull null else sqrt(it) }
                val columns = maxOf(Math.round(disc.x - half), view.left) until minOf(Math.round(disc.x + half), view.right + 1)
                if (y !in view.top..view.bottom || columns.isEmpty() || columns.last < box.left - 1 || columns.first > box.right + 6) return@mapNotNull null
                // A mountain may hide a part of it.
                val shining = columns.filter { base[it, y] >= 2 }
                if (shining.size < 3 || shining.size < (shining.last() - shining.first() + 1) * 0.6f) null else Cut(shining.first(), shining.last() + 1, y)
            }
        }
    }

    private val affected by lazy { yielding.indices.filter { yielding[it] != 0f }.toIntArray() }

    /** Lets the picture give way; the same for every frame, so that nothing flickers. */
    fun calm(levels: Levels) {
        for (i in affected) {
            val strength = yielding[i]
            val level = levels.data[i].toInt()
            val threshold = ToneMap.threshold(view.left + i % view.width, view.top + i / view.width)
            if (strength > 0f && level in 2..3) {
                if (threshold < 0.8f * strength) levels.data[i] = 1 else if (level == 3 && strength > 0.3f) levels.data[i] = 2
            } else if (strength < 0f && level <= 1 && threshold > 1f + 0.88f * strength) levels.data[i] = 2
        }
    }

    /** The signs in the colour of their text. */
    fun draw(levels: Levels) {
        for (sign in signs) {
            val ink = inks[sign.text]?.level ?: 3
            Signs.paint(levels, sign.sign, Math.round(sign.text.x - Signs.INDENT), Math.round(sign.text.baseline) - 8) { x, y -> if (ink == 3 && sign.text.baseline < SHORE && x to y in view && base[x, y] >= 2 && discs.any { it.holds(x, y) }) 0 else ink }
        }
    }

    private companion object {
        /** How far around the letters the picture gives way. */
        const val REACH = 7
    }
}
