package app.seewetter.scene

/** What a sign can stand for, the most important first. */
enum class Sign {
    THUNDER, SNOW, RAIN, WIND, UV, SUNRISE, SUNSET;

    companion object {
        val usual = setOf(THUNDER, SNOW, RAIN, WIND)
    }
}

/** Something worth a number today: how much of it, and from or until which clock hour, or at which minute. */
class Note(val sign: Sign, val amount: String?, val from: Int? = null, val until: Int? = null, val at: java.time.LocalTime? = null) {
    fun text(clock: Clock): String = listOfNotNull(amount, at?.let(clock::exact), from?.let { Word.FROM.say(clock.label(it)) } ?: until?.let { Word.UNTIL.say(clock.label(it)) }).joinToString(" ").ifEmpty { Word.NOW.say() }

    fun brief(clock: Clock): String = amount ?: text(clock)
}

/**
 * Small signs with numbers. Their place depends on the widget and on what else is written, never on the hour: where they
 * stand in the sky, sun and moon take a way around them, see [Quiet].
 */
internal object Signs {
    class Placed(val sign: Sign, val text: CardText)

    private const val SIZE = 9.4f

    /** From the left edge of a sign to its text. */
    const val INDENT = 12f

    /** Above this row of the scene the sky is without clouds in tall widgets. */
    private const val FREE_SKY = 50f

    private val shapes = mapOf(
        Sign.RAIN to listOf("...#...", "..###..", "..###..", ".#####.", "#######", "#######", ".#####.", "..###.."),
        Sign.SNOW to listOf("#..#..#", ".#.#.#.", "..#.#..", "###.###", "..#.#..", ".#.#.#.", "#..#..#"),
        Sign.THUNDER to listOf("...##..", "..##...", ".##....", ".#####.", "...##..", "..##...", ".##....", ".#....."),
        Sign.UV to listOf("...#...", ".#...#.", "..###..", "#.###.#", "..###..", ".#...#.", "...#..."),
        // An arrow tells whether the half sun on the horizon comes or goes.
        Sign.SUNRISE to listOf("....#....", "...###...", ".........", "...###...", "..#####..", ".#######.", ".........", "#########"),
        Sign.SUNSET to listOf("...###...", "....#....", ".........", "...###...", "..#####..", ".#######.", ".........", "#########"),
        Sign.WIND to listOf(".....##..", "....#..#.", ".......#.", "#######..", ".........", "########.", ".......#.", ".....##.."),
    )

    private fun notes(card: Card) = card.scene.preferences.look.let { look -> if (look.signs == SignSpot.NONE || card.temperature == null) emptyList() else card.notes.filter { it.sign in look.signKinds } }

    /** How wide the signs are where they stand short in the middle of the sky. */
    fun widest(card: Card): Float = notes(card).maxOfOrNull { INDENT + card.measure(it.brief(card.scene.preferences.look.clock), SIZE * card.scene.preferences.look.signSize.factor) } ?: 0f

    /** [lines] is everything else that is written. */
    fun place(card: Card, view: View, lines: List<CardText>): List<Placed> = aloft(card, view, lines) ?: row(card, view)

    /** Whether the signs find no place in the sky and need a row above the bars. */
    fun grounded(card: Card, view: View): Boolean = view.bars && notes(card).isNotEmpty() && aloft(card, view, card.sky(view)) == null

