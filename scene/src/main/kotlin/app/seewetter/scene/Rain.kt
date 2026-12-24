package app.seewetter.scene

import kotlin.math.abs

/**
 * Shows below the hours when it rains or snows and how much. A band reaches from the first wet hour to the last, like
 * an entry in a calendar, with the amount below its middle. In the full picture the rain hangs down from the band, the
 * longer the heavier; the taller the widget, the larger it gets. With few hours every one of them has its number.
 */
internal class Rain(private val card: Card, private val view: View, private val row: Row) {
    private val look = card.scene.preferences.look
    private val rows = row.rows
    private fun value(bar: Int) = value(card, bar)

    /** From the first wet hour to the last; a single dry hour does not end the rain. */
    val spells: List<IntRange> = spells(card, row.count)

    private fun snowy(spell: IntRange) = snowy(card, spell)

    /** Whether the numbers of a spell are centimetres: like its amount, or like all others when they share one unit. */
    private fun metric(spell: IntRange) = if (full) snowy(spell) else spells.all(::snowy)
    private fun sum(spell: IntRange) = snowy(spell).let { snow -> spell.sumOf { bar -> value(bar).let { if (snow) it.fresh else it.litres }.toDouble() }.toFloat() }

    private fun left(bar: Int) = row.left(bar)
    fun band(spell: IntRange): IntRange = left(spell.first) - 2..left(spell.last) + row.width + 1

    private val top = rows.rain
    private val hourly = hourly(card, row.pitch)
    private val full = look.rainInfo == RainInfo.FULL
    private val soft = look.rainTone == RainTone.SOFT
    private val numbered = rows.numbered && hourly
    private val most by lazy { maxOf(strongest(card, spells), STRONG) }

    /** How far the rain of an hour hangs down: a cloudburst all the way, drizzle just visibly. */
    fun length(bar: Int): Int = if (!full || !wet(card, bar)) 0 else Math.round(2 + (rows.longest - 2) * (amount(card, bar, spells.any { bar in it && snowy(it) }) / most))

    /** An amount of rain and the drop or flake before it, from [left] to [right]. */
    class Label(val shape: List<String>, val left: Float, val right: Float, val top: Int, val text: CardText, val shift: Float)

    private val size = row.amounts
    private val ink = when (look.amountInk) { AmountInk.GLOW -> 3; AmountInk.CALM -> 2; AmountInk.WHITE -> Levels.WHITE.toInt() }

    /** The amount of a spell right below the middle of its band, unless it would run into the edge of the widget. */
    private fun label(spell: IntRange): Label {
        val sign = if (snowy(spell)) Sign.SNOW else Sign.RAIN
        val shape = if (Rows.large(size)) Signs.narrow(sign) else SMALL.getValue(sign)
        val text = total(sum(spell), sign == Sign.SNOW) + " " + Tongue.unit(sign == Sign.SNOW)
        val before = shape[0].length + if (Rows.large(size)) 4 else 3
        val wide = before + card.measure(text, size)
        val middle = band(spell).let { it.first + it.last + 1 - wide } / 2
        val left = middle.coerceIn(view.left + EDGE, maxOf(view.right + 1 - EDGE - wide, view.left + EDGE))
        val tall = maxOf(size * Rows.CAPITAL, shape.size.toFloat())
        val first = top + rows.band + (if (full) spell.maxOf(::length) + (if (numbered) Rows.NUMBER else 0) else 0) + Rows.AIR
        return Label(shape, left, left + wide, Math.round(first + (tall - shape.size) / 2), CardText(text, left + before, first + (tall + size * Rows.CAPITAL) / 2, size, ink), abs(left - middle))
    }

    private val wanted: List<Label> by lazy { if (hourly && !full) emptyList() else spells.map(::label) }

    /** How far the edges of the widget push amounts away from below their bands. */
    val shift: Float get() = wanted.fold(0f) { all, label -> all + label.shift }
    val centred: Boolean get() = wanted.none { it.shift > 0.5f }

