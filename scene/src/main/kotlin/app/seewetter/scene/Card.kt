package app.seewetter.scene

/**
 * One bar: temperature in degrees Celsius, whether rain or snow falls in that hour, and how much: litres per square
 * metre and centimetres of fresh snow.
 */
class HourValue(val temperature: Float, val wet: Boolean, val snow: Boolean = false, val litres: Float = 0f, val fresh: Float = 0f)

enum class Align { LEFT, CENTER, RIGHT }

/** A piece of a row of scene pixels, from [left] to before [right]. */
class Cut(val left: Int, val right: Int, val row: Int)

/**
 * Position and size in scene pixels; [level] picks the palette colour. Within the [cuts], where sun or moon stand
 * behind the letters, they are written in the level [other].
 */
class CardText(val text: String, val x: Float, val baseline: Float, val size: Float, val level: Int, val align: Align = Align.LEFT, val cuts: List<Cut> = emptyList()) {
    val other: Int get() = 3 - minOf(level, 3)

    fun inked(level: Int, cuts: List<Cut>) = CardText(text, x, baseline, size, level, align, cuts)

    /** As it is to be drawn: a line in a language that runs from right to left does so even if it begins with a number. */
    val drawn: String get() = if (Tongue.leftward && text.any { it in '\u0590'..'\u08FF' }) "\u200F$text" else text

    /** The same on the other side of the picture. */
    internal fun mirrored(view: View) = CardText(text, view.mirrored(x), baseline, size, level, when (align) { Align.LEFT -> Align.RIGHT; Align.CENTER -> Align.CENTER; Align.RIGHT -> Align.LEFT }, cuts)

    /** Left edge, if a letter is [em] times as wide as high on average. */
    fun left(em: Float = 0.52f): Float = x - when (align) { Align.LEFT -> 0f; Align.CENTER -> 0.5f; Align.RIGHT -> 1f } * text.length * size * em
}

