package app.seewetter.scene

import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.sin

/**
 * A small moving part of the picture. At tick T of the hour, p = (T - [start]) mod [every]. The part shows while
 * p < [length], as frame (p / [step]) mod frames, moved by p times the speed.
 */
class Part(
    val name: String,
    val frames: List<Levels>,
    val step: Int = 1,
    val start: Int = 0,
    val every: Int = Loop.TICKS,
    val length: Int = every,
    val speedX: Float = 0f,
    val speedY: Float = 0f,
) {
    val view: View get() = frames.first().view
}

/** Rain or snow: a pattern without seams that slides over the picture between [top] and the end of the tile. */
class Falling(val tile: Levels, val speedX: Float, val speedY: Float, val sway: Float = 0f)

/** Room beside the picture, so that guests can come in from outside. */
internal object Stage {
    fun of(view: View) = View(minOf(view.left, 0) - 90, view.top, maxOf(view.width, SCENE_WIDTH) + 180, view.height)
}

/**
 * Everything the widget needs until its next update, as plain data: a still [base], [parts] that move, [falling]
 * weather, the digits in [front] and the lines of text. The launcher plays it alone while the app sleeps.
 */
class LivingPicture(val view: View, val palette: Palette, val base: Levels, val parts: List<Part>, val falling: List<Falling>, val front: Levels, val texts: List<CardText>) {
    /** The picture at one tick of the hour, put together exactly as the widget does it. */
    fun at(tick: Int): Levels {
        val out = Levels(view, base.data.copyOf())
        fun stamp(from: Levels, dx: Int, dy: Int) {
            for (y in from.view.top..from.view.bottom) for (x in from.view.left..from.view.right) from[x, y].let { if (it != Levels.CLEAR) out.put(x + dx, y + dy, it.toInt()) }
        }
        for (part in parts) {
            val p = Math.floorMod(tick - part.start, part.every)
            if (p < part.length) stamp(part.frames[p / part.step % part.frames.size], floor(p * part.speedX).toInt(), floor(p * part.speedY).toInt())
        }
        for (f in falling) {
            val v = f.tile.view
            val dx = floor(tick * f.speedX + f.sway * sin(tick * SWAY)).toInt()
            val dy = floor(tick * f.speedY).toInt()
            for (y in v.top..v.bottom) for (x in v.left..v.right) {
                val level = f.tile[v.left + Math.floorMod(x - v.left - dx, v.width), v.top + Math.floorMod(y - v.top - dy, v.height)]
                if (level != Levels.CLEAR) out.put(x, y, level.toInt())
            }
        }
        stamp(front, 0, 0)
        return out
    }

    /** A still picture of one moment, for those who prefer it calm. */
    fun frozen(tick: Int = 0): LivingPicture = LivingPicture(view, palette, at(tick), emptyList(), emptyList(), front, texts)

    companion object {
        const val SWAY = (2 * PI / 48).toFloat()

        /** Moments are planned this far ahead: longer than the widget waits for its next picture. */
        private const val AHEAD = 45 * 60_000 / Loop.TICK_MILLIS

        /** The end of a loop dissolves into its beginning. */
        private const val DISSOLVE = 10

        /**
         * [clock] is the part of the hour that has passed where the widget is played. It differs from the scene in the
         * few places whose time zone is half an hour off.
         */
        fun of(card: Card, view: View, clock: Float = card.scene.hour % 1f): LivingPicture = of(card, view, clock, true)

        /** Without a [shared] backdrop every frame is painted from scratch; that must not make a difference. */
        internal fun of(card: Card, view: View, clock: Float, shared: Boolean): LivingPicture = with(SceneRenderer) { Director(card, card.scene.respected().copy(quiet = card.quiet(view)), view, clock, shared).run() }
    }

    private class Director(private val card: Card, private val state: SceneState, private val view: View, clock: Float, shared: Boolean) {
        private val light = state.light()
        private val discs = state.discs()
        private val wild = Wildlife(state)
        private val quiet = Staging(falling = false, guests = false, loops = true, backdrop = if (shared) Backdrop() else null, memory = Memory(view))
        private var openSky = BooleanArray(0)

        /** Fireworks need a longer loop; at half the pace it stays small. */
        private val fireworks = Household(state).fireworks > 0f
        private val ticks = if (fireworks) 60 else Loop.TICKS
        private val stride = if (fireworks) 2 else 1