    /** Whether every amount stands where it belongs. */
    val complete: Boolean get() = centred && labels.size == wanted.size

    /** The amounts that have room below their own band and nothing else, the heaviest first. */
    val labels: List<Label> by lazy {
        val bands = spells.map(::band)
        val chosen = mutableListOf<Label>()
        for (i in wanted.indices.sortedByDescending { sum(spells[it]) }) {
            val new = wanted[i]
            if (bands.indices.any { it != i && new.right > bands[it].first - 2 && new.left < bands[it].last + 3 }) continue
            if (chosen.none { new.left < it.right + 4 && new.right + 4 > it.left }) chosen += new
        }
        chosen
    }

    /** Where bands and amounts stand, or null when there is nothing to show. */
    fun field(): Areas.Field? {
        if (spells.isEmpty()) return null
        val amounts = texts()
        fun half(text: CardText) = card.measure(text.text, text.size) / 2
        val centred = amounts.filter { it.align == Align.CENTER }
        return Areas.Field(
            (centred.map { it.x - half(it) } + labels.map { it.left } + band(spells.first()).first.toFloat()).min() - 2f, top - 2f,
            (centred.map { it.x + half(it) } + labels.map { it.right } + (band(spells.last()).last + 1f)).max() + 2f, maxOf(top + rows.band + 2f, (amounts.maxOfOrNull { it.baseline } ?: 0f) + 3f),
        )
    }

    fun texts(): List<CardText> = labels.map { it.text } + if (!hourly || full && !numbered) emptyList() else spells.flatMap { spell -> spell.filter { bar -> wet(card, bar) && !(bar < 0 && crowded) }.map { it to metric(spell) } }.map { (bar, snow) ->
        val middle = left(bar) + row.width / 2f
        val number = precise(amount(card, bar, snow), snow)
        if (full) CardText(number, middle, top + rows.band + length(bar) + 7.2f, Rows.beside(look), 2, Align.CENTER) else inBand(number, middle, ink)
    } + unit()

    private fun inBand(text: String, x: Float, level: Int) = Rows.written(look).let { CardText(text, x, top + (rows.band + it * Rows.CAPITAL) / 2, it, level, Align.CENTER) }

    /** Where the number below the next hour begins, if it rains then. */
    private val next: Float by lazy { if (wet(card, 0)) left(0) + row.width / 2f - card.measure(precise(amount(card, 0, spells.all(::snowy)), spells.all(::snowy)), Rows.written(look)) / 2 - 2f else Float.MAX_VALUE }

    /** The word, or a letter where there is no room for it below the bar for now. */
    private val unit: String by lazy { if (spells.all(::snowy) || Tongue.measure == Measure.AMERICAN) Tongue.unit(true) else if (view.left + EDGE + card.measure(Word.LITRES.say(), Rows.written(look)) <= next) Word.LITRES.say() else Word.LITRE.say() }
    private val half get() = card.measure(unit, Rows.written(look)) / 2
    private val behind get() = band(spells.last()).last + 4 + half

    /** It rains already and until the end of the row: then the unit takes the place of what is left of this hour. */
    private val crowded: Boolean get() = !full && hourly && spells.isNotEmpty() && spells.first().first < 0 && behind + half > view.right - 8

    /** Numbers in the band share one unit: it begins the row, or ends it when it rains already. */
    private fun unit(): List<CardText> {
        if (full || !hourly || spells.isEmpty()) return emptyList()
        if (spells.first().first < 0 && !crowded) return listOf(inBand(unit, behind, 2))
        return listOf(inBand(unit, minOf(row.marker, next - half).coerceAtLeast(view.left + EDGE + half), if (crowded) ink else 2))
    }

