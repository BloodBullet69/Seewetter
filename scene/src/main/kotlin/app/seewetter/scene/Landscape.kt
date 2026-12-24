package app.seewetter.scene

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

/** Last row of land; the lake begins below and mirrors everything above. */
internal const val SHORE = 141

internal class Landscape(private val map: ToneMap, private val state: SceneState, private val light: Light, private val discs: List<Disc>, private val details: Details, private val staging: Staging, private val onLake: () -> Unit) {
    private val home = details.home
    private val white = state.snowCover
    private val snowy = white > 0.3f
    private val sun = discs.firstOrNull { !it.moon }
    private val moon = discs.firstOrNull { it.moon }

    /** The light that shapes mountain and trees: the sun while it is up, else the moon. */
    private val disc = if (sun != null && sun.y < 118f) sun else moon ?: sun
    private val tick = state.tick

    /** Where the deep sky ends and the bright one begins: not before the writing does. */
    private val sink = maxOf(0f, minOf(state.quiet.bottom - lerp(light.skyFrom, light.skyTo, ((1.35f - light.skyTop) / (light.skyLow - light.skyTop)).coerceIn(0.1f, 0.9f)), 60f))
    private val near = state.quiet.field(map.view)
    private val skyFrom = light.skyFrom + sink
    private val skyTo = light.skyTo + sink
    private val view = map.view

    /** The stars twinkle to a beat of their own. */
    private val twinkle = tick / 5 % 8

    /** Clouds and boat drift with the clock; within a loop they stand still. */
    private val drifting = if (staging.loops) 0 else tick

    /** Where nothing stands in front of the sky; shooting stars pass only there. */
    var openSky = BooleanArray(0)
        private set

    /** Everything behind the house; returns the sky alone. */
    private fun distance(): FloatArray {
        sky()
        details.nightSky()
        discs.forEach(::celestial)
        val plain = map.tones.copyOf()
        details.plane()
        clouds(front = false)
        details.rainbow()
        mountain()
        clouds(front = true)
        details.inTheAir()
        hill()
        farForest()
        nearFirs()
        rightForest()
        return plain
    }

    fun paint() {
        // Fireworks and guests do move in the sky.
        val backdrop = staging.backdrop?.takeIf { staging.loops && !staging.guests && !state.flash && details.home.fireworks <= 0f }
        val plain = if (backdrop == null) distance() else backdrop.sheet(twinkle) { distance().let { Backdrop.Sheet(map.tones.copyOf(), it) } }.let { it.tones.copyInto(map.tones); it.plain }
        house()
        smoke()
        map.paint(top = SHORE - 1, bottom = SHORE) { x, y, t -> if (y == SHORE) 0.1f else if (snowy && Noise.value(x / 6f, 7f, 99) < white * 0.7f) dim(1.9f) else minOf(t, 0.9f + Noise.hash(x, y) * 0.3f) }
        details.shore()
        openSky = BooleanArray(plain.size) { plain[it] == map.tones[it] }
        lake()
        onLake()
        details.onTheWater()
        boat()
        jetty()
        if (staging.guests) details.catOnJetty()
        if (light.mist > 0.02f) mist()
        details.lampsInTheHaze()
        foreground()
        details.foreground { x -> GROUND[x.toFloat()].toInt() }
    }

    private fun dim(tone: Float) = lerp(tone * 0.6f, tone, state.daylight)

    private fun sky() {
        val cover = maxOf(state.weather.cover, state.weather.fog)
        // The Milky Way shows only when no bright moon is up.
        val moonlight = moon?.let { it.visible * state.moonlit } ?: 0f
        val milky = light.stars * (1f - smooth(0f, 0.4f, cover)) * (1f - smooth(0.05f, 0.4f, moonlight))
        map.paint(bottom = SHORE) { x, y, _ ->
            var t = lerp(light.skyTop, light.skyLow, smooth(skyFrom, skyTo, y.toFloat()))
            for (d in discs) {
                val away = hypot(x - d.x, y - d.y) - d.radius
                val glow = light.glow * d.visible * (if (d.moon) (0.25f + 0.75f * state.moonlit) * (1f - state.daylight) else 1f) * (1f - (away / (light.glowReach * 1.7f)).coerceIn(0f, 1f)).pow(1.6f)
                val limit = if (d.moon) 1.7f else 2f
                if (glow > 0f && t < limit) t = minOf(t + glow, limit)
            }
            if (cover > 0f) {
                // Low cloud: long bands, denser towards the top.
                val n = Noise.fbm(x / 46f - (drifting * 0.02f + state.hour * 40f) * state.wind, y / 13f, 7)
                t = lerp(t, (t + (n - 0.5f) * 1.9f * (1f - smooth(70f, 125f, y.toFloat()) * 0.8f)).coerceIn(0f, 2.3f), cover)
            }
            if (milky > 0.02f) {
                val across = (y - 98f + x * 0.4f) / 1.08f
                val dust = Noise.fbm(x / 13f + 9f, y / 9f, 45)
                t += milky * kotlin.math.exp(-(across * across) / 260f) * (smooth(0.3f, 0.8f, dust) * 0.75f + (Noise.hash(x, y, 46) - 0.5f) * 0.5f)
            }
            if (state.flash) t = minOf(t + 0.7f, 2.4f)
            // Calm the sky behind place and condition so that both stay readable.
            val calm = (1f - smooth(42f, 108f, (x - view.textLeft).toFloat())) * (1f - smooth(view.textBottom - 18f, view.textBottom + 4f, y.toFloat())) * lerp(0.5f, 0.95f, cover)
            val close = near[map.index(x, y)]
            lerp(lerp(t, minOf(t, 1f), calm), minOf(t, 1.15f), close * 0.9f)
        }
        if (light.stars > 0.05f) stars()
    }

