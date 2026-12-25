package app.seewetter.scene

import kotlin.math.abs
import kotlin.math.hypot

/**
 * Where the bars of a card stand and what is written at them. In the bars of a day the marker glides from left to
 * right. Looking ahead there is none: the row begins with a glowing bar of its own for now, which has the number -1.
 * Without a marker the bar of the hour glows instead, see [Card.marked].
 * [amounts] is the size of the amounts of rain, for which the row is drawn in by [squeeze]. With [signs] above it the
 * strip keeps a row of the meadow free.
 */
internal class Row private constructor(private val card: Card, private val view: View, squeeze: Int, val amounts: Float, signs: Boolean) {
    private val look = card.scene.preferences.look
    private val ahead = card.first != null
    private val room = view.width - 2 * view.margin - 2

    /** Bars that have room beside the one for now; twelve hours fill the row with broad bars. */
    val places: Int = if (ahead) minOf(card.reach, room / (if (look.strip == Strip.HOURLY || view.width >= 230) 10 else 7) - 1) else 24

    /** Bars there are: the last places stay empty when less is known. */
    val count: Int = minOf(card.hours.size, places)

    /** Distance from one hour to the next. */
    val pitch: Int = if (ahead) (room - 2 * squeeze - 6).let { free -> (free / places).let { if (it * places + barWidth(it) > free + 6) it - 1 else it } } else minOf(view.pitch, (view.width - 26 - 2 * squeeze) / 23)
    val width: Int = barWidth(pitch)
    private val start = if (ahead) view.left + (view.width - places * pitch - width - 2) / 2 + 2 + pitch else view.left + (view.width - 23 * pitch - width) / 2

    /** What the strip should have room for, and what the widget has room for. */
    private val fall = Rain.fall(card, count, pitch)
    val rows: Rows = Rows.fitting(card, view, fall, signs)
    private fun ground(signs: Boolean) = Rows.wanted(card, view.height, fall, signs).end - SCENE_HEIGHT + 2

    /** The bar that glows because it stands for now, or null where the marker tells the time. */
    val now: Int? = if (ahead) -1 else if (card.marked) null else card.selected

    /** Middle of the marker, or of the bar for now. */
    val marker: Float = center(now?.toFloat() ?: card.position)
    val time: Float = marker.coerceIn(view.left + view.margin + 13f, view.right - view.margin - 13f)

    private val bars = card.hours.take(count)
    private val warmthNow = card.current?.temperature ?: card.scene.temperature
    private fun warmth(bar: Int) = if (bar == now) warmthNow else bars[bar].temperature
    private val all = if (ahead) -1 until count else 0 until count
    private val low = all.minOf(::warmth)

    // At least eight degrees fill the height, so that a flat day looks flat.
    private val span = maxOf(all.maxOf(::warmth) - low, 8f)

    /** Broad bars are easier to tell apart, but some dark ground has to stay between them. */
    private fun barWidth(pitch: Int) = when (look.barSize) { BarSize.SMALL -> minOf(pitch * 6 / 10, 12); BarSize.MEDIUM -> minOf(pitch * 7 / 10, 13); BarSize.LARGE -> minOf(pitch * 8 / 10, 15) }

    fun left(bar: Int): Int = start + bar * pitch

    fun center(bar: Float): Float = start + width / 2f + bar * pitch

    private fun center(bar: Int) = center(bar.toFloat())

    /** The bar, with fractions, at which an hour of the day stands, or null when it is out of sight. */
    fun place(hour: Float): Float? = (if (ahead) Math.floorMod(Math.round((hour - card.first!!) * 60), 24 * 60) / 60f else hour).takeIf { it in 0f..count - 0.5f }

    fun height(bar: Int): Int {
        val full = rows.shortest + (warmth(bar) - low) / span * (rows.tallest - rows.shortest)
        // The bars of a day duck under the marker as it passes.
        return Math.round(if (now != null) full else full * smooth(7.5f, 17.5f, abs(center(bar) - marker)))
    }

    /** In the simple strip the hours that are over are bright. With numbers day is bright and night is dark. */
    fun bright(bar: Int): Boolean {
        if (!look.numbers) return bar < card.position
        val scene = card.scene
        val hour = card.clock(bar).toFloat()
        return if (scene.sunChanges) hour in scene.sunrise..scene.sunset || hour + 24f <= scene.sunset else scene.sunRises
    }

