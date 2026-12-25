package app.seewetter.scene

import java.awt.image.BufferedImage
import java.io.File
import java.time.LocalDate
import javax.imageio.ImageIO

/** What the live lake costs, and pictures of it to look at. Started by hand; not part of the tests. */
object LiveBench {
    val view = View.desktop(512, 288, true)

    val scenes = linkedMapOf(
        "calm" to SceneState(18.6f), "noon" to SceneState(12.5f), "partly" to SceneState(14f, weather = Weather.Partly, wind = -0.5f), "overcast" to SceneState(14f, weather = Weather.Overcast, wind = -0.4f),
        "rain" to SceneState(15f, weather = Weather.HeavyRain, wind = -0.4f), "storm" to SceneState(16f, weather = Weather.Thunder, wind = -0.95f),
        "fog" to SceneState(9f, weather = Weather.Fog), "snow" to SceneState(13f, weather = Weather.Snow, temperature = -4f, snowCover = 0.8f, ice = 0.4f),
        "dawn" to SceneState(6.9f), "dusk" to SceneState(20.4f), "night" to SceneState(23f), "darknight" to SceneState(23.5f, moonPhase = 0.02f, date = LocalDate.of(2026, 1, 20), temperature = -2f, ice = 0f, sunrise = 8f, sunset = 16.8f),
        "ice" to SceneState(13f, temperature = -12f, snowCover = 0.8f, ice = 1f, sunrise = 8f, sunset = 16.5f, date = LocalDate.of(2026, 1, 20)),
        "summernight" to SceneState(22.6f, 5f, 21.5f, date = LocalDate.of(2026, 7, 2), temperature = 21f, wind = -0.1f, preferences = Preferences(Frequency.ALWAYS)),
        "animals" to SceneState(8f, 6f, 20f, date = LocalDate.of(2026, 5, 20), temperature = 21f, wind = -0.2f, preferences = Preferences(Frequency.ALWAYS)),
    )

    /** The day goes on from the hour of the scene. */
    fun running(state: SceneState, from: Long): (Long) -> SceneState = { now -> ((state.hour * 3_600_000.0 + (now - from)) / 3_600_000.0).let { h -> state.copy(hour = (h % 24).toFloat(), date = state.date.plusDays((h / 24).toLong())) } }

