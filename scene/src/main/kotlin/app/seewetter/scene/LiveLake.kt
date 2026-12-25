package app.seewetter.scene

import kotlin.math.abs

/** The far picture as it is painted: it remembers for every pixel what stands there; see [Depth]. */
internal class FarMap(view: View) : ToneMap(view, view.top, minOf(Landscape.LAKE_END, view.bottom)) {
    val depths = ByteArray(view.width * (SHORE - view.top + 1))
    override var layer = Depth.SKY

    override fun put(x: Int, y: Int, tone: Float) {
        val i = index(x, y)
        tones[i] = tone
        if (layer >= 0) depths[i] = layer.toByte()
    }
}

/**
 * The picture down to the lake at this very moment: everything that moves is painted on the far one. It writes down
 * which pixels were touched and what they were, so that afterwards only those are looked at and put back.
 */
internal class NearMap(view: View) : ToneMap(view, view.top, minOf(Landscape.LAKE_END, view.bottom), FloatArray(0)) {
    private var depths = ByteArray(0)
    override var behind = Depth.WOODS
    var touched = IntArray(16_384)
        private set
    private var were = FloatArray(touched.size)
    var count = 0
        private set

    /** Paints on another picture from now on; what has been done to the one before stays. */
    fun on(far: FarMap) {
        tones = far.tones
        depths = far.depths
        count = 0
    }

    override fun put(x: Int, y: Int, tone: Float) {
        val i = index(x, y)
        if (behind < Depth.WOODS && y <= SHORE && depths[i] > behind) return
        if (count == touched.size) { touched = touched.copyOf(count * 2); were = were.copyOf(count * 2) }
        touched[count] = i
        were[count++] = tones[i]
        tones[i] = tone
    }

    fun undo() {
        val tones = tones
        while (count > 0) { count--; tones[touched[count]] = were[count] }
    }
}

/** Paints straight into a finished picture. */
internal class LevelMap(view: View, top: Int, var data: ByteArray) : ToneMap(view, top, view.bottom, FloatArray(0)) {
    override fun get(x: Int, y: Int): Float = data[index(x.coerceIn(left, right), y.coerceIn(top, bottom))].toFloat()

    override fun put(x: Int, y: Int, tone: Float) {
        data[index(x, y)] = level(tone, x, y)
    }
}

internal fun level(tone: Float, x: Int, y: Int): Byte = (tone + ToneMap.threshold(x, y)).toInt().coerceIn(0, 3).toByte()

/** The raster of one row, for loops that are gone through ten thousands of times. */
private class Raster4 {
    private val steps = FloatArray(4)

    fun levels(y: Int, left: Int, tones: FloatArray, from: Int, count: Int, out: ByteArray, at: Int) {
        for (i in 0..3) steps[i] = ToneMap.threshold(left + i, y)
        val steps = steps
        for (i in 0 until count) out[at + i] = Math.min(Math.max((tones[from + i] + steps[i and 3]).toInt(), 0), 3).toByte()
    }
}

/**
 * The lake as it is right now, for a screen that shows it all the time. [draw] is asked at every tick and paints what
 * moves for exactly that moment. The distance - sky, clouds, mountain, forest - is painted for the moment at which it will be
 * shown, a few rows per tick, and then taken as a whole: clouds move on by a column, the light by less than anyone can
 * see, and no tick has more work than another. After a break, when nobody has been looking, the whole picture is
 * painted at once, so that the first one shown is already the present one.
 *
 * [scene] tells sun, weather and all the rest for a moment, in milliseconds; it is asked every [CYCLE] ticks for a
 * moment as far ahead. Everything that would jump glides: weather that has changed its mind, an hour that begins, the
 * night's animals, a clock that has been set. One lake belongs to one thread.
 */
class LiveLake(val view: View, private val scene: (Long) -> SceneState) {
    /** The picture, always the same object. */
    val levels = Levels(view)
    var palette = Palettes.Noon
        private set

    /** Rows of [levels] that differ from the picture before, none if [changedTo] is smaller than [changedFrom]. */
    var changedFrom = view.top
        private set
    var changedTo = view.bottom
        private set

    /** Everything behind the lake but what flies there, as tones and as finished levels. */
    private inner class Distance {
        val far = FarMap(view)
        val sky = ByteArray(far.depths.size)
    }

