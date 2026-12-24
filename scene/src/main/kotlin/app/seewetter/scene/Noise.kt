package app.seewetter.scene

import kotlin.math.floor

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
        val u = ease(x - xi)
        val v = ease(y - yi)
        return lerp(
            lerp(hash(xi, yi, seed), hash(xi + 1, yi, seed), u),
            lerp(hash(xi, yi + 1, seed), hash(xi + 1, yi + 1, seed), u),
            v,
        )
    }

    fun fbm(x: Float, y: Float, seed: Int = 0): Float =
        value(x, y, seed) * 0.55f + value(x * 2.1f, y * 2.1f, seed + 1) * 0.3f + value(x * 4.3f, y * 4.3f, seed + 2) * 0.15f

    private fun ease(t: Float) = t * t * (3 - 2 * t)
}

internal fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

internal fun smooth(from: Float, to: Float, value: Float): Float {
    val t = ((value - from) / (to - from)).coerceIn(0f, 1f)
    return t * t * (3 - 2 * t)
}

/** Piecewise linear curve through (x, y) pairs. */
internal class Curve(private vararg val points: Pair<Int, Int>) {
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
