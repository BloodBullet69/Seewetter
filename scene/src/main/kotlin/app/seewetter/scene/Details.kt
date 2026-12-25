package app.seewetter.scene

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Hand-set pixels: a dot is transparent, a digit is a tone. */
internal class Sprite(vararg val rows: String) {
    val width = rows.maxOf { it.length }
}

/** Everything small that lives in the picture. [Landscape] calls the parts in painting order. */
internal class Details(private val map: ToneMap, private val state: SceneState, private val light: Light, private val discs: List<Disc>, private val staging: Staging, val home: Household = Household(state), val wild: Wildlife = Wildlife(state)) {
    private val live = staging.motion != null
    private val visits = staging.visits
    private val pace = staging.pace ?: Pace(state.tick, state.flash)
    private val tick get() = pace.tick
    private val day = state.daylight
    private val yard = staging.motion?.yard

    /** How many more of the scattered things a wide live view holds than the widget. */
    val spread = if (live) map.view.width / SCENE_WIDTH.toFloat() else 1f

    private fun shows(feature: Feature) = state.preferences.shows(feature)

    /** Things without a lamp of their own fade with the daylight. */
    private fun dim(tone: Float) = lerp(tone * 0.55f, tone, day)

    private fun Sprite.draw(left: Int, top: Int, mirrored: Boolean = false, glowing: Boolean = false, until: Int = Int.MAX_VALUE) {
        for ((dy, row) in rows.withIndex()) for ((dx, c) in row.withIndex()) {
            if (c == '.') continue
            val tone = (c - '0').toFloat()
            val x = left + if (mirrored) width - 1 - dx else dx
            if (x < until) map[x, top + dy] = if (glowing) tone else dim(tone)
        }
    }

    fun ring(cx: Float, cy: Float, radius: Float, tone: Float, broken: Boolean) {
        val steps = (radius * 7).toInt().coerceAtLeast(4)
        for (s in 0 until steps) {
            if (broken && s % 3 == 0) continue
            val a = s * 2f * PI.toFloat() / steps
            if (live) map[Math.round(cx + Tables.cos(a) * radius), Math.round(cy + Tables.sin(a) * radius * 0.36f)] = tone
            else map[Math.round(cx + cos(a) * radius), Math.round(cy + sin(a) * radius * 0.36f)] = tone
        }
    }

    // ---- Sky -------------------------------------------------------------------------------------------------------

    /** Stars leave room for the writing. */
    fun behindText(x: Int, y: Int) = if (live) (staging.memory?.calm?.closeness(x, y) ?: 0f) > 0.6f else (x - map.view.textLeft < 98 && y - map.view.top >= 12 && y < map.view.textBottom || state.quiet.closeness(x, y) > 0.6f)

    private fun free(x: Float, y: Float) = !behindText(x.toInt(), y.toInt()) && discs.none { hypot(x - it.x, y - it.y) < it.radius + 4 }

    private fun star(x: Float, y: Float, bright: Boolean = false) {
        if (y > 128 || !free(x, y)) return
        val px = Math.round(x)
        val py = Math.round(y)
        map[px, py] = 3f
        if (bright) for ((dx, dy) in CROSS) map[px + dx, py + dy] = maxOf(map[px + dx, py + dy], 2f)
    }

    /** In a live sky the stars gain their four minutes all through the day, not at midnight. */
    private val sidereal = state.hour - state.noon + 12f + (state.date.dayOfYear - 265 + if (live) state.hour / 24f else 0f) * 24f / 365.25f

    private fun hourAngle(ascension: Float) = ((sidereal - ascension) % 24f + 60f) % 24f - 12f

    /** Orion stands left of the summit before midnight in winter, passes behind it and sinks on the right. */
    private val orion: Pair<Float, Float>? = hourAngle(5.6f).let { if (shows(Feature.CONSTELLATIONS) && abs(it) < if (live) 7f else 5.6f) 98f + 42f * kotlin.math.tanh(it * 1.6f) + it * 5f to 66f + it * it * 1.2f else null }

    fun nearOrion(x: Int, y: Int) = orion?.let { hypot(x - it.first, y - it.second) < 21f } ?: false

    fun nightSky() {
        val clear = 1f - smooth(0.15f, 0.5f, maxOf(state.weather.cover, state.weather.fog))
        val stars = light.stars * clear
        if (stars > (if (live) 0.5f else 0.6f) && shows(Feature.CONSTELLATIONS)) {
            // Where the stars stand follows from date and hour, as in the real sky towards the south.
            orion?.let { (x, y) ->
                // They come out one after the other.
                for ((i, o) in ORION.withIndex()) if (!live || stars > 0.52f + i * 0.04f) star(x + o.first, y + o.second, i < 2)
                star(x - 25f, y + 27f, bright = true)
            }
            val triangle = hourAngle(19.7f)
            if (abs(triangle) < if (live) 8.5f else 6.5f) {
                val x = 100f + triangle * 14f
                val y = 62f + triangle * triangle * 0.8f
                star(x + 21f, y - 6f, true); star(x - 19f, y - 13f, true); star(x + 2f, y + 24f, true)
            }
        }
        val venus = Almanac.venus(state.date)
        if (clear > 0.6f && shows(Feature.CONSTELLATIONS) && (day in 0.02f..0.85f || live && day < 0.02f)) {
            if (venus == Almanac.Venus.EVENING && state.hour > state.noon) star(166f, 88f + (state.hour - state.sunset) * 17f, true)
            if (venus == Almanac.Venus.MORNING && state.hour < state.noon) star(38f, 84f + (state.sunrise - state.hour) * 13f, true)
        }
        if (!staging.guests) return
        now(Wildlife.Moment.SATELLITE)?.let { satellite(it.age, it.seed) }
        now(Wildlife.Moment.SHOOTING_STAR)?.let { shootingStar(it) }
    }