    /** What is painted once per cycle: the distance, the mist and the meadow. */
    private inner class Sheet {
        val distance = Distance()

        /** The tick at which lightning strikes while this is shown, or [NEVER]. */
        var strike = NEVER
        val mist = ByteArray(view.width * (Landscape.MIST_END - Landscape.MIST_TOP + 1))
        var misty = false

        /** Meadow and reeds, standing and bent, from the first row of the lake on. */
        val meadow = Array(2) { ByteArray(view.width * (view.bottom - SHORE)) }

        /** In every row of the lake the first pixel that is seen between the grasses, and the end of the last one. */
        val shores = Array(2) { IntArray(2 * (view.bottom - SHORE)) }
        var meadowOf: Meadow? = null
        lateinit var cast: Cast
    }

    /** What the meadow looks like depends on no more than this. */
    private data class Meadow(val snow: Float, val day: Float, val frost: Boolean, val ice: Boolean, val lean: Int, val season: Int, val writing: Quiet)

    /** Everybody who paints one cycle: they share scene, light and rules, and differ in what they paint on. */
    private inner class Cast(val state: SceneState, val motion: Motion, set: Sheet) {
        val light = state.light()
        val discs = state.discs()
        private val home = Household(state)
        val wild = Wildlife(state)
        val staging = Staging(motion = motion, pace = pace, visits = visits, memory = memory)
        private val still = Staging(guests = false, motion = motion, pace = Pace(), visits = visits, memory = memory)
        val far = distance(set.distance, still)

        /** The same in the light of a flash. */
        val flaring by lazy(LazyThreadSafetyMode.NONE) { distance(checkNotNull(lit), Staging(guests = false, motion = motion, pace = Pace(flash = true), visits = visits, memory = memory)) }
        val nearby = Details(near, state, light, discs, staging, home, wild)
        val here = Landscape(near, state, light, discs, nearby, staging)
        val plants = Details(grass, state, light, discs, still, home, wild)
        val ground = Landscape(grass, state, light, discs, plants, still)
        val front = Details(whole, state, light, discs, staging, home, wild)
        val weather = WeatherLayers(whole, state, front, staging)
        val rings = WeatherLayers(near, state, nearby, staging)
        val veiled = light.mist > 0.02f
        val meadow = Meadow(state.snowCover, state.daylight, state.temperature < 0.5f, state.ice > 0.1f, ground.lean, state.date.dayOfYear * 24 + state.hour.toInt(), memory.calm.quiet)
        val wave = lerp(0.38f, 0.9f, state.breeze).toDouble()

        private fun distance(on: Distance, staging: Staging) = Landscape(on.far, state, light, discs, Details(on.far, state, light, discs, staging, home, wild), staging)
    }

    private val memory = Memory(view)
    private val pace = Pace()
    private val visits = Visits(view)
    private val near = NearMap(view)
    private val whole = LevelMap(view, view.top, levels.data)
    private val grass = LevelMap(view, SHORE + 1, ByteArray(0))
    private var shown = Sheet()
    private var next = Sheet()

    /** The distance during a flash; only there while a thunderstorm is about. Never do two cycles in a row need it. */
    private var lit: Distance? = null
    private val row = FloatArray(view.width)
    private val before = ByteArray(levels.data.size)
    private val lines = IntArray(view.height + 1)
    private val tide = Tide()

    private var tick = NEVER
    private var begun = false

    /** Ticks into the cycle, and rows of [next] that are painted already. */
    private var into = 0
    private var done = 0

    /** What a live test compares the picture with; see [SceneRenderer.tones]. */
    internal val staging get() = shown.cast.staging
    internal val state get() = shown.cast.state
    internal val beat get() = pace
    internal val ways get() = visits

    /** The distance alone, as it was last taken as a whole. */
    internal val distance get() = shown.distance.sky

