package app.seewetter.scene

/** Watches a live lake for whole days, tick by tick, and tells when more pixels change at once than usual. Started by hand. */
object LiveWatch {
    /** Changes of the distance per cycle and of everything per tick, as counts per series. */
    class Series(val name: String, private val slack: Int, private val times: Float) {
        private val last = IntArray(41)
        private var n = 0
        var worst = 0
        private val held = ArrayList<Pair<Int, String>>()
        val outliers = ArrayList<String>()

        fun add(value: Int, about: () -> String) {
            // A value is judged by the twenty before and the twenty after it; only one that stands out already is worth words.
            val strange = value > slack && value > usual() * times * 0.7f + slack
            last[n++ % last.size] = value
            worst = maxOf(worst, value)
            held += value to if (strange) about() else ""
            if (held.size > last.size) held.removeAt(0)
            if (held.size == last.size) {
                val (v, what) = held[20]
                if (v > slack) { val usual = usual(); if (v > usual * times + slack) outliers += "$name $v (usually $usual) $what" }
            }
        }

        private fun usual() = last.copyOf().let { it.sort(); it[20] }
    }

    /** The middle half of the pixels that differ, across and down. */
    private fun place(view: View, old: ByteArray, now: ByteArray, from: Int, until: Int): String {
        val all = (from until until).filter { old[it] != now[it] }
        fun middle(values: List<Int>) = values.sorted().let { "${it[it.size / 4]}..${it[it.size * 3 / 4]}" }
        return middle(all.map { view.left + it % view.width }) + " by " + middle(all.map { view.top + it / view.width })
    }

    fun watch(source: (Long) -> SceneState, from: Long, ticks: Int, view: View = LiveBench.view): List<Series> {
        val lake = LiveLake(view, source)
        lake.draw(from)
        var far = lake.distance.copyOf()
        val old = lake.levels.data.copyOf()
        val distance = Series("distance", 250, 2.5f)
        // Every fifth tick up to a hundred stars twinkle, and a balloon that floats on by a column changes 140 pixels.
        val land = Series("land", 150, 2.5f)
        val water = Series("water", 300, 1.6f)
        val shore = (SHORE - view.top + 1) * view.width
        var dazzled = false
        for (i in 1..ticks) {
            lake.draw(from + i * 200L)
            fun about() = "at %.4f h, %s wind %.2f".format(lake.state.hour, lake.state.weather, lake.state.wind)
            if (i % 10 == 0) {
                val now = lake.distance
                var n = 0
                for (k in now.indices) if (now[k] != far[k]) n++
                far = now.copyOf()
                distance.add(n, ::about)
            }
            val now = lake.levels.data
            var a = 0; var b = 0
            for (k in 0 until shore) if (now[k] != old[k]) a++
            for (k in shore until now.size) if (now[k] != old[k]) b++
            // The tick of a flash and the one after it are bright and dark all over, as they should be.
            val struck = lake.beat.flash
            if (!struck && !dazzled) {
                if (i % 10 != 0) land.add(a) { about() + " in " + place(view, old, now, 0, shore) }
                water.add(b) { about() + " in " + place(view, old, now, shore, now.size) }
            }
            dazzled = struck
            now.copyInto(old)
        }
        return listOf(distance, land, water)
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val hours = args.getOrNull(1)?.toFloat() ?: 24f
        val from = args.getOrNull(2)?.toFloat() ?: 0f
        (Days.all + ("north" to { d: Int -> Days.north(d) })).filter { args.isEmpty() || args[0] == "all" || it.first in args[0].split(",") }.parallelStream().forEach { (name, days) ->
            val all = watch(days((hours / 24).toInt() + 2), Days.START + (from * 3_600_000).toLong(), (hours * 18_000).toInt())
            synchronized(this) { for (s in all) { println("$name ${s.name}: worst ${s.worst}, ${s.outliers.size} outliers"); s.outliers.take(25).forEach { println("   $it") } } }
        }
    }
}