    private fun stars() {
        val count = (light.stars * (1f - maxOf(state.weather.cover, state.weather.fog)) * if (moon == null) 190 else lerp(170f, 110f, state.moonlit).toInt()).toInt()
        for (i in 0 until count) {
            val x = view.left + (Noise.hash(i, 1, 40) * view.width).toInt()
            val y = view.top + (Noise.hash(i, 2, 40).pow(1.25f) * (112 - view.top)).toInt()
            if (discs.any { hypot(x - it.x, y - it.y) < it.radius + 9 } || details.nearOrion(x, y)) continue
            if (details.behindText(x, y)) continue
            val shines = Noise.hash(i, twinkle, 41) > 0.12f
            map[x, y] = if (!shines) 1f else if (i % 3 == 0) 2f else 3f
            if (i % 17 == 0 && shines) for ((dx, dy) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) map[x + dx, y + dy] = 2f
        }
    }

    private fun celestial(disc: Disc) {
        val r = disc.radius
        map.paint((disc.x - r - 1).toInt(), (disc.y - r - 1).toInt(), (disc.x + r + 1).toInt(), (disc.y + r + 1).toInt()) { x, y, t ->
            val dx = x + 0.5f - disc.x
            val dy = y + 0.5f - disc.y
            if (hypot(dx, dy) > r) t else lerp(t, if (disc.moon) moonTone(dx / r, dy / r, t, lerp(light.skyTop, light.skyLow, smooth(skyFrom, skyTo, y.toFloat())), disc.tilt) else 3f, disc.visible)
        }
    }

    private fun moonTone(u0: Float, v0: Float, sky: Float, plain: Float, tilt: Float): Float {
        // Seen from Europe the lit side leans up while the moon rises and down while it sets.
        val u = u0 * cos(tilt) + v0 * sin(tilt)
        val v = -u0 * sin(tilt) + v0 * cos(tilt)
        val phase = state.moonPhase
        val limb = kotlin.math.sqrt(maxOf(0f, 1f - v * v))
        val edge = cos(phase * 2f * Math.PI.toFloat()) * limb
        val lit = if (phase <= 0.5f) u > edge else u < -edge
        // The dark side is as bright as the plain sky around it, without the glow.
        if (!lit) return minOf(sky, plain + 0.1f)
        val craters = arrayOf(floatArrayOf(-0.28f, -0.3f, 0.3f), floatArrayOf(0.02f, -0.45f, 0.2f), floatArrayOf(0.36f, 0.2f, 0.26f), floatArrayOf(-0.22f, 0.46f, 0.14f), floatArrayOf(0.62f, -0.2f, 0.1f))
        return if (craters.any { hypot(u - it[0], v - it[1]) < it[2] }) 2f else 3f
    }

    private class Cloud(val x: Float, val base: Float, val scale: Float, val front: Boolean, val puffs: List<FloatArray>)

    private fun clouds(front: Boolean) {
        val amount = state.weather.clouds * (1f - smooth(0.3f, 0.85f, maxOf(state.weather.cover, state.weather.fog)))
        // A clear night shows stars instead.
        val present = amount * lerp(smooth(0.4f, 1f, state.weather.clouds), 1f, state.daylight)
        if (present < 0.05f) return
        val travel = maxOf(SCENE_WIDTH, view.width) + 130f
        val start = minOf(view.left, 0) - 65f
        val drift = (drifting * 0.1f + (state.hour - 12f) * 45f) * state.wind
        for (cloud in CLOUDS) {
            if (cloud.front != front) continue
            val grow = cloud.scale * lerp(0.55f, 1.32f, smooth(0f, 1f, present).let { if (present > 0.3f) lerp(0.74f, 1f, (present - 0.3f) / 0.7f) else present * 2.4f })
            val cx = ((cloud.x + drift - start) % travel + travel) % travel + start
            val reach = 64 * grow
            val base = cloud.base + state.quiet.sink(cx - reach * 0.7f, cx + reach * 0.7f, cloud.base - 27 * grow)
            map.paint((cx - reach).toInt(), (base - 34 * grow).toInt(), (cx + reach).toInt(), (base + 5).toInt()) { x, y, t ->
                if (discs.any { it.visible > 0.6f && hypot(x + 0.5f - it.x, y + 0.5f - it.y) < it.radius + 1f }) return@paint t
                val wobble = (Noise.fbm((x - cx) / 5f + 40f, y / 5f, 11) - 0.5f) * 5f
                val depth = cloud.puffs.maxOf { (px, py, r) -> r * grow - hypot(x - cx - px * grow, (y - base - py * grow) * 1.15f) } + wobble - 34f * near[map.index(x, y)]
                val bottom = base + (Noise.value((x - cx) / 6f + 40f, 3f, 12) - 0.5f) * 3f
                if (depth <= 0f || y > bottom + 3) return@paint t
                val shade = smooth(base - 9 * grow, bottom + 2, y.toFloat())
                val body = light.cloud - light.wisp * (0.3f + 0.5f * Noise.fbm((x - cx) / 9f + 40f, y / 3f, 13))
                val lit = lerp(body, minOf(body, light.skyLow + 0.25f), shade * 0.95f)
                if (y > bottom) lerp(t, lit, 0.5f) else lit
            }
        }
    }

