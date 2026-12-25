package app.seewetter.scene

/** The parts of the widget that can be changed one by one. */
enum class Area { PLACE, NUMBER, SIGNS, SCENE, STRIP, RAIN }

/** Where the parts of the widget are, in scene pixels. What is switched off or has nothing to show is missing. */
object Areas {
    class Field(val left: Float, val top: Float, val right: Float, val bottom: Float) {
        /** Where it is once the strip runs from right to left. */
        internal fun turned(view: View) = if (Tongue.leftward) Field(view.mirrored(right), top, view.mirrored(left), bottom) else this
    }

    fun of(card: Card, view: View): Map<Area, Field> = buildMap {
        val look = card.scene.preferences.look
        val lines = card.lines(view)
        val signs = Signs.place(card, view, lines).map { it.text }
        fun around(texts: List<CardText>, before: Float = 0f) = if (texts.isEmpty()) null else Field(
            texts.minOf { left(card, it) } - before, texts.minOf { it.baseline - it.size * 0.8f }, texts.maxOf { left(card, it) + card.measure(it.text, it.size) }, texts.maxOf { it.baseline + it.size * 0.22f },
        )
        fun show(area: Area, field: Field?) {
            if (field != null) put(area, Field(maxOf(field.left, view.left.toFloat()), maxOf(field.top, view.top.toFloat()), minOf(field.right, view.right + 1f), minOf(field.bottom, view.bottom + 1f)))
        }
        val sky = lines.filter { it.baseline < SHORE }
        show(Area.PLACE, around(sky.filter { it.align == Align.LEFT }))
        show(Area.NUMBER, listOfNotNull(card.temperature?.let { PixelDigits.field(view, it, look.digits) }, around(sky.filter { it.align == Align.RIGHT })).reduceOrNull(::both))
        // On the meadow the signs stand so close above the strip that their zone ends with the letters.
        show(Area.SIGNS, around(signs, Signs.INDENT)?.let { field -> signs.maxOf { it.baseline }.let { Field(field.left, field.top, field.right, if (it < SHORE) field.bottom else it) } })
        if (view.bars) {
            val row = Row.of(card, view)
            val rain = Rain(card, view, row)
            val bars = Field((if (row.timed) row.left(0) else row.nowLeft) - 4f, row.top, row.left(row.count - 1) + row.width + 4f, row.rows.hours + 3f).turned(view)
            show(Area.STRIP, around(lines.filter { it.baseline >= SHORE && it.baseline <= row.rows.hours })?.let { both(bars, it) } ?: bars)
            show(Area.RAIN, rain.field()?.turned(view))
        }
        val upper = listOfNotNull(this[Area.PLACE], this[Area.NUMBER], this[Area.SIGNS]?.takeIf { it.bottom < SHORE }).maxOfOrNull { it.bottom } ?: view.top.toFloat()
        val lower = listOfNotNull(this[Area.STRIP]?.top, this[Area.SIGNS]?.top?.takeIf { it > SHORE }).minOrNull() ?: (view.bottom + 1f)
        if (lower - upper > 20f) show(Area.SCENE, Field(view.left.toFloat(), upper, view.right + 1f, lower))
    }

    private fun left(card: Card, text: CardText) = text.x - when (text.align) { Align.LEFT -> 0f; Align.CENTER -> 0.5f; Align.RIGHT -> 1f } * card.measure(text.text, text.size)

    private fun both(a: Field, b: Field) = Field(minOf(a.left, b.left), minOf(a.top, b.top), maxOf(a.right, b.right), maxOf(a.bottom, b.bottom))
}