    /** What just happens; in a live lake it takes its course once it has begun. */
    private fun now(moment: Wildlife.Moment) = if (visits != null) visits.now(moment) else wild.now(moment)

    /** Whether a visitor is about, and how many columns aside while it comes or goes. */
    private fun here(visitor: Wildlife.Visitor) = if (visits != null) visits.here(visitor) else visitor in wild.visitors
    private fun aside(visitor: Wildlife.Visitor) = visits?.aside(visitor) ?: 0

    fun satellite(age: Int, seed: Int) = star(20f + age * SATELLITE_X, 92f + age * SATELLITE_Y + seed % 7)

    fun shootingStar(at: Wildlife.Occurrence) {
        val right = Noise.hash(at.seed, 1, 300) > 0.5f
        val x0 = if (right) 122f + Noise.hash(at.seed, 2, 300) * 60f else 60f + Noise.hash(at.seed, 2, 300) * 60f
        val y0 = 50f + Noise.hash(at.seed, 3, 300) * 14f
        val dir = if (right) 1f else -1f
        val head = minOf(at.age, 6) * 7f
        val tail = maxOf(0f, (at.age - 2) * 7f)
        for (s in tail.toInt()..head.toInt()) {
            val x = Math.round(x0 + dir * s)
            val y = Math.round(y0 + s * 0.52f)
            map[x, y] = if (head - s < 13) 3f else if (head - s < 22) 2.4f else 1.7f
            if (s == head.toInt()) for ((dx, dy) in CROSS) map[x + dx, y + dy] = 3f
        }
    }

    private fun fireworks() {
        for (i in 0 until 10) {
            val life = 24
            val shifted = tick + i * 11
            val round = if (live) Math.floorDiv(shifted, life + 6) else Math.floorDiv(shifted, life + 6) % 2 + state.date.year * 2
            val age = Math.floorMod(shifted, life + 6)
            if (Noise.hash(round, i, 310) > home.fireworks || age >= life) continue
            val cx = 16f + Noise.hash(round, i, 311) * (if (i % 4 == 3) 240f else 140f)
            val cy = 58f + Noise.hash(round, i, 312) * 36f
            if (age < 6) {
                for (s in 0..4) map[Math.round(cx), Math.round(lerp(134f, cy, (age + 1) / 6f)) + s] = if (s < 2) 3f else 1.8f
                continue
            }
            val p = (age - 6) / (life - 6f)
            val radius = (12f + Noise.hash(round, i, 313) * 12f) * (1f - (1f - p) * (1f - p) * (1f - p))
            map.paint((cx - radius * 2).toInt(), (cy - radius * 2).toInt(), (cx + radius * 2).toInt(), (cy + radius * 2).toInt()) { x, y, t ->
                minOf(maxOf(t, t + 0.9f * (1f - p) * (1f - p) * (1f - hypot(x - cx, y - cy) / (radius * 2f))), 2.2f)
            }
            for (ray in 0 until 16) {
                val a = ray * PI.toFloat() / 8f
                for (back in 0..2) {
                    val r = radius * (1f - back * 0.16f) * if (ray % 2 == 0) 1f else 0.72f
                    if (p > 0.6f && (ray + back + age) % 2 == 0) continue
                    map[Math.round(cx + cos(a) * r), Math.round(cy + sin(a) * r + p * p * 9f)] = if (p < 0.65f && back < 2) 3f else 2f
                }
            }
        }
    }

    /** An arc opposite the sun, only while sun and rain share the sky and the sun stands low enough. */
    fun rainbow() {
        if (!state.sunRises) return
        val w = state.weather
        val strength = smooth(0.05f, 0.3f, w.rain) * (1f - smooth(0.6f, 0.85f, maxOf(w.cover, w.fog))) * smooth(0.5f, 0.9f, day)
        val low = smooth(0.2f, 0.33f, abs((state.hour - state.sunrise) / (state.sunset - state.sunrise) - 0.5f) + if (state.season(300, 60) > 0.5f) 0.2f else 0f)
        if (strength * low < 0.05f || !shows(Feature.RAINBOW)) return
        val cx = if (state.hour < state.noon) 178f else 34f
        map.paint(bottom = SHORE) { x, y, t ->
            val d = hypot(x - cx, (y - 146f) * 1.02f) - 82f
            val band = when {
                d < 0f || d >= 10f -> if (d in -16f..0f) 0.2f else if (d in 10f..15f) -0.3f else 0f
                d < 2.5f -> 0.8f
                d < 4.5f -> -0.25f
                d < 8f -> 1.3f
                else -> 0.5f
            }
            if (band == 0f) t else minOf(t + band * strength * low, 2.95f)
        }
    }

    fun plane() {
        if (staging.guests) now(Wildlife.Moment.PLANE)?.let { plane(it.age, it.seed) }
    }

    fun climb(seed: Int) = 0.07f + (seed and 3) * 0.02f

    fun plane(age: Int, seed: Int) {
        val head = age * PLANE_SPEED - 8f
        fun trail(x: Int, y: Int, strength: Float) {
            val sky = map[x, y]
            if (!sky.isNaN()) map[x, y] = minOf(sky + strength, 3f) else if (ToneMap.threshold(x, y) < strength) map[x, y] = minOf(light.skyTop + 1.3f, 3f)
        }
        for (s in 4..70) {
            val x = (head - s).toInt()
            val y = Math.round(66f - x * climb(seed))
            val fade = 1f - s / 70f
            trail(x, y, 1.1f * fade)
            if (s in 6..45) trail(x, y + 1, 0.6f * fade)
        }
        val y = Math.round(66f - head * climb(seed))
        map.rect(head.toInt() - 2, y, head.toInt(), y, 3f)
    }

