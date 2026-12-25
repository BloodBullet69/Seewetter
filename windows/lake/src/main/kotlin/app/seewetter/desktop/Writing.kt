package app.seewetter.desktop

import app.seewetter.scene.Align
import app.seewetter.scene.Areas
import app.seewetter.scene.Block
import app.seewetter.scene.Blocks
import app.seewetter.scene.Card
import app.seewetter.scene.Condition
import app.seewetter.scene.Lakeside
import app.seewetter.scene.Levels
import java.time.Instant
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The writing on the lake: the temperature with place and weather, and the hours. It is made anew when a minute has begun
 * or something about it has changed; where it stands is known only from the [place] that the sky keeps calm for it, in rows
 * and columns of the scene.
 */
internal class Writing {
    private var minute = Long.MIN_VALUE
    private var places = emptyList<Areas.Field>()
    private var pieces = byteArrayOf()
    private var line = byteArrayOf()
    private var number: Block? = null
    private var numbered = ""

    /** The last hours in their usual colours, and whether they are written in the sky, and there in a bright one. */
    private var hours: Block? = null
    private var ground = Ground.MEADOW

    private enum class Ground { MEADOW, DEEP, BRIGHT }

    fun renew() {
        minute = Long.MIN_VALUE
    }

    /** While somebody drags the writing about this happens many times a second, and hardly ever changes a colour. */
    fun place(places: List<Areas.Field>) {
        this.places = places
        if (hours?.let(::ground) != ground) renew()
    }

    fun blocks(now: Long, news: News, settings: Settings): ByteArray {
        write(now, news, settings)
        return pieces
    }

    fun tip(now: Long, news: News, settings: Settings): ByteArray {
        write(now, news, settings)
        return line
    }

    private fun write(now: Long, news: News, settings: Settings) {
        val begun = now.floorDiv(60_000L)
        if (begun == minute) return
        settings.speak()
        val card = card(Instant.ofEpochMilli(begun * 60_000), news, settings)
        val blocks = if (card == null) emptyList() else {
            val number = number(card)
            listOfNotNull(number, if (settings.strip && card.hours.isNotEmpty()) Blocks.hours(card, settings.columns, LETTERS).let { hours -> this.hours = hours; ground = ground(hours); clearer(hours, ground) } else null)
        }
        pieces = Parcel().run { int(blocks.size); blocks.forEachIndexed { what, block -> put(what, block) }; bytes() }
        line = listOfNotNull(card?.let { "${it.place} ${written(it.temperature!!)}°".trim() } ?: settings.place.ifEmpty { "Seewetter" }, card?.condition).joinToString(" · ").encodeToByteArray()
        minute = begun
    }

    /** Drawn only when it says something new, which is seldom. */
    private fun number(card: Card): Block {
        val said = "${card.temperature} ${card.place}\n${card.condition}"
        return number?.takeIf { said == numbered } ?: Blocks.number(card.temperature!!, listOf(line(card.place, PLACE, 42f), line(card.condition, WEATHER, 49.6f)), card.measure).also { number = it; numbered = said }
    }

    /** As the app makes its own, or null when nothing is known that could be told. */
    private fun card(now: Instant, news: News, settings: Settings): Card? {
        if (!news.known(now)) return null
        val timeline = news.timeline!!
        val look = settings.preferences.look
        val scene = timeline.scene(now, settings.preferences)
        fun shown(celsius: Float) = (if (settings.fahrenheit) celsius * 1.8f + 32f else celsius).roundToInt()
        // Of an old forecast only the last hours are left, and in the end too few to be worth a strip.
        val coming = look.ahead > 0
        return Card(
            scene, settings.place, Condition.text(scene), shown(scene.temperature), if (coming) timeline.ahead(scene.date, timeline.begun(now), look.ahead, FEWEST).orEmpty() else timeline.bars(scene.date), scene.hour.toInt(),
            first = if (coming) (timeline.begun(now) + 1) % 24 else null, degrees = ::shown, current = timeline.current(now), reach = look.ahead, marked = false,
        )
    }

