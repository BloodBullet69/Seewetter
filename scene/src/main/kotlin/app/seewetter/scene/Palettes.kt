package app.seewetter.scene

import kotlin.math.cbrt
import kotlin.math.pow

/** Four colours per scene, from dark ground to brightest light. On request amounts of rain are written in white. */
data class Palette(val name: String, val dark: Int, val mid: Int, val light: Int, val glow: Int) {
    operator fun get(level: Int): Int = when (level) {
        0 -> dark
        1 -> mid
        2 -> light
        Levels.WHITE.toInt() -> WHITE
        else -> glow
    }

    /** The same palette with a darker or lighter ground. */
    fun deeper(by: Float) = if (by == 0f) this else copy(dark = Oklab.darker(dark, by))

    /** Glides between two palettes in a perceptual space, so that the steps in between stay clean. */
    fun towards(other: Palette, t: Float) = Palette(
        "$name-${other.name}", Oklab.mix(dark, other.dark, t), Oklab.mix(mid, other.mid, t), Oklab.mix(light, other.light, t), Oklab.mix(glow, other.glow, t),
    )

    private companion object {
        const val WHITE = -1
    }
}

private object Oklab {
    fun darker(argb: Int, by: Float): Int {
        val c = from(argb)
        val keep = ((c[0] - by) / c[0]).coerceIn(0.85f, 1f)
        return to(floatArrayOf(maxOf(c[0] - by, 0.12f), c[1] * keep, c[2] * keep))
    }

    fun mix(a: Int, b: Int, t: Float): Int {
        val p = from(a)
        val q = from(b)
        return to(FloatArray(3) { lerp(p[it], q[it], t) })
    }

    private fun linear(c: Int): Float = (c / 255f).let { if (it <= 0.04045f) it / 12.92f else ((it + 0.055f) / 1.055f).pow(2.4f) }

    private fun encoded(v: Float): Int = v.coerceIn(0f, 1f).let { if (it <= 0.0031308f) it * 12.92f else 1.055f * it.pow(1 / 2.4f) - 0.055f }.let { Math.round(it * 255) }

    private fun from(argb: Int): FloatArray {
        val r = linear(argb shr 16 and 255)
        val g = linear(argb shr 8 and 255)
        val b = linear(argb and 255)
        val l = cbrt(0.41222147f * r + 0.53633254f * g + 0.051445995f * b)
        val m = cbrt(0.2119035f * r + 0.6806995f * g + 0.10739696f * b)
        val s = cbrt(0.08830246f * r + 0.28171884f * g + 0.6299787f * b)
        return floatArrayOf(0.21045426f * l + 0.7936178f * m - 0.004072047f * s, 1.9779985f * l - 2.4285922f * m + 0.4505937f * s, 0.025904037f * l + 0.78277177f * m - 0.80867577f * s)
    }

    private fun to(c: FloatArray): Int {
        val l = (c[0] + 0.39633778f * c[1] + 0.21580376f * c[2]).let { it * it * it }
        val m = (c[0] - 0.105561346f * c[1] - 0.06385417f * c[2]).let { it * it * it }
        val s = (c[0] - 0.08948418f * c[1] - 1.2914855f * c[2]).let { it * it * it }
        val r = encoded(4.0767417f * l - 3.3077116f * m + 0.23096994f * s)
        val g = encoded(-1.268438f * l + 2.6097574f * m - 0.34131938f * s)
        val b = encoded(-0.0041960863f * l - 0.7034186f * m + 1.7076147f * s)
        return 0xFF shl 24 or (r shl 16) or (g shl 8) or b
    }
}

private fun palette(name: String, dark: Long, mid: Long, light: Long, glow: Long) =
    Palette(name, (0xFF000000 or dark).toInt(), (0xFF000000 or mid).toInt(), (0xFF000000 or light).toInt(), (0xFF000000 or glow).toInt())

object Palettes {
    val Dawn = palette("Morgenrot", 0x212b42, 0xc55257, 0xf7a27a, 0xfce8c0)
    val Early = palette("Früh", 0x15353d, 0x4d9384, 0xf2c089, 0xffedca)
    val Morning = palette("Vormittag", 0x0b343d, 0x168993, 0x84cfc0, 0xfcf2cf)
    val Noon = palette("Mittag", 0x0b3042, 0x1675a7, 0x75c5ca, 0xfcf2d9)
    val Overcast = palette("Bedeckt", 0x0e2d3b, 0x34647b, 0x8aafb2, 0xf2ecd6)
    val Rain = palette("Regen", 0x11202a, 0x34575c, 0x84a29d, 0xe8e3c5)
    val Clearing = palette("Aufklarend", 0x11252a, 0x34615c, 0x98ac84, 0xf2e8bb)
    val Evening = palette("Abend", 0x192b30, 0x2a7a70, 0xedb657, 0xfff2c0)
    val Sunset = palette("Sonnenuntergang", 0x2a1b20, 0xa7342a, 0xf29339, 0xfcde93)
    val Dusk = palette("Dämmerung", 0x111b2f, 0x2f4d70, 0xde7a66, 0xffd9a2)
    val Night = palette("Nacht", 0x071625, 0x1b3961, 0x5c93ac, 0xf7e3b1)

    // Stepping stones: the straight way from teal to red or from red to blue would turn grey.
    val GoldenMorning = palette("Goldmorgen", 0x202a44, 0x9a5c74, 0xf6ab80, 0xfde9c3)
    val MildMorning = palette("Milder Morgen", 0x193141, 0x65799a, 0xf4b888, 0xfeebc7)
    val MildEvening = palette("Milder Abend", 0x1d2836, 0x4c6484, 0xefae54, 0xffeeb4)
    val GoldenEvening = palette("Goldabend", 0x261f30, 0x8c4a66, 0xf1a146, 0xffe7a4)
    val Afterglow = palette("Abendglut", 0x1f1a2a, 0x7f3350, 0xec8450, 0xffdb98)

    // Not in the reference: chosen to sit beside it.
    val Fog = palette("Nebel", 0x1e2c35, 0x577179, 0xa9baba, 0xf1ead6)
    val Snow = palette("Schnee", 0x182a3f, 0x486f92, 0xb4cfdc, 0xfbf7ec)
    val RainNight = palette("Regennacht", 0x0a1320, 0x2b4459, 0x6f93a3, 0xf3e3ba)
    val SnowNight = palette("Schneenacht", 0x0c1626, 0x2c4464, 0x7d9bb8, 0xf4ecd4)
}