    /** Keeps something of the given width clear of the rounded corners. */
    private fun within(x: Float, wide: Float): Float = maxOf(view.margin - 9, 4).let { x.coerceIn(view.left + it + wide / 2, view.right - it - wide / 2) }

    // ---- Writing -----------------------------------------------------------------------------------------------------

    fun em(text: String) = text.sumOf { if (it == '°' || it == ' ' || it == ':') 0.36 else 0.57 }.toFloat()

    /** Hour below every bar if there is room for it, else below every second, third ... */
    private val brief = look.strip == Strip.HOURLY && look.clock != Clock.ENGLISH && pitch >= 16
    private fun hour(bar: Int) = if (brief) "${card.clock(bar)}" else look.clock.label(card.clock(bar))
    private val step = listOf(1, 2, 3, 4, 6).firstOrNull { it * pitch >= (if (brief) 12 else if (pitch == 9) 27 else 30) } ?: 6
    private val ticks = bars.indices.filter { card.clock(it) % step == 0 }

    fun hours(): List<CardText> = buildList {
        val said = card.measure(Word.NOW.say(), 8f)
        val here = within(marker, said)
        if (now != null) add(CardText(Word.NOW.say(), here, rows.hours, 8f, 3, Align.CENTER))
        for (bar in ticks) {
            // The time above the marker need not be repeated right below it.
            if (timed && card.clock(bar) == card.selected) continue
            val wide = em(hour(bar)) * 7.6f
            val x = within(center(bar), wide)
            // Too close together it would read "jetzt 15 Uhr", as if that were the time.
            if (now != null && x - wide / 2 < here + said / 2 + (if (brief) 1f else 9f) && x + wide / 2 + 5f > here - said / 2) continue
            add(CardText(hour(bar), x, rows.hours, 7.6f, 2, Align.CENTER))
        }
    }

    /** The temperatures: lowest and highest first, then those of the hours to show, as far as there is room. */
    fun numbers(): List<CardText> {
        if (card.temperature == null) return emptyList()
        val shown = bars.map { card.degrees(it.temperature) }
        val hourly = look.strip == Strip.HOURLY
        val wanted = look.numberSize
        fun fitting(widest: Float) = minOf(wanted.size, (pitch - wanted.gap) / widest)
        // Close together, a number may rather lose its sign than a good part of its size.
        val sign = if (!hourly || fitting(shown.maxOf { em(written(it) + "°") }).let { it >= 6.4f && it >= 0.8f * fitting(shown.maxOf { n -> em(written(n)) }) }) "°" else ""
        val texts = shown.map { written(it) + sign }
        // Sized for the widest number, or at least for two figures: wider ones then leave out their neighbours.
        val usual = if (hourly) maxOf(fitting(texts.maxOf(::em)).takeIf { it >= 5f } ?: fitting(1.14f), 5f) else wanted.size
        fun told(bar: Int) = if (bar == now) written(card.degrees(warmthNow)) + sign else texts[bar]
        val spread = shown.max() - shown.min() >= 2
        fun extreme(bar: Int) = bar == now || spread && (shown[bar] == shown.min() || shown[bar] == shown.max())
        fun text(bar: Int): CardText {
            val size = if (extreme(bar) && !hourly) usual * 1.08f else usual
            val wide = em(told(bar)) * size
            val x = within(center(bar), wide)
            // A number must not run into a taller neighbour.
            val height = all.filter { abs(center(it) - x) < (wide + width) / 2 }.maxOf(::height)
            return CardText(told(bar), x, rows.base - height - 2.6f, size, if (extreme(bar)) 3 else 2, Align.CENTER)
        }
        val chosen = sortedMapOf<Int, CardText>()
        fun choose(bar: Int?) {
            val new = text(bar ?: return)
            val wide = em(new.text) * new.size
            // In the bars of a day the marker and its time come first.
            if (timed && (abs(new.x - marker) < 11f + wide / 2 || abs(new.x - time) < 17f + wide / 2 && new.baseline - new.size < timeAt + 2.5f)) return
            if (chosen.values.none { abs(it.x - new.x) < (em(it.text) * it.size + wide) / 2 + if (hourly) 0.8f else 4f }) chosen[bar] = new
        }
        choose(now)
        // Of several equal hours the one with its time below says most.
        if (spread) for (value in listOf(shown.min(), shown.max())) shown.indices.filter { shown[it] == value }.let { same -> choose(same.firstOrNull { it in ticks } ?: same[same.size / 2]) }
        val extremes = chosen.keys.toSet()
        for (bar in if (hourly) bars.indices.toList() else ticks) if (bar !in extremes) choose(bar)
        // Only one hour of several equal ones stands out.
        return chosen.map { (bar, text) -> if (bar in extremes || text.level == 2) text else CardText(text.text, text.x, text.baseline, usual, 2, Align.CENTER) }
    }

