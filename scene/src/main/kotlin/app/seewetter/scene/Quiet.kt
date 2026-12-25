package app.seewetter.scene

import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

/**
 * The part of the sky that belongs to the writing at the upper left. The picture is composed around it: the deep sky
 * reaches down as far as the text, clouds stay beside it, and sun and moon take the way that is left. Where the strip
 * takes a piece of the sky, the sun stays whole below its upper edge, the [ceiling]. From row [lawn] on the meadow
 * belongs to the strip, and nothing blooms there. Small figures would get lost in front of a bright cloud, so clouds
 * float a little lower below the [number].
 */
class Quiet private constructor(private val boxes: List<Areas.Field>, private val ceiling: Float, val lawn: Float, private val number: Areas.Field?) {
    internal constructor(texts: List<CardText>, before: Map<CardText, Float> = emptyMap(), ceiling: Float = Float.NEGATIVE_INFINITY, lawn: Float = Float.MAX_VALUE, number: Areas.Field? = null, measure: (String, Float) -> Float = { text, size -> text.length * size * 0.53f }) : this(
        texts.map { t -> Areas.Field(t.x - (before[t] ?: 0f), t.baseline - t.size * 0.76f, t.x + measure(t.text, t.size), t.baseline + t.size * 0.1f) }, ceiling, lawn, number,
    )

    val right: Float = boxes.maxOfOrNull { it.right } ?: Float.NEGATIVE_INFINITY
    val bottom: Float = boxes.maxOfOrNull { it.bottom } ?: Float.NEGATIVE_INFINITY

    /** Without any writing the whole sky is free. */
    internal val speaks: Boolean get() = boxes.isNotEmpty()

    /** Counted by hand, as a live lake asks for ten thousands of pixels and would leave as many iterators behind. */
    private fun away(x: Float, y: Float): Float {
        var least = Float.POSITIVE_INFINITY
        for (i in boxes.indices) boxes[i].let { least = minOf(least, hypot(maxOf(it.left - x, x - it.right, 0f), maxOf(it.top - y, y - it.bottom, 0f))) }
        return least
    }

    /** How much something round stands behind the letters: 1 as soon as it touches them, fading to 0 some way beside them. */
    internal fun hides(x: Float, y: Float, radius: Float): Float = if (boxes.isEmpty()) 0f else 1f - smooth(1f, 13f, away(x, y) - radius)

    /** Whether something that blooms at this pixel would stand behind the letters or touch them. */
    internal fun holds(x: Int, y: Int): Boolean = boxes.isNotEmpty() && away(x + 0.5f, y + 0.5f) < 3f

    /** 1 behind the letters, fading to 0 some way around them. */
    fun closeness(x: Int, y: Int): Float = if (x > right + REACH || y > bottom + REACH) 0f else 1f - smooth(3f, REACH, away(x + 0.5f, y + 0.5f))

    /** How far a cloud from [left] to [right] has to sink to float below the number; it does so little by little as it drifts there. */
    fun sink(left: Float, right: Float, top: Float): Float {
        if (number == null) return 0f
        val below = minOf(right, number.right) - maxOf(left, number.left)
        return maxOf(number.bottom + 3f - top, 0f) * smooth(0f, 14f, below)
    }

    @Volatile private var field: Pair<View, FloatArray>? = null

    /** [closeness] for every pixel of [view]; many frames of the same picture ask for it. */
    internal fun field(view: View): FloatArray = field?.takeIf { it.first === view }?.second
        ?: FloatArray(view.width * view.height) { if (boxes.isEmpty()) 0f else closeness(view.left + it % view.width, view.top + it / view.width) }.also { field = view to it }

    private val sunWays: List<Way> by lazy { ways(true, ::sunAt) }
    private val sunWay: Way get() = sunWays.first()
    internal val moonWay: Way by lazy { listOf(35f, 27f, 20f).map { height -> ways(false) { p, way -> moonAt(p, way, height) }.first() }.maxBy { it.column } }

    /** Whether the sun finds a way on which it neither touches the writing nor hides behind the mountain. */
    internal val open: Boolean get() = sunWay.free

    /** Place and radius of the sun when [p] of the day has passed. */
    internal fun sun(p: Float) = sunAt(p, sunWay)

    private fun sunAt(p: Float, way: Way): Triple<Float, Float, Float> {
        // At the very end of the day the sine is a hair below zero, of which there is no power.
        val arc = maxOf(sin(PI.toFloat() * p.coerceIn(0f, 1f)), 0f).pow(1.4f)
        val radius = 19.5f - arc * 3.5f
        return Triple(way.x(30f + p * 148f, p), maxOf(way.y(107f - arc * 67f, 107f, 40f), ceiling + radius + 3f), radius)
    }