    fun inTheAir() {
        if (home.fireworks > 0f) fireworks()
        if (!staging.guests) return
        if (visits != null) visits.balloon?.let { balloon(it, map.left - 12f, map.right + 12f) } else wild.balloon?.let { balloon(it) }
        now(Wildlife.Moment.GEESE)?.let { geese(it.age * GEESE_SPEED) }
        if (here(Wildlife.Visitor.BIRDS)) birds(aside(Wildlife.Visitor.BIRDS))
        if (here(Wildlife.Visitor.BATS)) bats(aside(Wildlife.Visitor.BATS))
    }

    val geeseFlySouth = state.season(275, 318) > 0f

    fun geese(way: Float) {
        val lead = if (geeseFlySouth) SCENE_WIDTH + 14f - way else way - 20f
        val dir = if (geeseFlySouth) 1 else -1
        for (i in 0 until 11) {
            val side = if (i % 2 == 0) 1 else -1
            val back = (i + 1) / 2
            val x = Math.round(lead + dir * back * 6f)
            val y = 74 + side * back * 2 + if (side < 0) 0 else back
            val up = (tick / 3 + i) % 3 != 0
            map[x, y] = 0f
            for (s in intArrayOf(-1, 1)) { map[x + s, y - if (up) 1 else 0] = 0f; map[x + 2 * s, y - if (up) 1 else -1] = 0f }
        }
    }

    fun bats(aside: Int = 0) {
        for (i in 0 until 3) {
            val a = i * 2.4f
            val x = Math.round(150f + i * 24f + sin(Loop.angle(tick, 1, BATS_PERIOD) + a) * 22f + sin(Loop.angle(tick, 3, BATS_PERIOD) + a) * 7f) + aside
            val y = Math.round(92f + i * 5f + cos(Loop.angle(tick, 2, BATS_PERIOD) + a) * 11f)
            val up = (tick + i) % 2
            map[x, y] = 0f; map[x - 1, y - up] = 0f; map[x + 1, y - up] = 0f; map[x - 2, y] = 0f; map[x + 2, y] = 0f
        }
    }

    /** A loose flock that circles over the far shore; fewer birds stay in winter. */
    fun birds(aside: Int = 0) {
        val count = if (state.season(320, 60) > 0.5f) 2 else 4
        for (i in 0 until count) {
            val a = Loop.angle(tick, 1, BIRDS_PERIOD) + i * 0.5f + state.date.dayOfMonth
            val x = Math.round(142f + cos(a) * 46f + BIRD_PLACES[i].first) + aside
            val y = Math.round(80f + sin(a * 2f) * 5f + BIRD_PLACES[i].second)
            val pose = (tick / 4 + i * 2) % 8
            for (d in 0..4) {
                val dy = when { pose < 3 -> -minOf(d, 3); pose < 5 -> if (d < 3) -1 else 0; else -> if (d < 2) 0 else 1 }
                map[x - d, y + dy] = 0f
                map[x + d, y + dy] = 0f
            }
        }
    }

    fun balloon(progress: Float, from: Float = 20f, to: Float = 150f) {
        val left = state.wind < 0f
        val cx = Math.round(lerp(from, to, if (left) 1f - progress else progress))
        val cy = Math.round(80f - sin(progress * PI.toFloat()) * 17f + sin(Loop.angle(tick, 1, BALLOON_PERIOD)) * 1.2f)
        val burner = tick / 10 % 8 == 0
        for (dy in -8..8) for (dx in -7..7) {
            val half = if (dy <= 0) 7.4f * kotlin.math.sqrt(maxOf(0f, 1f - dy * dy / 70f)) else 7.4f - dy * dy * 0.085f
            if (abs(dx) > half) continue
            val stripe = when (abs(dx) * 7.4f / half) { in 0f..1.4f -> 3f; in 1.4f..3.4f -> 0.6f; in 3.4f..5.6f -> 3f; else -> 0.6f }
            map[cx + dx, cy + dy] = if (burner) maxOf(stripe, 1.6f) else lerp(stripe * 0.75f, stripe, day)
        }
        map[cx - 1, cy + 9] = 0f; map[cx + 1, cy + 9] = 0f
        if (burner) map[cx, cy + 9] = 3f
        map.rect(cx - 1, cy + 11, cx + 1, cy + 12, 0f)
    }

    // ---- Shore: painted before the lake, so that the water mirrors it ------------------------------------------------

    fun shore() {
        if (staging.guests && here(Wildlife.Visitor.DEER) && !inTheMeadow) deer(aside(Wildlife.Visitor.DEER))
        hut()
        birch()
        if (home.treeLights > 0.1f && (yard == null || yard.fir >= 1f)) treeLights()
        if (yard != null) laundry(Math.round(yard.washing * WASHING)) else if (home.laundry) laundry(WASHING)
        if (yard != null) snowman(Math.round(yard.snowman * SNOWMAN.size)) else if (home.snowman > 0.25f) snowman()
        if (home.lantern > 0.05f || day > 0f) lantern()
        if (yard != null && yard.pumpkin < 1f) unlit(Math.round(yard.pumpkin * 7)) else if (yard != null || home.pumpkin) {
            map.rect(203, 136, 205, 137, if (day > 0.6f) 2.4f else 3f)
            map[204, 135] = 0f
            if (day < 0.6f) { map[203, 137] = 3f; map[204, 137] = 0.4f; map[205, 137] = 3f }
        }
        if (staging.guests) now(Wildlife.Moment.OWL)?.let { owl(it.age) }
    }

