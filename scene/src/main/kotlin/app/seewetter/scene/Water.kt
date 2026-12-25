package app.seewetter.scene

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin

/** What the ice looks like at a place, whatever the weather. */
internal object Ice {
    /** It grows from the shores towards the middle; the lake is closed where the ice outgrows this. */
    fun open(x: Int, y: Int, edge: Float = Noise.fbm(x / 21f, y / 6f, 140)): Float {
        val across = sin(((y - SHORE) / 72f).coerceIn(0f, 1f) * PI.toFloat())
        val along = sin((x / SCENE_WIDTH.toFloat()).coerceIn(0f, 1f) * PI.toFloat())
        return across * (0.45f + 0.4f * along) + (edge - 0.5f) * 0.45f
    }

    fun vein(x: Int, y: Int) = abs(Noise.fbm(x / 34f + 3f, y / 11f, 141) - 0.5f)
    fun fork(x: Int, y: Int) = abs(Noise.fbm(x / 19f, y / 7f + 5f, 142) - 0.5f)
    fun drift(x: Int, y: Int) = Noise.fbm(x / 38f, y / 6.5f, 143)

    /** The same for a whole row. */
    class Row(private val y: Int) {
        private val edges = Noise.Bands(y / 6f, 140)
        private val veins = Noise.Bands(y / 11f, 141)
        private val forks = Noise.Bands(y / 7f + 5f, 142)
        private val drifts = Noise.Bands(y / 6.5f, 143)

        fun open(x: Int) = open(x, y, edges[x / 21f])
        fun vein(x: Int) = abs(veins[x / 34f + 3f] - 0.5f)
        fun fork(x: Int) = abs(forks[x / 19f] - 0.5f)
        fun drift(x: Int) = drifts[x / 38f]
    }
}

/** What a live lake keeps from picture to picture so that nothing has to be worked out twice. */
internal class Memory(private val view: View) {
    val terrain by lazy(LazyThreadSafetyMode.PUBLICATION) { Terrain(view) }
    val row by lazy(LazyThreadSafetyMode.NONE) { FloatArray(view.width) }
    val other by lazy(LazyThreadSafetyMode.NONE) { FloatArray(view.width) }
    val water by lazy(LazyThreadSafetyMode.NONE) { Water(view) }
    val cover by lazy(LazyThreadSafetyMode.NONE) { Stream(view.top, SHORE, view.width, 7, true, { 46f }) { it / 13.0 } }
    val mist by lazy(LazyThreadSafetyMode.NONE) { Stream(Landscape.MIST_TOP, Landscape.MIST_END, view.width, 110, true, { 58f }) { it / 9.0 } }

    val calm by lazy(LazyThreadSafetyMode.NONE) { Calm(view) }

    /** Places of the stars, the first one in the lowest place of the list. */
    val stars by lazy(LazyThreadSafetyMode.NONE) {
        IntArray(600) { i -> (Noise.hash(i, 1, 40) * view.width).toInt() + (Noise.hash(i, 2, 40).pow(1.25f) * (112 - view.top)).toInt() * view.width }
    }

    private val dust by lazy(LazyThreadSafetyMode.NONE) { FloatArray(view.width * (SHORE - view.top + 1)) }
    private val dusty by lazy(LazyThreadSafetyMode.NONE) { BooleanArray(SHORE - view.top + 1) }

    /** The Milky Way for every pixel of the sky, known at least in row [y]. */
    fun milkyWay(y: Int): FloatArray {
        val row = y - view.top
        if (!dusty[row]) {
            dusty[row] = true
            val bands = Noise.Bands(y / 9f, 45)
            for (i in 0 until view.width) {
                val x = view.left + i
                val across = (y - 98f + x * 0.4f) / 1.08f
                val dark = -(across * across) / 260f
                dust[row * view.width + i] = if (dark < -12f) 0f else kotlin.math.exp(dark) * (smooth(0.3f, 0.8f, bands[x / 13f + 9f]) * 0.75f + (Noise.hash(x, y, 46) - 0.5f) * 0.5f)
            }
        }
        return dust
    }

    companion object {
        /** Mist hides in steps too small to be seen. */
        const val VEIL = 1 / 255f
    }
}

/**
 * The live lake, row by row: the picture above it, swayed by the waves, with wind lanes and glitter, and ice where it is
 * closed. It is the lake of [Landscape] with everything read from tables and drifting rows instead of worked out anew,
 * and with every threshold softened that would make it jump while the light changes.
 */
internal class Water(private val view: View) {
    private val width = view.width
    private val sways = stream(100, false, ::swayScale) { it * 0.8 }
    private val lanes = stream(101, true, ::laneScale) { it / 5.5 }
    private val fines = stream(102, false, ::fineScale) { it * 1.1 }
    private val caps by lazy(LazyThreadSafetyMode.NONE) { stream(105, false, { CAP }) { it * 0.9 } }
    private val sway = FloatArray(width)
    private val lane = FloatArray(width)
    private val fine = FloatArray(width)
    private val still = FloatArray(width)

