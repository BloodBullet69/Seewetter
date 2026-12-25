package app.seewetter.scene

import kotlin.math.pow

/**
 * What mountain, hill and forest look like whatever the light: their outline and grain. All of it is noise that costs
 * much to work out and never changes, so whoever paints more than one picture of a [view] keeps it.
 */
internal class Terrain(private val view: View) {
    /** Values for the pixels of a rectangle, as far as it lies in the view. */
    inner class Patch(from: Int, val top: Int, to: Int, val bottom: Int) {
        val left = maxOf(from, view.left)
        val right = minOf(to, view.right)
        val width = maxOf(right - left + 1, 0)
        val size = width * (bottom - top + 1)

        fun index(x: Int, y: Int) = (y - top) * width + x - left

        inline fun columns(value: (Int) -> Float) = FloatArray(width) { value(left + it) }

        inline fun each(use: (Int, Int, Int) -> Unit) {
            for (y in top..bottom) for (x in left..right) use(index(x, y), x, y)
        }
    }

    /** The mountain above its foot: which plane a pixel belongs to, its grain, and grooves that run down from the summit. */
    inner class Mountain {
        val patch = Patch(26, 50, 178, SHORE)
        val crest = patch.columns(::ridge)
        val plane = ByteArray(patch.size)
        val grain = FloatArray(patch.size)
        val groove = FloatArray(patch.size)

        /** How far tongues of snow reach from the crest, and how much further in fresh snow. */
        val tongue = FloatArray(patch.width) { i -> Noise.fbm((patch.left + i) / 3.2f, 3f, 28) * 15f * (1f - smooth(66f, 104f, crest[i])) }
        val drift = FloatArray(patch.size)

        init {
            patch.each { i, x, y ->
                if (y < crest[x - patch.left]) return@each
                val jag = (Noise.fbm(y / 5f, x / 40f, 26) - 0.5f) * 11f
                val leftEdge = Landscape.LEFT_EDGE[y.toFloat()] + jag
                val rightEdge = Landscape.RIGHT_EDGE[y.toFloat()] + (Noise.fbm(y / 6f, x / 40f, 27) - 0.5f) * 10f
                // One big spur splits the face into a sunlit and a shaded half.
                val spur = 98f + (y - 66f) * 0.24f + (Noise.fbm(y / 7f, 1f, 31) - 0.5f) * 12f
                plane[i] = if (x < leftEdge) LEFT else if (x > rightEdge) RIGHT else if (x < spur) FACE_LEFT else FACE_RIGHT
                drift[i] = Noise.fbm(x / 4f, y / 22f, 30)
                grain[i] = (Noise.fbm(x / 6f + y / 11f, y / 7f, 29) - 0.5f)
                groove[i] = (rock(x + 1.5f, y.toFloat()) - rock(x - 1.5f, y.toFloat())) * 7f
            }
        }

        private fun ridge(x: Int): Float {
            val y = Landscape.RIDGE[x.toFloat()]
            val rough = smooth(136f, 76f, y).coerceAtLeast(0.3f)
            return y - (Noise.fbm(x / 5f, 0f, 21) - 0.45f) * 9f * rough - (Noise.hash(x / 2, 0, 22) - 0.5f) * 2.2f * rough
        }

        private fun rock(x: Float, y: Float): Float {
            val down = y - 44f
            val fan = (x - 97f - kotlin.math.sin(down * 0.07f) * 4f) / (down * 0.42f + 5f)
            return Noise.fbm(fan * 3.4f + 20f, down / 24f, 26) * 0.7f + Noise.fbm(fan * 9f + 40f, down / 11f, 28) * 0.3f
        }
    }

    /** Hill, far forest and the bushes at the right: a treetop per column and the grain below it. */
    inner class Woods(val patch: Patch, val crest: FloatArray, seed: Int, across: Float, down: Float, middle: Float, strength: Float) {
        val grain = FloatArray(patch.size).also { all -> patch.each { i, x, y -> if (y >= crest[x - patch.left]) all[i] = (Noise.fbm(x / across, y / down, seed) - middle) * strength } }
    }

    val mountain by lazy(LazyThreadSafetyMode.PUBLICATION) { Mountain() }

    val hill by lazy(LazyThreadSafetyMode.PUBLICATION) {
        val patch = Patch(188, view.land.hill.highest - 3, view.right, SHORE)
        Woods(patch, patch.columns { x -> view.land.hill[x.toFloat()] - Noise.hash(x / 2, 0, 31) * 2.5f }, 32, 6f, 6f, 0.5f, 0.5f)
    }

    val forest by lazy(LazyThreadSafetyMode.PUBLICATION) {
        val patch = Patch(view.left, view.land.treeline.highest - 10, view.right, SHORE)
        Woods(patch, patch.columns { x ->
            val spike = (1f - kotlin.math.abs((x + 400 + Noise.hash(x / 4, 1, 33) * 3) % 4f - 2f) / 2f) * (2f + Noise.hash(x / 4, 2, 33) * 4.5f)
            view.land.treeline[x.toFloat()] - spike - (Noise.value(x / 11f, 0f, 34) - 0.5f) * 5f
        }, 35, 5f, 4f, 0.55f, 0.5f)
    }

    /** Where in the forest leafy trees turn. */
    val leaves by lazy(LazyThreadSafetyMode.PUBLICATION) {
        FloatArray(forest.patch.size).also { all -> forest.patch.each { i, x, y -> if (y >= forest.crest[x - forest.patch.left]) all[i] = smooth(0.5f, 0.62f, Noise.fbm(x / 7f, y / 6f, 36)) } }
    }

    val bushes by lazy(LazyThreadSafetyMode.PUBLICATION) {
        val patch = Patch(218, 124, view.right, SHORE)
        Woods(patch, patch.columns { x -> 131 - (x - 218) * 0.1f - Noise.value(x / 3f, 0f, 90) * 6f }, 91, 3f, 3f, 0.5f, 0.85f)
    }

    /** Where the ground ends in every column, and how high the grass stands on it. */
    inner class Meadow {
        private val columns = view.left..view.right
        val base = columns.map { view.land.ground[it.toFloat()] }.toFloatArray()
        val clump = columns.map { Noise.value(it / 9f, 0f, 120) }.toFloatArray()
        val blade = columns.map { x -> Noise.hash(x, 0, 121).pow(2f) * (7f + clump[x - view.left] * 15f) * Landscape.GRASS[x.toFloat()] / 10f }.toFloatArray()
    }

    val meadow by lazy(LazyThreadSafetyMode.PUBLICATION) { Meadow() }

    companion object {
        const val LEFT: Byte = 1
        const val RIGHT: Byte = 2
        const val FACE_LEFT: Byte = 3
        const val FACE_RIGHT: Byte = 4
    }
}
