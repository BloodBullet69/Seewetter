package app.seewetter.scene

import kotlin.math.abs
import kotlin.math.hypot

/** Large temperature, drawn with one round-cornered eight pixel brush along simple paths. */
object PixelDigits {
    private const val TOP = 16
    private const val RIGHT_DIGIT = 198
    private const val ADVANCE = 40
    private const val BRUSH = 8
    private const val TRAVEL = 78
    private const val RING_RIGHT = 258

    private val paths: Map<Char, List<IntArray>> = mapOf(
        '0' to listOf(intArrayOf(0, 6, 6, 0, 18, 0, 24, 6, 24, 49, 18, 55, 6, 55, 0, 49, 0, 6)),
        '1' to listOf(intArrayOf(5, 7, 12, 0, 12, 55), intArrayOf(0, 55, 24, 55)),
        '2' to listOf(intArrayOf(0, 8, 0, 6, 6, 0, 18, 0, 24, 6, 24, 20, 0, 50, 0, 55, 24, 55)),
        '3' to listOf(intArrayOf(0, 6, 6, 0, 18, 0, 24, 6, 24, 20, 18, 26, 9, 26), intArrayOf(18, 26, 24, 32, 24, 49, 18, 55, 6, 55, 0, 49)),
        '4' to listOf(intArrayOf(15, 0, 0, 40, 24, 40), intArrayOf(17, 27, 17, 55)),
        '5' to listOf(intArrayOf(23, 0, 1, 0, 1, 23, 18, 23, 24, 29, 24, 49, 18, 55, 6, 55, 0, 49)),
        '6' to listOf(intArrayOf(23, 5, 18, 0, 6, 0, 0, 6, 0, 49, 6, 55, 18, 55, 24, 49, 24, 32, 18, 26, 0, 26)),
        '7' to listOf(intArrayOf(0, 6, 0, 0, 24, 0, 24, 9, 10, 55)),
        '8' to listOf(
            intArrayOf(0, 6, 6, 0, 18, 0, 24, 6, 24, 20, 18, 26, 6, 26, 0, 20, 0, 6),
            intArrayOf(6, 26, 0, 32, 0, 49, 6, 55, 18, 55, 24, 49, 24, 32, 18, 26),
        ),
        '9' to listOf(intArrayOf(1, 50, 6, 55, 18, 55, 24, 49, 24, 6, 18, 0, 6, 0, 0, 6, 0, 23, 6, 29, 24, 29)),
        '-' to listOf(intArrayOf(3, 28, 21, 28)),
    )

    internal fun draw(levels: Levels, from: Int, to: Int, roll: Float, size: DigitSize = DigitSize.LARGE) {
        if (size == DigitSize.NONE) return
        val old = from.toString().reversed()
        val new = to.toString().reversed()
        val mask = BooleanArray(SCENE_WIDTH * SCENE_HEIGHT)
        val shift = Math.round(roll.coerceIn(0f, 1f) * TRAVEL)
        for (i in 0 until maxOf(old.length, new.length)) {
            val left = RIGHT_DIGIT - i * ADVANCE
            val before = old.getOrNull(i)
            val after = new.getOrNull(i)
            if (before == after || shift == TRAVEL) {
                after?.let { glyph(mask, it, left, TOP) }
            } else {
                val rolling = BooleanArray(SCENE_WIDTH * SCENE_HEIGHT)
                before?.let { glyph(rolling, it, left, TOP - shift) }
                after?.let { glyph(rolling, it, left, TOP + TRAVEL - shift) }
                // The digits dissolve where they enter and leave.
                for (y in 9..86) for (x in left - 1..left + 33) {
                    val edge = minOf(y - 9, 86 - y)
                    val solid = edge >= 7 || (x and 1) + (y and 1) * 2 < edge / 2 + 1
                    if (x in 0 until SCENE_WIDTH && solid && rolling[y * SCENE_WIDTH + x]) mask[y * SCENE_WIDTH + x] = true
                }
            }
        }
        for (y in 14..42) for (x in 232..262) if (hypot(x + 0.5f - 247f, y + 0.5f - 27f) in 5.1f..11.2f) mask[y * SCENE_WIDTH + x] = true
        for ((dx, dy) in listOf(1 to 1, 2 to 1, 1 to 2, 2 to 2)) stamp(levels, mask, dx, dy, 0, size)
        stamp(levels, mask, 0, 0, 3, size)
    }