class Card(
    val scene: SceneState,
    val place: String,
    val condition: String,
    /** Null while there is no weather to show. */
    val temperature: Int?,
    val hours: List<HourValue>,
    val selected: Int,
    /** Lowest and highest temperature of the day. */
    val range: IntRange? = null,
    /** Digits roll from this value while [roll] runs from 0 to 1. */
    val previous: Int? = temperature,
    val roll: Float = 1f,
    /** Clock hour of the first bar when [hours] are the ones to come; null when they are the day from 0 to 23. */
    val first: Int? = null,
    /** What is left of the hour that has begun; when [hours] are the ones to come, it is the bar for now. */
    val current: HourValue? = null,
    /** What the temperature feels like, if that is wanted. */
    val felt: Int? = null,
    /** What is worth a sign today. */
    val notes: List<Note> = emptyList(),
    /** Width of a text in the given size; estimated where no typeface is at hand. */
    val measure: (String, Float) -> Float = { text, size -> text.length * size * 0.53f },
    /** Turns degrees Celsius into the number to write. */
    val degrees: (Float) -> Int = { Math.round(it) },
    /** So many coming hours the strip has places for, even when fewer are known: the bars then stand where they always do. */
    val reach: Int = hours.size,
    /** Whether sun, moon or drop move along the bars of a day. Without them the bar of the hour glows, as it does in the row of coming hours. */
    val marked: Boolean = true,
) {
    /** Where the marker stands in the bars of a day: it glides with the minutes. */
    val position: Float = scene.hour.coerceIn(0f, 23f)

    /** Clock hour of a bar. */
    fun clock(bar: Int): Int = ((first ?: 0) + bar) % 24

    fun texts(view: View = View.Whole): List<CardText> = lines(view).let { lines -> lines + Signs.place(this, view, lines).map { it.text } }

    /** Rows of ground that this card needs below those of the whole scene in a widget of this size, in scene pixels. */
    fun ground(width: Int, height: Int): Int = Row.ground(this, width, height)

    /** The room that place, weather and whatever stands below them take from the sky. */
    internal fun quiet(view: View): Quiet {
        val lines = lines(view)
        val left = lines.filter { it.align == Align.LEFT && it.baseline < SHORE }
        val signs = Signs.place(this, view, lines).map { it.text }.filter { it.baseline < SHORE }
        // Flowers bloom only above everything that is written on the meadow.
        val lawn = if (!view.bars) Float.MAX_VALUE else minOf(Row.of(this, view).top, Signs.place(this, view, lines).minOfOrNull { if (it.text.baseline < SHORE) Float.MAX_VALUE else it.text.baseline - it.text.size } ?: Float.MAX_VALUE)
        val look = scene.preferences.look
        val number = if (temperature == null || look.digits != DigitSize.SMALL && !view.narrow) null else PixelDigits.field(view, temperature, look.digits)
        return Quiet(left + signs, signs.associateWith { Signs.INDENT }, view.top.toFloat(), lawn, number, measure)
    }

    /** All text but that of the signs, the lines on the left first. */
    internal fun lines(view: View): List<CardText> = sky(view) + strip(view)

    /** From the left edge of the writing to the temperature, or to the end of the widget. */
    private fun room(view: View): Float {
        val digits = scene.preferences.look.digits
        return if (view.narrow || temperature == null || digits == DigitSize.NONE) view.right - view.margin - view.textLeft.toFloat() else PixelDigits.leftEdge(view, temperature, digits) - view.textLeft - 5f
    }

    /**
     * The line of weather and its room. Some are much longer than others, "Sonnenuntergang 20:12" for an hour: rather
     * than sending the signs beside them to another place, they get smaller or do without the time, as long as the
     * letters are not smaller than [smallest]. They are never so long that the signs take the way of the sun.
     */
    private fun weather(view: View, smallest: Float): Pair<String, Float> {
        val beside = minOf(room(view) - Signs.widest(this) - 24f, FAR)
        // The name of a special day is the first to go where a long line has no room.
        val told = if (condition.length <= 22 || measure(condition, 7.5f) <= room(view) && condition.length * LETTER * 7.5f <= room(view)) condition else condition.substringBefore(" · ")
        val fitting = if (scene.preferences.look.signs !in listOf(SignSpot.AUTO, SignSpot.MIDDLE)) null
        else listOf(told, told.replace(TIME, "")).firstOrNull { beside >= measure(it, smallest) * 1.06f && beside >= it.length * LETTER * smallest }
        return if (fitting != null) fitting to beside else told to room(view)
    }

    /** Place, weather and temperatures. */
    internal fun sky(view: View): List<CardText> = buildList {
        val look = scene.preferences.look
        val left = view.textLeft.toFloat()
        val lift = if (view.flat) 5f else 0f
        // Long names get smaller before they are cut.
        fun line(text: String, baseline: Float, size: Float, smallest: Float, room: Float = this@Card.room(view)) {
            val letter = if (text.isEmpty()) LETTER else maxOf(LETTER, measure(text, 100f) / 100f / text.length)
            val fitted = minOf(size, maxOf(room / (text.length * letter), smallest))
            // A little more, or what fits exactly would be cut for the sake of a rounding error.
            val letters = (room / (fitted * letter) + 0.01f).toInt()
            add(CardText(if (text.length <= letters) text else text.take(maxOf(letters - 1, 1)).trimEnd() + "…", left, baseline, fitted, 3))
        }
        // Each line takes the place of a missing one above it. The first one begins level with the digits.
        var end = view.top + if (view.narrow) 8.4f else 17f - lift
        fun row(text: String, size: Float, smallest: Float, gap: Float, room: Float = this@Card.room(view)) {
            end += size * 0.72f
            line(text, end, size, smallest, room)
            end += gap
        }
        // In narrow widgets the digits follow right below the text.
        fun TextSize.scaled() = if (view.narrow) 0.9f * minOf(factor, TextSize.LARGE.factor) else factor
        if (look.place) row(place, 14f * look.placeSize.scaled(), if (view.narrow) 8.5f else 9.5f, if (view.narrow) 4f else 8.2f)
        if (look.condition) weather(view, 6.8f).let { (condition, room) -> row(condition, (if (look.place || look.conditionSize != TextSize.NORMAL) 9.4f else 11f) * look.conditionSize.let { if (view.narrow) minOf(it.factor, TextSize.LARGE.factor) else it.factor }, if (room < room(view)) 6.8f else 7.5f, 5.5f, room) }
        val feels = if (felt != null && temperature != null) Word.FEELS.say(written(felt)) else null
        val under = look.feltSpot == FeltSpot.NUMBER && look.digits != DigitSize.NONE
        if (feels != null && !view.narrow) {
            val size = 9.4f * look.feltSize.factor
            if (under) add(CardText(feels, view.right - view.margin + 3f, view.top + (if (look.digits == DigitSize.LARGE) 84f else 54f) - lift + size * 0.72f, size, 3, Align.RIGHT)) else row(feels, size, 7.5f, 5.5f)
        }
        if (!view.narrow) {
            if (look.range && range != null) row("↑ ${written(range.last)}°  ↓ ${written(range.first)}°", 9f * look.rangeSize.factor, 7f, 5.5f)
        }
        // Narrow widgets have the temperature on the left, too, and there is room only below it.
        if (feels != null && view.narrow && look.digits != DigitSize.NONE) (9f * minOf(look.feltSize.factor, TextSize.LARGE.factor)).let { add(CardText(feels, left, view.top + 70.5f + it * 0.72f, it, 3)) }
    }

    /** All that is written at the bars and below them. */
    private fun strip(view: View): List<CardText> = if (!view.bars) emptyList() else written(view).let { all -> if (Tongue.leftward) all.map { it.mirrored(view) } else all }

    private fun written(view: View): List<CardText> = buildList {
        val look = scene.preferences.look
        val row = Row.of(this@Card, view)
        if (row.timed) add(CardText(look.clock.label(selected), row.time, row.timeAt, Row.TIME, 3, Align.CENTER))
        if (look.numbers) addAll(row.numbers() + row.hours())
        else for (h in 0..18 step 6) add(CardText(look.clock.label(h), row.left(h).toFloat(), row.rows.hours, 7.6f, 2))
        addAll(Rain(this@Card, view, row).texts())
    }

    private companion object {
        /** So many columns a line of weather may take beside signs. */
        private const val FAR = 106f
        private val TIME = Regex(" \\d+:\\d\\d( ([ap]m|[صم]))?$")

        /** Average width of a letter in relation to its size, on the safe side; broad lettering needs more. */
        const val LETTER = 0.56f

    }
}

/** A temperature with a real minus sign, which is wider than a hyphen and hard to overlook. */
internal fun written(degrees: Int) = "$degrees".replace('-', '\u2212')
