package app.seewetter.scene

import kotlin.math.floor

/** The beat to which water, smoke and animals move. In a live lake it is one object whose values run on for weeks. */
internal class Pace(var tick: Int = 0, var flash: Boolean = false) {
    /** The waves on the lake, in radians of the glitter. */
    var wave = 0.0

    /** Rows the smoke has risen. */
    var smoke = 0.0

    /** Columns the wind has carried the snow. */
    var snow = 0.0

    /** Every bolt of lightning takes another way. */
    var bolt = 0
}

/**
 * Where everything that travels has got to in a live lake. The widget works its places out from hour, tick and wind; that
 * is right for one picture, but clouds would leap as soon as the wind changes or the day is over. Here the ways are
 * added up instead, so that every value only ever changes a little. All of it holds for one picture of the distance.
 */
internal class Motion(
    /** Columns that single clouds, the cover of cloud and the mist have travelled. */
    val clouds: Double = 0.0,
    val cover: Double = 0.0,
    val mist: Double = 0.0,
    /** Column from which mountain and trees are lit, and how strongly: between sun and moon the light wanders over. */
    val lightX: Float = 84f,
    val lightPower: Float = 0f,
    /** Left end of the boat. */
    val boat: Float = 112f,
    val yard: Yard = Yard(),
    /** How far sun and moon step back behind writing that somebody has put in their way, 0..1. */
    val paleSun: Float = 0f,
    val paleMoon: Float = 0f,
)

/**
 * How far things at the house have got, from 0 for not there to 1. [Household] decides what there should be, and that is
 * enough for one picture; but where somebody looks on, nothing stands there from one moment to the next. Lamps alone are
 * switched on and off at once, as lamps are.
 */
internal class Yard(val washing: Float = 0f, val snowman: Float = 0f, val pumpkin: Float = 0f, val fir: Float = 0f, val windows: Float = 0f, /** The boat on the jetty instead of in the water. */ val ashore: Float = 0f) {
    /** So far towards the [goal] as one gets in that many [hours]. */
    fun towards(goal: Yard, hours: Float): Yard {
        fun near(from: Float, to: Float, whole: Float) = to.coerceIn(from - hours / whole, from + hours / whole)
        return Yard(
            near(washing, goal.washing, 0.12f), near(snowman, goal.snowman, 1f), near(pumpkin, goal.pumpkin, 1f), near(fir, goal.fir, 5f), near(windows, goal.windows, WINDOWS / Loop.TICKS_PER_HOUR.toFloat()), near(ashore, goal.ashore, 0.4f),
        )
    }

    companion object {
        fun of(home: Household, ashore: Boolean) = Yard(if (home.laundry) 1f else 0f, home.snowman, if (home.pumpkin) 1f else 0f, if (home.tree) 1f else 0f, if (home.openWindows) 1f else 0f, if (ashore) 1f else 0f)

        /** Ticks from the first movement of one window to the last one of the other. */
        const val WINDOWS = 1200
    }
}

/**
 * Rows of noise that drift sideways, as wind lanes, cloud and mist do. A row that has moved by a column is the old row
 * with one new value at its end, so only that one is worked out. Values are kept per whole column of the drifting
 * pattern and read between two of them; they depend on nothing that happened before.
 */
internal class Stream(
    private val top: Int, bottom: Int, private val width: Int, private val seed: Int, private val rich: Boolean,
    /** Columns per cell of the noise in a row, and the place of the row in it. */
    scale: (Int) -> Float, across: (Int) -> Double,
) {
    private val rows = bottom - top + 1
    private val scales = DoubleArray(rows) { scale(top + it).toDouble() }
    private val places = DoubleArray(rows) { across(top + it) }
    private val size = width + 2
    private val values = FloatArray(rows * size)

    /** Column of the pattern with which each row begins. */
    private val begin = IntArray(rows) { NOTHING }

    /**
     * Fills [out] from pixel [from] until [until] with the values 0..1 of row [y]; its pixel 0 stands [shift] columns
     * into the pattern.
     */
    fun read(y: Int, shift: Double, out: FloatArray, from: Int = 0, until: Int = width) {
        val whole = floor(shift)
        val start = whole.toLong().toInt()
        val part = (shift - whole).toFloat()
        val row = y - top
        bring(row, start)
        // Said once here, the compiler need not check it for every pixel and works on eight of them at a time.
        if (from < 0 || until > width || until > out.size) throw IndexOutOfBoundsException()
        val values = values
        val base = row * size
        // The row lies in a ring: up to its end, across it, and on from its beginning.
        val first = Math.floorMod(start, size)
        val seam = size - 1 - first
        val ahead = base + first
        for (i in from until minOf(until, seam)) out[i] = values[ahead + i] + (values[ahead + i + 1] - values[ahead + i]) * part
        if (seam in from until until) out[seam] = values[ahead + seam] + (values[base] - values[ahead + seam]) * part
        val behind = ahead - size
        for (i in maxOf(from, seam + 1) until until) out[i] = values[behind + i] + (values[behind + i + 1] - values[behind + i]) * part
    }

    private fun bring(row: Int, start: Int) {
        val had = begin[row]
        if (had == start) return
        begin[row] = start
        if (had == NOTHING || start - had >= size || had - start >= size) fill(row, start, start + size - 1)
        else if (start > had) fill(row, had + size, start + size - 1)
        else fill(row, start, had - 1)
    }

    private fun fill(row: Int, from: Int, to: Int) {
        val per = scales[row]
        val down = places[row]
        if (to - from > 8) {
            val bands = Noise.Bands(down, seed)
            val plain = Noise.Row(down, seed)
            for (n in from..to) values[row * size + Math.floorMod(n, size)] = if (rich) bands[n / per] else plain.value(n / per)
        } else for (n in from..to) values[row * size + Math.floorMod(n, size)] = if (rich) Noise.fbm(n / per, down, seed) else Noise.value(n / per, down, seed)
    }

    private companion object {
        const val NOTHING = Int.MIN_VALUE
    }
}

/** Curves read from a table. */
internal object Tables {
    private const val TURN = 4096
    private val sine = FloatArray(TURN) { kotlin.math.sin((it + 0.5) * 2 * Math.PI / TURN).toFloat() }
    private const val PER_RADIAN = (TURN / (2 * Math.PI)).toFloat()

    /** For angles that are not far below zero. */
    fun sin(angle: Float): Float = sine[(angle * PER_RADIAN + 8 * TURN).toInt() and TURN - 1]

    fun cos(angle: Float): Float = sin(angle + (Math.PI / 2).toFloat())

    private const val FADE = 1024
    private val fade = FloatArray(FADE + 2) { (it / FADE.toDouble()).let { v -> Math.pow(v, 1.6) }.toFloat() }

    /** The power 1.6 of a value between 0 and 1. */
    fun fade(value: Float): Float {
        val at = value * FADE
        val i = at.toInt()
        return fade[i] + (fade[i + 1] - fade[i]) * (at - i)
    }
}
