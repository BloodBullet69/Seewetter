package app.seewetter.scene

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin

/** Last row of land; the lake begins below and mirrors everything above. */
internal const val SHORE = 141

/** What stands in front of what in the distance; things that fly are hidden by whatever is nearer than they are. */
internal object Depth {
    const val SKY = 0
    const val DISC = 1
    const val CLOUD = 2
    const val MOUNTAIN = 3
    const val LOW_CLOUD = 4
    const val WOODS = 5

    /** Colours what is there and hides nothing. */
    const val GLOW = -1
}

/**
 * Paints the lake back to front. With [Staging.motion] it is the live one, of which every value only ever changes a
 * little from tick to tick; without it, it is the one of the widget, whose pictures stay what they are.
 */
internal class Landscape(private val map: ToneMap, private val state: SceneState, private val light: Light, private val discs: List<Disc>, private val details: Details, private val staging: Staging, private val onLake: () -> Unit = {}) {
    private val home = details.home
    private val white = state.snowCover
    private val motion = staging.motion
    private val live = motion != null
    private val yard = motion?.yard
    private val pace = staging.pace ?: Pace(state.tick, state.flash)
    private val memory = staging.memory ?: Memory(map.view)
    private val snowy = white > if (live) 0.02f else 0.3f
    private val sun = discs.firstOrNull { !it.moon }
    private val moon = discs.firstOrNull { it.moon }

    /** The same as an array, for loops over pixels: a list would make an iterator for every single one. */
    private val heavenly = discs.toTypedArray()

    /** The light that shapes mountain and trees: the sun while it is up, else the moon. */
    private val disc = if (sun != null && sun.y < 118f) sun else moon ?: sun

    /** Its column, and how bright the edges of the trees are towards it. */
    private val litFrom: Float? = if (motion != null) motion.lightX else disc?.x
    private val rim = if (motion != null) 0.5f * motion.lightPower else 0.5f
    private val tick get() = pace.tick

    /** Where the deep sky ends and the bright one begins: not before the writing does. */
    private val sink = maxOf(0f, minOf(state.quiet.bottom - lerp(light.skyFrom, light.skyTo, ((1.35f - light.skyTop) / (light.skyLow - light.skyTop)).coerceIn(0.1f, 0.9f)), 60f))
    private val near = if (live) memory.calm.field else state.quiet.takeIf { it.speaks }?.field(map.view)
    private val skyFrom = light.skyFrom + sink
    private val skyTo = light.skyTo + sink
    private val view = map.view

    /** The stars twinkle to a beat of their own. */
    private val twinkle get() = tick / 5 % 8

    /** Clouds and boat drift with the clock; within a loop they stand still. */
    private val drifting = if (staging.loops) 0 else tick

    /** Where nothing stands in front of the sky; shooting stars pass only there. */
    var openSky = BooleanArray(0)
        private set

    /** Everything behind the house; returns the sky alone. */
    private fun distance(): FloatArray {
        air()
        heaven()
        discs.forEach(::celestial)
        val plain = if (live) NONE else map.tones.copyOf()
        details.plane()
        beforeTheHills()
        details.inTheAir()
        woods()
        return plain
    }

    private fun air() {
        if (live) for (y in maxOf(map.top, map.first)..minOf(SHORE, map.last)) airRow(y) else sky()
    }

    /** Stars and what else is only seen at night. */
    fun heaven() {
        if (light.stars > if (live) 0f else 0.05f) stars()
        details.nightSky()
    }

    private fun beforeTheHills() {
        map.layer = Depth.CLOUD
        clouds(front = false)
        map.layer = Depth.GLOW
        details.rainbow()
        map.layer = Depth.MOUNTAIN
        mountain()
        map.layer = Depth.LOW_CLOUD
        clouds(front = true)
    }

    private fun woods() {
        map.layer = Depth.WOODS
        hill()
        farForest()
        nearFirs()
        rightForest()
    }

    /** What is far away and only follows clouds and light: all of the distance but stars and whatever flies. */
    fun scenery() {
        air()
        map.layer = Depth.DISC
        discs.forEach(::celestial)
        beforeTheHills()
        woods()
        bank()
    }

    fun paint() {
        // Fireworks and guests do move in the sky.
        val backdrop = staging.backdrop?.takeIf { staging.loops && !staging.guests && !state.flash && details.home.fireworks <= 0f }
        val plain = if (backdrop == null) distance() else backdrop.sheet(twinkle) { distance().let { Backdrop.Sheet(map.tones.copyOf(), it) } }.let { it.tones.copyInto(map.tones); it.plain }
        house()
        smoke()
        bank()
        details.shore()
        if (!live) openSky = BooleanArray(plain.size) { plain[it] == map.tones[it] }
        if (live) water() else lake()
        onLake()
        details.onTheWater()
        boat()
        jetty()
        if (staging.guests) details.catOnJetty()
        if (light.mist > 0.02f) if (live) driftingMist() else mist()
        details.lampsInTheHaze()
        foreground()
        details.foreground()
    }