        /** Tick of the hour at which this picture begins. */
        private val now = (clock * Loop.TICKS_PER_HOUR).toInt()

        fun run(): LivingPicture {
            val base = SceneRenderer.tones(state.copy(tick = ticks), view, quiet) { openSky = it }.levels()
            // What the writing is measured by must not change while the picture gives way to it.
            val writing = Writing(card, view, light.palette, Levels(view, base.data.copyOf()), discs)
            writing.calm(base)
            val ambient = ambient(base, writing)
            val parts = ambient + lightning(base) + guests()
            HourBars.draw(base, card)
            val front = clear(view).also { if (card.temperature != null) PixelDigits.draw(it, card.temperature, card.temperature, 1f, state.preferences.look.digits) }
            writing.draw(front)
            return LivingPicture(view, light.palette, base, parts, rain() + snow(), crop(listOf(front)).single(), writing.texts)
        }

        private fun clear(view: View) = Levels(view).also { it.data.fill(Levels.CLEAR) }

        // ---- Water, smoke, stars, lamps: one loop, cut into bands that change at their own pace ----------------------

        private fun ambient(base: Levels, writing: Writing): List<Part> {
            val frames = (0 until ticks step stride).map { t ->
                // The second round of the clock is recorded, the first one supplies what came before.
                val map = SceneRenderer.tones(state.copy(tick = ticks + t), view, quiet)
                val late = t - (ticks - DISSOLVE)
                if (late > 0) {
                    // Blend towards what came before the first frame, so that nothing jumps when the loop starts again.
                    val before = SceneRenderer.tones(state.copy(tick = t), view, quiet).tones
                    val w = late / DISSOLVE.toFloat()
                    for (i in before.indices) map.tones[i] = lerp(map.tones[i], before[i], w)
                }
                map.levels().also(writing::calm)
            }
            return listOf(view.top..77, maxOf(view.top, 78)..SHORE, SHORE + 1..view.bottom).filter { !it.isEmpty() }.mapNotNull { rows ->
                val band = View(view.left, rows.first, view.width, rows.count())
                val changed = frames.map { frame ->
                    Levels(band, ByteArray(band.width * band.height) { i ->
                        val x = band.left + i % band.width
                        val y = band.top + i / band.width
                        frame[x, y].let { if (it == base[x, y]) Levels.CLEAR else it }
                    })
                }
                if (changed.all { f -> f.data.all { it == Levels.CLEAR } }) return@mapNotNull null
                // Stars twinkle every fifth tick only: keep one frame for five.
                val pace = listOf(20, 10, 8, 5, 4, 2, 1).first { n -> frames.size % n == 0 && changed.indices.all { changed[it].data.contentEquals(changed[it - it % n].data) } }
                Part("ambient ${rows.first}", crop(changed.filterIndexed { i, _ -> i % pace == 0 }), step = pace * stride, every = ticks)
            }
        }

        private fun lightning(base: Levels): List<Part> {
            if (state.weather.thunder <= 0.3f) return emptyList()
            fun strike(nr: Int): List<Levels> {
                val flash = SceneRenderer.tones(state.copy(flash = true, tick = nr * 9), view, quiet).levels()
                return crop(listOf(Levels(view, ByteArray(base.data.size) { if (flash.data[it] == base.data[it]) Levels.CLEAR else flash.data[it] })))
            }
            val every = 300
            // Real lightning flickers: a short stroke, a pause of one tick, a longer one.
            return (0..2).flatMap { nr ->
                val frame = strike(nr * 3 + state.hour.toInt())
                val at = intArrayOf(37, 121, 248)[nr]
                listOf(Part("lightning $nr", frame, start = at, every = every, length = 1), Part("lightning $nr again", frame, start = at + 2, every = every, length = 2))
            }
        }

        // ---- Guests: drawn alone on an empty map --------------------------------------------------------------------

        private val stage = Stage.of(view)

        private fun sprite(name: String, period: Int, step: Int, every: Int = period, start: Int = 0, length: Int = every, speedX: Float = 0f, speedY: Float = 0f, draw: Details.(age: Int) -> Unit): Part? {
            val frames = (0 until period step step).map { t ->
                val map = ToneMap.empty(stage)
                Details(map, state.copy(tick = t), light, discs, Staging()).draw(t)
                crop(listOf(map.levels())).single()
            }
            if (frames.all { f -> f.data.all { it == Levels.CLEAR } }) return null
            return Part(name, align(frames), step, start, every, length, speedX, speedY)
        }