    private fun ridge(x: Int): Float {
        val y = RIDGE[x.toFloat()]
        val rough = smooth(136f, 76f, y).coerceAtLeast(0.3f)
        return y - (Noise.fbm(x / 5f, 0f, 21) - 0.45f) * 9f * rough - (Noise.hash(x / 2, 0, 22) - 0.5f) * 2.2f * rough
    }

    /** Three planes: a calm face towards the lake between two flanks; the flank facing the light carries bright snow. */
    private fun mountain() {
        val toLeft = if (disc == null) 0.35f else ((100f - disc.x) / 45f).coerceIn(-1f, 1f)
        val extra = maxOf(state.weather.snow, white * 0.85f)
        // In late summer only the high gullies keep their snow.
        val melt = 1f - 0.5f * state.season(190, 270, 30) * (1f - extra)
        // Just before sunrise and after sunset the summit still catches the light.
        val alpenglow = (1f - smooth(0f, 0.75f, minOf(abs(state.hour - state.sunrise + 0.15f), abs(state.hour - state.sunset - 0.15f)))) * (1f - maxOf(state.weather.cover, state.weather.fog))
        fun rock(x: Float, y: Float): Float {
            val down = y - 44f
            val fan = (x - 97f - sin(down * 0.07f) * 4f) / (down * 0.42f + 5f)
            return Noise.fbm(fan * 3.4f + 20f, down / 24f, 26) * 0.7f + Noise.fbm(fan * 9f + 40f, down / 11f, 28) * 0.3f
        }
        map.paint(26, 50, 178, SHORE) { x, y, t ->
            val top = ridge(x)
            if (y < top) return@paint t
            val depth = y - top
            val jag = (Noise.fbm(y / 5f, x / 40f, 26) - 0.5f) * 11f
            val leftEdge = LEFT_EDGE[y.toFloat()] + jag
            val rightEdge = RIGHT_EDGE[y.toFloat()] + (Noise.fbm(y / 6f, x / 40f, 27) - 0.5f) * 10f
            // Ragged tongues of snow reach from the crest into the face.
            val tongue = 3f + Noise.fbm(x / 3.2f, 3f, 28) * 15f * (1f - smooth(66f, 104f, top)) + extra * 16f * Noise.fbm(x / 4f, y / 22f, 30)
            val grain = (Noise.fbm(x / 6f + y / 11f, y / 7f, 29) - 0.5f)
            val leftSun = 0.86f + 0.2f * toLeft
            val rightSun = 0.78f - 0.24f * toLeft
            val groove = (rock(x + 1.5f, y.toFloat()) - rock(x - 1.5f, y.toFloat())) * 7f * if (toLeft >= 0) 1f else -1f
            var tone = when {
                x < leftEdge -> lerp(light.face, light.snow, leftSun * melt) + grain * 0.4f + groove * 0.75f
                x > rightEdge -> lerp(light.face, light.snow, rightSun * 0.88f * melt) + grain * 0.4f + groove * 0.75f
                depth < tongue -> lerp(light.face, light.snow, 0.85f) + grain * 0.5f
                else -> {
                    // One big spur splits the face into a sunlit and a shaded half.
                    val spur = 98f + (y - 66f) * 0.24f + (Noise.fbm(y / 7f, 1f, 31) - 0.5f) * 12f
                    val side = if (x < spur) toLeft else -toLeft
                    light.face + side * 0.24f + grain * 0.3f + extra * 0.45f + groove.coerceIn(-0.6f, 0.9f) * 0.5f
                }
            }
            if (alpenglow > 0f) tone += alpenglow * 0.75f * (1f - smooth(64f, 96f, y.toFloat())) * if (x < 98) maxOf(toLeft, 0.25f) else maxOf(-toLeft, 0.25f)
            // Snow thins out towards the foot.
            if (x < leftEdge || x > rightEdge) tone = lerp(tone, light.face + 0.35f, smooth(108f, 128f, y + grain * 26f) * (1f - extra * 0.7f))
            lerp(tone.coerceIn(0f, 3f), light.skyLow, smooth(98f, 136f, y.toFloat()) * light.haze)
        }
    }