    private fun stream(seed: Int, rich: Boolean, scale: (Int) -> Float, across: (Int) -> Double) = Stream(SHORE + 1, Landscape.LAKE_END, width, seed, rich, scale, across)

    private fun swayScale(y: Int) = 7f + (y - SHORE) * 0.15f
    private fun laneScale(y: Int) = 26f + (y - SHORE) * 0.5f
    private fun fineScale(y: Int) = 5f + (y - SHORE) * 0.12f

    private class Sheet(size: Int, rows: Int) {
        val open = FloatArray(size)
        val drift = FloatArray(size)
        val cracks = FloatArray(size)
        val known = BooleanArray(rows)

        /** From this much ice on a row is closed as a whole. */
        val closed = FloatArray(rows)
    }

    private val sheet by lazy(LazyThreadSafetyMode.NONE) { Sheet(width * ROWS, ROWS) }

    /** Works out what the ice in row [y] looks like, unless that is known already. */
    fun freeze(y: Int): Unit = sheet.run {
        val row = y - SHORE - 1
        if (known[row]) return
        known[row] = true
        val d = (y - SHORE).toFloat()
        val ice = Ice.Row(y)
        var most = 0f
        for (i in 0 until width) {
            val x = view.left + i
            val at = row * width + i
            open[at] = ice.open(x)
            most = maxOf(most, open[at])
            drift[at] = ice.drift(x)
            val vein = ice.vein(x)
            cracks[at] = (if (vein < 0.006f + d * 0.00006f) 0.8f else if (vein < 0.016f) -0.35f else 0f) - if (d > 12f && ice.fork(x) < 0.006f) 0.7f else 0f
        }
        closed[row] = most
    }

    /** The sun or the moon, and how much light it throws on the lake. */
    internal class Source(val x: Float, val radius: Float, val power: Float, val onIce: Float)

    /** What holds for all of the lake while light and weather stay the same. */
    class Surface internal constructor(state: SceneState, light: Light, discs: List<Disc>) {
        internal val breeze = state.breeze
        internal val rough = lerp(0.6f, 1.45f, smooth(0f, 0.9f, state.breeze))
        internal val open = lerp(light.skyTop, light.skyLow, 0.55f)
        internal val lanes = 2.1f * lerp(0.8f, 1.15f, state.breeze)
        internal val wisp = light.wisp * 0.4f
        internal val brightest = lerp(1.9f, 2.6f, smooth(0.7f, 0.9f, light.skyTop))
        internal val ice = if (state.ice > 0.02f) state.ice * 1.1f else 0f
        internal val sheet = lerp(minOf(light.skyLow, 1.6f), 2.05f, state.daylight)
        internal val white = state.snowCover
        private val day = state.daylight
        internal val drifts = dim(2.95f)
        internal val edge = dim(3f)

        private fun dim(tone: Float) = lerp(tone * 0.6f, tone, day)

        internal val sources: Array<Source> = discs.mapNotNull { d ->
            // A thin moon or a sun half below the ridge throws less light.
            val power = if (d.moon) d.visible * (1f - day) * (0.25f + 0.75f * state.moonlit) * (1f - smooth(98f, 116f, d.y)) else d.visible * (1f - smooth(108f, 147f, d.y) * 0.6f) * (1f - smooth(120f, 146f, d.y))
            val onIce = d.visible * (if (d.moon) state.moonlit * (1f - day) else 0.8f) * (1f - smooth(112f, SHORE.toFloat(), d.y))
            if (power <= 0.03f && onIce <= 0f) null else Source(d.x, d.radius, power, onIce)
        }.toTypedArray()
    }

    fun under(state: SceneState, light: Light, discs: List<Disc>) = Surface(state, light, discs)

    /**
     * Fills [out] with the tones of row [y] at the moment [wave]. [above] is the finished picture of everything that is
     * mirrored. Only the pixels from [from] until [until] matter, counted from the left.
     */
    fun row(y: Int, on: Surface, above: ToneMap, wave: Double, out: FloatArray, from: Int = 0, until: Int = width) {
        val d = (y - SHORE).toFloat()
        val highest = maxOf(above.top, 6)
        val my = (SHORE + 1 - d * (1f + d * 0.009f)).toInt().coerceIn(highest, SHORE)
        val row = y - SHORE - 1
        if (on.ice > 0f) freeze(y)
        if (on.ice <= 0f || on.ice < sheet.closed[row]) {
            waves(y, d, on, above.tones, above.index(view.left, my), wave, out, from, until)
            for (s in on.sources) glitter(y, d, s, wave, out, from, until)
        }
        if (on.ice > 0f) ice(row, d, on, above, my, highest, out, from, until)
    }