    /**
     * The best way first: as usual, or aside of the writing, or below it. There the summit would hide sun and moon, so
     * that they climb beside it.
     */
    private fun ways(bright: Boolean, path: (Float, Way) -> Triple<Float, Float, Float>): List<Way> {
        if (boxes.isEmpty()) return listOf(Way.Usual)
        fun clear(way: Way, air: Float = 5f) = (0..50).all { p -> path(p / 50f, way).let { (x, y, radius) -> away(x, y) >= radius + air } }
        val aside = listOf(false, true).flatMap { all -> (28..FURTHEST.toInt() step 2).map { Way(it.toFloat(), all) } }
        // Low in the sky the summit would hide the sun for hours. The moon has always passed behind it.
        fun seen(way: Way) = !bright || (4..46).count { p -> path(p / 50f, way).let { (x, y, _) -> x in SUMMIT && y > 62f } } <= 4
        (aside.firstOrNull { clear(it) && seen(it) })?.let { return listOf(it) }
        val low = generateSequence(ceiling.coerceAtLeast(20f) + 20f) { it + 3f }.takeWhile { it <= LOWEST }.flatMap { depth -> (BESIDE..FURTHEST.toInt() step 4).asSequence().filter { !bright || Landscape.RIDGE[it.toFloat()] >= depth + 6f }.map { Way(it.toFloat(), true, depth) } }
        return listOf(low.firstOrNull { clear(it) } ?: low.firstOrNull { clear(it, 1.5f) } ?: aside.firstOrNull { clear(it) } ?: Way(FURTHEST, true, LOWEST, free = false))
    }

    /**
     * Sun and moon climb in this [column] until their usual way leads further to the right. Unless it has to be
     * [allTheWay], they are back on it by noon. They do not climb higher than to the row [depth].
     */
    internal class Way(val column: Float, private val allTheWay: Boolean = false, private val depth: Float = Float.NEGATIVE_INFINITY, val free: Boolean = true) {
        fun x(usual: Float, p: Float) = lerp(maxOf(usual, column), usual, if (allTheWay) 0f else smooth(0.32f, 0.5f, p))

        /** The whole arc from [horizon] to [zenith] gets flatter, so that they still rise and sink; all of it stays below [depth]. */
        fun y(usual: Float, horizon: Float, zenith: Float): Float {
            val lowest = maxOf(horizon, depth + 3f)
            return lowest - (horizon - usual) * ((lowest - depth) / (horizon - zenith)).coerceAtMost(1f)
        }

        companion object { val Usual = Way(0f) }
    }

    companion object {
        val None = Quiet(emptyList<CardText>())

        /** Keeps the sky calm in [fields], whatever is written there. */
        internal fun around(fields: List<Areas.Field>) = Quiet(fields, Float.NEGATIVE_INFINITY, Float.MAX_VALUE, null)
        private const val REACH = 26f

        /** Further to the right the large digits would hide them. */
        private const val FURTHEST = 150f

        /** The columns behind the summit, which reaches up to row 63. */
        private val SUMMIT = 80f..116f

        /** From this column on the flank of the mountain is so low that a low sun may stand clear above it. */
        private const val BESIDE = 132

        /** Lower than this the sun would seem to set all day. */
        private const val LOWEST = 104f

        internal fun moonAt(p: Float, way: Way, height: Float): Triple<Float, Float, Float> = Triple(way.x(28f + p * 146f, p), way.y(92f - sin(PI.toFloat() * p) * height, 92f, 92f - height) + (1f - smooth(0f, 0.09f, minOf(p, 1f - p))) * 46f, 15f)
    }
}

/**
 * The calm of a live sky: how close every pixel is to writing that may be moved at any time. It follows pixel by pixel in the
 * order of a raster, so that clouds thin out and stars go out one after the other. If instead all of it got closer little by
 * little, clouds would shrink from their edges and break into the balls they are made of.
 */
internal class Calm(private val view: View) {
    /** Where the writing stands by now, also below the sky. */
    var quiet = Quiet.None
        private set

    /** So many turns are left in every row until all is as it should be, and which turn it is. */
    private val left = IntArray(SHORE - view.top + 1)
    private val turn = IntArray(left.size)

    /** [Quiet.closeness] as it is by now, for all of the sky; null as long as there has never been any writing. */
    var field: FloatArray? = null
        private set

    /** Whether nothing in row [y] is close to any writing. */
    private val free = BooleanArray(left.size) { true }

    fun around(quiet: Quiet) {
        this.quiet = quiet
        left.fill(TURNS)
        if (field == null && quiet.speaks) field = FloatArray(view.width * left.size)
    }

    fun touches(y: Int) = !free[y - view.top]

    fun closeness(x: Int, y: Int): Float = field?.let { if (y in view.top..SHORE && x in view.left..view.right) it[(y - view.top) * view.width + x - view.left] else 0f } ?: 0f

    /** Brings row [y] nearer to where it ought to be: the pixels whose turn it is, or all of them [atOnce]. */
    fun follow(y: Int, atOnce: Boolean) {
        val field = field ?: return
        val row = y - view.top
        turn[row] = (turn[row] + 1) % TURNS
        if (left[row] == 0) return
        left[row] = if (atOnce) 0 else left[row] - 1
        val now = turn[row]
        var empty = true
        for (i in 0 until view.width) {
            val at = row * view.width + i
            if (atOnce || ORDER[(y and 15) * 16 + (i and 15)].toInt() == now) field[at] = quiet.closeness(view.left + i, y)
            if (field[at] != 0f) empty = false
        }
        free[row] = empty
    }

    companion object {
        /** After so many turns everything has followed. */
        const val TURNS = 30

        /** The turn of every pixel in a square of 16 by 16, evenly spread as the steps of a raster are. */
        private val ORDER = ByteArray(256) { i ->
            var step = 0
            for (bit in 0..3) step = step * 4 + ((i shr 4 + bit xor (i shr bit)) and 1) * 2 + (i shr 4 + bit and 1)
            (step * TURNS / 256).toByte()
        }
    }
}
