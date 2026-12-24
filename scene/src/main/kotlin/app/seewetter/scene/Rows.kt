package app.seewetter.scene

import kotlin.math.ceil

/**
 * How tall everything in the strip is, from the tops of the bars down to the amounts of rain. All of it stands on
 * fixed rows of the scene, so that it cannot slip against each other. Tall bars and a wide gap need more ground than a
 * small widget has: the strip then moves up the meadow a little, and the wishes shrink row by row to smaller ones.
 */
internal class Rows private constructor(look: Look, suns: Boolean, fall: Fall?, stretch: Int, lift: Int, signs: Boolean, gap: Float, val longest: Int, val numbered: Boolean, foot: Float = FOOT) {
    /** What the rain has to show: a number at every bar if there is room, and whether it is ever heavy. */
    class Fall(val hourly: Boolean, val heavy: Boolean)

    /** First row below the feet of the bars. */
    val base = FEET + stretch - lift

    /** Below signs on the meadow the bars are only as tall as they can be without pushing them into the lake. */
    val tallest = wished(look, stretch).let { wish ->
        if (signs) minOf(wish, (base - above(look) - LAWN).toInt())
        // The three sizes can still be told apart.
        else if (lift > LIFT) minOf(wish, (base - above(look) - BANK).toInt() - when (look.barSize) { BarSize.SMALL -> 5; BarSize.MEDIUM -> 3; BarSize.LARGE -> 0 })
        else wish
    }
    val shortest = when (look.barSize) { BarSize.SMALL -> 5; BarSize.MEDIUM -> 13; BarSize.LARGE -> 14 + stretch / 4 }

    /** Upper edge of the half suns. */
    val suns = base + 3

    /** Baseline of the hours. */
    val hours = base + if (suns) 17f else 11.5f

    /** Middle of the marker beside the bars. In the bars of a day it keeps clear of their feet. */
    val marker = MARKER - lift + if (look.ahead > 0) stretch / 2f else 0f

    /** Upper edge of the bands of rain. */
    val rain = ceil(hours + gap).toInt()
    private val full = look.rainInfo == RainInfo.FULL

    /** How thick a band is: a line from which the rain hangs, a bar of its own, or one with numbers in it. */
    val band = when (look.rainInfo) { RainInfo.LINE -> 1; RainInfo.FULL -> if (look.rainTone == RainTone.SOFT) 1 else 2; else -> if (fall?.hourly == true) ceil(written(look) * CAPITAL).toInt() + 4 else 4 }

    /** First row that the strip does not need any more. */
    val end = if (fall == null) ceil(hours + foot).toInt() else rain + band + when {
        !full -> if (fall.hourly) 0 else AIR + label(amount(look))
        // Drizzle hangs half as long as a cloudburst may; the rest of the ground stays with the picture.
        else -> (if (fall.heavy) longest else longest / 2 + 1) + (if (numbered) NUMBER else 0) + AIR + label(amount(look))
    } + MARGIN