        private fun guests(): List<Part> = buildList {
            val hour = Loop.TICKS_PER_HOUR
            fun add(part: Part?) { if (part != null) this.add(part) }
            fun starts(moment: Wildlife.Moment) = wild.starts(moment, now, now + AHEAD).take(6).map { (at, seed) -> Math.floorMod(at, hour) to seed }
            for (guest in wild.visitors) when (guest) {
                Wildlife.Visitor.BIRDS -> add(sprite("birds", Details.BIRDS_PERIOD, 2) { birds() })
                Wildlife.Visitor.BATS -> add(sprite("bats", Details.BATS_PERIOD, 1) { bats() })
                Wildlife.Visitor.BUTTERFLIES -> for (i in 0..1) add(sprite("butterfly $i", Details.BUTTERFLY_PERIOD, 2) { butterflies(i..i) })
                Wildlife.Visitor.HERON -> add(sprite("heron", Details.HERON_PERIOD, 10) { heron() })
                Wildlife.Visitor.DEER -> add(if (state.weather.fog < 0.4f) sprite("deer", 120, 40) { deer() } else sprite("stag", 240, 40) { stag() })
                Wildlife.Visitor.CAT -> add(if (wild.catInWindow) sprite("cat at the window", 40, 10) { catInWindow() } else sprite("cat on the jetty", 120, 5) { catOnJetty() })
                Wildlife.Visitor.DUCKS -> add(sprite("ducks", 16, 4, every = hour, start = now, speedX = if (ducksSwimRight()) Details.DUCK_SPEED else -Details.DUCK_SPEED) { ducks(0f) })
                Wildlife.Visitor.GEESE -> for ((at, _) in starts(Wildlife.Moment.GEESE)) add(sprite("geese", 9, 3, hour, at, Wildlife.Moment.GEESE.length, if (state.season(275, 318) > 0f) -Details.GEESE_SPEED else Details.GEESE_SPEED) { geese(0f) })
                Wildlife.Visitor.PLANE -> for ((at, seed) in starts(Wildlife.Moment.PLANE)) add(sprite("plane", 1, 1, hour, at, Wildlife.Moment.PLANE.length, Details.PLANE_SPEED, -Details.PLANE_SPEED * (0.07f + (seed and 3) * 0.02f)) { plane(0, seed) })
                Wildlife.Visitor.SATELLITE -> for ((at, seed) in starts(Wildlife.Moment.SATELLITE)) add(sprite("satellite", 1, 1, hour, at, Wildlife.Moment.SATELLITE.length, Details.SATELLITE_X, Details.SATELLITE_Y) { satellite(0, seed) })
                Wildlife.Visitor.OWL -> for ((at, _) in starts(Wildlife.Moment.OWL)) add(sprite("owl", 30, 3, hour, at, Wildlife.Moment.OWL.length) { owl(it) })
                Wildlife.Visitor.DRAGONFLY -> for ((at, _) in starts(Wildlife.Moment.DRAGONFLY).take(3)) add(sprite("dragonfly", Wildlife.Moment.DRAGONFLY.length, 1, hour, at, Wildlife.Moment.DRAGONFLY.length) { dragonfly(it) })
            }
            wild.balloon?.let { progress ->
                val hours = if (state.hour < state.noon) 1.9f else 2.2f
                val speed = 130f / (hours * hour) * if (state.wind < 0f) -1 else 1
                add(sprite("balloon", Details.BALLOON_PERIOD, 10, every = hour, start = now, speedX = speed) { balloon(progress) })
            }
            add(if (wild.fireflies > 0.05f) sprite("fireflies", Details.FIREFLY_PERIOD, 2) { fireflies() } else null)
            for ((at, seed) in starts(Wildlife.Moment.FISH)) add(sprite("fish", Wildlife.Moment.FISH.length, 1, hour, at, Wildlife.Moment.FISH.length) { fish(Wildlife.Occurrence(it, seed)) })
            for ((at, seed) in starts(Wildlife.Moment.SHOOTING_STAR)) add(sprite("shooting star", Wildlife.Moment.SHOOTING_STAR.length, 1, hour, at, Wildlife.Moment.SHOOTING_STAR.length) { shootingStar(Wildlife.Occurrence(it, seed)) }?.behindTheMountain())
        }