    /**
     * The present picture. Returns whether it differs from the one before. [now] is the time of day, as milliseconds
     * since 1970, and decides about light and weather. [steady] is a clock that nobody sets and by which everything
     * moves; without one, a clock that is set forward looks like a break. If the time of day is set by less than ten
     * minutes, light and weather follow little by little; after a greater leap or a break all is painted anew. If the break
     * was shorter than a minute, whoever looks again still knows the weather: what was gliding then goes on from there.
     */
    fun draw(now: Long, steady: Long = now): Boolean {
        val ticks = Math.floorDiv(steady, Loop.TICK_MILLIS.toLong())
        val passed = ticks - origin - tick
        if (begun && passed == 0L) return false
        wanted = now - steady
        if (begun && passed < 0) {
            // Set back: this is the next tick nevertheless, and the time of day goes on from where it was.
            origin += passed - 1
            lead -= (passed - 1) * Loop.TICK_MILLIS
        }
        if (!begun || passed > SHORT || abs(wanted - lead) > LEAP) begin(ticks) else if (passed > PATIENCE) resume(passed.toInt()) else repeat(maxOf(passed, 1L).toInt()) { step() }
        paint()
        return compare()
    }

    /** Paints everything for this moment at the next [draw], as after a time when the lake was hidden. */
    fun forget() {
        begun = false
    }

    /**
     * Keeps the sky calm in [areas], given in scene pixels like those of [view]: writing stands there. They replace the
     * areas before and may change at any time: clouds and stars make room within a minute, and come back just as softly.
     * Before the first picture and after a break it is done at once. Rain and snow thin out towards the writing as well, no
     * flowers grow behind it, and sun and moon step back while they pass there.
     */
    fun calm(areas: List<Areas.Field>) = memory.calm.around(Quiet.around(areas))

    /** Tick 0 in ticks of the steady clock. */
    private var origin = 0L

    /** How far the time of day is ahead of the steady clock, for the lake and in truth, in milliseconds. */
    private var lead = 0L
    private var wanted = 0L

    private fun millis(tick: Int) = (origin + tick) * Loop.TICK_MILLIS + lead

    /** Everything at once, for this very tick. */
    private fun begin(ticks: Long) {
        // Until the end of this nothing has to glide.
        begun = false
        val passed = if (tick == NEVER) 0 else (ticks - origin - tick).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
        // The clock decides where in the longest rhythm of the picture the ticks begin.
        origin = Math.floorDiv(ticks, RHYTHM) * RHYTHM
        tick = (ticks - origin).toInt()
        lead = wanted
        val state = tide.settle(scene(millis(tick)))
        whole(state, tide.drift(state, passed.toDouble(), true, memory.calm.quiet), passed, true)
        visits.step(tick)
        finish()
        begun = true
    }

    /** All at once as well, but as if the lake had gone on by itself for so many ticks. */
    private fun resume(passed: Int) {
        begun = false
        // What is shown was made for the beginning of its cycle, and what drifts has been worked out for the end of it.
        val since = into + passed
        tick += passed
        val state = tide.follow(scene(millis(tick)), shown.cast.state, since * Loop.TICK_MILLIS / 3_600_000f, since / CYCLE.toFloat())
        whole(state, tide.drift(state, (since - CYCLE).toDouble(), false, memory.calm.quiet), passed, false)
        for (t in tick - passed + 1..tick) visits.step(t)
        finish()
        begun = true
    }

    private fun whole(state: SceneState, motion: Motion, passed: Int, atOnce: Boolean) {
        pace.tick = tick
        pace.wave += passed * lerp(0.38f, 0.9f, state.breeze).toDouble()
        pace.smoke += passed * SMOKE
        pace.snow += passed * state.wind.toDouble()
        pace.flash = false
        plan(state, motion, tick, false)
        visits.ask(next.cast.wild, state, atOnce)
    }

    /** One tick on: everything moves, and a few rows of the next distance are painted. */
    private fun step() {
        tick++
        into++
        val cast = shown.cast
        pace.tick = tick
        pace.wave += cast.wave
        pace.smoke += SMOKE
        pace.snow += cast.state.wind
        visits.step(tick)
        // As many rows as belong to this tick, each weighed by its work.
        val due = lines[view.height].toLong() * into / CYCLE
        while (done < view.height && lines[done] < due) {
            var end = done + 1
            while (end < view.height && lines[end] < due) end++
            rows(done, end)
            done = end
        }
        if (into == CYCLE) finish()
        // Real lightning flickers: a short stroke, a pause of one tick, a longer one.
        val strike = shown.strike
        pace.flash = strike != NEVER && (tick == strike || tick == strike + 2 || tick == strike + 3)
        if (pace.flash) pace.bolt = strike / STORM
    }