    fun image(levels: Levels, palette: Palette, scale: Int): BufferedImage {
        val v = levels.view
        val out = BufferedImage(v.width * scale, v.height * scale, BufferedImage.TYPE_INT_RGB)
        for (y in 0 until out.height) for (x in 0 until out.width) out.setRGB(x, y, palette[levels.data[y / scale * v.width + x / scale].toInt()])
        return out
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val start = 1_800_000_000_000L
        if (args[0] == "bench") {
            val mx = java.lang.management.ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
            val me = Thread.currentThread().id
            for (round in 0..1) for ((name, state) in scenes) if (args.size < 2 || name in args.drop(1)) {
                val lake = LiveLake(view, running(state, start))
                val first = System.nanoTime().let { lake.draw(start); System.nanoTime() - it }
                var t = start
                repeat(3000) { t += 200; lake.draw(t) }
                val times = LongArray(5000)
                val bytes = mx.getThreadAllocatedBytes(me)
                var changed = 0L
                for (i in times.indices) { t += 200; val a = System.nanoTime(); lake.draw(t); times[i] = System.nanoTime() - a }
                val made = (mx.getThreadAllocatedBytes(me) - bytes) / times.size
                val perPhase = (0 until 10).map { p -> times.filterIndexed { i, _ -> i % 10 == p }.sorted().let { it[it.size / 2] } / 1000 }
                repeat(200) { val old = lake.levels.data.copyOf(); t += 200; lake.draw(t); changed += old.indices.count { old[it] != lake.levels.data[it] } }
                times.sort()
                if (round == 1) println("%-12s mean %.3f  median %.3f  p99 %.3f  max %.3f ms | first %.1f ms | %5d bytes | %5d px/tick | by phase %s".format(name, times.average() / 1e6, times[2500] / 1e6, times[4950] / 1e6, times.last() / 1e6, first / 1e6, made, changed / 200, perPhase))
            }
        } else if (args[0] == "strip") {
            // strip file scene first step count left top width height scale: moments below each other in rows of [columns].
            val (first, step, count) = args.slice(3..5).map { it.toInt() }
            val (l, t, w, h) = args.slice(6..9).map { it.toInt() }
            val scale = args[10].toInt()
            val columns = args[11].toInt()
            val lake = LiveLake(view, running(scenes.getValue(args[2]), start))
            for (i in 0..first) lake.draw(start + i * 200L)
            val out = BufferedImage(columns * (w * scale + 6), (count + columns - 1) / columns * (h * scale + 6), BufferedImage.TYPE_INT_RGB)
            for (n in 0 until count) {
                val all = image(lake.levels, lake.palette, 1)
                out.graphics.drawImage(all.getSubimage(l - view.left, t - view.top, w, h), n % columns * (w * scale + 6), n / columns * (h * scale + 6), w * scale, h * scale, null)
                for (i in 1..step) lake.draw(start + (first + n * step + i) * 200L)
            }
            ImageIO.write(out, "png", File(args[1]))
        } else if (args[0] == "guests") {
            // Everyone half way in, and lightning.
            val out = BufferedImage(3 * 520, 3 * 180, BufferedImage.TYPE_INT_RGB)
            var n = 0
            fun shot(lake: LiveLake) { out.graphics.drawImage(image(lake.levels, lake.palette, 1).getSubimage(0, 70, 512, 172), n % 3 * 520, n / 3 * 180, null); n++ }
            val always = Preferences(Frequency.ALWAYS)
            val evening = SceneState(20.35f, 6f, 20f, date = LocalDate.of(2026, 5, 20), temperature = 16f, wind = -0.2f, preferences = always)
            val mild = evening.copy(hour = 14f, temperature = 22f)
            for ((visitor, state, at) in listOf(
                Triple(Wildlife.Visitor.HERON, evening.copy(hour = 19f), 60), Triple(Wildlife.Visitor.DEER, evening.copy(hour = 19f), 40), Triple(Wildlife.Visitor.DEER, evening.copy(hour = 8f, weather = Weather.Fog), 50),
                Triple(Wildlife.Visitor.CAT, mild, 18), Triple(Wildlife.Visitor.BATS, evening, 30), Triple(Wildlife.Visitor.BIRDS, mild, 60), Triple(Wildlife.Visitor.BUTTERFLIES, mild, 60),
            )) {
                val lake = LiveLake(view, running(state, start))
                var t = start
                lake.draw(t)
                while (kotlin.math.abs(kotlin.math.abs(lake.ways.aside(visitor)) - at) > 2 && t < start + 3 * 3_600_000L) { t += 200; lake.draw(t) }
                println("$visitor ${lake.ways.aside(visitor)} after ${(t - start) / 60_000} min, leaves ${lake.ways.leaves(visitor)}")
                shot(lake)
            }
            val lake = LiveLake(view, running(scenes.getValue("storm"), start))
            var t = start
            do { t += 200; lake.draw(t) } while (!lake.beat.flash)
            shot(lake); lake.draw(t + 200); shot(lake)
            ImageIO.write(out, "png", File(args[1]))
        } else if (args[0] == "memory") {
            // What one lake holds on to, after ten minutes in every scene.
            fun used(): Long { repeat(4) { System.gc(); Thread.sleep(60) }; return Runtime.getRuntime().run { totalMemory() - freeMemory() } }
            LiveLake(view, running(scenes.getValue("noon"), start)).draw(start)
            for ((name, state) in scenes) {
                val before = used()
                val lake = LiveLake(view, running(state, start))
                for (i in 0 until 3000) lake.draw(start + i * 200L)
                println("%-12s %.2f MB".format(name, (used() - before) / 1e6))
                lake.draw(start + 3000 * 200L)
            }
            val before = used()
            val lake = LiveLake(view) { scenes.values.elementAt(((it - start) / 86_400_000L).toInt() % scenes.size) }
            for (day in scenes.values.indices) for (i in 0 until 100) lake.draw(start + day * 86_400_000L + i * 200L)
            println("%-12s %.2f MB".format("everything", (used() - before) / 1e6))
            lake.draw(start)
        } else if (args[0] == "spin") {
            // For a profiler: one scene for a while.
            val lake = LiveLake(view, running(scenes.getValue(args[1]), start))
            for (i in 0 until args[2].toInt()) lake.draw(start + i * 200L)
        } else {
            val out = File(args[1]).apply { mkdirs() }
            for ((name, state) in scenes) if (args.size < 3 || name in args.drop(2)) {
                val lake = LiveLake(view, running(state, start))
                lake.draw(start)
                ImageIO.write(image(lake.levels, lake.palette, 3), "png", File(out, "$name.png"))
            }
        }
    }
}