    private fun hill() = map.paint(188, 84, map.right, SHORE) { x, y, t ->
        val top = HILL[x.toFloat()] - Noise.hash(x / 2, 0, 31) * 2.5f
        if (y < top) t else lerp(light.forest + 0.55f, light.skyLow, light.haze * 0.35f) + (Noise.fbm(x / 6f, y / 6f, 32) - 0.5f) * 0.5f + snowCap(y - top, 5f)
    }

    private fun snowCap(depth: Float, reach: Float) = if (snowy && depth < reach) (1f - depth / reach) * 1.7f * white * lerp(0.6f, 1f, state.daylight) else 0f

    /** Leafy trees among the firs turn in October. */
    private val gold = if (!state.preferences.shows(Feature.SEASONS)) 0f else state.season(275, 312, 12) * lerp(0.4f, 1f, state.daylight)

    private fun farForest() = map.paint(top = 108, bottom = SHORE) { x, y, t ->
        val spike = (1f - abs((x + 400 + Noise.hash(x / 4, 1, 33) * 3) % 4f - 2f) / 2f) * (2f + Noise.hash(x / 4, 2, 33) * 4.5f)
        val top = TREELINE[x.toFloat()] - spike - (Noise.value(x / 11f, 0f, 34) - 0.5f) * 5f
        if (y < top) return@paint t
        light.forest + gold * smooth(0.5f, 0.62f, Noise.fbm(x / 7f, y / 6f, 36)) * 0.75f + (Noise.fbm(x / 5f, y / 4f, 35) - 0.55f) * 0.5f - (y - top) * 0.012f + snowCap(y - top, 4f)
    }

    private fun fir(cx: Int, top: Int, base: Int, half: Float, tone: Float, seed: Int) {
        val height = (base - top).toFloat()
        val tier = (height / 7f).coerceIn(3.5f, 6.5f)
        for (y in top..base) {
            val f = (y - top) / height
            val saw = ((y - top) % tier) / tier
            for (side in intArrayOf(-1, 1)) {
                val rough = Noise.hash(y, side, seed)
                val reach = half * f.pow(0.8f) * (0.55f + 0.45f * saw) + rough * 2.2f - 0.4f
                var d = 0
                while (d <= reach) {
                    val x = cx + side * d
                    val sunny = disc != null && (disc.x - cx) * side > 0
                    val rim = if (d > reach - 1.8f && sunny && saw > 0.4f) 0.5f else 0f
                    val cap = if (snowy && saw > 0.6f && Noise.hash(x / 2, y, seed + 2) > 0.95f - white * 0.5f) 2f * lerp(0.6f, 1f, state.daylight) else 0f
                    map[x, y] = tone + rim + cap + (Noise.hash(x, y, seed + 1) - 0.5f) * 0.2f
                    d++
                }
            }
        }
        map[cx, top - 1] = tone
    }

    private fun nearFirs() {
        val tone = light.forest * 0.05f
        for ((i, f) in FIRS.withIndex()) {
            val grown = home.tree && f[0] == Details.TREE
            fir(f[0], if (grown) Details.TREE_TOP else f[1], SHORE, f[2] * if (grown) 1.6f else 1.25f, tone, 50 + i)
        }
    }

    private fun rightForest() {
        val tone = light.forest * 0.07f
        for ((i, f) in RIGHT_FIRS.withIndex()) fir(f[0], f[1], SHORE, f[2] * 1.05f, tone + if (i < 4) 0.36f else 0f, 70 + i)
        map.paint(218, 124, map.right, SHORE) { x, y, t ->
            val top = 131 - (x - 218) * 0.1f - Noise.value(x / 3f, 0f, 90) * 6f
            if (y < top) t else tone + 0.14f + (Noise.fbm(x / 3f, y / 3f, 91) - 0.5f) * 0.85f + snowCap(y - top, 2.5f)
        }
    }