    companion object {
        private const val FEET = 266
        private const val MARKER = 249

        /** Rows that the tallest bars reach further down than all others. */
        private const val STRETCH = 8

        /** Rows by which the strip may move up the meadow before it would stand in the lake. */
        private const val LIFT = 6

        /** Highest row for bars and numbers when signs stand above them, clear of the shore. */
        private const val LAWN = 222f

        /** Highest row for bars and numbers without signs above them: where the meadow begins. For telling rain they get shorter to stand [HIGH]. */
        private const val BANK = 213f
        private const val HIGH = 12

        private fun wished(look: Look, stretch: Int) = when (look.barSize) { BarSize.SMALL -> 28; BarSize.MEDIUM -> 36; BarSize.LARGE -> 38 + stretch }

        /** Rows for the number, or in the bars of a day the time, on top of the tallest bar. */
        fun above(look: Look) = maxOf(if (look.numbers) 2.6f + look.numberSize.size * 0.82f else 0f, if (look.ahead == 0) 2f + Row.TIME * 0.76f else 0f)

        /** Height of figures in relation to the size of the letters. */
        const val CAPITAL = 0.72f

        /** Size of the amounts of rain. */
        fun amount(look: Look) = 9f * look.amountSize.factor

        /** Rows between rain and amount, below the last amount, and for a number at a bar. */
        const val AIR = 3
        private const val MARGIN = 7
        const val NUMBER = 9

        /**
         * Rows below the hours when nothing else stands there: as much as at the sides of the bars, and some more in tall
         * widgets, so that the strip stands in the middle of the dark ground. At the least it is [BARE].
         */
        private const val FOOT = 12f
        private const val MORE = 6f
        private const val BARE = 5f

        /** How long the rain hangs down in square widgets and in tall ones; below [TELLING] one could hardly tell light from heavy. */
        private const val SHORT = 6
        private const val TELLING = 13
        private const val LONG = 26

        /**
         * So many rows of the sky may be missing for the sake of the strip: a few for longer rain, some more if there
         * is no room for it otherwise.
         */
        private const val SPARE = 22
        private const val UTMOST = 29

        /** Numbers at single bars grow only a little with the amounts: their place is as wide as an hour. */
        fun beside(look: Look) = (amount(look) * 0.7f).coerceIn(6.4f, 7.8f)
        fun written(look: Look) = (amount(look) * 0.8f).coerceIn(6.8f, 8.8f)

        /** Whether the drop before an amount is a large one. */
        fun large(size: Float) = size > 9.5f

        /** Rows for an amount and its drop. */
        fun label(size: Float) = maxOf(Math.round(size * CAPITAL), if (large(size)) 8 else 6)

        private fun of(card: Card, fall: Fall?, signs: Boolean, height: Int, room: Int, spare: Int): Rows {
            val look = card.scene.preferences.look
            val suns = look.sunMarks && card.scene.sunChanges
            val stretches = if (look.barSize == BarSize.LARGE) (STRETCH downTo 0).toList() else listOf(0)
            val gaps = if (fall == null) listOf(0f) else when (look.rainGap) { RainGap.NARROW -> 6.5f; RainGap.NORMAL -> 11f; RainGap.WIDE -> 16f }.let { wide -> generateSequence(wide) { it - 1f }.takeWhile { it > 6.5f }.toList() + 6.5f }
            // The meadow gives way first, then the bars, then the air above the rain.
            val down = if (signs) maxOf(ceil(wished(look, stretches.first()) + above(look) + LAWN - FEET - stretches.first()).toInt(), 0) else 0
            val ways = (-down..LIFT).map { Triple(stretches.first(), it, gaps.first()) } + stretches.map { Triple(it, LIFT, gaps.first()) } + gaps.map { Triple(0, LIFT, it) }
            fun fits(way: Triple<Int, Int, Float>, longest: Int) = Rows(look, suns, fall, way.first, way.second, signs, way.third, longest, false, BARE).end <= room
            val higher = if (signs) emptyList() else gaps.filter { it >= minOf(gaps.first(), 8f) }.flatMap { gap -> (LIFT + 1..HIGH).map { Triple(0, it, gap) } }
            // Rain that tells something is worth more than air above it, up to a point.
            val told = if (fall != null && look.rainInfo == RainInfo.FULL) listOf(TELLING, (TELLING + SHORT) / 2, SHORT) else listOf(SHORT)
            val (least, way) = told.firstNotNullOfOrNull { longest -> (if (longest == TELLING) ways + higher else ways).firstOrNull { (longest == SHORT || it.third >= minOf(gaps.first(), 8f)) && fits(it, longest) }?.let { longest to it } } ?: (SHORT to ways.last())
            val (stretch, lift, gap) = way
            fun with(longest: Int, numbered: Boolean, foot: Float = FOOT) = Rows(look, suns, fall, stretch, lift, signs, gap, longest, numbered, foot)
            // The air below the hours is the first to go where there is little room.
            if (fall == null) return generateSequence(FOOT + Math.round(((height - SCENE_HEIGHT) / 4f).coerceIn(0f, MORE))) { it - 1f }.takeWhile { it > BARE }.map { with(SHORT, false, it) }.firstOrNull { it.end <= spare } ?: with(SHORT, false, BARE)
            if (look.rainInfo != RainInfo.FULL) return with(SHORT, false)
            val numbered = fall.hourly && with(least + 3, true).end <= spare
            return (LONG downTo least).map { with(it, numbered) }.let { all -> all.firstOrNull { it.end <= spare } ?: all.last() }
        }

        /** What fits into the rows of [view]. */
        fun fitting(card: Card, view: View, fall: Fall?, signs: Boolean) = of(card, fall, signs, view.height, view.bottom + 1, view.bottom + 1)

        /** What a widget of [height] rows should make room for. */
        fun wanted(card: Card, height: Int, fall: Fall?, signs: Boolean) = of(card, fall, signs, height, height + UTMOST, height + SPARE)
    }
}