    /** When lightning strikes in the cycle that begins with tick [first], soon enough to be over at its end; or [NEVER]. */
    private fun strike(first: Int, thunder: Float): Int {
        if (thunder <= 0.3f) return NEVER
        for (slot in first / STORM..(first + CYCLE - 1) / STORM) {
            val at = slot * STORM + 10 + (Noise.hash(slot, 1, 233) * (STORM - 20)).toInt()
            if (at in first until first + CYCLE && Noise.hash(slot, 2, 233) < thunder) return minOf(at, first + CYCLE - 4)
        }
        return NEVER
    }

    /** Begins with the distance for [state], which is shown from tick [first] on; lightning only strikes if it has been [foreseen]. */
    private fun plan(state: SceneState, motion: Motion, first: Int, foreseen: Boolean) {
        val set = next
        set.strike = if (foreseen) strike(first, state.weather.thunder) else NEVER
        if (set.strike != NEVER && lit == null) lit = Distance()
        set.cast = Cast(state, motion, set)
        set.misty = set.cast.veiled
        into = 0
        done = 0
        val fresh = set.cast.meadow != shown.meadowOf
        set.meadowOf = if (fresh) set.cast.meadow else null
        // What a row costs, about in microseconds.
        val cloudy = state.weather.clouds > 0f && state.weather.cover < 0.85f && state.weather.fog < 0.85f
        var sum = 0
        for (i in 0 until view.height) {
            val y = view.top + i
            lines[i] = sum
            val sky = when {
                y >= 105 -> 6
                y >= 50 -> if (cloudy) 8 else 5
                else -> 3
            }
            sum += (if (y > SHORE) if (fresh) 3 else 0 else if (set.strike != NEVER) 2 * sky else sky) + if (set.misty && y in Landscape.MIST_TOP..Landscape.MIST_END) 3 else 0
        }
        // The last tick has the exchange to do as well.
        lines[view.height] = sum + 45
    }

    /** Paints the rows from [from] until [until], counted from the top, of the next distance. */
    private fun rows(from: Int, until: Int) {
        val set = next
        val cast = set.cast
        val top = view.top + from
        val bottom = view.top + until - 1
        if (set.misty) for (y in maxOf(top, Landscape.MIST_TOP)..minOf(bottom, Landscape.MIST_END)) cast.far.mistRow(y, set.mist, (y - Landscape.MIST_TOP) * view.width)
        if (top <= SHORE) {
            for (y in top..minOf(bottom, SHORE)) memory.calm.follow(y, !begun)
            distance(set, set.distance, cast.far, top, minOf(bottom, SHORE))
            if (set.strike != NEVER) lit?.let { distance(set, it, cast.flaring, top, minOf(bottom, SHORE)) }
        }
        if (bottom > SHORE && set.meadowOf != null) for (bent in 0..1) {
            grass.data = set.meadow[bent]
            grass.first = maxOf(top, SHORE + 1)
            grass.last = bottom
            grass.data.fill(Levels.CLEAR, grass.index(view.left, grass.first), grass.index(view.left, bottom) + view.width)
            cast.ground.foreground(if (bent == 0) 0 else cast.ground.lean)
            cast.plants.plants()
            for (y in grass.first..minOf(bottom, Landscape.LAKE_END)) {
                val row = grass.index(view.left, y)
                var a = 0
                var b = view.width
                while (a < b && grass.data[row + a] != Levels.CLEAR) a++
                while (b > a && grass.data[row + b - 1] != Levels.CLEAR) b--
                set.shores[bent][2 * (y - SHORE - 1)] = a
                set.shores[bent][2 * (y - SHORE - 1) + 1] = b
            }
        }
        if (cast.state.ice > 0.02f) for (y in maxOf(top, SHORE + 1)..minOf(bottom, Landscape.LAKE_END)) memory.water.freeze(y)
    }

