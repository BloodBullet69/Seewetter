package app.seewetter.scene

import kotlin.math.floor
import kotlin.math.sqrt

/** Deterministic noise: the same scene always looks the same, on the phone and on the PC. */
internal object Noise {
    fun hash(x: Int, y: Int = 0, seed: Int = 0): Float {
        var h = x * 374761393 + y * 668265263 + seed * 1274126177
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return (h and 0xFFFFFF) / 16777216f
    }

    fun value(x: Float, y: Float, seed: Int = 0): Float {
        val xi = floor(x).toInt()
        val yi = floor(y).toInt()
        return cell(xi, x - xi, yi, y - yi, seed)
    }

    /** The same for places far away, reached after weeks of drifting: whole cells and what is left of them stay apart. */
    fun value(x: Double, y: Double, seed: Int): Float {
        val xi = floor(x)
        val yi = floor(y)
        return cell(xi.toLong().toInt(), (x - xi).toFloat(), yi.toLong().toInt(), (y - yi).toFloat(), seed)
    }

    private fun cell(xi: Int, fx: Float, yi: Int, fy: Float, seed: Int): Float {
        val u = ease(fx)
        val v = ease(fy)
        return lerp(
            lerp(hash(xi, yi, seed), hash(xi + 1, yi, seed), u),
            lerp(hash(xi, yi + 1, seed), hash(xi + 1, yi + 1, seed), u),
            v,
        )
    }

    fun fbm(x: Float, y: Float, seed: Int = 0): Float =
        value(x, y, seed) * 0.55f + value(x * 2.1f, y * 2.1f, seed + 1) * 0.3f + value(x * 4.3f, y * 4.3f, seed + 2) * 0.15f

    fun fbm(x: Double, y: Double, seed: Int): Float =
        value(x, y, seed) * 0.55f + value(x * 2.1, y * 2.1, seed + 1) * 0.3f + value(x * 4.3, y * 4.3, seed + 2) * 0.15f

    private fun ease(t: Float) = t * t * (3 - 2 * t)

    /** The same values for many places in a row, for less: the corners of a cell are worked out only once. */
    class Row(y: Double, private val seed: Int) {
        /** For whoever counts in floats: the result is the same to the last bit. */
        constructor(y: Float, seed: Int) : this(y.toDouble(), seed)

        private val yi = floor(y).toLong().toInt()
        private val v = ease((y - floor(y)).toFloat())
        private var known = Int.MIN_VALUE
        private var a = 0f; private var b = 0f; private var c = 0f; private var d = 0f

        fun value(x: Float): Float = floor(x).toInt().let { cell(it, x - it) }

        fun value(x: Double): Float = floor(x).let { cell(it.toLong().toInt(), (x - it).toFloat()) }

        private fun cell(xi: Int, fx: Float): Float {
            if (xi != known) {
                known = xi
                a = hash(xi, yi, seed); b = hash(xi + 1, yi, seed); c = hash(xi, yi + 1, seed); d = hash(xi + 1, yi + 1, seed)
            }
            val u = ease(fx)
            return lerp(lerp(a, b, u), lerp(c, d, u), v)
        }
    }

    /** [fbm] for many places in a row. */
    class Bands private constructor(private val one: Row, private val two: Row, private val three: Row) {
        constructor(y: Float, seed: Int) : this(Row(y, seed), Row(y * 2.1f, seed + 1), Row(y * 4.3f, seed + 2))
        constructor(y: Double, seed: Int) : this(Row(y, seed), Row(y * 2.1, seed + 1), Row(y * 4.3, seed + 2))

        operator fun get(x: Float): Float = one.value(x) * 0.55f + two.value(x * 2.1f) * 0.3f + three.value(x * 4.3f) * 0.15f
        operator fun get(x: Double): Float = one.value(x) * 0.55f + two.value(x * 2.1) * 0.3f + three.value(x * 4.3) * 0.15f
    }
}

/** As exact as that of the standard library after rounding, and many times faster. */
internal fun hypot(x: Float, y: Float): Float = sqrt(x.toDouble() * x + y.toDouble() * y).toFloat()

internal fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

internal fun smooth(from: Float, to: Float, value: Float): Float {
    val t = ((value - from) / (to - from)).coerceIn(0f, 1f)
    return t * t * (3 - 2 * t)
}

/** Piecewise linear curve through (x, y) pairs. */
internal class Curve(vararg points: Pair<Int, Int>) {
    val points = points.toList()

    /** The least of its values, which is the highest row of an outline. */
    val highest = points.minOf { it.second }

    operator fun get(x: Float): Float {
        if (x <= points.first().first) return points.first().second.toFloat()
        for (i in 1 until points.size) {
            val (x1, y1) = points[i]
            if (x <= x1) {
                val (x0, y0) = points[i - 1]
                return lerp(y0.toFloat(), y1.toFloat(), (x - x0) / (x1 - x0))
            }
        }
        return points.last().second.toFloat()
    }
}