    /** The last two rows of land. */
    private fun bank() = map.paint(top = SHORE - 1, bottom = SHORE) { x, y, t -> if (y == SHORE) 0.1f else if (snowy && Noise.value(x / 6f, 7f, 99) < white * 0.7f) dim(1.9f) else minOf(t, 0.9f + Noise.hash(x, y) * 0.3f) }

    private fun dim(tone: Float) = lerp(tone * 0.6f, tone, state.daylight)

    private val cover = maxOf(state.weather.cover, state.weather.fog)

    /** The Milky Way shows only when no bright moon is up. */
    private val milky = light.stars * (1f - smooth(0f, 0.4f, cover)) * (1f - smooth(0.05f, 0.4f, moon?.let { it.visible * it.glow * state.moonlit } ?: 0f))

    private fun plainSky(y: Int) = lerp(light.skyTop, light.skyLow, smooth(skyFrom, skyTo, y.toFloat()))

    /** How far sun or moon step back behind the writing. */
    private fun pale(d: Disc) = if (motion == null) 0f else if (d.moon) motion.paleMoon else motion.paleSun

    private fun glowOf(d: Disc) = light.glow * (1f - 0.55f * pale(d)) * d.visible * if (d.moon) (0.25f + 0.75f * state.moonlit) * (1f - state.daylight) else 1f

