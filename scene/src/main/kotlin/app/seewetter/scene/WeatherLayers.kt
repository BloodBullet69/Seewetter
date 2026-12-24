package app.seewetter.scene

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin

/** Rain and snow, lightning and the rings on the lake. */
internal class WeatherLayers(private val map: ToneMap, private val state: SceneState, private val details: Details, private val staging: Staging) {
    private val tick = state.tick

    fun paint() {
        val weather = state.weather
        if (weather.thunder > 0.3f && state.flash) lightning()
        if (staging.falling && weather.rain > 0.05f) rain((weather.rain * 215).toInt(), 3 + Math.round(weather.rain * 4.6f))
        if (staging.falling && weather.snow > 0.05f) snow((weather.snow * 230).toInt())
    }

    /** Rings where drops hit the lake; painted before the shore so that reeds cover them. */
    fun rings() {
        val count = (state.weather.rain * 74).toInt()
        for (i in 0 until count) {
            val cx = map.left + (Noise.hash(i, 1, 210) * map.view.width).toInt()
            val cy = 148 + (Noise.hash(i, 2, 210) * 56).toInt()
            val age = (tick + (Noise.hash(i, 3, 210) * 20).toInt()) % 20
            if (age > 8) continue
            if (state.ice > 0.4f) continue
            details.ring(cx.toFloat(), cy.toFloat(), 1.5f + age * (0.5f + (cy - 141) / 75f), if (age < 4) 3f else 2f, age > 5)
        }
    }

    private fun rain(count: Int, length: Int) {
        val bottom = 204
        // Rain leans with the wind.
        val slant = (state.wind * 1.1f).coerceIn(-0.8f, 0.8f)
        for (i in 0 until count) {
            val speed = 9 + i % 5
            val end = bottom - (Noise.hash(i, 6, 200) * 70).toInt()
            val travel = end - 44
            val y = 44 + Math.floorMod((Noise.hash(i, 2, 200) * travel).toInt() + tick * speed, travel)
            val x = map.left + Math.floorMod((Noise.hash(i, 1, 200) * map.view.width).toInt() - ((y - 44) * -slant).toInt(), map.view.width)
            val near = i % 3 != 0
            for (s in 0 until length - if (near) 0 else 2) map[x + Math.round(s * slant), y + s] = if (near) 3f else 2f
        }
    }

    private fun snow(count: Int) {
        for (i in 0 until count) {
            val y = Math.floorMod((Noise.hash(i, 2, 220) * 206).toInt() + tick * (1 + i % 3), 206)
            val x = map.left + Math.floorMod((Noise.hash(i, 1, 220) * map.view.width + sin((tick + i * 7) * 0.13f) * 4f + y * state.wind * 0.8f + tick * state.wind).toInt(), map.view.width)
            map[x, y] = 3f
            if (i % 5 == 0) { map[x + 1, y] = 3f; map[x, y + 1] = 3f; map[x + 1, y + 1] = 3f }
        }
    }

    private fun lightning() {
        // Broad zigzag with thin forks, standing on the far shore; every flash takes another way.
        val strike = tick / 9
        var x = 118f + Noise.hash(strike, 1, 230) * 34f
        var y = 18
        var dir = -1
        while (y < 128) {
            val long = Noise.hash(y, strike, 231)
            val nx = x + dir * (9f + long * 15f)
            val ny = y + 13 + (long * 12).toInt()
            for (w in 0..2) map.line(x.toInt() + w, y, nx.toInt() + w, ny, 3f)
            val bx = nx - dir * (10f + long * 6f)
            for (w in 0..1) map.line(nx.toInt() + w, ny, bx.toInt() + w, ny - 2, 3f)
            if (long > 0.35f) map.line(nx.toInt(), ny, (nx + dir * 9f).toInt(), ny + 13, 3f)
            x = bx; y = ny - 2; dir = if (Noise.hash(y, strike, 232) > 0.4f) -1 else 1
        }
    }
}