    // ---- The time above the marker -----------------------------------------------------------------------------------

    /** In the bars of a day the time stands above them all; looking ahead the bar for now needs none. */
    val timeAt: Float = minOf(rows.marker - 18.5f, rows.base - rows.tallest - 2f)
    val timed: Boolean get() = now == null

    /** Middle of the marker. */
    val markerAt: Float = rows.marker

    /** The highest row that bars and numbers may reach, whatever the weather, and that of the time. */
    val barsTop: Float = rows.base - rows.tallest - Rows.above(look)
    val timeTop: Float = if (now != null) barsTop else timeAt - TIME * 0.76f
    val top: Float = minOf(barsTop, timeTop)

    /** The first bar is a little broader than the others when it is the one for now, on the side where there is none. */
    val nowLeft: Int get() = if (ahead) left(-1) - 2 else left(now ?: 0)
    val nowWidth: Int get() = if (ahead) width + 2 else width

    /** Columns from the first place for a bar to the end of the last one, whether there is a bar or not. */
    val across: IntRange get() = (if (ahead) nowLeft else left(0)) until left(places - 1) + width

    companion object {
        /** Size of the time above the marker. */
        const val TIME = 9.8f

        /** So far the ends of the row may be drawn in before an amount of rain rather gets smaller, and at most. */
        private const val INWARD = 14
        private const val INMOST = 28

        /** Smallest size down to which an amount shrinks to find its place. */
        private const val SMALLEST = 7.6f

        /**
         * The row as wide as can be, with amounts of rain as large as wished. When one of them would not find its place
         * below its band, the row is drawn in at the ends; when they are in each other's way, they get smaller.
         */
        fun of(card: Card, view: View): Row {
            val wished = Rows.amount(card.scene.preferences.look)
            val signs = Signs.grounded(card, view)
            val widest = Row(card, view, 0, wished, signs)
            if (Rain(card, view, widest).complete) return widest
            fun shown(row: Row) = Rain(card, view, row).labels.size
            fun drawnIn(size: Float, most: Int) = (0..most).asSequence().map { Row(card, view, it, size, signs) }.takeWhile { it.pitch >= 6 }
            val sizes = generateSequence(wished) { it - 1f }.takeWhile { it > SMALLEST }.toList() + minOf(wished, SMALLEST)
            var best: Row? = null
            for (size in sizes) {
                val row = drawnIn(size, INWARD).firstOrNull { Rain(card, view, it).centred } ?: continue
                if (best == null || shown(row) > shown(best)) best = row
                if (Rain(card, view, best).complete) break
            }
            return best ?: drawnIn(sizes.last(), INMOST).minByOrNull { Rain(card, view, it).shift } ?: Row(card, view, 0, sizes.last(), signs)
        }

        /** Rows of ground that [card] would like below those of the whole scene in a widget of this size, in scene pixels. */
        fun ground(card: Card, width: Int, height: Int): Int {
            val bars = card.scene.preferences.look.bars
            if (!View(0, 0, width, height, bars).bars) return 0
            fun rows(deeper: Int, signs: Boolean) = Row(card, View.of(width, height, bars, deeper), 0, SMALLEST, signs).ground(signs)
            val deeper = rows(0, false)
            // Only in the picture as it would be then it shows whether the signs have to come down.
            return if (Signs.grounded(card, View.of(width, height, bars, deeper))) rows(deeper, true) else deeper
        }
    }
}