    /** In fog the deer come closer, over the meadow. */
    private val inTheMeadow get() = visits?.deerInTheMeadow ?: (state.weather.fog >= 0.4f)

    fun deer(aside: Int = 0) {
        val walking = aside != 0
        (if (tick / 40 % 3 == 1 && !walking) DEER_DRINKING else DEER).draw(25 + aside, 131, mirrored = walking && !leaves(Wildlife.Visitor.DEER))
        if (state.luck(39, 0.5f)) DEER.draw(36 + aside, 131, mirrored = !leaves(Wildlife.Visitor.DEER))
    }

    private fun leaves(visitor: Wildlife.Visitor) = visits != null && visits.leaves(visitor)

    fun owl(age: Int) {
        if (age % 30 > 2) { map[243, 117] = 3f; map[246, 117] = 3f }
    }

    fun catInWindow() {
        if (if (visits != null) !visits.catInWindow else !wild.catInWindow) return
        val climb = aside(Wildlife.Visitor.CAT)
        if (climb != 0) {
            // It gets up onto the sill.
            for (row in 0..2) if (132 + row + climb <= 134) map.rect(186, 132 + row + climb, if (row == 0) 186 else 187, 132 + row + climb, if (home.lamps[1] > 0.5f) 0.2f else lerp(1.8f, 3f, day))
            return
        }
        val coat = if (home.lamps[1] > 0.5f) 0.2f else lerp(1.8f, 3f, day)
        map.rect(186, 133, 187, 134, coat); map[186, 132] = coat; if (tick / 10 % 4 != 0) map[187, 132] = coat
    }

    /** A mountain hut lights its window in the evening. */
    private fun hut() {
        if (day < 0.4f && (state.hour > 12f && state.hour < 22.4f || state.hour in 4.5f..12f)) map[123, 114] = 3f
    }

    private fun lantern() {
        map.rect(163, 134, 163, 141, 0f)
        map.rect(163, 131, 163, 133, lerp(0.2f, 3f, home.lantern)); map[162, 132] = lerp(0.2f, 3f, home.lantern); map[164, 132] = map[162, 132]; map.rect(162, 130, 164, 130, 0f)
        halo(163f, 132f, 12f, home.lantern * 0.9f)
    }

    private fun halo(cx: Float, cy: Float, radius: Float, strength: Float) {
        if (strength <= 0.03f) return
        map.paint((cx - radius).toInt(), (cy - radius).toInt(), (cx + radius).toInt(), minOf((cy + radius).toInt(), SHORE - 1)) { x, y, t ->
            val d = hypot(x - cx, y - cy) / radius
            if (d >= 1f || t >= 2.2f) t else minOf(t + (1f - d) * (1f - d) * 2f * strength, 2.2f)
        }
    }

    /** The only leafy tree shows the season: blossom, summer green, falling gold, bare and white. */
    private fun birch() {
        val x0 = 230
        val bark = dim(2.6f)
        for (y in 112..139) { map[x0 + (139 - y) / 13, y] = if (Noise.hash(y, 1, 320) < 0.22f) 0.3f else bark }
        for ((i, b) in BRANCHES.withIndex()) map.line(x0 + 1, b.second, x0 + b.first, b.second - 7 - i % 2 * 2, dim(1.5f))
        for (y in 0..28) for (x in 0..21) canopy[y * 22 + x].let { if (!it.isNaN()) map[x0 - 9 + x, 102 + y] = it }
    }

    /** The crown of the birch, not a number where one sees through it. */
    private val canopy by lazy(LazyThreadSafetyMode.NONE) {
        val x0 = 230
        val turning = shows(Feature.SEASONS)
        val leaves = if (turning) state.season(102, 312, 12) else 1f
        val blossom = if (turning) state.season(98, 128, 8) else 0f
        val gold = if (turning) state.season(272, 325, 12) else 0f
        val frost = state.snowCover
        val sun = discs.firstOrNull { !it.moon }
        val shine = 0.3f * if (live && sun != null) sun.visible * sun.glow else 1f
        FloatArray(22 * 29) {
            val x = x0 - 9 + it % 22
            val y = 102 + it / 22
            val d = hypot((x - x0 - 1.5f) / 9.5f, (y - 115f) / 12.5f) + (Noise.fbm(x / 3f, y / 3f, 321) - 0.5f) * 0.9f
            val thin = Noise.hash(x, y, 322)
            val sunny = if (sun != null && (sun.x - x0) * (x - x0) > 0) shine else 0f
            when {
                d > 0.95f -> Float.NaN
                leaves > 0.02f && thin < leaves * (1f - gold * 0.35f) -> dim(1.35f + blossom * 1.1f + gold * 0.95f + sunny + (Noise.hash(x / 2, y / 2, 323) - 0.5f) * 0.9f)
                leaves <= 0.5f && frost > 0.3f && thin < 0.28f * frost -> dim(2.7f)
                leaves <= 0.5f && thin < 0.12f -> dim(1.4f)
                else -> Float.NaN
            }
        }
    }