    /** Smoke shows how cold it is and where the wind blows: straight up on still frosty mornings, torn off in a storm. */
    private fun smoke() {
        val fire = home.fire
        if (fire < 0.1f) return
        val still = 1f - smooth(0.05f, 0.4f, state.breeze)
        val top = lerp(20f, 34f, still) * lerp(0.6f, 1f, fire)
        val count = (top * 1.2f).toInt()
        // Every puff takes the place of one further up once per loop.
        val spacing = top / count
        val advance = Math.round(0.38f * Loop.TICKS / spacing) * spacing / Loop.TICKS
        for (i in 0 until count) {
            val rise = (i * spacing + tick % Loop.TICKS * advance) % top
            val f = rise / top
            val x = 210.5f + state.wind * rise * (0.35f + f * 1.5f) + sin(rise * 0.42f) * (0.5f + rise * 0.09f)
            val r = (0.9f + rise * lerp(0.1f, 0.15f, fire)) * (1f + home.kindling * 0.4f)
            val y0 = 109 - rise * (1f - state.breeze * 0.35f)
            map.paint((x - r).toInt(), (y0 - r).toInt(), (x + r).toInt(), (y0 + r).toInt()) { px, py, t ->
                val d = hypot(px - x, py - y0)
                if (d >= r) return@paint t
                val body = lerp(0.8f, 2.1f, state.daylight) - home.kindling * 0.8f
                // Air eats holes into the plume, more the higher it gets.
                val torn = Noise.fbm(px / 3.4f, (py + tick % Loop.TICKS * advance) / 3.4f, 98) - 0.32f - f * 0.22f + (1f - d / r) * 0.35f
                if (torn < 0f) return@paint t
                lerp(t, maxOf(body, minOf(t, 2f) * (1f - home.kindling) + 0.35f * (1f - state.daylight)), (1f - f) * (0.35f + 0.5f * fire))
            }
        }
        if (state.daylight < 0.4f && tick % 20 < 2 && fire > 0.6f) map[211 + tick % 20, 105 - tick % 20 * 2] = 3f
    }

    private fun house() {
        val wall = light.wall
        val roof = 0.12f
        val dayPane = lerp(0.25f, 0.1f, state.daylight)
        val depth = (white * 7f).toInt()
        map.rect(208, 111, 212, 118, roof)
        map.rect(207, 110, 213, 110, if (snowy && home.fire < 0.5f) dim(3f) else 0.8f)
        // Roof, long side
        for (y in 117..127) for (x in 188 + (y - 117) * 9 / 10..216 + (y - 117) / 3) {
            val tile = if ((y - 117) % 3 == 1 && (x + y) % 4 != 0) 0.95f else roof
            map[x, y] = if (snowy && y - 117 < depth + (Noise.hash(x / 2, 1, 95) * 2).toInt()) dim(2.9f) else tile
        }
        map.rect(197, 127, 218, 137, minOf(wall, wall * 0.9f))
        // Gable
        for (y in 118..137) {
            val half = if (y < 127) (y - 118) else 8
            for (x in 188 - half..188 + half) map[x, y] = wall
        }
        for (i in 0..10) {
            for (o in 0..1) {
                map[188 - i, 117 + i - o] = if (snowy && o == 1) dim(3f) else roof
                map[188 + i, 117 + i - o] = if (snowy && o == 1) dim(3f) else roof
            }
        }
        // Icicles hang from the eaves while snow lies on the roof and it thaws by day.
        if (white > 0.4f && state.temperature in -9f..2.5f) for (x in 198..218 step 3) map.rect(x, 128, x, 128 + (Noise.hash(x, 2, 96) * 3).toInt(), 2f)
        val attic = lerp(dayPane, 3f, home.lamps[0])
        map.rect(187, 122, 189, 124, attic)
        map[187, 122] = wall; map[189, 122] = wall; map[187, 124] = wall; map[189, 124] = wall
        for (i in 1..3) {
            val x = Details.WINDOW_X[i]
            val lamp = home.lamps[i]
            // The living room flickers in the light of the fire.
            val flicker = if (i == 2 && home.fire > 0.3f && Noise.hash(tick / 2 % 20, 5, 97) < 0.3f) 0.45f else 0f
            val pane = lerp(dayPane, 3f, lamp) - flicker * lamp
            map.rect(x, 130, x + 4, 134, pane)
            if (home.openWindows && i != 1) {
                // Both wings stand open, a curtain moves in the draught.
                for (y in 130..134) { map[x - 1, y] = minOf(wall, 1.2f); map[x + 5, y] = minOf(wall, 1.2f) }
                map[x - 2, 131] = 1.2f; map[x - 2, 134] = 1.2f; map[x + 6, 131] = 1.2f; map[x + 6, 134] = 1.2f
                val blown = (sin(Loop.angle(tick, 1) + i) + 1f) * (0.4f + state.breeze)
                for (y in 130..133) map[x + if (y > 131) blown.toInt() else 0, y] = if (lamp > 0.5f) 2f else dim(2.4f)
            } else {
                val frame = lerp(minOf(wall, 2f), wall, lamp)
                map.rect(x + 2, 130, x + 2, 134, frame)
                map.rect(x, 132, x + 4, 132, frame)
            }
        }
        if (staging.guests) details.catInWindow()
        map.rect(207, 130, 209, 137, if (home.lamps[3] > 0.5f) 0.3f else 0.7f)
        map[209, 134] = dim(2.5f)
        map.rect(179, 138, 219, 139, 0f)
        if (snowy) for (x in 179..219) if (x !in 205..211 && Noise.hash(x, 3, 98) < white) map[x, 138] = dim(2.6f)
    }