    private fun waves(y: Int, d: Float, on: Surface, tones: FloatArray, mirrored: Int, wave: Double, out: FloatArray, from: Int, until: Int) {
        val left = view.left
        val sway = sway; val lane = lane; val fine = fine; val still = still
        sways.read(y, left + wave * 0.12 * swayScale(y), sway, from, until)
        lanes.read(y, left + wave * 0.02 * laneScale(y), lane, from, until)
        fines.read(y, left + wave * 0.18 * fineScale(y), fine, from, until)
        val swing = (1.5f + d * 0.16f) * on.rough
        val last = width - 1
        // Rounded towards the middle of the picture, as everywhere in it.
        val middle = left - swing * 0.5f
        // Said once here, the compiler need not check it for every pixel and works on eight of them at a time.
        if (from < 0 || until > width || until > out.size || until > still.size || until > sway.size || until > lane.size || until > fine.size) throw IndexOutOfBoundsException()
        for (i in from until until) {
            val at = (i + middle + sway[i] * swing).toInt() - left
            still[i] = tones[mirrored + if (at < 0) 0 else if (at > last) last else at]
        }
        val far = smooth(4f, 70f, d) * 0.62f
        val laneful = on.lanes * smooth(3f, 30f, d)
        val fineful = 0.65f * on.rough
        val keep = 1f - far
        val less = smooth(26f, 66f, d) * 0.85f + on.wisp + (laneful + fineful) * 0.5f - on.open * far
        val brightest = on.brightest
        for (i in from until until) out[i] = Math.max(Math.min(still[i] * keep + lane[i] * laneful + fine[i] * fineful - less, brightest), 0.12f)
        // White caps.
        if (on.breeze > 0.5f) {
            caps.read(y, left + wave * 0.3 * CAP, sway, from, until)
            val high = 1.18f - on.breeze * 0.3f
            for (i in from until until) if (sway[i] > high) out[i] += 0.9f
        }
    }

    /** Sun and moon break into bands of light that run towards us. */
    private fun glitter(y: Int, d: Float, source: Source, wave: Double, out: FloatArray, from: Int, until: Int) {
        val power = source.power
        if (power <= 0.03f) return
        val half = (source.radius * 0.3f + d * 0.31f) * lerp(0.75f, 1.15f, Noise.value(y * 0.7, wave * 0.3, 103))
        val middle = source.x + (Noise.value(y * 0.45, wave * 0.25, 104) - 0.5f) * 5f - view.left
        val turned = d * (1.75f - d * 0.0075f) + (wave % (2 * PI)).toFloat()
        // The last of the light goes out little by little.
        val least = -0.55f + (1f - power) * 1.5f + (1f - smooth(0.03f, 0.35f, power)) * 1.2f
        for (i in maxOf(ceil(middle - half * 1.25f).toInt(), from)..minOf(floor(middle + half * 1.25f).toInt(), until - 1)) {
            val off = (i - middle) / half
            val limit = least + off * off * 1.25f
            if (limit > 1.3f) continue
            val band = Tables.sin(turned + Tables.sin((view.left + i) * 0.28f + y * 0.35f) * 0.95f)
            if (band > limit) out[i] = 3f else if (band > limit - 0.3f && out[i] < 1.9f) out[i] = 1.9f
        }
    }

    private fun ice(row: Int, d: Float, on: Surface, above: ToneMap, my: Int, highest: Int, out: FloatArray, from: Int, until: Int) {
        val sheet = sheet
        val base = row * width
        val left = view.left
        val right = view.right
        val dull = 0.45f + 0.2f * smooth(0f, 50f, d)
        val tones = above.tones
        val r0 = above.index(left, (my - 4).coerceIn(highest, SHORE)); val r1 = above.index(left, (my - 2).coerceIn(highest, SHORE)); val r2 = above.index(left, my)
        val r3 = above.index(left, (my + 2).coerceIn(highest, SHORE)); val r4 = above.index(left, (my + 4).coerceIn(highest, SHORE))
        val last = right - left
        val bare = 0.62f - on.white * 0.3f
        val covered = 0.7f - on.white * 0.24f
        val laid = 0.92f * smooth(0f, 0.1f, on.white)
        for (i in from until until) {
            val closed = on.ice - sheet.open[base + i]
            if (closed < 0f) { if (closed > -0.035f && out[i] > 0.4f) out[i] = 0.4f; continue }
            if (closed < 0.03f) { out[i] = on.edge; continue }
            val mirror = (tones[r0 + maxOf(i - 2, 0)] + tones[r1 + maxOf(i - 1, 0)] + tones[r2 + i] + tones[r3 + minOf(i + 1, last)] + tones[r4 + minOf(i + 2, last)]) / 5f
            var t = lerp(mirror, on.sheet, dull)
            for (s in on.sources) {
                val off = (left + i - s.x) / (s.radius * 0.8f + d * 0.4f)
                val gleam = 1f - off * off
                if (gleam > 0f) t += gleam * 0.95f * s.onIce
            }
            t += sheet.cracks[base + i]
            // Wind lays the snow in long flat drifts.
            if (laid > 0f) t = lerp(t, on.drifts, smooth(bare, covered, sheet.drift[base + i]) * laid)
            out[i] = t.coerceIn(0.3f, 3f)
        }
    }

    private companion object {
        const val CAP = 5f
        const val ROWS = Landscape.LAKE_END - SHORE
    }
}