    /** The signs beside or below the place, or null when there is no room. */
    private fun aloft(card: Card, view: View, lines: List<CardText>): List<Placed>? {
        val look = card.scene.preferences.look
        val notes = notes(card)
        val size = SIZE * look.signSize.factor
        val step = maxOf(size, 8f) + 4.1f
        if (notes.isEmpty() || card.temperature == null) return emptyList()
        val long = notes.map { it.text(look.clock) }
        val brief = notes.map { it.brief(look.clock) }
        fun column(texts: List<String>, x: Float, first: Float, step: Float) = texts.mapIndexed { i, t -> Placed(notes[i].sign, CardText(t, x + INDENT, first + i * step, size, 3)) }
        val sky = lines.filter { it.baseline < SHORE }
        val left = sky.filter { it.align == Align.LEFT }
        // What stands on the right: the digits and what is written below them.
        val digits = if (look.digits == DigitSize.NONE || view.narrow) null else PixelDigits.leftEdge(view, card.temperature, look.digits) - 6f
        val under = sky.filter { it.align == Align.RIGHT }.minOfOrNull { it.left() - 6f }
        fun limit(baseline: Float) = minOf(view.right - view.margin + 1f, if (digits != null && baseline - 8f < view.top + (if (look.digits == DigitSize.LARGE) 83f else 52f)) digits else Float.MAX_VALUE, if (under != null && baseline > view.top + 45f) under else Float.MAX_VALUE)
        fun wide(text: String) = INDENT + card.measure(text, size)
        val edge = (left.maxOfOrNull { it.x + card.measure(it.text, it.size) } ?: (view.textLeft - 14f)) + 14f
        fun middle(texts: List<String>) = if (view.narrow) null else column(texts, edge, view.top + (if (view.flat) 12.8f else 17.8f) + 0.76f * size, step + 1f).takeIf { all -> all.all { edge + wide(it.text.text) <= limit(it.text.baseline) } }

        val below = maxOf(left.maxOfOrNull { it.baseline } ?: (view.top + 15f), if (view.narrow && look.digits != DigitSize.NONE) view.top + 68f else view.top.toFloat()) + 9f + 0.75f * size
        /** As many as fit above [lowest], each as long as there is room for it. */
        fun left(lowest: Float): List<Placed> = notes.indices.mapNotNull { i ->
            val baseline = below + i * step
            val room = minOf(limit(baseline) - view.textLeft, 86f * look.signSize.factor.coerceIn(1f, 1.15f))
            listOf(long[i], brief[i]).firstOrNull { baseline <= lowest && wide(it) <= room }?.let { Placed(notes[i].sign, CardText(it, view.textLeft + INDENT, baseline, size, 3)) }
        }
        /** Only where the sun still finds a way through the sky at any hour. */
        fun List<Placed>.open() = takeIf { Quiet(left + map { it.text }, associate { it.text to INDENT }, view.top.toFloat(), measure = card.measure).open }
        val ground = if (view.bars) SHORE - 8f else SHORE - 24f
        val found = when (look.signs) {
            // Whole in the middle, or whole below the place in tall widgets, or short in the middle.
            SignSpot.AUTO -> middle(long)?.open() ?: left(FREE_SKY).takeIf { it.size == notes.size } ?: middle(brief)?.open()
            SignSpot.MIDDLE -> middle(long)?.open() ?: middle(brief)?.open()
            SignSpot.LEFT -> left(ground).takeIf { it.isNotEmpty() }
            else -> null
        }
        return found ?: if (view.bars) null else left(ground)
    }

    /** One row on the meadow above the bars, flush right; what does not fit gets shorter and at last drops out. */
    private fun row(card: Card, view: View): List<Placed> {
        val look = card.scene.preferences.look
        val notes = notes(card)
        val long = notes.map { it.text(look.clock) }
        val brief = notes.map { it.brief(look.clock) }
        // The meadow is only so high.
        val size = SIZE * minOf(look.signSize.factor, TextSize.LARGE.factor)
        fun wide(text: String) = INDENT + card.measure(text, size)
        val room = view.width - 2 * view.margin - (if (card.first != null) 30f else 0f)
        val strip = Row.of(card, view)
        for (count in notes.size downTo 1) for (texts in listOf(long.take(count), brief.take(count))) {
            val needed = texts.sumOf { wide(it).toDouble() }.toFloat() + (count - 1) * 9f
            if (needed > room) continue
            var x = view.right - view.margin + 1f - needed
            // What stands highest in the strip on a warm day keeps its distance. The time above the marker does so below
            // the signs; beside them it stands only a little higher than they end.
            val baseline = minOf(220.5f, strip.barsTop - 3f, strip.timeTop + if ((if (Tongue.leftward) view.mirrored(strip.time) else strip.time) + 18f > x) -3f else 3f)
            return texts.mapIndexed { i, t -> Placed(notes[i].sign, CardText(t, x + INDENT, baseline, size, 3)).also { x += wide(t) + 9f } }
        }
        return emptyList()
    }

    /** A sign without empty columns at its sides, to be put exactly where it belongs. */
    fun narrow(sign: Sign): List<String> = shapes.getValue(sign).let { shape -> shape[0].indices.filter { x -> shape.any { it[x] == '#' } }.let { used -> shape.map { it.substring(used.first(), used.last() + 1) } } }

    /** Draws one sign; [level] tells the colour of every pixel. */
    fun paint(levels: Levels, sign: Sign, left: Int, top: Int, level: (Int, Int) -> Int) = shapes.getValue(sign).forEachIndexed { y, row ->
        row.forEachIndexed { x, c -> if (c == '#') levels.put(left + x, top + y, level(left + x, top + y)) }
    }
}