    private fun lake() {
        val still = map.tones.copyOf()
        // On a still evening the lake is a mirror, in a gale it is torn.
        val wave = tick * lerp(0.38f, 0.9f, state.breeze)
        val rough = lerp(0.6f, 1.45f, smooth(0f, 0.9f, state.breeze))
        map.paint(top = SHORE + 1, bottom = 214) { x, y, _ ->
            val d = (y - SHORE).toFloat()
            val sway = (Noise.value(x / (7f + d * 0.15f) + wave * 0.12f, y * 0.8f, 100) - 0.5f) * (1.5f + d * 0.16f) * rough
            val my = (SHORE + 1 - d * (1f + d * 0.009f)).toInt().coerceIn(maxOf(map.top, 6), SHORE)
            val mx = (x + sway).toInt().coerceIn(map.left, map.right)
            var t = still[map.index(mx, my)]
            val open = lerp(light.skyTop, light.skyLow, 0.55f)
            t = lerp(t, open, smooth(4f, 70f, d) * 0.62f)
            // Wind lanes: long, flat, brighter and darker.
            val lane = Noise.fbm(x / (26f + d * 0.5f) + wave * 0.02f, y / 5.5f, 101)
            val fine = Noise.value(x / (5f + d * 0.12f) + wave * 0.18f, y * 1.1f, 102)
            t += (lane - 0.5f) * 2.1f * smooth(3f, 30f, d) * lerp(0.8f, 1.15f, state.breeze) + (fine - 0.5f) * 0.65f * rough
            t -= smooth(26f, 66f, d) * 0.85f
            t -= light.wisp * 0.4f
            t = minOf(t, if (light.skyTop < 0.8f) 1.9f else 2.6f)
            // White caps.
            if (state.breeze > 0.5f && Noise.value(x / 5f + wave * 0.3f, y * 0.9f, 105) > 1.18f - state.breeze * 0.3f) t += 0.9f
            for (source in discs) {
                if (source.y > SHORE + 6 || source.visible < 0.2f) continue
                val half = (source.radius * 0.3f + d * 0.31f) * lerp(0.75f, 1.15f, Noise.value(y * 0.7f, wave * 0.3f, 103))
                val off = abs(x - source.x - (Noise.value(y * 0.45f, wave * 0.25f, 104) - 0.5f) * 5f) / half
                if (off > 1.25f) continue
                val band = sin(d * (1.75f - d * 0.0075f) + sin(x * 0.28f + y * 0.35f) * 0.95f + wave)
                // A thin moon or a sun half below the ridge throws less light.
                val power = (if (source.moon) source.visible * (1f - state.daylight) else source.visible) * if (source.moon) (0.25f + 0.75f * state.moonlit) * (1f - smooth(98f, 116f, source.y)) else 1f - smooth(108f, 147f, source.y) * 0.6f
                if (power < 0.08f) continue
                val limit = -0.55f + off * off * 1.25f + (1f - power) * 1.5f
                if (band > limit) t = 3f else if (band > limit - 0.3f) t = maxOf(t, 1.9f)
            }
            t.coerceAtLeast(0.12f)
        }
        if (state.ice > 0.02f) ice(still)
    }

    /** Ice grows from the shores towards the middle; positive where the lake is closed at (x, y). */
    fun frozen(x: Int, y: Int): Float {
        if (state.ice <= 0.02f) return -1f
        val across = sin(((y - SHORE) / 72f).coerceIn(0f, 1f) * Math.PI.toFloat())
        val along = sin((x / SCENE_WIDTH.toFloat()).coerceIn(0f, 1f) * Math.PI.toFloat())
        val open = across * (0.45f + 0.4f * along) + (Noise.fbm(x / 21f, y / 6f, 140) - 0.5f) * 0.45f
        return state.ice * 1.1f - open
    }

    /** Dull, still mirror with cracks and drifted snow; the light lies on it as a broad sheen instead of glittering. */
    private fun ice(still: FloatArray) = map.paint(top = SHORE + 1, bottom = 214) { x, y, water ->
        val closed = frozen(x, y)
        if (closed < 0f) return@paint if (closed > -0.035f) minOf(water, 0.4f) else water
        val d = (y - SHORE).toFloat()
        val my = (SHORE + 1 - d * (1f + d * 0.009f)).toInt().coerceIn(maxOf(map.top, 6), SHORE)
        var mirror = 0f
        for (o in -2..2) mirror += still[map.index((x + o).coerceIn(map.left, map.right), (my + o * 2).coerceIn(maxOf(map.top, 6), SHORE))] / 5f
        val sheet = lerp(minOf(light.skyLow, 1.6f), 2.05f, state.daylight)
        var t = lerp(mirror, sheet, 0.45f + 0.2f * smooth(0f, 50f, d))
        for (source in discs) {
            if (source.y > SHORE) continue
            val off = abs(x - source.x) / (source.radius * 0.8f + d * 0.4f)
            val power = source.visible * if (source.moon) state.moonlit * (1f - state.daylight) else 0.8f
            if (off < 1f) t += (1f - off * off) * 0.95f * power
        }
        // Cracks run in long arcs and forks.
        val vein = abs(Noise.fbm(x / 34f + 3f, y / 11f, 141) - 0.5f)
        val fork = abs(Noise.fbm(x / 19f, y / 7f + 5f, 142) - 0.5f)
        if (vein < 0.006f + d * 0.00006f) t += 0.8f else if (vein < 0.016f) t -= 0.35f
        if (fork < 0.006f && d > 12f) t -= 0.7f
        // Wind lays the snow in long flat drifts.
        val drift = Noise.fbm(x / 38f, y / 6.5f, 143)
        if (white > 0.05f) t = lerp(t, dim(2.95f) , smooth(0.62f - white * 0.3f, 0.7f - white * 0.24f, drift) * 0.92f)
        if (closed < 0.03f) t = dim(3f)
        t.coerceIn(0.3f, 3f)
    }

