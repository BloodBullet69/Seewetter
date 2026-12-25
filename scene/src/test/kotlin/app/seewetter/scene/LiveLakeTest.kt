package app.seewetter.scene

import java.time.LocalDate
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LiveLakeTest {
    private val view = LiveBench.view
    private val start = 1_800_000_000_000L

    /** What the live lake shows, painted plainly from back to front on an empty map. */
    private fun plain(lake: LiveLake) = SceneRenderer.tones(lake.state, lake.view, lake.staging).levels()

    private fun differing(a: Levels, b: Levels) = a.data.indices.filter { a.data[it] != b.data[it] }

    private fun where(all: List<Int>) = all.take(12).joinToString { "${view.left + it % view.width},${view.top + it / view.width}" }

    /** Any weather at any time, also those that hardly ever meet. */
    private fun anything(nr: Int): SceneState = Random(nr).run {
        val kinds = LiveBench.scenes.values.map { it.weather }
        val length = 6f + nextFloat() * 11f
        SceneState(
            hour = nextFloat() * 24f, sunrise = 12.6f - length / 2, sunset = 12.6f + length / 2, weather = kinds.random(this).towards(kinds.random(this), if (nextBoolean()) nextFloat() else 0f),
            moonPhase = nextFloat(), temperature = nextFloat() * 40f - 12f, wind = nextFloat() * 2f - 1f, date = LocalDate.of(2026, 1, 1).plusDays(nextLong(500)),
            snowCover = if (nextInt(3) == 0) nextFloat() else 0f, ice = if (nextInt(3) == 0) nextFloat() else 0f, preferences = Preferences(Frequency(nextInt(101))),
        )
    }

    @Test
    fun `every picture is the whole picture of its moment`() {
        val states = LiveBench.scenes.toList() + (0 until 40).map { "random $it" to anything(it) }
        states.parallelStream().forEach { (name, state) ->
            val lake = LiveLake(view, LiveBench.running(state, start))
            var worst = emptyList<Int>()
            for (tick in 0..70) {
                lake.draw(start + tick * 200L)
                if (tick > 12 && tick % 3 != 0) continue
                val wrong = differing(lake.levels, plain(lake))
                if (wrong.size > worst.size) worst = wrong
            }
            // A star that shines through the thin edge of a cloud may differ, nothing else.
            if (worst.isNotEmpty()) println("$name: ${worst.size} at ${where(worst)}")
            assertTrue(worst.size <= 12, "$name: ${worst.size} pixels differ at ${where(worst)}")
        }
    }

    @Test
    fun `other screens work as well`() {
        for (shape in listOf(View.Whole, View.desktop(640, 360, true), View.desktop(480, 270, false), View(20, 30, 200, 160, false), View.desktop(720, 288, false), View(-300, -60, 900, 270, false))) for (name in listOf("storm", "animals", "snow", "darknight")) {
            val lake = LiveLake(shape, LiveBench.running(LiveBench.scenes.getValue(name), start))
            for (tick in 0..40) lake.draw(start + tick * 200L)
            assertTrue(differing(lake.levels, plain(lake)).size <= 12, "$name on ${shape.width} by ${shape.height}")
        }
    }

    @Test
    fun `lightning is gone without a trace`() {
        val lake = LiveLake(view, LiveBench.running(LiveBench.scenes.getValue("storm"), start))
        var flashes = 0
        for (tick in 0..2000) {
            lake.draw(start + tick * 200L)
            if (lake.beat.flash) flashes++
            if (lake.beat.flash || tick % 100 == 0) assertEquals(0, differing(lake.levels, plain(lake)).size, "tick $tick, flash ${lake.beat.flash}")
        }
        assertTrue(flashes in 15..60, "$flashes flashes")
    }

    /** While a storm gathers or clears away sun and moon are half hidden, and so are they in the light of a flash. */
    @Test
    fun `lightning leaves no hole where sun or moon are hidden`() {
        val storm = Weather(clouds = 1f, cover = 0.45f, rain = 0.4f, thunder = 1f)
        val day = SceneState(14f, weather = storm, date = LocalDate.of(2026, 5, 2), wind = 0.9f)
        listOf("sun" to day, "low sun" to day.copy(hour = 19f), "moon" to day.copy(hour = 23.5f), "veiled" to day.copy(weather = storm.copy(cover = 0.7f, fog = 0.3f))).parallelStream().forEach { (name, state) ->
            // The sky clears and closes again within twenty minutes.
            val scene = LiveBench.running(state, start)
            val lake = LiveLake(view) { now -> scene(now).let { it.copy(weather = it.weather.copy(cover = it.weather.cover + 0.15f * kotlin.math.sin((now - start) / 190_000f))) } }
            var flashes = 0
            for (tick in 0..4000) {
                lake.draw(start + tick * 200L)
                if (!lake.beat.flash) continue
                flashes++
                val wrong = differing(lake.levels, plain(lake))
                assertTrue(wrong.size <= 12, "$name: ${wrong.size} pixels differ at ${where(wrong)}")
            }
            assertTrue(flashes > 60, "$flashes flashes")
        }
    }

    @Test
    fun `the sky keeps calm around writing and makes room softly`() {
        val fields = listOf(Areas.Field(290f, 0f, 380f, 50f), Areas.Field(265f, 60f, 340f, 78f))
        val inside = (300..370).flatMap { x -> (5..45).map { y -> x to y } }
        listOf("darknight", "partly", "overcast", "noon").parallelStream().forEach { name ->
            val scene = LiveBench.running(LiveBench.scenes.getValue(name).copy(wind = -0.05f), start)
            val (free, calm, late) = List(3) { LiveLake(view, scene) }
            calm.calm(fields)
            val steps = ArrayList<Int>()
            for (tick in 0..2100) {
                val old = late.levels.data.copyOf()
                for (lake in listOf(free, calm, late)) lake.draw(start + tick * 200L)
                if (tick == 0) assertTrue(differing(calm.levels, plain(calm)).size <= 12)
                if (tick in 1..1100) steps += old.indices.count { old[it] != late.levels.data[it] }
                if (tick == 200) late.calm(fields)
                // It has been told of the writing later, and in the end nobody can tell.
                if (tick == 1100) { assertEquals(0, differing(calm.levels, late.levels).size, name); late.calm(emptyList()) }
            }
            assertEquals(0, differing(free.levels, late.levels).size, name)
            assertTrue(steps.drop(200).max() <= steps.take(200).max() * 1.5 + 150, "$name: ${steps.drop(200).max()} pixels at once, usually up to ${steps.take(200).max()}")
            fun bright(lake: LiveLake) = inside.count { (x, y) -> lake.levels[x, y] > 1 }
            fun clouds(lake: LiveLake) = (270..335).sumOf { x -> (62..76).count { y -> lake.levels[x, y] > 2 } }
            println("$name: ${bright(free)} and ${clouds(free)} bright pixels behind the writing, now ${bright(calm)} and ${clouds(calm)}")
            if (name == "partly") assertTrue(clouds(free) > 100 && clouds(calm) < clouds(free) / 10, "${clouds(calm)} of ${clouds(free)} pixels of cloud are still behind the writing")
            assertTrue(bright(calm) <= if (name == "darknight") 0 else 20, "$name: ${bright(calm)} bright pixels behind the writing")
        }
    }

    @Test
    fun `nothing falls through writing and nothing blooms behind it`() {
        val desktop = View.desktop(512, 288, true)
        val sky = Areas.Field(330f, 3f, 385f, 54f)
        val meadow = Areas.Field(240f, 208f, 385f, 261f)
        fun bright(lake: LiveLake, field: Areas.Field) = (field.left.toInt() until field.right.toInt()).sumOf { x -> (field.top.toInt() until field.bottom.toInt()).count { y -> lake.levels[x, y] > 2 } }
        for (name in listOf("rain", "snow", "noon")) {
            val scene = LiveBench.running(LiveBench.scenes.getValue(name), start)
            val (free, calm) = List(2) { LiveLake(desktop, scene) }
            calm.calm(listOf(sky, meadow))
            val field = if (name == "noon") meadow else sky
            var (before, now) = 0 to 0
            for (tick in 0..300) {
                for (lake in listOf(free, calm)) lake.draw(start + tick * 200L)
                before += bright(free, field)
                now += bright(calm, field)
            }
            println("$name: $now bright pixels behind the writing, without it $before")
            assertTrue(before > 1000 && now == 0, "$name: $now bright pixels behind the writing, without it $before")
        }
    }

    /** While the lake is hidden writing may be moved and the weather may change: nobody sees that happen afterwards. */
    @Test
    fun `after a break the sky is calm at once`() {
        val scene = LiveBench.running(LiveBench.scenes.getValue("partly"), start)
        val fields = listOf(Areas.Field(265f, 60f, 340f, 78f))
        val (told, moved) = List(2) { LiveLake(view, scene) }
        told.calm(fields)
        for (lake in listOf(told, moved)) lake.draw(start)
        moved.calm(fields)
        for (tick in 0..30) for (lake in listOf(told, moved)) lake.draw(start + 3_600_000 + tick * 200L)
        assertEquals(0, differing(told.levels, moved.levels).size)
    }

    /** Were the calm to creep in everywhere at once, clouds would shrink to the balls they are made of. */
    @Test
    fun `calm spreads pixel by pixel`() {
        val calm = Calm(view)
        val places = listOf(Quiet.around(listOf(Areas.Field(100f, 0f, 160f, 50f))), Quiet.around(listOf(Areas.Field(110f, 5f, 170f, 55f))))
        fun turn() { for (y in view.top..SHORE) calm.follow(y, false) }
        fun all(of: (Int, Int) -> Boolean) = (view.top..SHORE).all { y -> (view.left..view.right).all { x -> of(x, y) } }
        calm.around(places[0])
        repeat(Calm.TURNS / 2) { turn() }
        assertTrue(all { x, y -> calm.closeness(x, y).let { it == 0f || it == places[0].closeness(x, y) } })
        assertEquals(0.5f, (0..49).sumOf { y -> (100..159).count { x -> calm.closeness(x, y) > 0f } } / 3000f, 0.1f)
        // Somebody drags it on and on, and lets go of it: no pixel is left behind.
        repeat(200) { calm.around(places[it % 2]); turn() }
        calm.around(places[1])
        repeat(Calm.TURNS) { turn() }
        assertTrue(all { x, y -> calm.closeness(x, y) == places[1].closeness(x, y) })
    }

    @Test
    fun `sun and moon step back behind writing`() {
        for ((name, state) in listOf("sun" to LiveBench.scenes.getValue("noon"), "moon" to SceneState(23.6f, weather = Weather.Clear.copy(clouds = 0f), moonPhase = 0.5f))) {
            val scene = LiveBench.running(state, start)
            val (free, early, late) = List(3) { LiveLake(view, scene) }
            val disc = scene(start).discs().first { it.moon == (name == "moon") }
            fun field(x: Float) = listOf(Areas.Field(x - 25f, disc.y - 20f, x + 25f, disc.y + 10f))
            // Not where the summit stands before the moon.
            fun glaring(lake: LiveLake) = (-12..6).sumOf { dx -> (-12..0).count { dy -> lake.levels[(disc.x + dx).toInt(), (disc.y + dy).toInt()] > 2 } }
            early.calm(field(disc.x))
            val steps = ArrayList<Int>()
            for (tick in 0..700) {
                val old = late.levels.data.copyOf()
                for (lake in listOf(free, early, late)) lake.draw(start + tick * 200L)
                if (tick > 0) steps += old.indices.count { old[it] != late.levels.data[it] }
                if (tick == 100) late.calm(field(disc.x))
                if (tick == 0) assertTrue(glaring(early) == 0 && differing(early.levels, plain(early)).size <= 12, "$name: ${glaring(early)} glaring pixels")
            }
            assertTrue(glaring(free) > 120 && glaring(late) == 0, "$name: ${glaring(free)} and ${glaring(late)} glaring pixels")
            assertEquals(0, differing(early.levels, late.levels).size, name)
            println("$name: up to ${steps.drop(100).max()} pixels at once, before up to ${steps.take(100).max()}")
            assertTrue(steps.drop(100).max() <= steps.take(100).max() * 1.5 + 150, "$name: ${steps.drop(100).max()} pixels at once, usually up to ${steps.take(100).max()}")
            // Far away it shines as ever.
            late.calm(field(disc.x + 90f))
            for (tick in 701..1300) for (lake in listOf(free, late)) lake.draw(start + tick * 200L)
            assertEquals(glaring(free), glaring(late), name)
        }
    }

    /** Whoever covers the lake for a moment while clouds gather does not find another day behind it. */
    @Test
    fun `after a short break the weather goes on from where it was`() {
        fun lake() = LiveLake(view) { now -> LiveBench.scenes.getValue("noon").copy(hour = 12.5f + (now - start) / 3_600_000f, weather = if (now < start + 4000) Weather.Partly else Weather.HeavyRain, snowCover = 0f, wind = -0.4f) }
        for (hidden in listOf(7_000L, 20_000L, 54_000L, 90_000L)) {
            val (seen, covered) = List(2) { lake() }
            val from = start + 180_000
            for (now in start..from step 200) { seen.draw(now); covered.draw(now) }
            for (now in from + 200..from + hidden step 200) seen.draw(now)
            covered.draw(from + hidden)
            val (a, b) = seen.state.weather to covered.state.weather
            if (hidden > 60_000) assertEquals(Weather.HeavyRain, b) else {
                for ((x, y) in listOf(a.rain to b.rain, a.cover to b.cover, a.clouds to b.clouds)) assertEquals(x, y, 1f / 150, "after $hidden")
                // What does not move by itself has got as far in both.
                val sky = share(seen.levels, covered.levels, view.top..80)
                assertTrue(sky < 0.01f, "$sky of the sky differ after $hidden")
            }
            assertTrue(differing(covered.levels, plain(covered)).size <= 12)
        }
    }

    @Test
    fun `a desktop shows the whole composition`() {
        assertEquals(listOf(-118, -14, 512, 288), View.desktop(512, 288, true).run { listOf(left, top, width, height) })
        for (width in listOf(480, 512, 640, 688, 720)) for (height in listOf(200, 270, 288, 300, 360)) for (strip in listOf(true, false)) {
            val view = View.desktop(width, height, strip)
            // The summit with some sky above it, all of the water in front, the house in the middle.
            assertTrue(view.top <= 40 && view.bottom >= Landscape.LAKE_END && view.left < 0 && view.right > SCENE_WIDTH)
            assertTrue(strip || height < 240 || view.bottom < View.desktop(width, height, true).bottom - 30)
        }
    }

    @Test
    fun `it tells which rows have changed`() {
        LiveBench.scenes.toList().parallelStream().forEach { (name, state) ->
            val lake = LiveLake(view, LiveBench.running(state, start))
            lake.draw(start)
            var i = 0
            for (tick in generateSequence(1) { it + 1 + (if (it % 7 == 0) 7 else 0) }.takeWhile { it < 900 }) {
                val old = Levels(view, lake.levels.data.copyOf())
                val changed = lake.draw(start + tick * 200L)
                val rows = differing(old, lake.levels).map { view.top + it / view.width }
                assertEquals(rows.isNotEmpty(), changed, name)
                if (changed) { assertEquals(rows.first(), lake.changedFrom, "$name ${i++}"); assertEquals(rows.last(), lake.changedTo, name) }
            }
        }
    }

    private fun share(a: Levels, b: Levels, rows: IntRange, columns: IntRange = view.left..view.right): Float {
        var n = 0
        for (y in rows) for (x in columns) if (a[x, y] != b[x, y]) n++
        return n / (rows.count() * columns.count()).toFloat()
    }

    /** The first moment has no waves yet, as the widget at tick 0; so the two may be laid over each other. */
    @Test
    fun `it is the lake of the widget`() {
        for ((name, state) in LiveBench.scenes) {
            // Clouds stand elsewhere, thin snow lies otherwise, and guests come and go in their own way.
            val calm = state.copy(weather = state.weather.copy(clouds = 0f), snowCover = 0f, preferences = Preferences(Frequency.NEVER))
            val lake = LiveLake(view, LiveBench.running(calm, start)).also { it.draw(start) }
            val widget = SceneRenderer.landscape(calm, view)
            assertEquals(widget.palette, lake.palette, name)
            // Drops, flakes and mist are elsewhere, too.
            val veiled = calm.weather.rain + calm.weather.snow > 0f || calm.light().mist > 0.02f
            val land = share(lake.levels, widget.levels, 108..SHORE)
            val water = share(lake.levels, widget.levels, SHORE + 1..200)
            println("$name: land %.4f, water %.4f".format(land, water))
            assertTrue(land < if (veiled) 0.15f else 0.03f, "$name: $land of the land differs")
            assertTrue(water < if (veiled) 0.16f else 0.06f, "$name: $water of the water differs")
        }
    }

    @Test
    fun `after hours the first picture is already the present one`() {
        for (state in LiveBench.scenes.values) {
            val scene = LiveBench.running(state, start)
            val lake = LiveLake(view, scene)
            for (tick in 0..25) lake.draw(start + tick * 200L)
            val later = start + 5 * 3_600_000L + 123
            lake.draw(later)
            assertEquals(scene(later).hour, lake.state.hour, 0.001f)
            assertEquals(scene(later).copy(tick = 0, flash = false).weather, lake.state.weather)
            assertTrue(differing(lake.levels, plain(lake)).size <= 12)
            // The clock may also be set back.
            lake.draw(start)
            assertEquals(state.hour, lake.state.hour, 0.001f)
        }
    }

    @Test
    fun `what is hidden for a moment is made up for`() {
        val scene = Days.spring()
        val (smooth, rough) = List(2) { LiveLake(view, scene) }
        for (tick in 0..400) smooth.draw(start + tick * 200L)
        var tick = 0
        val random = Random(5)
        rough.draw(start)
        while (tick < 400) { tick = minOf(tick + 1 + random.nextInt(20), 400); rough.draw(start + tick * 200L) }
        assertEquals(0, differing(smooth.levels, rough.levels).size)
        assertTrue(!rough.draw(start + 400 * 200L + 150), "the same tick is not painted twice")
    }

    /**
     * Hours in which much changes: dawn, a front that passes, dusk, midnight. The distance changes little from cycle to
     * cycle, land and lake from tick to tick; nothing stands out from the forty moments around it.
     */
    @Test
    fun `nothing ever jumps`() {
        val spells = listOf("dawn" to 5.9f, "morning" to 8.6f, "noon" to 12.6f, "dusk" to 19.6f, "midnight" to 23.85f)
        val all = Days.all.flatMap { (season, days) -> spells.map { Triple(season, days(2), it) } }
        all.parallelStream().forEach { (season, days, spell) ->
            for (series in LiveWatch.watch(days, start + (spell.second * 3_600_000).toLong(), 2400)) {
                assertTrue(series.outliers.isEmpty(), "$season ${spell.first}: ${series.outliers.take(5)}")
            }
        }
    }

    @Test
    fun `everything that travels does so in small steps`() {
        // A year of wind and weather, looked at only where it is planned: every cycle of ten ticks.
        for ((season, days) in Days.all) {
            val scene = days(3)
            val tide = Tide()
            var state = tide.settle(scene(start))
            var motion = tide.drift(state, 0.0, true)
            for (cycle in 1..3 * 24 * 1800) {
                val next = tide.follow(scene(start + cycle * 2000L), state, 1f / 1800)
                val now = tide.drift(next, 10.0, false)
                fun check(what: String, by: Double, most: Double) = assertTrue(kotlin.math.abs(by) <= most + 1e-4, "$season $what moves by $by at ${next.hour}")
                check("clouds", now.clouds - motion.clouds, 1.0)
                check("cover", now.cover - motion.cover, 1.0)
                check("mist", now.mist - motion.mist, 1.0)
                check("light", (now.lightX - motion.lightX).toDouble(), 1.5)
                check("boat", (now.boat - motion.boat).toDouble(), 1.0)
                check("wind", (next.wind - state.wind).toDouble(), 1 / 300.0)
                check("cloud cover", (next.weather.cover - state.weather.cover).toDouble(), 1 / 300.0)
                val (a, b) = next.discs() to state.discs()
                for (disc in a) b.firstOrNull { it.moon == disc.moon && disc.y < SHORE && it.y < SHORE }?.let { check("a disc", (disc.x - it.x).toDouble(), 0.3); check("a disc", (disc.y - it.y).toDouble(), 0.3) }
                state = next; motion = now
            }
        }
    }

    /** Ten weeks later the counters are large; the picture is as fine as on the first day, and moves as evenly. */
    @Test
    fun `it runs for months`() {
        fun restless(lake: LiveLake, from: Long): List<Int> {
            lake.draw(from)
            return (1..200).map { i -> val old = lake.levels.data.copyOf(); lake.draw(from + i * 200L); old.indices.count { old[it] != lake.levels.data[it] } }
        }
        for (name in listOf("noon", "storm", "fog", "snow", "night")) {
            val state = LiveBench.scenes.getValue(name)
            // The same hour again and again.
            val lake = LiveLake(view) { state }
            val fresh = restless(lake, start)
            for (day in 1..70) lake.draw(start + day * 86_400_000L)
            val worn = restless(lake, start + 71 * 86_400_000L)
            assertTrue(lake.beat.wave > 1e6)
            println("$name: ${fresh.average()} pixels per tick, ${worn.average()} after ten weeks")
            assertEquals(1.0, worn.average() / fresh.average(), 0.25, name)
            assertTrue(worn.max() <= fresh.max() * 1.3 + 200, "$name: ${worn.max()} after ${fresh.max()}")
            assertTrue(differing(lake.levels, plain(lake)).size <= 12)
        }
    }

    @Test
    fun `nobody appears out of nothing`() {
        val much = Preferences(Frequency.ALWAYS)
        for (seed in 1..6) {
            val scene = Days(LocalDate.of(2026, 3, 1).plusDays(seed * 40L), start, seed, 2, mild = 16f, preferences = much)
            val visits = Visits(view)
            val seen = mutableMapOf<Wildlife.Visitor, Int>()
            var wild = Wildlife(scene(start))
            visits.ask(wild, scene(start), true)
            val met = mutableSetOf<Wildlife.Visitor>()
            for (tick in 1..18_000 * 24) {
                if (tick % 10 == 0) { val state = scene(start + tick * 200L); wild = Wildlife(state); visits.ask(wild, state, false) }
                visits.step(tick)
                for (visitor in Wildlife.Visitor.entries) {
                    val now = if (visits.here(visitor)) visits.aside(visitor) else null
                    val before = seen[visitor]
                    if (now == null) { if (before != null && tick > 5000) assertTrue(kotlin.math.abs(before) >= if (visitor == Wildlife.Visitor.CAT) 3 else 100, "$visitor vanishes at $before"); seen.remove(visitor); continue }
                    if (before == null && tick > 5000) assertTrue(kotlin.math.abs(now) >= if (visitor == Wildlife.Visitor.CAT) 3 else 100, "$visitor appears at $now")
                    if (before != null && before != 0 && now != 0) assertTrue(kotlin.math.abs(now - before) <= 3, "$visitor leaps from $before to $now")
                    if (now == 0) met += visitor
                    seen[visitor] = now
                }
            }
            println("$seed: $met")
        }
    }

    @Test
    fun `it costs little`() {
        val bean = java.lang.management.ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
        listOf("noon", "partly", "storm", "snow", "darknight").parallelStream().forEach { name ->
            val lake = LiveLake(view, LiveBench.running(LiveBench.scenes.getValue(name), start))
            for (tick in 0..1500) lake.draw(start + tick * 200L)
            val me = Thread.currentThread().id
            val before = bean.getThreadAllocatedBytes(me)
            for (tick in 1501..2000) lake.draw(start + tick * 200L)
            val made = (bean.getThreadAllocatedBytes(me) - before) / 500
            assertTrue(made < 6000, "$name makes $made bytes of garbage per tick")
        }
    }
}