    private fun distance(set: Sheet, on: Distance, scenery: Landscape, top: Int, bottom: Int) {
        val far = on.far
        val sky = on.sky
        far.first = top
        far.last = bottom
        far.depths.fill(0, far.index(view.left, top), far.index(view.left, bottom + 1))
        far.layer = Depth.SKY
        scenery.scenery()
        for (y in top..bottom) {
            val at = far.index(view.left, y)
            raster.levels(y, view.left, far.tones, at, view.width, sky, at)
            if (set.misty && y >= Landscape.MIST_TOP) for (x in view.left..view.right) sky[at + x - view.left] = level(veil(set, x, y, far.tones[at + x - view.left]), x, y)
            else if (y >= Details.HAZE_TOP) for (x in maxOf(Details.HAZE_LEFT, view.left)..minOf(Details.HAZE_RIGHT, view.right)) sky[at + x - view.left] = level(veil(set, x, y, far.tones[at + x - view.left]), x, y)
        }
    }

    /** Mist, and lamps that glow in it. */
    private fun veil(set: Sheet, x: Int, y: Int, tone: Float): Float {
        var t = tone
        if (set.misty && y >= Landscape.MIST_TOP && y <= Landscape.MIST_END) t = lerp(t, set.cast.light.skyLow, (set.mist[(y - Landscape.MIST_TOP) * view.width + x - view.left].toInt() and 255) * Memory.VEIL)
        return if (y >= Details.HAZE_TOP) set.cast.nearby.hazy(x, y, t) else t
    }

    /** The next distance is finished and becomes the one that is shown; the one after it is planned. */
    private fun finish() {
        if (done < view.height) rows(done, view.height)
        val set = next
        next = shown
        shown = set
        if (set.meadowOf == null) for (bent in 0..1) {
            // Nothing has changed in the meadow.
            val same = next.meadow[bent]; next.meadow[bent] = set.meadow[bent]; set.meadow[bent] = same
            val shores = next.shores[bent]; next.shores[bent] = set.shores[bent]; set.shores[bent] = shores
        }
        if (set.meadowOf == null) set.meadowOf = set.cast.meadow
        palette = set.cast.light.palette
        near.on(set.distance.far)
        exchanged = true
        flashed = false
        val turn = (wanted - lead).coerceIn(-SLEW, SLEW)
        lead += turn
        val ahead = tide.follow(scene(millis(tick + CYCLE)), set.cast.state, (CYCLE * Loop.TICK_MILLIS + turn) / 3_600_000f)
        if (ahead.weather.thunder <= 0.3f && set.strike == NEVER) lit = null
        plan(ahead, tide.drift(ahead, CYCLE.toDouble(), false, memory.calm.quiet), tick + CYCLE, true)
        visits.ask(set.cast.wild, set.cast.state, false)
    }

    private fun paint() {
        val set = shown
        val cast = set.cast
        val near = near
        val out = levels.data
        val width = view.width
        out.copyInto(before)
        // What moved in the picture before is taken back.
        near.undo()
        val distance = if (pace.flash) checkNotNull(lit) else set.distance
        if (pace.flash || flashed) near.on(distance.far)
        flashed = pace.flash
        val shore = distance.sky.size
        distance.sky.copyInto(out)
        val bent = if (cast.here.sway == 0) 0 else 1
        val meadow = set.meadow[bent]
        meadow.copyInto(out, shore)

        near.behind = Depth.SKY
        cast.here.heaven()
        near.behind = Depth.DISC
        cast.nearby.plane()
        near.behind = Depth.LOW_CLOUD
        cast.nearby.inTheAir()
        near.behind = Depth.WOODS
        cast.here.house()
        cast.here.smoke()
        cast.nearby.shore()

        lake(set, out, meadow, set.shores[bent])
        cast.rings.rings()
        cast.nearby.onTheWater()
        cast.here.boat()
        cast.here.jetty()
        cast.nearby.catOnJetty()
        val left = view.left
        val top = view.top
        // Above all that moves only a new distance changes anything.
        var highest = shore
        for (n in 0 until near.count) highest = minOf(highest, near.touched[n])
        val weather = cast.state.weather
        val calmTo = if (exchanged || flashed || weather.rain > 0f || weather.snow > 0f) 0 else highest / width
        still = minOf(calmTo, reached)
        reached = calmTo
        exchanged = false
        for (n in 0 until near.count) {
            val i = near.touched[n]
            val x = left + i % width
            val y = top + i / width
            if (y <= SHORE || meadow[i - shore] == Levels.CLEAR) out[i] = level(veil(set, x, y, near.tones[i]), x, y)
        }
        cast.front.nearby()
        cast.weather.paint()
    }