    fun draw(levels: Levels) {
        for (spell in spells) {
            val band = band(spell)
            for (y in 0 until rows.band) for (x in band) if (full || !((y == 0 || y == rows.band - 1) && (x == band.first || x == band.last))) levels.put(x, top + y, if (soft || hourly && !full) 1 else 2)
            for (bar in spell) hang(levels, left(bar), top + rows.band, row.width, length(bar), value(bar).fresh >= 0.05f, soft)
        }
        for (label in labels) label.shape.forEachIndexed { y, line -> line.forEachIndexed { x, c -> if (c == '#') levels.put(Math.round(label.left) + x, label.top + y, ink) } }
    }

    companion object {
        /** Room for the round corners. */
        private const val EDGE = 7f

        /** Litres or centimetres in an hour that hang down all the way, unless there is more to compare them with. */
        private const val STRONG = 1f

        private val SMALL = mapOf(
            Sign.RAIN to listOf("..#..", "..#..", ".###.", "#####", "#####", ".###."),
            Sign.SNOW to listOf("..#..", "#.#.#", ".###.", "#.#.#", "..#.."),
        )

        /** Bar -1 is the rest of the hour that has begun; it stands below the bar for now. */
        private fun value(card: Card, bar: Int): HourValue = if (bar < 0) card.current!! else card.hours[bar]
        private fun wet(card: Card, bar: Int) = value(card, bar).let { it.litres >= 0.1f || it.fresh >= 0.05f }

        /** Fresh snow counts in centimetres, everything else in litres per square metre, also when rain turns to snow. */
        private fun snowy(card: Card, spell: IntRange) = spell.filter { wet(card, it) }.all { value(card, it).fresh >= 0.05f }
        private fun amount(card: Card, bar: Int, snow: Boolean) = value(card, bar).let { if (snow) it.fresh else it.litres }
        private fun strongest(card: Card, spells: List<IntRange>) = spells.maxOf { spell -> snowy(card, spell).let { snow -> spell.filter { wet(card, it) }.maxOf { amount(card, it, snow) } } }

        private fun spells(card: Card, count: Int): List<IntRange> = if (card.scene.preferences.look.rainInfo == RainInfo.NONE || card.temperature == null) emptyList() else
            ((if (card.first != null && card.current != null) -1 else 0) until count).filter { wet(card, it) }.fold(emptyList()) { all, bar ->
                if (all.lastOrNull()?.let { bar - it.last <= 2 } == true) all.dropLast(1).plusElement(all.last().first..bar) else all.plusElement(bar..bar)
            }

        /** Whether the bars stand far enough apart for a number at each. */
        private fun hourly(card: Card, pitch: Int) = card.first != null && pitch >= 14 && card.scene.preferences.look.rainInfo != RainInfo.LINE

        /** What the strip has to make room for when it shows [count] bars, or null when they are dry. */
        fun fall(card: Card, count: Int, pitch: Int): Rows.Fall? = spells(card, count).takeIf { it.isNotEmpty() }?.let { Rows.Fall(hourly(card, pitch), strongest(card, it) > STRONG / 2) }

        /** The rain of one hour, with a bright rounded end; snow with flakes in it. A [soft] one thins out like a veil. */
        fun hang(levels: Levels, left: Int, top: Int, width: Int, length: Int, snow: Boolean, soft: Boolean = false) {
            for (y in 0 until length) for (dx in 0 until width) {
                if (soft) {
                    val tone = 1f - 0.75f * smooth(length * 0.3f, length.toFloat(), y.toFloat())
                    levels.put(left + dx, top + y, if (snow && Math.floorMod(left + dx + 2 * y, 5) == 0) 2 else (tone + ToneMap.threshold(left + dx, top + y)).toInt().coerceAtMost(1))
                    continue
                }
                val end = y == length - 1
                if (end && length > 2 && width >= 5 && (dx == 0 || dx == width - 1)) continue
                levels.put(left + dx, top + y, if (end || snow && Math.floorMod(left + dx + 2 * y, 5) == 0) 2 else 1)
            }
        }
    }
}