    /** Where a pixel of the digits goes: to the upper right corner, or at half size to the left below the writing. */
    private fun target(view: View, x: Int, y: Int, first: Int, size: DigitSize): Pair<Int, Int>? = when {
        !view.narrow && size == DigitSize.LARGE -> x + view.right - view.margin + 3 - RING_RIGHT to y + view.top - if (view.flat) 5 else 0
        x % 2 == 0 && y % 2 == 0 && !view.narrow -> view.right - view.margin + (x - RING_RIGHT) / 2 to view.top + (if (view.flat) 3 else 8) + y / 2
        x % 2 == 0 && y % 2 == 0 -> view.textLeft + (x - first) / 2 to view.top + 26 + y / 2
        else -> null
    }

    /** Left edge of the digits in the given view. */
    fun leftEdge(view: View, temperature: Int, size: DigitSize): Int {
        val x = RIGHT_DIGIT - (temperature.toString().length - 1) * ADVANCE
        return when {
            view.narrow -> view.textLeft
            size == DigitSize.SMALL -> view.right - view.margin + (x - RING_RIGHT) / 2
            else -> x + view.right - view.margin + 3 - RING_RIGHT
        }
    }

    /** Where the digits and their ring stand. */
    internal fun field(view: View, temperature: Int, size: DigitSize): Areas.Field? {
        if (size == DigitSize.NONE) return null
        val left = leftEdge(view, temperature, size).toFloat()
        val large = !view.narrow && size == DigitSize.LARGE
        val top = view.top + if (view.narrow) 33f else if (large) (if (view.flat) 10f else 15f) else if (view.flat) 10f else 15f
        return Areas.Field(left, top, if (view.narrow) left + (RING_RIGHT - RIGHT_DIGIT + (temperature.toString().length - 1) * ADVANCE) / 2f + 2f else view.right - view.margin + 4f, top + if (large) 66f else 34f)
    }

    private fun stamp(levels: Levels, mask: BooleanArray, dx: Int, dy: Int, level: Int, size: DigitSize) {
        val first = (0 until SCENE_WIDTH).firstOrNull { x -> (0 until 100).any { mask[it * SCENE_WIDTH + x] } } ?: return
        for (y in 0 until 100) for (x in 0 until SCENE_WIDTH) if (mask[y * SCENE_WIDTH + x]) target(levels.view, x, y, first, size)?.let { (tx, ty) -> levels.put(tx + dx, ty + dy, level) }
    }

    private fun glyph(mask: BooleanArray, c: Char, left: Int, top: Int) {
        for (path in paths.getValue(c)) for (i in 0 until path.size / 2 - 1) {
            val (x0, y0) = path[i * 2] to path[i * 2 + 1]
            val (x1, y1) = path[i * 2 + 2] to path[i * 2 + 3]
            val steps = maxOf(abs(x1 - x0), abs(y1 - y0), 1)
            for (s in 0..steps) brush(mask, left + Math.round(x0 + (x1 - x0) * s / steps.toFloat()), top + Math.round(y0 + (y1 - y0) * s / steps.toFloat()), BRUSH)
        }
        if (c == '0') for (y in 25..32) brush(mask, left + 14, top + y - 1, 4)
    }

    private fun brush(mask: BooleanArray, left: Int, top: Int, size: Int) {
        val cut = if (size > 5) 2 else 1
        for (y in 0 until size) for (x in 0 until size) {
            if (minOf(x, size - 1 - x) + minOf(y, size - 1 - y) < cut) continue
            val px = left + x
            val py = top + y
            if (px in 0 until SCENE_WIDTH && py in 0 until SCENE_HEIGHT) mask[py * SCENE_WIDTH + px] = true
        }
    }
}