    /** Strings of lights hang in shallow bows from branch to branch; one light in four rests for a moment. */
    private fun treeLights() {
        var light = 0
        for (string in 0 until 5) {
            val y = TREE_TOP + 5 + string * 5
            val half = 1.2f + string * 1.75f
            val count = if (string == 0) 2 else 3 + string
            for (i in 0 until count) {
                val along = i * 2f / (count - 1) - 1f
                val bow = (1f - along * along) * 1.6f + along * 0.8f
                map[Math.round(TREE + along * half), Math.round(y + bow)] = if ((light++ * 3 + tick / 10) % 4 != 0) 3f else 1.8f
            }
        }
        val wide = tick / 10 % 2 == 0
        map[TREE, TREE_TOP - 2] = 3f
        for ((dx, dy) in CROSS) { map[TREE + dx, TREE_TOP - 2 + dy] = 3f; if (dy <= 0) map[TREE + dx * 2, TREE_TOP - 2 + dy * 2] = if (wide) 3f else maxOf(map[TREE + dx * 2, TREE_TOP - 2 + dy * 2], 1.6f) }
        halo(TREE.toFloat(), TREE_TOP + 13f, 18f, home.treeLights * 0.34f * (1f - day))
        halo(TREE.toFloat(), TREE_TOP - 2f, 9f, home.treeLights * 0.4f * (1f - day))
    }

    /** The first [pixels] of it: the line, and then one piece after the other from the top down. */
    private fun laundry(pixels: Int) {
        for (i in 0 until minOf(pixels, 12)) map[219 + i, Math.round(lerp(129f, 128f, i / 11f))] = dim(1.6f)
        var left = pixels - 12
        for (i in 0..2) {
            val x = 221 + i * 3
            val swing = Math.round(sin(Loop.angle(tick, 2) + i) * state.breeze * 2.2f) + if (state.breeze > 0.35f) if (state.wind < 0) -1 else 1 else 0
            for (row in 0..4 - i % 2 * 2) for (dx in 0..1) if (left-- > 0) map[x + dx + if (row > 1) swing else 0, 130 + row] = if (i == 1) 2f else 3f
        }
    }

    /** The first [pixels] of a pumpkin into which nobody has put a candle yet. */
    private fun unlit(pixels: Int) {
        for (i in 0 until pixels) if (i < 6) map[203 + i % 3, 137 - i / 3] = dim(2.4f) else map[204, 135] = 0f
    }

    /** The first [pixels] of the snowman, as somebody builds it up or the sun takes it away. */
    private fun snowman(pixels: Int) {
        for (i in 0 until pixels) SNOWMAN[i].let { map[it.x, it.y] = if (it.tone < 0f) dim(3f) else it.tone }
    }

    private fun snowman() {
        val h = home.snowman
        val white = dim(3f)
        fun ball(cy: Float, r: Float) = map.paint(218, (cy - r - 1).toInt(), 230, minOf((cy + r + 1).toInt(), 139)) { x, y, t -> if (hypot(x - 223f, y - cy) <= r) white else t }
        ball(137.2f, 3.1f * h.coerceAtLeast(0.6f)); if (h > 0.45f) ball(132.6f, 2.3f)
        if (h > 0.7f) {
            ball(128.9f, 1.6f)
            map.rect(222, 126, 224, 126, 0f); map.rect(222, 125, 224, 125, 0f); map[221, 126] = 0f; map[225, 126] = 0f
            map[222, 129] = 0f; map[224, 129] = 1f; map[223, 132] = 0f; map[223, 134] = 0f
            map[219, 131] = 0f; map[220, 132] = 0f; map[227, 131] = 0f; map[226, 132] = 0f
        }
    }

    // ---- On the lake -------------------------------------------------------------------------------------------------

    fun onTheWater() {
        autumnLeavesAfloat()
        if (!staging.guests) return
        if (visits != null) visits.ducks?.let { ducksAt(it, visits.ducklings) } else if (Wildlife.Visitor.DUCKS in wild.visitors) ducks(tick % 400 * DUCK_SPEED)
        now(Wildlife.Moment.FISH)?.let { fish(it) }
    }

    fun fish(at: Wildlife.Occurrence) {
        val dir = if (at.seed % 2 == 0) 1 else -1
        val roll = Noise.hash(at.seed, 1, 330)
        var x0 = 78f + roll * 130f
        // Beside the glitter, never in it.
        discs.filter { it.visible > 0.2f && it.y < SHORE }.minByOrNull { abs(it.x - x0) }?.let { if (abs(it.x - x0 - dir * 9f) < 46f) x0 = if (it.x > 130f) 70f + roll * 20f else 172f + roll * 38f }
        val y0 = 179f + Noise.hash(at.seed, 2, 330) * 9f
        val flight = 11
        val span = 19f
        if (at.age < flight) {
            val p = at.age / (flight - 1f)
            val x = Math.round(x0 + dir * p * span)
            val y = Math.round(y0 - 15f * sin(p * PI.toFloat()))
            (if (p < 0.36f) FISH_UP else if (p < 0.64f) FISH_LEVEL else FISH_DOWN).draw(x - 4, y - 4, mirrored = dir < 0, glowing = true)
        }
        fun splash(x: Float, age: Int) {
            if (age < 0) return
            if (age < 5) for (s in -3..3) map[Math.round(x + s * (1 + age * 0.55f)), Math.round(y0 - 3.4f * sin((age + 1) * 0.55f) * (4 - abs(s)) / 2f)] = 3f
            for (lag in intArrayOf(0, 5)) if (age - lag in 1..15) ring(x, y0, 1.5f + (age - lag) * 0.75f, if (age - lag < 8) 3f else 2f, age - lag > 6)
        }
        splash(x0, at.age)
        splash(x0 + dir * span, at.age - flight + 1)
    }