object HourBars {
    internal fun draw(levels: Levels, card: Card) {
        val view = levels.view
        if (!view.bars) return
        val row = Row.of(card, view)
        // Drawn on the picture turned round, so that the hours run from right to left.
        if (Tongue.leftward) levels.turn()
        row.now?.let { now(levels, card, row, it) } ?: glow(levels, row)
        for (h in 0 until row.count) {
            if (h == row.now) continue
            val value = card.hours[h]
            val height = row.height(h)
            bar(levels, row.left(h), row.rows.base, row.width, height, row.bright(h), value)
        }
        Rain(card, view, row).draw(levels)
        suns(levels, card, row)
        if (Tongue.leftward) levels.turn()
        // The moon keeps its bright side.
        if (row.timed) marker(levels, card, row, if (Tongue.leftward) view.mirrored(row.marker) else row.marker)
    }

    private fun now(levels: Levels, card: Card, row: Row, bar: Int) = lantern(levels, row.nowLeft, row.rows.base, row.nowWidth, row.height(bar), card.current?.wet == true, card.current?.snow == true)

    /**
     * The bar for now shines like a lantern, brightest of all, but sheds no light on what is beside it. Its feet fade as
     * those of the others do, and rain and snow show in it as in them.
     */
    private fun lantern(levels: Levels, x0: Int, base: Int, width: Int, height: Int, wet: Boolean, snow: Boolean) {
        val top = base - height
        for (y in top until base) for (dx in 0 until width) {
            if (y == top && height > 3 && width >= 5 && (dx == 0 || dx == width - 1)) continue
            val x = x0 + dx
            val fade = smooth(base - minOf(15f, height * 0.75f), base + 1f, y.toFloat())
            val tone = when {
                y > top && wet && !snow && Math.floorMod(x + y, 3) == 0 -> 1.5f
                y > top && snow && Math.floorMod(x + 2 * y, 5) == 0 -> 1.6f
                else -> 3f - 2f * fade
            }
            levels.put(x, y, (tone + ToneMap.threshold(x, y)).toInt().coerceIn(0, 3))
        }
    }

    private fun bar(levels: Levels, x0: Int, base: Int, width: Int, height: Int, bright: Boolean, value: HourValue) {
        for (y in base - height until base) for (dx in 0 until width) {
            val top = y == base - height
            // Round shoulders and a bright rim, like light from above.
            if (top && height > 3 && width >= 5 && (dx == 0 || dx == width - 1)) continue
            val x = x0 + dx
            val body = if (bright) 2f else 1f
            val tone = when {
                top && height > 3 -> body + 1f
                value.snow && Math.floorMod(x + 2 * y, 5) == 0 -> body + 1f
                value.wet && !value.snow && Math.floorMod(x + y, 3) == 0 -> 0f
                // The feet of the bars fade into the ground, those with rain only a little, so that its lines stay clear.
                else -> body - (if (value.wet && !value.snow) 0.3f else 0.75f) * smooth(base - minOf(11f, height * 0.62f), base + 1f, y.toFloat())
            }
            levels.put(x, y, (tone + ToneMap.threshold(x, y)).toInt().coerceIn(0, 3))
        }
    }

    /** One bar on its ground, to explain the strip with: 14 by 18 scene pixels. */
    fun sample(bright: Boolean, height: Int = 14, wet: Boolean = false, snow: Boolean = false): Levels =
        Levels(View(0, 0, 14, 18)).also { bar(it, 2, 16, 10, height, bright, HourValue(0f, wet, snow)) }

    /** The bar for now, to explain the strip with. */
    fun nowSample(): Levels = Levels(View(0, 0, 14, 18)).also { lantern(it, 2, 16, 10, 13, false, false) }

    /** The marker sheds a little light on the ground around it. */
    private fun glow(levels: Levels, row: Row) {
        val cx = row.marker
        val cy = row.markerAt
        for (y in (cy - 21).toInt()..(cy + 19).toInt()) for (x in (cx - 21).toInt()..(cx + 21).toInt()) {
            val away = hypot(x + 0.5f - cx, y + 0.5f - cy) / 21f
            if (away < 1f && (1.15f * (1f - away) + ToneMap.threshold(x, y)).toInt() > 0) levels.put(x, y, 1)
        }
    }

    private val halfSun = listOf("..#####..", ".#######.", "#########", "#########")