    /** Whether the picture before was painted in the light of a flash. */
    private var flashed = false

    /** So many rows at the top are the same as in the picture before, and as in the one after it if nothing moves there. */
    private var still = 0
    private var reached = 0

    /** Whether there is another distance than in the picture before. */
    private var exchanged = true

    private val raster = Raster4()

    private fun lake(set: Sheet, out: ByteArray, meadow: ByteArray, shores: IntArray) {
        val width = view.width
        val water = memory.water
        val surface = set.cast.here.mirror
        val low = set.cast.light.skyLow
        for (y in SHORE + 1..minOf(Landscape.LAKE_END, view.bottom)) {
            val nr = y - SHORE - 1
            val from = shores[2 * nr]
            val until = shores[2 * nr + 1]
            if (from >= until) continue
            water.row(y, surface, near, pace.wave, row, from, until)
            if (set.misty && y <= Landscape.MIST_END) {
                val mist = (y - Landscape.MIST_TOP) * width
                for (i in from until until) row[i] = lerp(row[i], low, (set.mist[mist + i].toInt() and 255) * Memory.VEIL)
            }
            val base = (y - view.top) * width
            raster.levels(y, view.left + from, row, from, until - from, out, base + from)
            // The grasses in front of it.
            val grass = nr * width
            if (y > GRASS) for (i in from until until) if (meadow[grass + i] != Levels.CLEAR) out[base + i] = meadow[grass + i]
        }
    }

    private fun compare(): Boolean {
        val now = levels.data
        val width = view.width
        var from = still
        while (from < view.height && same(now, from * width, width)) from++
        var to = view.height - 1
        while (to > from && same(now, to * width, width)) to--
        changedFrom = view.top + from
        changedTo = if (from == view.height) view.top - 1 else view.top + to
        return from < view.height
    }

    private fun same(now: ByteArray, at: Int, width: Int): Boolean {
        val before = before
        val end = at + width
        if (at < 0 || end > now.size || end > before.size) throw IndexOutOfBoundsException()
        var unlike = 0
        for (i in at until end) unlike = unlike or (now[i].toInt() xor before[i].toInt())
        return unlike == 0
    }

    private companion object {
        const val NEVER = Int.MIN_VALUE

        /** Ticks after which a new distance is shown. In a gale clouds move by a column in that time. */
        const val CYCLE = 10

        /** So many ticks may be made up for one by one; after more than that nobody expects them to. */
        const val PATIENCE = 25

        /** After so many it is a break in which anything may have happened. A little less than a minute, for at rest some hosts ask once in a minute. */
        const val SHORT = 275

        /** Milliseconds by which a clock may be set, or be wrong, without the picture being painted anew. */
        const val LEAP = 600_000L

        /** So many milliseconds of them are caught up with in a cycle: the sun then moves three times as fast, or backwards. */
        const val SLEW = 4000L

        /** Ticks in which every rhythm of the picture has run a whole number of times: eight hours. */
        const val RHYTHM = 144_000L

        /** Rows that smoke rises in a tick. */
        const val SMOKE = 0.38

        /** Down to this row nothing grows in front of the lake. */
        const val GRASS = 148

        /** At most one flash of lightning in so many ticks. */
        const val STORM = 100
    }
}

/**
 * Keeps the live lake from jumping: every value of the weather may only change so fast, and ways are added up. When
 * nobody is looking everything is allowed to happen at once.
 */
internal class Tide {
    private var clouds = Double.NaN
    private var cover = 0.0
    private var mist = 0.0
    private var lightX = 84f
    private var lightPower = 0f
    private var boat = 112f
    private var ashore = false
    private var yard = Yard()
    private var paleSun = 0f
    private var paleMoon = 0f

    private fun SceneState.lawful() = if (preferences.shows(Feature.ICE)) this else copy(ice = 0f)

    /** With the sun of the day whose noon is nearest: at half past midnight in June that may still be yesterday's. */
    private fun SceneState.sunny(): SceneState = (Math.round((hour - noon) / 24f) * 24f).let { copy(tick = 0, flash = false, quiet = Quiet.None, sunrise = sunrise + it, sunset = sunset + it, live = true) }

    fun settle(wanted: SceneState): SceneState = wanted.lawful().sunny()