    private fun boat() {
        if (state.ice > 0.25f) {
            // Before the lake freezes the boat is turned over on the jetty.
            for (i in 0..17) { val h = if (i in 3..14) 3 else if (i in 1..16) 2 else 1; for (k in 0 until h) map[150 + i, 141 - k] = if (k == h - 1 && snowy) dim(3f) else if (k == h - 1) dim(2f) else 0.6f }
            return
        }
        val bob = if (tick / 10 % 2 == 0) 0 else 1
        val y = 160 + bob
        // The boat keeps out of the glitter, where nobody would see it.
        val near = discs.filter { it.visible > 0.2f && (!it.moon || state.daylight < 0.5f) }.minOfOrNull { abs(it.x - 122f) } ?: 99f
        val left = Math.round(112f - 38f * (1f - smooth(18f, 52f, near)) + sin(state.hour * 9f) * 2f)
        val hull = lerp(2f, 3f, state.daylight)
        for (i in 0..19) {
            val sheer = if (i == 0 || i == 19) 2 else if (i == 1 || i == 18) 1 else 0
            map[left + i, y - sheer] = hull
            if (i in 1..18) map[left + i, y - sheer + 1] = if (i in 4..15) light.skyLow * 0.55f else hull
            if (i in 2..17) map[left + i, y + 2] = 0f
            if (i in 3..16) map[left + i, y + 3] = 0f
            if (i in 5..15 && i % 2 == 0) map[left + i, y + 5] = 0.4f
        }
        map.rect(left + 5, y - 1, left + 6, y, hull)
    }

    private fun jetty() {
        map.rect(149, 142, 180, 142, dim(1.9f))
        map.rect(149, 143, 180, 143, if (snowy) dim(2.8f) else 0f)
        for (x in intArrayOf(150, 157, 164, 171, 178)) map.rect(x, 143, x, 146, 0f)
    }

    private fun mist() {
        val strength = 0.38f * light.mist * if (state.weather.fog > 0.3f) 1f else lerp(1.7f, 0.7f, smooth(4f, 16f, state.temperature)) * (1f - smooth(0.3f, 0.7f, state.breeze))
        map.paint(top = 78, bottom = 206) { x, y, t ->
            val drift = tick * 0.05f * -state.wind.let { if (abs(it) < 0.1f) 0.1f else it }
            val band = Noise.fbm(x / 58f + drift * 0.3f, y / 9f, 110)
            val reach = smooth(78f, 122f, y.toFloat()) * (1f - smooth(150f, 206f, y.toFloat()))
            lerp(t, light.skyLow, (strength * reach * lerp(smooth(0.3f, 0.68f, band), 0.45f + 0.55f * band, smooth(1f, 2.2f, light.mist))).coerceIn(0f, 0.9f))
        }
    }

    private fun foreground() {
        val gust = if (state.breeze > 0.55f) 4 else 10
        val sway = if ((tick / gust) % 2 == 0) 0 else (if (state.wind < 0) -1 else 1) * if (state.breeze > 0.7f) 2 else 1
        for (x in map.left..map.right) {
            val base = GROUND[x.toFloat()]
            val clump = Noise.value(x / 9f, 0f, 120)
            val blade = Noise.hash(x, 0, 121).pow(2f) * (7f + clump * 15f) * GRASS[x.toFloat()] / 10f
            val top = (base - blade - clump * 3f).toInt()
            for (y in top..map.bottom) map[x, y] = 0f
            if (snowy) {
                val layer = (white * 2.6f + Noise.value(x / 14f, 1f, 122) * white * 2f).toInt()
                val bank = base.toInt() - (clump * 2f).toInt()
                if (blade < 6f) for (y in minOf(top, bank)..bank + layer) map[x, y] = dim(if (y == bank + layer) 1.5f else 2.9f)
            } else if (state.temperature < 0.5f && blade > 4f && Noise.hash(x, 8, 123) < 0.4f) map[x, top] = dim(2.2f)
        }
        for ((i, reed) in REEDS.withIndex()) {
            val (x, top, lean) = reed
            val foot = 212
            for (y in top..foot) {
                val bend = Math.round((1f - (y - top) / (foot - top).toFloat()) * lean) + if (i % 2 == 0 && y < top + 14) sway else 0
                map[x + bend, y] = 0f
                if (y in top + 4..top + 12) { map[x + bend - 1, y] = 0f; if (y in top + 5..top + 11) map[x + bend + 1, y] = 0f }
            }
            for (leaf in 0..2) {
                val side = if (leaf % 2 == 0) 1 else -1
                val length = 22 + (Noise.hash(i, leaf, 130) * 16).toInt()
                for (s in 0 until length) map[x + side * (s * s / (length * 3) + leaf), foot - s - leaf * 3] = 0f
            }
        }
    }