    private fun sky() = map.paint(bottom = SHORE) { x, y, _ ->
        var t = plainSky(y)
        for (d in discs) {
            val away = hypot(x - d.x, y - d.y) - d.radius
            if (away >= light.glowReach * 1.7f) continue
            val glow = glowOf(d) * (1f - (away / (light.glowReach * 1.7f)).coerceIn(0f, 1f)).pow(1.6f)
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
        val close = if (near == null) 0f else near[map.index(x, y)]
        lerp(lerp(t, minOf(t, 1f), calm), minOf(t, 1.15f), close * 0.9f)
    }

    /** One row of the live sky. Around writing it is even but no darker: that would look like a shadow. */
    private fun airRow(y: Int) {
        val row = memory.row
        val left = map.left
        val at = (y - view.top) * view.width
        val close = near?.takeIf { memory.calm.touches(y) }
        // The upper sky is of one tone. Were it exactly one, thousands of pixels would change in the same moment as soon
        // as the light has faded by one step of the raster; tilted by less than a step, they do so one after the other.
        // It is so little that noon and night, when the light stands still, look as even as in the widget.
        val tone = plainSky(y) - 0.018f + (y - map.top) / (SHORE - map.top).toFloat() * 0.028f
        val tilt = TILT / view.width
        for (i in row.indices) row[i] = tone + i * tilt
        for (d in discs) {
            val reach = light.glowReach * 1.7f
            val whole = reach + d.radius
            val power = glowOf(d) * d.glow
            if (abs(y - d.y) >= whole || power <= 0f) continue
            val half = kotlin.math.sqrt(whole * whole - (y - d.y) * (y - d.y))
            val limit = if (d.moon) 1.7f else 2f
            for (x in maxOf(floor(d.x - half).toInt(), left)..minOf(floor(d.x + half).toInt() + 1, map.right)) {
                val t = row[x - left]
                if (t < limit) row[x - left] = minOf(t + power * Tables.fade(1f - ((hypot(x - d.x, y - d.y) - d.radius) / reach).coerceIn(0f, 1f)), limit)
            }
        }
        if (cover > 0f) {
            val bands = memory.other
            memory.cover.read(y, left - motion!!.cover, bands)
            val strength = 1.9f * (1f - smooth(70f, 125f, y.toFloat()) * 0.8f)
            if (close != null) for (i in row.indices) bands[i] = lerp(bands[i], 0.5f, close[at + i] * 0.9f)
            for (i in row.indices) row[i] = lerp(row[i], (row[i] + (bands[i] - 0.5f) * strength).coerceIn(0f, 2.3f), cover)
        }
        if (milky > 0.01f) {
            val dust = memory.milkyWay(y)
            if (close != null) for (i in row.indices) row[i] += (milky - 0.01f) * dust[at + i] * (1f - close[at + i])
            else for (i in row.indices) row[i] += (milky - 0.01f) * dust[at + i]
        }
        if (pace.flash) for (i in row.indices) row[i] = flashed(row[i])
        row.copyInto(map.tones, map.index(left, y))
    }

    fun flashed(tone: Float) = minOf(tone + 0.7f, 2.4f)

    private fun stars() {
        if (live) return liveStars()
        val count = (light.stars * (1f - cover) * if (moon == null) 190 else lerp(170f, 110f, state.moonlit).toInt()).toInt()
        for (i in 0 until count) star(i, view.left + (Noise.hash(i, 1, 40) * view.width).toInt(), view.top + (Noise.hash(i, 2, 40).pow(1.25f) * (112 - view.top)).toInt())
    }

    /** A wide sky holds more stars, and the moon outshines them one by one while it rises. */
    private fun liveStars() {
        val count = (light.stars * (1f - cover) * lerp(190f, lerp(170f, 110f, state.moonlit), moon?.glow ?: 0f) * details.spread).toInt()
        for (i in 0 until minOf(count, memory.stars.size)) memory.stars[i].let { star(i, view.left + it % view.width, view.top + it / view.width) }
    }

    private fun star(i: Int, x: Int, y: Int) {
        if (heavenly.any { hypot(x - it.x, y - it.y) < it.radius + 9 } || details.nearOrion(x, y)) return
        if (details.behindText(x, y)) return
        val shines = Noise.hash(i, twinkle, 41) > 0.12f
        map[x, y] = if (!shines) 1f else if (i % 3 == 0) 2f else 3f
        if (i % 17 == 0 && shines) for ((dx, dy) in Details.CROSS) map[x + dx, y + dy] = 2f
    }

    private fun celestial(disc: Disc) {
        val r = disc.radius
        val pale = pale(disc)
        map.paint((disc.x - r - 1).toInt(), (disc.y - r - 1).toInt(), (disc.x + r + 1).toInt(), (disc.y + r + 1).toInt()) { x, y, t ->
            val dx = x + 0.5f - disc.x
            val dy = y + 0.5f - disc.y
            if (hypot(dx, dy) > r) t else {
                val bright = if (disc.moon) moonTone(dx / r, dy / r, t, plainSky(y), disc.tilt) else 3f
                // Tilted by a little, for the same reason as the live sky.
                lerp(t, if (pale > 0f) minOf(bright, lerp(3f, PALE + (dx + dy) * 0.003f, pale)) else bright, disc.visible)
            }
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
        return if (CRATERS.any { hypot(u - it[0], v - it[1]) < it[2] }) 2f else 3f
    }

    private class Cloud(val x: Float, val base: Float, val scale: Float, val front: Boolean, val puffs: Array<FloatArray>) {
        /** The same shape seen from behind, elsewhere. */
        fun mirrored(x: Float, base: Float, scale: Float, front: Boolean) = Cloud(x, base, scale, front, Array(puffs.size) { i -> puffs[i].let { floatArrayOf(-it[0], it[1], it[2]) } })
    }

    private fun clouds(front: Boolean) {
        val amount = state.weather.clouds * (1f - smooth(0.3f, 0.85f, cover))
        // A clear night shows stars instead.
        val present = amount * lerp(smooth(0.4f, 1f, state.weather.clouds), 1f, state.daylight)
        if (present < if (live) 0.01f else 0.05f) return
        // In a live sky clouds enter and leave as a whole beyond the edges, and shrink to nothing before they are gone.
        val beyond = if (live) 210f else 130f
        val travel = maxOf(SCENE_WIDTH, view.width) + beyond
        val start = minOf(view.left, 0) - beyond / 2
        val drift = if (motion != null) (motion.clouds % travel).toFloat() else (drifting * 0.1f + (state.hour - 12f) * 45f) * state.wind
        val all = if (live && view.width > WIDE) MANY_CLOUDS else CLOUDS
        for ((nr, cloud) in all.withIndex()) {
            if (cloud.front != front) continue
            val grow = cloud.scale * lerp(0.55f, 1.32f, smooth(0f, 1f, present).let { if (present > 0.3f) lerp(0.74f, 1f, (present - 0.3f) / 0.7f) else present * 2.4f }) * if (live) smooth(0f, 0.2f, present) else 1f
            val cx = (((cloud.x + drift - start) % travel + travel) % travel + start).let {
                // A live cloud moves on by whole columns, like everything drawn in pixels; not all of them at the same moment.
                if (live) floor(it + nr * 0.37f) else it
            }
            val reach = 64 * grow
            val base = cloud.base + state.quiet.sink(cx - reach * 0.7f, cx + reach * 0.7f, cloud.base - 27 * grow)
            map.paint((cx - reach).toInt(), (base - 34 * grow).toInt(), (cx + reach).toInt(), (base + 5).toInt()) { x, y, t ->
                val close = if (near == null) 0f else near[map.index(x, y)]
                var body = Float.NEGATIVE_INFINITY
                for (puff in cloud.puffs) {
                    body = maxOf(body, puff[2] * grow - hypot(x - cx - puff[0] * grow, (y - base - puff[1] * grow) * 1.15f))
                    // Deep inside it does not matter how deep.
                    if (body > 2.6f && close == 0f) break
                }
                // The edge frays by no more than this.
                if (body <= -2.6f) return@paint t
                // Clouds never hide sun and moon; a live one draws over them bit by bit while they fade.
                var clear = 0f
                for (d in heavenly) if (hypot(x + 0.5f - d.x, y + 0.5f - d.y) < d.radius + 1f) clear = maxOf(clear, if (live) smooth(0.4f, 0.75f, d.visible) else if (d.visible > 0.6f) 1f else 0f)
                if (clear >= 1f) return@paint t
                // Nor does it matter further inside.
                if (body <= 2.6f || close > 0f) {
                    val wobble = (Noise.fbm((x - cx) / 5f + 40f, y / 5f, 11) - 0.5f) * 5f
                    val depth = body + wobble - 34f * close
                    if (depth <= 0f) return@paint t
                }
                // Above the lower edge, wherever that is.
                val bottom = if (y < base - 2 && y <= base - 9 * grow) base else base + (Noise.value((x - cx) / 6f + 40f, 3f, 12) - 0.5f) * 3f
                if (y > bottom + 3) return@paint t
                val shade = smooth(base - 9 * grow, bottom + 2, y.toFloat())
                val inner = light.cloud - if (light.wisp == 0f) 0f else light.wisp * (0.3f + 0.5f * Noise.fbm((x - cx) / 9f + 40f, y / 3f, 13))
                val lit = lerp(inner, minOf(inner, light.skyLow + 0.25f), shade * 0.95f)
                // For the same reason as the live sky a live cloud is never of exactly one tone.
                val shaded = if (live) lit + (x - cx) * 0.00015f + (y - base) * 0.0003f else lit
                val tone = if (y > bottom) lerp(t, shaded, 0.5f) else shaded
                if (clear > 0f) lerp(tone, t, clear) else tone
            }
        }
    }

    /** Which way the light falls on the mountain, from -1 to 1. */
    private val toLeft = if (litFrom == null) 0.35f else ((100f - litFrom) / 45f).coerceIn(-1f, 1f)

    /** Three planes: a calm face towards the lake between two flanks; the flank facing the light carries bright snow. */
    private fun mountain() {
        val rock = memory.terrain.mountain
        val patch = rock.patch
        val extra = maxOf(state.weather.snow, white * 0.85f)
        // In late summer only the high gullies keep their snow.
        val melt = 1f - 0.5f * state.season(190, 270, 30) * (1f - extra)
        // Just before sunrise and after sunset the summit still catches the light.
        val alpenglow = (1f - smooth(0f, 0.75f, minOf(abs(state.hour - state.sunrise + 0.15f), abs(state.hour - state.sunset - 0.15f)))) * (1f - cover)
        val leftSun = 0.86f + 0.2f * toLeft
        val rightSun = 0.78f - 0.24f * toLeft
        val side = if (live) (toLeft * 3f).coerceIn(-1f, 1f) else if (toLeft >= 0) 1f else -1f
        map.paint(patch.left, patch.top, patch.right, patch.bottom) { x, y, t ->
            val top = rock.crest[x - patch.left]
            if (y < top) return@paint t
            val i = patch.index(x, y)
            val depth = y - top
            // Ragged tongues of snow reach from the crest into the face.
            val tongue = 3f + rock.tongue[x - patch.left] + extra * 16f * rock.drift[i]
            val grain = rock.grain[i]
            val groove = rock.groove[i] * side
            val plane = rock.plane[i]
            val flank = plane == Terrain.LEFT || plane == Terrain.RIGHT
            var tone = when {
                plane == Terrain.LEFT -> lerp(light.face, light.snow, leftSun * melt) + grain * 0.4f + groove * 0.75f
                plane == Terrain.RIGHT -> lerp(light.face, light.snow, rightSun * 0.88f * melt) + grain * 0.4f + groove * 0.75f
                depth < tongue -> lerp(light.face, light.snow, 0.85f) + grain * 0.5f
                else -> light.face + (if (plane == Terrain.FACE_LEFT) toLeft else -toLeft) * 0.24f + grain * 0.3f + extra * 0.45f + groove.coerceIn(-0.6f, 0.9f) * 0.5f
            }
            if (alpenglow > 0f) tone += alpenglow * 0.75f * (1f - smooth(64f, 96f, y.toFloat())) * if (x < 98) maxOf(toLeft, 0.25f) else maxOf(-toLeft, 0.25f)
            // Snow thins out towards the foot.
            if (flank) tone = lerp(tone, light.face + 0.35f, smooth(108f, 128f, y + grain * 26f) * (1f - extra * 0.7f))
            lerp(tone.coerceIn(0f, 3f), light.skyLow, smooth(98f, 136f, y.toFloat()) * light.haze)
        }
    }

    private fun hill() {
        val hill = memory.terrain.hill
        val patch = hill.patch
        val ground = lerp(light.forest + 0.55f, light.skyLow, light.haze * 0.35f)
        map.paint(patch.left, patch.top, patch.right, patch.bottom) { x, y, t ->
            val top = hill.crest[x - patch.left]
            if (y < top) t else ground + hill.grain[patch.index(x, y)] + snowCap(y - top, 5f)
        }
    }

    private fun snowCap(depth: Float, reach: Float) = if (snowy && depth < reach) (1f - depth / reach) * 1.7f * white * lerp(0.6f, 1f, state.daylight) else 0f

    /** Leafy trees among the firs turn in October. */
    private val gold = if (!state.preferences.shows(Feature.SEASONS)) 0f else state.season(275, 312, 12) * lerp(0.4f, 1f, state.daylight)

    private fun farForest() {
        val forest = memory.terrain.forest
        val patch = forest.patch
        val leaves = if (gold > 0f) memory.terrain.leaves else null
        map.paint(patch.left, patch.top, patch.right, patch.bottom) { x, y, t ->
            val top = forest.crest[x - patch.left]
            if (y < top) return@paint t
            val i = patch.index(x, y)
            light.forest + (if (leaves == null) 0f else gold * leaves[i] * 0.75f) + forest.grain[i] - (y - top) * 0.012f + snowCap(y - top, 4f)
        }
    }

    /** With [shows] only a part of it. */
    private inline fun fir(cx: Int, top: Int, base: Int, half: Float, tone: Float, seed: Int, shows: (Int, Int) -> Boolean = { _, _ -> true }) {
        val height = (base - top).toFloat()
        val tier = (height / 7f).coerceIn(3.5f, 6.5f)
        val laden = if (live) 1f - white * 0.55f else 0.95f - white * 0.5f
        for (y in maxOf(top, map.first)..minOf(base, map.last)) {
            val f = (y - top) / height
            val saw = ((y - top) % tier) / tier
            for (side in -1..1 step 2) {
                val rough = Noise.hash(y, side, seed)
                val reach = half * f.pow(0.8f) * (0.55f + 0.45f * saw) + rough * 2.2f - 0.4f
                val sunny = litFrom != null && (litFrom - cx) * side > 0
                var d = 0
                while (d <= reach) {
                    val x = cx + side * d
                    val edge = if (d > reach - 1.8f && sunny && saw > 0.4f) rim else 0f
                    val cap = if (snowy && saw > 0.6f && Noise.hash(x / 2, y, seed + 2) > laden) 2f * lerp(0.6f, 1f, state.daylight) else 0f
                    if (shows(x, y)) map[x, y] = tone + edge + cap + (Noise.hash(x, y, seed + 1) - 0.5f) * 0.2f
                    d++
                }
            }
        }
        if (shows(cx, top - 1)) map[cx, top - 1] = tone
    }

    private fun nearFirs() {
        val tone = light.forest * 0.05f
        for ((i, f) in view.land.firs.withIndex()) {
            val grown = if (f[0] != Details.TREE) 0f else yard?.fir ?: if (home.tree) 1f else 0f
            fun half(grown: Float) = f[2] * lerp(1.25f, 1.6f, grown)
            if (grown <= 0f) fir(f[0], f[1], SHORE, half(0f), tone, 50 + i)
            else if (grown >= 1f) fir(f[0], Details.TREE_TOP, SHORE, half(1f), tone, 50 + i)
            else {
                // Somebody may be looking: twig by twig the small fir becomes the tall one, first close to where it is, last at the tip.
                fun size(x: Int, y: Int): Float {
                    val away = abs(x - f[0]) - 0.5f
                    var size = 0f
                    while (size < 0.9f && (y - lerp(f[1] - 1f, Details.TREE_TOP - 1f, size)).let { down -> down < 0f || away > 0.85f * half(size) * (down / (SHORE - f[1])).pow(0.8f) }) size += 0.1f
                    return size + Noise.hash(x, y, 49) * 0.1f
                }
                fir(f[0], f[1], SHORE, half(0f), tone, 50 + i) { x, y -> size(x, y) >= grown }
                fir(f[0], Details.TREE_TOP, SHORE, half(1f), tone, 50 + i) { x, y -> size(x, y) < grown }
            }
        }
    }

    private fun rightForest() {
        val tone = light.forest * 0.07f
        for ((i, f) in view.land.rightFirs.withIndex()) fir(f[0], f[1], SHORE, f[2] * 1.05f, tone + if (i < 4) 0.36f else 0f, 70 + i)
        val bushes = memory.terrain.bushes
        val patch = bushes.patch
        map.paint(patch.left, patch.top, patch.right, patch.bottom) { x, y, t ->
            val top = bushes.crest[x - patch.left]
            if (y < top) t else tone + 0.14f + bushes.grain[patch.index(x, y)] + snowCap(y - top, 2.5f)
        }
    }

    /** Smoke shows how cold it is and where the wind blows: straight up on still frosty mornings, torn off in a storm. */
    fun smoke() {
        val fire = home.fire
        if (fire < 0.1f) return
        val still = 1f - smooth(0.05f, 0.4f, state.breeze)
        val top = lerp(20f, 34f, still) * lerp(0.6f, 1f, fire)
        val strength = (0.35f + 0.5f * fire) * if (live) smooth(0.1f, 0.2f, fire) else 1f
        if (live) {
            // Puffs leave the chimney at even distances and fade at the top, wherever that may be right now.
            val first = (pace.smoke % PUFF).toFloat()
            var i = 0
            while (first + i * PUFF < top) puff(first + i++ * PUFF, top, strength, pace.smoke)
        } else {
            val count = (top * 1.2f).toInt()
            // Every puff takes the place of one further up once per loop.
            val spacing = top / count
            val advance = Math.round(0.38f * Loop.TICKS / spacing) * spacing / Loop.TICKS
            for (i in 0 until count) puff((i * spacing + tick % Loop.TICKS * advance) % top, top, strength, (tick % Loop.TICKS * advance).toDouble())
        }
        if (state.daylight < 0.4f && tick % 20 < 2 && fire > 0.6f) map[211 + tick % 20, 105 - tick % 20 * 2] = 3f
    }

    private fun puff(rise: Float, top: Float, strength: Float, risen: Double) {
        val f = rise / top
        val x = 210.5f + state.wind * rise * (0.35f + f * 1.5f) + sin(rise * 0.42f) * (0.5f + rise * 0.09f)
        val r = (0.9f + rise * lerp(0.1f, 0.15f, home.fire)) * (1f + home.kindling * 0.4f)
        val y0 = 109 - rise * (1f - state.breeze * 0.35f)
        val body = lerp(0.8f, 2.1f, state.daylight) - home.kindling * 0.8f
        map.paint((x - r).toInt(), (y0 - r).toInt(), (x + r).toInt(), (y0 + r).toInt()) { px, py, t ->
            val d = hypot(px - x, py - y0)
            if (d >= r) return@paint t
            // Air eats holes into the plume, more the higher it gets.
            val holes = if (live) Noise.fbm(px / 3.4, (py + risen) / 3.4, 98) else Noise.fbm(px / 3.4f, (py + risen.toFloat()) / 3.4f, 98)
            val torn = holes - 0.32f - f * 0.22f + (1f - d / r) * 0.35f
            if (torn < 0f) return@paint t
            lerp(t, maxOf(body, minOf(t, 2f) * (1f - home.kindling) + 0.35f * (1f - state.daylight)), (1f - f) * strength)
        }
    }

    /** Whether snow lies in column [x]; in a live picture it comes and goes flake by flake. */
    private fun powdered(x: Int) = if (live) snowy && Noise.hash(x, 0, 94) < smooth(0.02f, 0.35f, white) else snowy

    fun house() {
        val wall = light.wall
        val roof = 0.12f
        val dayPane = lerp(0.25f, 0.1f, state.daylight)
        val depth = (white * 7f).toInt()
        map.rect(208, 111, 212, 118, roof)
        map.rect(207, 110, 213, 110, if (powdered(207) && home.fire < 0.5f) dim(3f) else 0.8f)
        // Roof, long side
        for (y in 117..127) for (x in 188 + (y - 117) * 9 / 10..216 + (y - 117) / 3) {
            val tile = if ((y - 117) % 3 == 1 && (x + y) % 4 != 0) 0.95f else roof
            map[x, y] = if (powdered(x) && y - 117 < depth + (Noise.hash(x / 2, 1, 95) * 2).toInt()) dim(2.9f) else tile
        }
        map.rect(197, 127, 218, 137, minOf(wall, wall * 0.9f))
        // Gable
        for (y in 118..137) {
            val half = if (y < 127) (y - 118) else 8
            for (x in 188 - half..188 + half) map[x, y] = wall
        }
        for (i in 0..10) {
            for (o in 0..1) {
                map[188 - i, 117 + i - o] = if (powdered(188 - i) && o == 1) dim(3f) else roof
                map[188 + i, 117 + i - o] = if (powdered(188 + i) && o == 1) dim(3f) else roof
            }
        }
        // Icicles hang from the eaves while snow lies on the roof and it thaws by day.
        if (live) icicles() else if (white > 0.4f && state.temperature in -9f..2.5f) for (x in 198..218 step 3) map.rect(x, 128, x, 128 + (Noise.hash(x, 2, 96) * 3).toInt(), 2f)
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
            // One is opened after the other, in three moves each.
            val open = if (i == 1) 0 else if (yard == null) if (home.openWindows) 3 else 0 else Math.round(yard.windows * Yard.WINDOWS / 10 - if (i == 2) 0 else Yard.WINDOWS / 10 - 3).coerceIn(0, 3)
            if (open > 0) {
                // Both wings stand open, a curtain moves in the draught.
                for (y in 130..134) { map[x - 1, y] = minOf(wall, 1.2f); if (open > 1) map[x + 5, y] = minOf(wall, 1.2f) }
                map[x - 2, 131] = 1.2f; map[x - 2, 134] = 1.2f; if (open > 1) { map[x + 6, 131] = 1.2f; map[x + 6, 134] = 1.2f }
                val blown = (sin(Loop.angle(tick, 1) + i) + 1f) * (0.4f + state.breeze)
                if (open > 2) for (y in 130..133) map[x + if (y > 131) blown.toInt() else 0, y] = if (lamp > 0.5f) 2f else dim(2.4f)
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

    /** In a live picture they grow and melt pixel by pixel, as snow and temperature change. */
    private fun icicles() {
        val much = smooth(0.35f, 0.5f, white) * smooth(-10.5f, -8f, state.temperature) * (1f - smooth(1.5f, 3.5f, state.temperature))
        if (much > 0f) for (x in 198..218 step 3) for (i in 0..(Noise.hash(x, 2, 96) * 3).toInt()) if (much > (i + Noise.hash(x, 4, 96)) / 3f) map[x, 128 + i] = 2f
    }

    private fun lake() {
        val still = map.tones.copyOf()
        // On a still evening the lake is a mirror, in a gale it is torn.
        val wave = tick * lerp(0.38f, 0.9f, state.breeze)
        val rough = lerp(0.6f, 1.45f, smooth(0f, 0.9f, state.breeze))
        map.paint(top = SHORE + 1, bottom = LAKE_END) { x, y, _ ->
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

    /** The live lake; see [Water]. */
    val mirror by lazy(LazyThreadSafetyMode.NONE) { memory.water.under(state, light, discs) }

    private fun water() {
        val row = memory.row
        for (y in SHORE + 1..minOf(LAKE_END, map.bottom)) {
            memory.water.row(y, mirror, map, pace.wave, row)
            row.copyInto(map.tones, map.index(map.left, y))
        }
    }

    /** Dull, still mirror with cracks and drifted snow; the light lies on it as a broad sheen instead of glittering. */
    private fun ice(still: FloatArray) = map.paint(top = SHORE + 1, bottom = LAKE_END) { x, y, water ->
        val closed = state.ice * 1.1f - Ice.open(x, y)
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
        val vein = Ice.vein(x, y)
        val fork = Ice.fork(x, y)
        if (vein < 0.006f + d * 0.00006f) t += 0.8f else if (vein < 0.016f) t -= 0.35f
        if (fork < 0.006f && d > 12f) t -= 0.7f
        // Wind lays the snow in long flat drifts.
        val drift = Ice.drift(x, y)
        if (white > 0.05f) t = lerp(t, dim(2.95f), smooth(0.62f - white * 0.3f, 0.7f - white * 0.24f, drift) * 0.92f)
        if (closed < 0.03f) t = dim(3f)
        t.coerceIn(0.3f, 3f)
    }

    fun boat() {
        val ashore = yard?.ashore ?: if (state.ice > 0.25f) 1f else 0f
        // Only in the small hours of a live lake it is neither here nor there: then one fades in while the other goes.
        fun put(left: Int, i: Int, top: Int, k: Int, tone: Float, jetty: Boolean) { if (ashore <= 0f || ashore >= 1f || (Noise.hash(i, k, 93) < ashore) == jetty) map[left + i, top + k] = tone }
        if (ashore > 0f) {
            // Before the lake freezes the boat is turned over on the jetty.
            for (i in 0..17) { val h = if (i in 3..14) 3 else if (i in 1..16) 2 else 1; for (k in 0 until h) put(150, i, 141, -k, if (k == h - 1 && powdered(150 + i)) dim(3f) else if (k == h - 1) dim(2f) else 0.6f, true) }
            if (ashore >= 1f) return
        }
        val bob = if (tick / 10 % 2 == 0) 0 else 1
        val y = 160 + bob
        val left = Math.round(motion?.boat ?: mooring(state, discs))
        val hull = lerp(2f, 3f, state.daylight)
        for (i in 0..19) {
            val sheer = if (i == 0 || i == 19) 2 else if (i == 1 || i == 18) 1 else 0
            put(left, i, y, -sheer, hull, false)
            if (i in 1..18) put(left, i, y, 1 - sheer, if (i in 4..15) light.skyLow * 0.55f else hull, false)
            if (i in 2..17) put(left, i, y, 2, 0f, false)
            if (i in 3..16) put(left, i, y, 3, 0f, false)
            if (i in 5..15 && i % 2 == 0) put(left, i, y, 5, 0.4f, false)
        }
        for (dy in -1..0) for (dx in 5..6) put(left, dx, y, dy, hull, false)
    }

    fun jetty() {
        map.rect(149, 142, 180, 142, dim(1.9f))
        if (live) for (x in 149..180) map[x, 143] = if (powdered(x)) dim(2.8f) else 0f else map.rect(149, 143, 180, 143, if (snowy) dim(2.8f) else 0f)
        for (x in 150..178 step 7) map.rect(x, 143, x, 146, 0f)
    }

    private val mistiness = 0.38f * light.mist * (lerp(1.7f, 0.7f, smooth(4f, 16f, state.temperature)) * (1f - smooth(0.3f, 0.7f, state.breeze))).let { morning ->
        if (live) lerp(morning, 1f, smooth(0.05f, 0.5f, state.weather.fog)) else if (state.weather.fog > 0.3f) 1f else morning
    }

    private fun mist() = map.paint(top = MIST_TOP, bottom = MIST_END) { x, y, t ->
        val drift = tick * 0.05f * -state.wind.let { if (abs(it) < 0.1f) 0.1f else it }
        lerp(t, light.skyLow, veil(y, Noise.fbm(x / 58f + drift * 0.3f, y / 9f, 110)))
    }

    private fun veil(y: Int, band: Float): Float {
        val reach = smooth(78f, 122f, y.toFloat()) * (1f - smooth(150f, 206f, y.toFloat()))
        return (mistiness * reach * lerp(smooth(0.3f, 0.68f, band), 0.45f + 0.55f * band, smooth(1f, 2.2f, light.mist))).coerceIn(0f, 0.9f)
    }

    /** How much mist hides of every pixel in row [y], in steps of [Memory.VEIL]. */
    fun mistRow(y: Int, out: ByteArray, at: Int) {
        val bands = memory.other
        memory.mist.read(y, map.left - motion!!.mist, bands)
        for (i in 0 until view.width) out[at + i] = (veil(y, bands[i]) / Memory.VEIL + 0.5f).toInt().toByte()
    }

    private fun driftingMist() {
        val row = ByteArray(view.width)
        for (y in MIST_TOP..minOf(MIST_END, map.bottom)) {
            mistRow(y, row, 0)
            for (i in row.indices) map[map.left + i, y] = lerp(map[map.left + i, y], light.skyLow, (row[i].toInt() and 255) * Memory.VEIL)
        }
    }

    /** Which way the reeds lean at the moment. */
    val sway: Int get() {
        val gust = if (state.breeze > 0.55f) 4 else 10
        return if ((tick / gust) % 2 == 0) 0 else lean
    }
    val lean = (if (state.wind < 0) -1 else 1) * if (state.breeze > 0.7f) 2 else 1

    /** Meadow and reeds, with the reeds bent by [sway]. */
    fun foreground(sway: Int = this.sway) {
        val meadow = memory.terrain.meadow
        for (x in map.left..map.right) {
            val i = x - map.left
            val base = meadow.base[i]
            val clump = meadow.clump[i]
            val blade = meadow.blade[i]
            val top = (base - blade - clump * 3f).toInt()
            for (y in maxOf(top, map.first)..map.last) map.put(x, y, 0f)
            if (snowy) {
                val layer = (white * 2.6f + Noise.value(x / 14f, 1f, 122) * white * 2f).toInt()
                val bank = base.toInt() - (clump * 2f).toInt()
                if (blade < 6f && powdered(x)) for (y in minOf(top, bank)..bank + layer) map[x, y] = dim(if (y == bank + layer) 1.5f else 2.9f)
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
        /** Last row in which water may show between the grasses. */
        const val LAKE_END = 214
        const val MIST_TOP = 78
        const val MIST_END = 206

        /** How much brighter the live sky is at its right edge than at the left: a third of a step of the raster. */
        private const val TILT = 0.02f

        /** As bright as this is a sun or moon that has stepped back behind writing. */
        private const val PALE = 1.7f

        /** Rows between two puffs of smoke. */
        private const val PUFF = 1 / 1.2f
        private val NONE = FloatArray(0)
        private val CRATERS = arrayOf(floatArrayOf(-0.28f, -0.3f, 0.3f), floatArrayOf(0.02f, -0.45f, 0.2f), floatArrayOf(0.36f, 0.2f, 0.26f), floatArrayOf(-0.22f, 0.46f, 0.14f), floatArrayOf(0.62f, -0.2f, 0.1f))

        /** The boat keeps out of the glitter, where nobody would see it. */
        fun mooring(state: SceneState, discs: List<Disc>): Float {
            val near = discs.filter { it.visible > 0.2f && (!it.moon || state.daylight < 0.5f) }.minOfOrNull { abs(it.x - 122f) } ?: 99f
            return 112f - 38f * (1f - smooth(18f, 52f, near)) + sin(state.hour * 9f) * 2f
        }

        val RIDGE = Curve(26 to 133, 36 to 124, 44 to 119, 52 to 113, 58 to 107, 63 to 99, 67 to 93, 72 to 90, 78 to 86, 83 to 78, 86 to 71, 90 to 67, 95 to 63, 99 to 65, 103 to 67, 107 to 73, 111 to 81, 116 to 87, 123 to 95, 131 to 102, 140 to 111, 150 to 119, 162 to 127, 176 to 136)
        val LEFT_EDGE = Curve(60 to 90, 72 to 89, 80 to 88, 88 to 80, 94 to 68, 104 to 63, 118 to 58, 136 to 54)
        val RIGHT_EDGE = Curve(60 to 104, 72 to 106, 84 to 108, 96 to 114, 108 to 124, 120 to 136, 136 to 152)
        val GRASS = Curve(0 to 14, 60 to 12, 90 to 7, 120 to 3, 160 to 3, 200 to 8, 240 to 12, 275 to 13)
        val REEDS = listOf(Triple(8, 164, -2), Triple(21, 159, 2), Triple(31, 150, 4), Triple(38, 168, -2), Triple(59, 183, 1), Triple(253, 177, -1), Triple(270, 180, 1))
        private val CLOUDS = listOf(
            Cloud(17f, 86f, 1f, false, arrayOf(floatArrayOf(-18f, -6f, 12f), floatArrayOf(-2f, -15f, 13f), floatArrayOf(12f, -8f, 11f), floatArrayOf(27f, -4f, 8f))),
            Cloud(135f, 82f, 0.72f, true, arrayOf(floatArrayOf(-24f, -5f, 8f), floatArrayOf(-11f, -10f, 11f), floatArrayOf(5f, -7f, 10f), floatArrayOf(20f, -4f, 8f))),
            Cloud(212f, 97f, 1.15f, false, arrayOf(floatArrayOf(-40f, -3f, 6f), floatArrayOf(-24f, -8f, 10f), floatArrayOf(-7f, -6f, 9f), floatArrayOf(12f, -10f, 12f), floatArrayOf(28f, -16f, 13f), floatArrayOf(44f, -8f, 11f))),
        )

        /** A sky wider than this needs more of them, or it would stand empty for hours. */
        private const val WIDE = 400
        private val MANY_CLOUDS = CLOUDS + listOf(CLOUDS[2].mirrored(347f, 90f, 0.8f, false), CLOUDS[0].mirrored(505f, 81f, 0.9f, false), CLOUDS[1].mirrored(560f, 98f, 0.62f, true))
    }
}