    /**
     * On request half suns on the ground line tell when the day begins and ends, to the quarter of an hour.
     */
    private fun suns(levels: Levels, card: Card, row: Row) {
        val scene = card.scene
        if (!scene.preferences.look.sunMarks || !scene.sunChanges) return
        for (hour in listOf(scene.sunrise, scene.sunset)) {
            val left = Math.round(row.center(row.place(Math.round(hour * 4) / 4f) ?: continue) - halfSun[0].length / 2f)
            halfSun(levels, left, row.rows.suns, if (scene.preferences.look.numbers || hour < scene.hour) 3 else 2)
        }
    }

    private fun halfSun(levels: Levels, left: Int, top: Int, level: Int) = halfSun.forEachIndexed { y, line -> line.forEachIndexed { x, c -> if (c == '#') levels.put(left + x, top + y, level) } }

    /** A band with or without hanging rain, to explain the strip with: 34 by 18 scene pixels. */
    fun rainSample(hanging: Boolean): Levels = Levels(View(0, 0, 34, 18)).also {
        for (y in 0 until if (hanging) 2 else 4) for (x in 2..31) it.put(x, (if (hanging) 2 else 7) + y, 2)
        if (hanging) for ((i, length) in listOf(4, 11, 7).withIndex()) Rain.hang(it, 4 + i * 10, 4, 6, length, false)
    }

    /** A half sun below the feet of two bars, to explain the strip with. */
    fun sunSample(): Levels = Levels(View(0, 0, 14, 18)).also {
        bar(it, -3, 10, 6, 9, true, HourValue(0f, false))
        bar(it, 11, 10, 6, 9, false, HourValue(0f, false))
        halfSun(it, 3, 13, 3)
    }

    private fun marker(levels: Levels, card: Card, row: Row, at: Float) {
        val cx = Math.round(at).toFloat()
        val cy = row.markerAt
        val scene = card.scene
        for (y in (cy - 15).toInt()..(cy + 13).toInt()) for (x in (cx - 13).toInt()..(cx + 13).toInt()) {
            val dx = x + 0.5f - cx
            val dy = y + 0.5f - cy
            val inside = when {
                scene.weather.snow > 0.08f && scene.weather.snow >= scene.weather.rain -> flake(dx, dy)
                // The marker shows what the picture shows; the dithered bars tell where rain is due.
                scene.weather.rain > 0.08f -> drop(dx, dy)
                scene.daylight < 0.25f && maxOf(scene.weather.cover, scene.weather.fog) <= 0.6f -> {
                    // A night without a moon belongs to the stars.
                    if (scene.moonlit < 0.03f) {
                        val ax = abs(dx)
                        val ay = abs(dy)
                        if (ax * ay < 5.5f && ax + ay < 11.5f) levels.put(x, y, 3)
                        continue
                    }
                    if (hypot(dx, dy) >= 10.35f) continue
                    // The marker wears the real phase of the moon, its dark side stays visible.
                    val edge = kotlin.math.cos(scene.moonPhase * 6.2832f) * kotlin.math.sqrt(maxOf(0f, 107f - dy * dy))
                    val lit = if (scene.moonPhase <= 0.5f) dx > edge else dx < -edge
                    if (!lit) levels.put(x, y, 1)
                    lit
                }
                maxOf(scene.weather.cover, scene.weather.fog) > 0.6f -> cloud(dx, dy)
                else -> hypot(dx, dy) < 10.35f
            }
            if (inside) levels.put(x, y, 3)
        }
    }

    private fun drop(dx: Float, dy: Float): Boolean = if (dy > 1.5f) hypot(dx, dy - 1.5f) < 9.6f else dy > -14.5f && abs(dx) < 9.6f * (1f - ((1.5f - dy) / 16f)).let { it * (2f - it) * 0.55f + it * 0.45f }

    private fun cloud(dx: Float, dy: Float): Boolean =
        dy < 6.5f && (hypot(dx + 6f, dy - 2f) < 5f || hypot(dx + 0.5f, dy + 2f) < 7f || hypot(dx - 6.5f, dy - 1.5f) < 5.4f || dy > 0f && abs(dx) < 7f)

    private fun flake(dx: Float, dy: Float): Boolean {
        if (hypot(dx, dy) > 10.8f) return false
        val ax = abs(dx)
        val ay = abs(dy)
        return ax < 1.1f || ay < 1.1f || abs(ax - ay) < 1.3f && ax < 7.6f || abs(ax + ay - 8f) < 1f && (ax < 3.2f || ay < 3.2f)
    }
}