    val ducksSwimRight = state.date.dayOfMonth % 2 == 0

    /** They cross the lake once in a visit. */
    fun ducks(way: Float) = ducksAt(wild.minutesHere(Wildlife.Visitor.DUCKS) / Wildlife.Visitor.DUCKS.minutes * 330f - 30f + way, wild.ducklings)

    private fun ducksAt(along: Float, ducklings: Int) {
        val dir = if (ducksSwimRight) 1 else -1
        val lead = if (dir > 0) along else SCENE_WIDTH - along
        val y = 171 + state.date.dayOfMonth % 9
        fun wake(x: Float, y: Int) {
            for (s in 3..15) if ((s + tick / 4) % 4 != 0) {
                map[Math.round(x - dir * s), y + 2 + s / 6] = 2.7f
                if (s > 6) map[Math.round(x - dir * s), y + 1 - s / 7] = 2.4f
            }
        }
        for (i in 0 until 2) {
            val x = lead - dir * i * 17f
            val dy = y + i * 4
            wake(x, dy)
            (if (i == 0) DRAKE else DUCK).draw(Math.round(x) - 4, dy - 3 + (tick / 8 + i) % 2, mirrored = dir < 0, glowing = true)
        }
        for (i in 0 until ducklings) DUCKLING.draw(Math.round(lead - dir * (28f + i * 7f)) - 2, y + 4 + (tick / 4 + i) % 2, mirrored = dir < 0, glowing = true)
    }

    /** Fallen leaves float under the birch. */
    private fun autumnLeavesAfloat() {
        val fall = if (shows(Feature.SEASONS)) state.season(280, 330, 12) else 0f
        if (fall < 0.1f || state.ice > 0.3f) return
        for (i in 0 until (9 * fall).toInt()) {
            val x = 206 + (Noise.hash(i, 1, 340) * 52).toInt()
            val y = 152 + (Noise.hash(i, 2, 340) * 34).toInt()
            map[x, y] = dim(3f); if (i % 3 == 0) map[x + 1, y] = dim(2f)
        }
    }

    fun catOnJetty() {
        if (if (visits != null) visits.catOnJetty else wild.catOnJetty) {
            val way = aside(Wildlife.Visitor.CAT)
            if (way != 0) {
                // It comes out of the door and goes back in there.
                val home = !leaves(Wildlife.Visitor.CAT)
                CAT_WALKING[tick / 3 % 2].draw(171 + way, 137, mirrored = !home, until = 207)
                return
            }
            (if (tick / 40 % 3 == 0) CAT_LYING else CAT_SITTING).draw(171, 137)
            if (tick / 5 % 4 == 0) map[177, 139] = dim(3f)
        }
    }

    // ---- In front ----------------------------------------------------------------------------------------------------

    private val haze = maxOf(state.weather.fog, state.weather.rain * 0.5f, state.weather.snow * 0.55f) * (1f - day * 0.6f)
    private val globes = FloatArray(1 + WINDOW_X.size) { if (it == 0) home.lantern * haze * 0.8f else home.lamps[it - 1] * haze * 0.6f }.also { all -> if (live) for (i in all.indices) all[i] *= smooth(0.1f, 0.3f, haze) }

    /** The same as [lampsInTheHaze] for a single pixel. */
    fun hazy(x: Int, y: Int, tone: Float): Float {
        if (x < HAZE_LEFT || x > HAZE_RIGHT || y < HAZE_TOP || y >= SHORE) return tone
        var t = globe(x, y, tone, 163f, 132f, 15f, globes[0])
        for (i in WINDOW_X.indices) t = globe(x, y, t, WINDOW_X[i] + 2f, if (i == 0) 123f else 132f, 10f, globes[i + 1])
        return t
    }

    private fun globe(x: Int, y: Int, t: Float, cx: Float, cy: Float, radius: Float, strength: Float): Float {
        if (strength <= 0.01f || t >= 2.2f) return t
        val d = hypot(x - cx, y - cy) / radius
        return if (d >= 1f) t else minOf(t + (1f - d) * (1f - d) * 2f * strength, 2.2f)
    }

    /** Lamps make a soft globe in fog, rain and falling snow. */
    fun lampsInTheHaze() {
        if (live) {
            map.paint(HAZE_LEFT, HAZE_TOP, HAZE_RIGHT, SHORE - 1) { x, y, t -> hazy(x, y, t) }
            return
        }
        if (haze < 0.15f) return
        halo(163f, 132f, 15f, home.lantern * haze * 0.8f)
        for ((i, x) in WINDOW_X.withIndex()) halo(x + 2f, if (i == 0) 123f else 132f, 10f, home.lamps[i] * haze * 0.6f)
    }

    fun foreground() {
        plants()
        if (staging.guests) nearby()
    }

    fun plants() {
        waterLilies()
        flowers()
    }

    /** Whoever is about in front of meadow and reeds. */
    fun nearby() {
        if (here(Wildlife.Visitor.HERON)) heron(aside(Wildlife.Visitor.HERON))
        if (here(Wildlife.Visitor.DEER) && inTheMeadow) stag(aside(Wildlife.Visitor.DEER))
        fireflies()
        if (here(Wildlife.Visitor.BUTTERFLIES)) butterflies(aside = aside(Wildlife.Visitor.BUTTERFLIES))
        now(Wildlife.Moment.DRAGONFLY)?.let { dragonfly(it.age) }
    }

    fun stag(aside: Int = 0) = STAG.draw(196 + aside, 182 + if (tick / 40 % 6 == 3 && aside == 0) 1 else 0, glowing = true, mirrored = leaves(Wildlife.Visitor.DEER))

