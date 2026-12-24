package app.seewetter.scene

const val SCENE_WIDTH = 276
const val SCENE_HEIGHT = 284

/**
 * The part of the world that is shown, in scene pixels, and how the writing is arranged in it. The composition is made
 * for 276 by 284. Larger widgets show more sky, forest and shore, smaller ones a detail; a scene pixel always stays a
 * whole square on the screen and never gets too small to read by.
 */
class View(val left: Int, val top: Int, val width: Int, val height: Int, private val wantsBars: Boolean = true) {
    val right: Int get() = left + width - 1
    val bottom: Int get() = top + height - 1

    /** Flat widgets show landscape and temperature only. */
    val flat: Boolean = height < 250
    val bars: Boolean = wantsBars && !flat && width >= NARROWEST

    /** In narrow widgets the temperature is half as tall and stands below place and condition. */
    val narrow: Boolean = width < 190

    val margin: Int = if (narrow) 8 else ((width - 236) / 2).coerceIn(10, 20)

    /** Left edge of place and condition. */
    val textLeft: Int = left + margin

    /** Lower end of the lines of text, below which the sky need not stay calm. */
    val textBottom: Int = top + if (narrow) 32 else 56

    /** Distance from one hour to the next. */
    val pitch: Int = ((width - 26) / 23).coerceIn(6, 16)

    operator fun contains(at: Pair<Int, Int>) = at.first in left..right && at.second in top..bottom

    companion object {
        val Whole = View(0, 0, SCENE_WIDTH, SCENE_HEIGHT)

        /** The whole composition; without bars there is more sky instead of empty meadow. */
        fun whole(look: Look) = if (look.bars) Whole else View(0, -34, SCENE_WIDTH, SCENE_HEIGHT, false)

        /** Fewer columns have no room for the strip. */
        private const val NARROWEST = 160

        /** More scene pixels than this would only cost memory. */
        private const val LARGEST = 260_000

        /**
         * Screen pixels per scene pixel: as many as the whole composition allows, but at least [dot], below which the
         * lines of text would become hard to read.
         */
        fun scale(widthPx: Int, heightPx: Int, dot: Int): Int {
            var scale = maxOf(minOf(widthPx / 250, heightPx / 262), minOf(dot, widthPx / 100, heightPx / 80), 1)
            while ((widthPx / scale + 1) * (heightPx / scale + 1) > LARGEST) scale++
            return scale
        }

        fun fitting(widthPx: Int, heightPx: Int, dot: Int, bars: Boolean = true, deeper: (Int, Int) -> Int = { _, _ -> 0 }): View {
            val scale = scale(widthPx, heightPx, dot)
            val width = (widthPx + scale - 1) / scale
            val height = (heightPx + scale - 1) / scale
            return of(width, height, bars, deeper(width, height))
        }

        /** The part of the world that a widget of this size in scene pixels shows, with [deeper] more rows of ground. */
        internal fun of(width: Int, height: Int, bars: Boolean, deeper: Int): View {
            val spare = height - SCENE_HEIGHT
            // The strip needs its rows of ground, whatever becomes of the sky. More than a little spare ground would only be dark.
            val ground = SCENE_HEIGHT - 2 + deeper - height
            val strip = bars && width >= NARROWEST
            val top = when {
                strip && spare > 0 -> maxOf(-spare + minOf(spare * 3 / 10, 10), ground)
                strip && height >= 250 -> maxOf(-(spare * 3 / 4), ground)
                // Without bars: the flatter the widget, the lower the shore, so that the writing keeps its piece of sky.
                else -> SHORE - Math.round(height * lerp(0.79f, 0.62f, ((height - 147) / 80f).coerceIn(0f, 1f)))
            }
            // A detail looks at mountain and house, the whole picture at its middle.
            val middle = if (width >= 230) SCENE_WIDTH / 2 else 138 + (230 - width) / 9
            return View(Math.floorDiv(2 * middle - width, 2), top, width, height, bars)
        }
    }
}

/** Finished levels 0..3 per pixel, addressed in scene pixels; [CLEAR] lets the picture below shine through, [WHITE] is no colour of the scene. */
class Levels(val view: View, val data: ByteArray = ByteArray(view.width * view.height)) {
    operator fun get(x: Int, y: Int): Byte = data[(y - view.top) * view.width + x - view.left]

    fun put(x: Int, y: Int, level: Int) {
        if (x in view.left..view.right && y in view.top..view.bottom) data[(y - view.top) * view.width + x - view.left] = level.toByte()
    }

    companion object {
        const val CLEAR: Byte = 4
        const val WHITE: Byte = 5
    }
}

object Raster {
    /** Two pictures of the same size, given as colours: from one to the other in the raster in which all of them are drawn. */
    fun dissolve(from: IntArray, to: IntArray, width: Int, part: Float): IntArray = IntArray(to.size) { i -> if (ToneMap.threshold(i % width, i / width) < part) to[i] else from[i] }
}

/** Brightness per pixel, painted back to front; turned into four levels only at the very end. */
internal class ToneMap(val view: View = View.Whole) {
    val tones = FloatArray(view.width * view.height)
    val left = view.left
    val right = view.right
    val top = view.top
    val bottom = view.bottom

    fun index(x: Int, y: Int) = (y - top) * view.width + x - left

    operator fun get(x: Int, y: Int): Float = tones[index(x.coerceIn(left, right), y.coerceIn(top, bottom))]

    operator fun set(x: Int, y: Int, tone: Float) {
        if (x in left..right && y in top..bottom) tones[index(x, y)] = tone
    }

    fun rect(left: Int, top: Int, right: Int, bottom: Int, tone: Float) {
        for (y in top..bottom) for (x in left..right) set(x, y, tone)
    }

    inline fun paint(from: Int = left, top: Int = this.top, to: Int = right, bottom: Int = this.bottom, tone: (Int, Int, Float) -> Float) {
        for (y in maxOf(top, this.top)..minOf(bottom, this.bottom)) for (x in maxOf(from, left)..minOf(to, right)) {
            val i = index(x, y)
            tones[i] = tone(x, y, tones[i])
        }
    }

    fun line(x0: Int, y0: Int, x1: Int, y1: Int, tone: Float) {
        val steps = maxOf(kotlin.math.abs(x1 - x0), kotlin.math.abs(y1 - y0), 1)
        for (i in 0..steps) set(Math.round(lerp(x0.toFloat(), x1.toFloat(), i / steps.toFloat())), Math.round(lerp(y0.toFloat(), y1.toFloat(), i / steps.toFloat())), tone)
    }

    /** Pixels nobody painted on an empty map (NaN) become clear. */
    fun levels(): Levels = Levels(view, ByteArray(tones.size) { i ->
        val tone = tones[i]
        if (tone.isNaN()) Levels.CLEAR else (tone + threshold(left + i % view.width, top + i / view.width)).toInt().coerceIn(0, 3).toByte()
    })

    companion object {
        private val BAYER = intArrayOf(0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5)

        fun threshold(x: Int, y: Int): Float = (BAYER[(y and 3) * 4 + (x and 3)] + 0.5f) / 16f

        fun empty(view: View) = ToneMap(view).also { it.tones.fill(Float.NaN) }
    }
}