        private fun ducksSwimRight() = state.date.dayOfMonth % 2 == 0

        private fun Part.behindTheMountain(): Part {
            for (frame in frames) for (y in frame.view.top..frame.view.bottom) for (x in frame.view.left..frame.view.right) {
                if (x to y !in view || !openSky[(y - view.top) * view.width + x - view.left]) frame.put(x, y, Levels.CLEAR.toInt())
            }
            return this
        }

        // ---- Falling weather ----------------------------------------------------------------------------------------

        private fun rain(): List<Falling> {
            if (state.weather.rain <= 0.05f) return emptyList()
            // Below the lines of text, down to the grass.
            val top = view.top + if (view.narrow) 30 else 44
            val area = View(view.left, top, view.width, 204 - top)
            val slant = (state.wind * 1.1f).coerceIn(-0.8f, 0.8f)
            val length = 3 + Math.round(state.weather.rain * 4.6f)
            val drops = (state.weather.rain * 215 * area.width * area.height / (276f * 160f) / 3).toInt()
            return (0..2).map { layer ->
                val tile = clear(area)
                for (i in 0 until drops) {
                    val x = (Noise.hash(i, layer, 240) * area.width).toInt()
                    val y = (Noise.hash(i, layer, 241) * area.height).toInt()
                    for (s in 0 until if (layer == 0) length - 2 else length) tile.put(area.left + Math.floorMod(x + Math.round(s * slant), area.width), top + (y + s) % area.height, if (layer == 0) 2 else 3)
                }
                val speed = 11f + layer * 3f
                Falling(tile, slant * speed, speed)
            }
        }

        private fun snow(): List<Falling> {
            if (state.weather.snow <= 0.05f) return emptyList()
            val area = View(view.left, view.top, view.width, 206 - view.top)
            val flakes = (state.weather.snow * 230 * area.width * area.height / (276f * 206f) / 3).toInt()
            return (0..2).map { layer ->
                val tile = clear(area)
                for (i in 0 until flakes) {
                    val x = (Noise.hash(i, layer, 250) * area.width).toInt()
                    val y = (Noise.hash(i, layer, 251) * area.height).toInt()
                    val size = if (layer == 2 && i % 2 == 0) 1 else 0
                    for (dy in 0..size) for (dx in 0..size) tile.put(area.left + (x + dx) % area.width, area.top + (y + dy) % area.height, 3)
                }
                val speed = 1f + layer * 0.9f
                Falling(tile, state.wind * (0.4f + speed), speed, sway = 1.5f + layer)
            }
        }

        // ---- Cutting ------------------------------------------------------------------------------------------------

        /** Brings frames of different size and place to one common rectangle. */
        private fun align(frames: List<Levels>): List<Levels> {
            val painted = frames.filter { f -> f.data.any { it != Levels.CLEAR } }.map { it.view }
            val l = painted.minOf { it.left }
            val t = painted.minOf { it.top }
            val box = View(l, t, painted.maxOf { it.right } - l + 1, painted.maxOf { it.bottom } - t + 1)
            return frames.map { f -> clear(box).also { to -> for (y in f.view.top..f.view.bottom) for (x in f.view.left..f.view.right) if (f[x, y] != Levels.CLEAR) to.put(x, y, f[x, y].toInt()) } }
        }

        /** Cuts all frames to the smallest common rectangle that still holds every painted pixel. */
        private fun crop(frames: List<Levels>): List<Levels> {
            val from = frames.first().view
            var l = Int.MAX_VALUE; var t = Int.MAX_VALUE; var r = Int.MIN_VALUE; var b = Int.MIN_VALUE
            for (f in frames) for (y in from.top..from.bottom) for (x in from.left..from.right) if (f[x, y] != Levels.CLEAR) {
                if (x < l) l = x
                if (x > r) r = x
                if (y < t) t = y
                if (y > b) b = y
            }
            if (r < l) return frames.map { clear(View(from.left, from.top, 1, 1)) }
            val box = View(l, t, r - l + 1, b - t + 1)
            return frames.map { f -> Levels(box, ByteArray(box.width * box.height) { f[box.left + it % box.width, box.top + it / box.width] }) }
        }
    }
}