    /** The scene for the next cycle, or for so many [cycles] later, [hours] after the [last]: where the forecast has led by then, but no further away than can be done in that time. */
    fun follow(wanted: SceneState, last: SceneState, hours: Float, cycles: Float = 1f): SceneState {
        // All of a value changes in ten minutes at the fastest; snow takes two hours and ice five.
        fun near(from: Float, to: Float, step: Float = 1f / 300) = to.coerceIn(from - step * cycles, from + step * cycles)
        val aim = wanted.lawful().sunny()
        // The clock may have been changed for summer or winter, and another day of the sun may have begun. What counts
        // is how long ago the sun rose and how soon it will set; from day to day, that is a few minutes more or less.
        val clock = aim.hour - last.hour - hours
        val shift = clock + Math.round((aim.noon - last.noon - clock) / 24f) * 24f
        val a = aim.weather
        val b = last.weather
        return aim.copy(
            weather = Weather(near(b.clouds, a.clouds), near(b.cover, a.cover), near(b.rain, a.rain), near(b.snow, a.snow), near(b.fog, a.fog), near(b.thunder, a.thunder)),
            temperature = near(last.temperature, aim.temperature, 0.1f), wind = near(last.wind, aim.wind), snowCover = near(last.snowCover, aim.snowCover, 1f / 3600), ice = near(last.ice, aim.ice, 1f / 9000),
            sunrise = near(last.sunrise + shift, aim.sunrise, SUN), sunset = near(last.sunset + shift, aim.sunset, SUN),
        )
    }

    /** How far everything has travelled when [state] is shown, [ticks] after the last time, with writing where it is [quiet]. */
    fun drift(state: SceneState, ticks: Double, atOnce: Boolean, quiet: Quiet = Quiet.None): Motion {
        if (clouds.isNaN()) {
            // Every day begins with another sky.
            val day = state.date.toEpochDay().toInt()
            clouds = Noise.hash(day, 1, 940) * 2000.0
            cover = Noise.hash(day, 2, 940) * 2000.0
            mist = Noise.hash(day, 3, 940) * 2000.0
        }
        clouds += ticks * CLOUDS * state.wind
        cover += ticks * CLOUDS * state.wind
        // Mist creeps against the wind that is hardly there.
        mist += ticks * MIST * if (abs(state.wind) < 0.1f) 0.1f else state.wind
        val discs = state.discs()
        val sun = discs.firstOrNull { !it.moon }
        val moon = discs.firstOrNull { it.moon }
        val disc = if (sun != null && sun.y < 118f) sun else moon ?: sun
        val x = disc?.x ?: lightX
        val power = disc?.let { it.visible * it.glow } ?: 0f
        val mooring = Landscape.mooring(state, discs)
        if (atOnce) {
            lightX = x; lightPower = power; boat = mooring
        } else {
            val t = ticks.toFloat()
            lightX = x.coerceIn(lightX - t * 0.15f, lightX + t * 0.15f)
            lightPower = power.coerceIn(lightPower - t * 0.003f, lightPower + t * 0.003f)
            boat = mooring.coerceIn(boat - t * 0.1f, boat + t * 0.1f)
        }
        // The boat is taken out of the water while nobody looks, or in the small hours.
        if (atOnce || state.hour in 3f..4f) ashore = state.ice > 0.25f
        val goal = Yard.of(Household(state), ashore)
        yard = if (atOnce) goal else yard.towards(goal, ticks.toFloat() / Loop.TICKS_PER_HOUR)
        fun pale(disc: Disc?, was: Float) = (if (disc == null) 0f else quiet.hides(disc.x, disc.y, disc.radius)).let { if (atOnce) it else it.coerceIn(was - ticks.toFloat() * PALING, was + ticks.toFloat() * PALING) }
        paleSun = pale(sun, paleSun)
        paleMoon = pale(moon, paleMoon)
        return Motion(clouds, cover, mist, lightX, lightPower, boat, yard, paleSun, paleMoon)
    }

    private companion object {
        /** Columns per tick in a storm. */
        const val CLOUDS = 0.1
        const val MIST = 0.1

        /** Sun and moon step back behind writing within a minute and a half at the fastest. */
        const val PALING = 1f / 450

        /** Hours by which the sun may be faster or slower in a cycle: it catches up on five minutes in two and a half. */
        const val SUN = 1f / 900
    }
}