    private fun written(degrees: Int) = "$degrees".replace('-', '\u2212')

    /** Long names get smaller before they are cut. */
    private fun line(text: String, size: Float, row: Float): Triple<Float, Float, String> {
        val fitted = minOf(size, maxOf(ROOM / (text.length * LETTER), WEATHER))
        val letters = (ROOM / (fitted * LETTER)).toInt()
        return Triple(row, fitted, if (text.length <= letters) text else text.take(letters - 1).trimEnd() + "…")
    }

    /** What the hours are written on. Of the [places] theirs is the one that is more like them than like the [number]. */
    private fun ground(hours: Block): Ground {
        val number = number ?: return Ground.MEADOW
        val lowest = places.firstOrNull { place ->
            fun unlike(block: Block) = abs(place.right - place.left - block.levels.view.width) + abs(place.bottom - place.top - block.levels.view.height)
            unlike(hours) < unlike(number) && (place.top + place.bottom) / 2 < Lakeside.BANK
        }?.bottom
        return if (lowest == null) Ground.MEADOW else if (lowest > DEEP) Ground.BRIGHT else Ground.DEEP
    }

    /** The bars of the night have the tone of the sky, and so have those of the day where it gets brighter towards the horizon. */
    private fun clearer(block: Block, ground: Ground): Block {
        if (ground == Ground.MEADOW) return block
        val data = block.levels.data.copyOf()
        for (i in data.indices) if (data[i].toInt() == 1) data[i] = 0 else if (data[i].toInt() == 2 && ground == Ground.BRIGHT) data[i] = 3
        return Block(Levels(block.levels.view, data), block.texts.map { it.inked(3, emptyList()) })
    }

    /** The bytes that lake.h describes. */
    private class Parcel {
        private var data = ByteArray(16_384)
        private var size = 0

        fun bytes() = data.copyOf(size)

        private fun byte(value: Int) {
            if (size == data.size) data = data.copyOf(size * 2)
            data[size++] = value.toByte()
        }

        fun int(value: Int) { for (shift in 0..24 step 8) byte(value shr shift) }
        private fun float(value: Float) = int(value.toRawBits())
        private fun padded(bytes: ByteArray) { for (b in bytes) byte(b.toInt()); while (size % 4 != 0) byte(0) }

        fun put(what: Int, block: Block) {
            val view = block.levels.view
            // Below its last pixel the tile has nothing more to say.
            val pixels = (block.levels.data.indexOfLast { it != Levels.CLEAR } / view.width + 1) * view.width
            for (value in intArrayOf(what, view.width, view.height, view.width, pixels / view.width)) int(value)
            padded(ByteArray(pixels) { i -> when (val level = block.levels.data[i]) { Levels.CLEAR -> -1; Levels.WHITE -> 4; else -> level } })
            int(block.texts.size)
            for (text in block.texts) {
                float(text.x); float(text.baseline); float(text.size)
                int(minOf(text.level, 4)); int(when (text.align) { Align.LEFT -> 0; Align.CENTER -> 1; Align.RIGHT -> 2 })
                val letters = text.text.encodeToByteArray()
                int(letters.size); padded(letters)
            }
        }
    }

    private companion object {
        /** Sizes in scene pixels, for a screen that stands further away than a phone is held. */
        const val PLACE = 8f
        const val WEATHER = 5.2f
        const val LETTERS = 0.78f

        /** With fewer coming hours not even one of them would surely have its time below it. */
        const val FEWEST = 5

        /** Down to this row of the scene the sky is deep at any hour. */
        const val DEEP = 48f

        /** Columns for a line, and the width of a letter in relation to its size. */
        const val ROOM = 130f
        const val LETTER = 0.53f
    }
}