    internal companion object {
        val RIDGE = Curve(26 to 133, 36 to 124, 44 to 119, 52 to 113, 58 to 107, 63 to 99, 67 to 93, 72 to 90, 78 to 86, 83 to 78, 86 to 71, 90 to 67, 95 to 63, 99 to 65, 103 to 67, 107 to 73, 111 to 81, 116 to 87, 123 to 95, 131 to 102, 140 to 111, 150 to 119, 162 to 127, 176 to 136)
        val LEFT_EDGE = Curve(60 to 90, 72 to 89, 80 to 88, 88 to 80, 94 to 68, 104 to 63, 118 to 58, 136 to 54)
        val RIGHT_EDGE = Curve(60 to 104, 72 to 106, 84 to 108, 96 to 114, 108 to 124, 120 to 136, 136 to 152)
        val HILL = Curve(188 to 124, 204 to 113, 218 to 101, 232 to 95, 248 to 98, 275 to 92)
        val TREELINE = Curve(0 to 121, 18 to 122, 40 to 128, 62 to 129, 84 to 132, 104 to 136, 128 to 136, 150 to 134, 168 to 131, 196 to 131, 230 to 124, 275 to 122)
        val GROUND = Curve(0 to 189, 22 to 192, 40 to 199, 70 to 207, 108 to 212, 150 to 212, 200 to 209, 240 to 205, 275 to 200)
        val GRASS = Curve(0 to 14, 60 to 12, 90 to 7, 120 to 3, 160 to 3, 200 to 8, 240 to 12, 275 to 13)
        val FIRS = listOf(
            intArrayOf(2, 126, 5), intArrayOf(10, 131, 4), intArrayOf(17, 134, 3), intArrayOf(47, 132, 4), intArrayOf(53, 129, 5), intArrayOf(61, 122, 6), intArrayOf(70, 127, 5),
            intArrayOf(-9, 128, 5), intArrayOf(-20, 124, 6), intArrayOf(-31, 130, 4), intArrayOf(-44, 126, 5), intArrayOf(-58, 129, 5), intArrayOf(-70, 125, 6), intArrayOf(-84, 128, 5),
            intArrayOf(77, 133, 3), intArrayOf(82, 131, 4), intArrayOf(116, 134, 3), intArrayOf(121, 132, 4), intArrayOf(154, 135, 3), intArrayOf(160, 128, 5), intArrayOf(169, 117, 6), intArrayOf(175, 131, 4),
        )
        val RIGHT_FIRS = listOf(
            intArrayOf(221, 112, 7), intArrayOf(233, 103, 9), intArrayOf(246, 106, 8), intArrayOf(258, 101, 9),
            intArrayOf(227, 104, 8), intArrayOf(239, 93, 10), intArrayOf(253, 99, 9), intArrayOf(265, 84, 12), intArrayOf(275, 96, 9), intArrayOf(222, 122, 5),
            intArrayOf(286, 90, 11), intArrayOf(298, 98, 9), intArrayOf(309, 87, 11), intArrayOf(322, 97, 9), intArrayOf(334, 91, 10), intArrayOf(347, 99, 9), intArrayOf(359, 93, 10),
        )
        val REEDS = listOf(Triple(8, 164, -2), Triple(21, 159, 2), Triple(31, 150, 4), Triple(38, 168, -2), Triple(59, 183, 1), Triple(253, 177, -1), Triple(270, 180, 1))
        private val CLOUDS = listOf(
            Cloud(17f, 86f, 1f, false, listOf(floatArrayOf(-18f, -6f, 12f), floatArrayOf(-2f, -15f, 13f), floatArrayOf(12f, -8f, 11f), floatArrayOf(27f, -4f, 8f))),
            Cloud(135f, 82f, 0.72f, true, listOf(floatArrayOf(-24f, -5f, 8f), floatArrayOf(-11f, -10f, 11f), floatArrayOf(5f, -7f, 10f), floatArrayOf(20f, -4f, 8f))),
            Cloud(212f, 97f, 1.15f, false, listOf(floatArrayOf(-40f, -3f, 6f), floatArrayOf(-24f, -8f, 10f), floatArrayOf(-7f, -6f, 9f), floatArrayOf(12f, -10f, 12f), floatArrayOf(28f, -16f, 13f), floatArrayOf(44f, -8f, 11f))),
        )
    }
}