    fun fireflies() {
        val swarm = visits?.fireflies ?: wild.fireflies
        if (swarm > if (live) 0f else 0.05f) for (i in 0 until (34 * swarm * spread).toInt()) {
            val glow = sin(Loop.angle(tick, 3 + i % 3, FIREFLY_PERIOD) + i * 2.1f)
            if (glow < 0.1f) continue
            val x = Math.round(map.left + Noise.hash(i, 1, 350) * map.view.width + sin(Loop.angle(tick, 1, FIREFLY_PERIOD) + i) * 6f)
            val y = Math.round(158f + Noise.hash(i, 2, 350) * 52f + cos(Loop.angle(tick, 1, FIREFLY_PERIOD) + i * 1.7f) * 4f)
            map[x, y] = 3f
            if (glow > 0.8f) for ((dx, dy) in CROSS) map[x + dx, y + dy] = maxOf(map[x + dx, y + dy], 1.4f)
        }
    }

    fun butterflies(which: IntRange = 0..1, aside: Int = 0) {
        for (i in which) {
            val x = Math.round((if (i == 0) 66f else 236f) + sin(Loop.angle(tick, 1, BUTTERFLY_PERIOD) + i * 3f) * 15f + sin(Loop.angle(tick, 3, BUTTERFLY_PERIOD)) * 3f) + if (i == 0) -aside else aside
            val y = Math.round(188f + cos(Loop.angle(tick, 2, BUTTERFLY_PERIOD) + i) * 6f)
            map[x, y] = 0f; if (tick / 2 % 2 == 0) { map[x - 1, y - 1] = 3f; map[x + 1, y - 1] = 3f; map[x - 1, y] = 3f; map[x + 1, y] = 3f } else { map[x, y - 1] = 3f }
        }
    }

    fun dragonfly(age: Int) {
        // In a live lake it darts in from the side and out again.
        val aside = if (!live) 0f else (maxOf(DART - age, age - Wildlife.Moment.DRAGONFLY.length + DART, 0)) * (map.left - 80f) / DART
        val x = Math.round(52f + sin(age * 0.09f) * 20f + (if (age / 14 % 2 == 0) 0 else 5) + aside)
        val y = Math.round(172f + sin(age * 0.15f) * 6f)
        map.rect(x - 2, y, x + 2, y, 0f); map[x + 3, y] = 0f
        if (age % 2 == 0) { map[x + 1, y - 1] = 3f; map[x, y - 2] = 3f; map[x + 2, y - 2] = 3f } else { map[x + 1, y + 1] = 3f; map[x, y - 1] = 3f }
    }

    fun heron(aside: Int = 0) {
        val fishing = tick / 50 % 5 == 3 && aside == 0
        (if (fishing) HERON_FISHING else HERON).draw(86 + aside, 180, glowing = true, mirrored = leaves(Wildlife.Visitor.HERON))
        if (aside == 0) ring(90f, 200f, 3f + tick / 10 % 3, minOf(light.skyLow + 0.4f, 2.4f), true)
    }

    private fun waterLilies() {
        val grown = state.season(150, 270, 15)
        if (grown < 0.1f || state.ice > 0.1f) return
        for ((i, p) in LILIES.withIndex()) {
            val rx = p.third * grown
            for (y in p.second - 2..p.second + 2) for (x in (p.first - rx).toInt()..(p.first + rx).toInt()) {
                val d = hypot((x - p.first) / rx, (y - p.second) / (rx * 0.34f))
                if (d <= 1f && (x != p.first + 1 || y >= p.second)) map[x, y] = if (y < p.second && d > 0.5f) dim(1.5f) else 0.35f
            }
            // The flowers close at night.
            if (i % 2 == 0 && grown > 0.7f) { map[p.first - 1, p.second - 2] = dim(3f); if (day > 0.4f) { map[p.first - 2, p.second - 1] = 3f; map[p.first, p.second - 1] = 3f; map[p.first - 1, p.second - 1] = 2f } }
        }
    }

    private fun flowers() {
        val bloom = state.season(110, 245, 15) * (1f - state.snowCover)
        if (bloom < 0.05f) return
        for (i in 0 until (34 * bloom * spread).toInt()) {
            val x = map.left + (Noise.hash(i, 1, 360) * map.view.width).toInt()
            if (x in 96..186) continue
            val y = map.view.land.ground[x.toFloat()].toInt() + 1 + (Noise.hash(i, 2, 360) * 9).toInt()
            if (y + 3 >= state.quiet.lawn || live && staging.memory?.calm?.quiet?.holds(x, y) == true) continue
            val tone = dim(if (i % 3 == 0) 3f else 2f)
            map[x, y] = tone
            if (i % 4 == 0) { map[x - 1, y + 1] = tone; map[x + 1, y + 1] = tone; map[x, y + 2] = tone; map[x, y + 1] = 1f }
        }
    }

    companion object {
        // Periods in ticks; an hour holds a whole number of each, so that nothing jumps when it is over.
        const val BIRDS_PERIOD = 360
        const val BATS_PERIOD = 60
        const val BALLOON_PERIOD = 80
        const val FIREFLY_PERIOD = 120
        const val BUTTERFLY_PERIOD = 100
        const val HERON_PERIOD = 750

        /** Ticks a dragonfly needs to come in from the side. */
        private const val DART = 24

        /** Above this row no lamp makes the haze glow. */
        const val HAZE_TOP = 113
        const val HAZE_LEFT = 148
        const val HAZE_RIGHT = 224
        const val DUCK_SPEED = 330f / (26 * 60_000 / Loop.TICK_MILLIS)
        const val GEESE_SPEED = 1.05f
        const val PLANE_SPEED = 0.75f
        const val SATELLITE_X = 0.72f
        const val SATELLITE_Y = -0.2f

        /** Column of the Christmas tree and its first row. */
        const val TREE = 169
        const val TREE_TOP = 110

        /** Pixels of a full washing line. */
        private const val WASHING = 38

        private class Snow(val x: Int, val y: Int, val tone: Float)

        /**
         * The whole snowman of [snowman] in the order in which it grows: three balls that get larger, each on the ground or on the one
         * below it, then arms, buttons, face and hat. Snow has a tone below zero.
         */
        private val SNOWMAN: Array<Snow> by lazy(LazyThreadSafetyMode.PUBLICATION) {
            fun ball(cy: Float, r: Float) = (218..230).flatMap { x -> ((cy - r).toInt()..minOf((cy + r).toInt() + 1, 139)).map { y -> Snow(x, y, -1f) } }.filter { hypot(it.x - 223f, it.y - cy) <= r }
                // The size at which a ball that lies on the same ground reaches this pixel.
                .sortedBy { p -> (cy + r - p.y + 0.5f).let { up -> ((p.x - 223f) * (p.x - 223f) + up * up) / up } + Noise.hash(p.x, p.y, 321) * 0.4f }
            val rest = intArrayOf(220, 132, 219, 131, 226, 132, 227, 131, 223, 134, 223, 132, 222, 129).toList().chunked(2) { (x, y) -> Snow(x, y, 0f) } + Snow(224, 129, 1f) +
                (221..225).map { Snow(it, 126, 0f) } + (222..224).map { Snow(it, 125, 0f) }
            (ball(137.2f, 3.1f) + ball(132.6f, 2.3f) + ball(128.9f, 1.6f) + rest).toTypedArray()
        }

        val CROSS = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)

        /** Left edges of the windows: attic, parlour, living room, kitchen. */
        val WINDOW_X = intArrayOf(186, 186, 200, 212)

        private val BIRD_PLACES = listOf(-16 to 4, 0 to -4, 13 to 6, 28 to 0)
        private val BRANCHES = listOf(-6 to 124, 8 to 121, -7 to 117, 9 to 115, -4 to 112, 6 to 111)
        private val ORION = listOf(-9f to -14f, 9f to 15f, 7f to -12f, -7f to 17f, -3f to 1.5f, 0f to 0f, 3f to -1.5f, 0f to 6f)
        private val LILIES = listOf(Triple(222, 188, 5f), Triple(236, 184, 4f), Triple(246, 190, 6f), Triple(212, 194, 4f), Triple(92, 197, 4f), Triple(262, 186, 4f))

        private val FISH_UP = Sprite(".....000", "....0000", "...00033", "..000330", ".000330.", "0.0033..", "0000....", "..00....")
        private val FISH_LEVEL = Sprite("..........", "..........", "0...0000..", "00.000000.", ".000333300", "00..3333..", "0.........")
        private val FISH_DOWN = Sprite("..00....", "0000....", "0.0000..", ".000000.", "..330000", "...33000", "....3300", ".....000")
        private val DRAKE = Sprite(".....000.", ".....0022", "0....33..", "00033300.", ".0000000.")
        private val DUCK = Sprite(".....00..", ".....0002", "0....00..", "00022200.", ".0000000.")
        private val DUCKLING = Sprite("..00", "0000", ".00.")
        private val DEER = Sprite("0.0........", ".00........", "000........", "..00......0", "..000000000", "...0000000.", "...0000000.", "...0.....0.", "...0.....0.", "...0.....0.")
        private val DEER_DRINKING = Sprite("...........", "...........", "...........", "..........0", "..000000000", ".000000000.", ".0.0000000.", "00.0.....0.", "00.0.....0.", "0..0.....0.")
        private val STAG = Sprite(
            "0..0...0..........", "0.00..0...........", ".00.0.0...........", "..0.000...........", "..0000............", ".00000............", "000000............", "000000............",
            "..00000...........", "...00000000000....", "...0000000000000..", "...00000000000000.", "....0000000000000.", "....0000000000000.", "....000000000000..", "....00.00...0000..",
            "....00.0.....0.00.", "....0..0.....0..0.", "....0..0.....0..0.", "....0..0.....0..0.", "....0..0.....0..0.", "...00.00....00.00.",
        )
        private val HERON = Sprite(
            "....000....", "..0002000..", "......01222", "......0....", ".....00....", ".....0.....", ".....00....", "...0000....", "..00000....", ".000000....",
            "000000.....", "00000......", "0..0.0.....", "...0.0.....", "...0.0.....", "...0.0.....", "...0.0.....", "...0.0.....", "...0.00....", "...00......",
        )
        private val HERON_FISHING = Sprite(
            "...........", "...........", "...........", "...........", "...........", "........000", "......00.00", "...00000.02", "..00000...2", ".000000...2",
            "000000.....", "00000......", "0..0.0.....", "...0.0.....", "...0.0.....", "...0.0.....", "...0.0.....", "...0.0.....", "...0.00....", "...00......",
        )
        private val CAT_SITTING = Sprite("3.3...", "333...", "333...", ".3333.", ".33333")
        private val CAT_WALKING = arrayOf(Sprite("......", "3.3...", "333..3", "333333", "3.3..3"), Sprite("......", "3.3...", "333..3", "333333", ".33.3."))
        private val CAT_LYING = Sprite("......", "......", "3.3...", "333333", "333333")
    }
}
