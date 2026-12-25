package app.seewetter.scene

import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Strength of each weather element, 0..1, so that one hour can glide into the next. */
data class Weather(
    val clouds: Float = 0.35f,
    val cover: Float = 0f,
    val rain: Float = 0f,
    val snow: Float = 0f,
    val fog: Float = 0f,
    val thunder: Float = 0f,
) {
    fun towards(next: Weather, t: Float) = Weather(
        lerp(clouds, next.clouds, t), lerp(cover, next.cover, t), lerp(rain, next.rain, t),
        lerp(snow, next.snow, t), lerp(fog, next.fog, t), lerp(thunder, next.thunder, t),
    )

    companion object {
        val Clear = Weather()
        val Partly = Weather(clouds = 1f)
        val Shower = Weather(clouds = 1f, cover = 0.4f, rain = 0.4f)
        val Overcast = Weather(clouds = 1f, cover = 1f)
        val Fog = Weather(cover = 0.8f, fog = 1f)
        val Drizzle = Weather(clouds = 1f, cover = 1f, rain = 0.3f)
        val LightRain = Weather(clouds = 1f, cover = 1f, rain = 0.5f)
        val Rain = Weather(clouds = 1f, cover = 1f, rain = 0.8f)
        val HeavyRain = Weather(clouds = 1f, cover = 1f, rain = 1f)
        val LightSnow = Weather(clouds = 1f, cover = 0.9f, snow = 0.3f)
        val Snow = Weather(clouds = 1f, cover = 1f, snow = 0.7f)
        val HeavySnow = Weather(clouds = 1f, cover = 1f, snow = 1f)
        val Thunder = Weather(clouds = 1f, cover = 1f, rain = 1f, thunder = 1f)
    }
}

/**
 * Everything the picture depends on. [hour], [sunrise] and [sunset] are local hours with fractions, [moonPhase]
 * runs from 0 (new) over 0.5 (full) to 1. [tick] advances the animation in fixed steps of 200 ms.
 *
 * The picture looks south: the sun rises on the left. [wind] runs from -1 to 1 and is negative when it blows to the
 * left, as the usual west wind does. [snowCover] and [ice] tell what lies on land and lake, whatever falls right now.
 */
data class SceneState(
    val hour: Float,
    val sunrise: Float = 6.6f,
    val sunset: Float = 20f,
    val weather: Weather = Weather.Clear,
    val moonPhase: Float = 0.5f,
    val tick: Int = 0,
    val flash: Boolean = false,
    val temperature: Float = 14f,
    val wind: Float = -0.3f,
    val date: LocalDate = LocalDate.of(2026, 4, 20),
    val snowCover: Float = weather.snow,
    val ice: Float = smooth(-3f, -9f, temperature),
    val preferences: Preferences = Preferences(),
    /** Room for the writing. */
    val quiet: Quiet = Quiet.None,
    /**
     * Whether this is a moment of a live lake, which passes evenly into the next one. Then [sunrise] and [sunset] belong
     * to the day whose noon is nearest, not to the calendar's: they may lie before midnight or after the next one.
     */
    val live: Boolean = false,
) {
    /** 1 in full daylight, 0 at night, gliding through dawn and dusk. In a short live night the days before and after it shine in. */
    val daylight: Float = if (live) minOf(daylight(hour) + daylight(hour - 24f) + daylight(hour + 24f), 1f) else daylight(hour)

    private fun daylight(hour: Float) = smooth(sunrise - 0.9f, sunrise + 0.4f, hour) * (1f - smooth(sunset - 0.3f, sunset + 0.9f, hour))

    /** 1 at sunrise and sunset, 0 an hour and a half away from them. */
    val twilight: Float = 1f - smooth(0.2f, 1.5f, minOf(abs(hour - sunrise), abs(hour - sunset)))

    val noon: Float = (sunrise + sunset) / 2

    /** Hours until, or since, the sun stood lowest: there one day of a live lake passes into the next. */
    internal val untilMidnight: Float = 12f - abs(hour - noon)

    /** In the far north and south the sun may not rise at all, or not set. */
    val sunRises: Boolean = sunset - sunrise > 0.3f
    val sunChanges: Boolean = sunRises && sunset - sunrise < 23.7f
    val weekend: Boolean = date.dayOfWeek == DayOfWeek.SATURDAY || date.dayOfWeek == DayOfWeek.SUNDAY
    val breeze: Float = abs(wind)

    /** How much of the moon's disc is lit, 0..1. */
    val moonlit: Float = (1f - cos(moonPhase * 2f * PI.toFloat())) / 2f

    /** 1 between two days of the year, fading in and out over [fade] days; spans may cross New Year. At a live lake leaves turn all through the day, not at midnight. */
    fun season(from: Int, to: Int, fade: Int = 14): Float {
        val length = Math.floorMod(to - from, 365)
        val since = Math.floorMod(date.dayOfYear - from + fade, 365) + if (live) hour / 24f else 0f
        return smooth(0f, fade.toFloat(), since) * (1f - smooth(length + fade.toFloat(), length + 2f * fade, since))
    }

    /** The same answer all day, another one tomorrow. */
    fun luck(what: Int, probability: Float): Boolean = Noise.hash(date.toEpochDay().toInt(), what, 900) < probability
}

/** [glow]: how much of its light reaches the sky; at a live lake it comes before the disc and goes after it. */
internal class Disc(val x: Float, val y: Float, val radius: Float, val moon: Boolean, val visible: Float, val tilt: Float = 0f, val glow: Float = 1f)

/** Sun and moon. At a live lake they come and go far below the horizon, and their glow long before and after them. */
internal fun SceneState.discs(): List<Disc> = buildList {
    val open = 1f - smooth(0.35f, 0.8f, maxOf(weather.cover, weather.fog))
    if (open <= 0f) return@buildList
    val day = sunset - sunrise
    val progress = (hour - sunrise) / day
    if (sunRises && hour > sunrise - (if (live) 1.3f else 0.4f) && hour < sunset + if (live) 1.5f else Condition.AFTERGLOW) {
        val (x, y, radius) = quiet.sun(progress)
        val below = maxOf(sunrise - hour, hour - sunset, 0f) * 46f
        // Where it hardly sets, or not at all, it is behind us at midnight and has to get from the right to the left.
        val ahead = if (live) smooth(0f, 1f, untilMidnight) else 1f
        add(Disc(x, y + below, radius, false, open * ahead, glow = if (live) ahead * smooth(sunrise - 1.3f, sunrise - 0.2f, hour) * (1f - smooth(sunset + 0.4f, sunset + 1.5f, hour)) else 1f))
    }
    // The moon trails the sun by its phase: a young moon sets in the evening, a full one shines all night.
    if (moonlit < 0.015f) return@buildList
    val season = 2f * PI.toFloat() * (date.dayOfYear - 80 + if (live) hour / 24f else 0f) / 365f
    val above = 12f + 4.2f * sin(season + moonPhase * 2f * PI.toFloat())
    val p = hourAngle(noon + moonPhase * 24f) / above + 0.5f
    if (p in 0f..1f) {
        val (x, y, radius) = Quiet.moonAt(p, quiet.moonWay, minOf((above - 5f) * 3.9f, 35f))
        add(0, Disc(x, y, radius, true, open * (1f - daylight * 0.72f), (p - 0.5f) * 1.5f, if (live) smooth(0f, 0.08f, minOf(p, 1f - p)) else 1f))
    }
}

/** Hours since something crossed the south, -12..12. */
internal fun SceneState.hourAngle(transit: Float): Float = ((hour - transit) % 24f + 36f) % 24f - 12f

/** Tones run from 0 (dark) to 3 (glow); fractions become dither. */
internal class Light(
    val palette: Palette,
    val skyTop: Float,
    val skyLow: Float,
    val skyFrom: Float,
    val skyTo: Float,
    val glow: Float,
    val glowReach: Float,
    val cloud: Float,
    val wisp: Float,
    val face: Float,
    val snow: Float,
    val haze: Float,
    val forest: Float,
    val wall: Float,
    val windows: Float,
    val stars: Float,
    val birds: Float,
    val mist: Float,
) {
    fun recolored(other: Palette) = Light(other, skyTop, skyLow, skyFrom, skyTo, glow, glowReach, cloud, wisp, face, snow, haze, forest, wall, windows, stars, birds, mist)

    fun towards(o: Light, t: Float): Light = if (t <= 0f) this else if (t >= 1f) o else Light(
        palette.towards(o.palette, t), lerp(skyTop, o.skyTop, t), lerp(skyLow, o.skyLow, t), lerp(skyFrom, o.skyFrom, t), lerp(skyTo, o.skyTo, t),
        lerp(glow, o.glow, t), lerp(glowReach, o.glowReach, t), lerp(cloud, o.cloud, t), lerp(wisp, o.wisp, t), lerp(face, o.face, t), lerp(snow, o.snow, t),
        lerp(haze, o.haze, t), lerp(forest, o.forest, t), lerp(wall, o.wall, t), lerp(windows, o.windows, t), lerp(stars, o.stars, t), lerp(birds, o.birds, t), lerp(mist, o.mist, t),
    )
}

private object Lights {
    val Night = Light(Palettes.Night, 0.05f, 1.35f, 20f, 128f, 0.95f, 34f, 1.1f, 0f, 0.12f, 1.75f, 0.45f, 0.3f, 1f, 1f, 1f, 0f, 0f)
    val Dusk = Light(Palettes.Dusk, 0.7f, 2.05f, 45f, 118f, 0.8f, 36f, 1.7f, 0.4f, 0.65f, 1.1f, 0.2f, 0.45f, 1f, 1f, 0.35f, 0f, 0f)
    val Dawn = Light(Palettes.Dawn, 1f, 1.95f, 52f, 122f, 1f, 30f, 2.35f, 1f, 1.1f, 2.15f, 0.55f, 1.05f, 2.9f, 0f, 0f, 1f, 1f)
    val Early = Light(Palettes.Early, 1f, 2.05f, 38f, 115f, 0.95f, 30f, 2.8f, 0.7f, 1.15f, 2.45f, 0.5f, 0.95f, 3f, 0f, 0f, 1f, 0.3f)
    val Morning = Light(Palettes.Morning, 1f, 2f, 40f, 112f, 0.85f, 32f, 2.95f, 0f, 1.1f, 2.75f, 0.45f, 0.95f, 3f, 0f, 0f, 1f, 0f)
    val Noon = Light(Palettes.Noon, 1f, 2f, 48f, 110f, 0.8f, 32f, 3f, 0f, 1.02f, 2.85f, 0.42f, 0.95f, 3f, 0f, 0f, 0.4f, 0f)
    val Evening = Light(Palettes.Evening, 1f, 2.05f, 40f, 112f, 1f, 36f, 2.65f, 0f, 1f, 2f, 0.32f, 0.95f, 2.6f, 0f, 0f, 1f, 0f)
    val Sunset = Light(Palettes.Sunset, 1f, 2.1f, 34f, 100f, 0.95f, 40f, 2.5f, 0f, 0.8f, 1.3f, 0.2f, 0.8f, 1.1f, 1f, 0f, 1f, 0f)

    val GoldenMorning = Dawn.towards(Early, 0.5f).recolored(Palettes.GoldenMorning)
    val MildMorning = Dawn.towards(Early, 0.75f).recolored(Palettes.MildMorning)
    val MildEvening = Evening.towards(Sunset, 0.2f).recolored(Palettes.MildEvening)
    val GoldenEvening = Evening.towards(Sunset, 0.5f).recolored(Palettes.GoldenEvening)
    val Afterglow = Sunset.towards(Dusk, 0.5f).recolored(Palettes.Afterglow)

    val OvercastDay = Light(Palettes.Overcast, 0.75f, 2.1f, 20f, 125f, 0f, 30f, 1.8f, 0f, 0.95f, 2.1f, 0.5f, 0.85f, 2.7f, 0f, 0f, 0f, 0f)
    val OvercastNight = Light(Palettes.RainNight, 0.35f, 1.6f, 10f, 122f, 0f, 30f, 0.9f, 0f, 0.5f, 1.4f, 0.45f, 0.35f, 1f, 1f, 0f, 0f, 0f)
    val DrizzleDay = Light(Palettes.Clearing, 0.35f, 2.05f, 20f, 118f, 0f, 30f, 1.2f, 0f, 0.9f, 1.6f, 0.45f, 0.7f, 2.6f, 0f, 0f, 0f, 0f)
    val RainDay = Light(Palettes.Rain, 0.55f, 2.1f, 8f, 96f, 0f, 30f, 1.2f, 0f, 0.9f, 1.6f, 0.45f, 0.65f, 2.55f, 0f, 0f, 0f, 0f)
    val RainNight = Light(Palettes.RainNight, 0.05f, 1.35f, 10f, 125f, 0f, 30f, 0.8f, 0f, 0.5f, 1.2f, 0.4f, 0.3f, 1f, 1f, 0f, 0f, 0f)
    val SnowDay = Light(Palettes.Snow, 0.8f, 2.2f, 20f, 118f, 0f, 30f, 1.9f, 0f, 1.1f, 2.9f, 0.5f, 0.9f, 2.6f, 0f, 0f, 0f, 0f)
    val SnowNight = Light(Palettes.SnowNight, 0.3f, 1.5f, 10f, 125f, 0f, 30f, 1.1f, 0f, 0.7f, 2f, 0.45f, 0.5f, 1.3f, 1f, 0f, 0f, 0f)
    val FogDay = Light(Palettes.Fog, 0.85f, 2.3f, 30f, 120f, 0f, 30f, 2f, 0f, 1.5f, 2.2f, 0.9f, 1.1f, 2.4f, 0f, 0f, 0f, 2.5f)
    val FogNight = Light(Palettes.RainNight, 0.4f, 2f, 20f, 125f, 0f, 30f, 1.4f, 0f, 1f, 1.6f, 0.85f, 0.7f, 1.2f, 1f, 0f, 0f, 2.2f)
}

/** In a short night of a live lake dusk passes into dawn, whenever that is by the clock. */
private fun SceneState.clearLight(): Light {
    val light = clearLight(hour)
    if (!live || untilMidnight >= DUSK_TO_DAWN) return light
    val other = clearLight(if (hour > noon) hour - 24f else hour + 24f)
    return if (other === light) light else light.towards(other, 0.5f * (1f - smooth(0f, DUSK_TO_DAWN, untilMidnight)))
}

/** So long before and after the deepest night evening and morning shine into each other. */
private const val DUSK_TO_DAWN = 1.5f

/** Clear sky follows the real sun, so a winter morning at seven is dark. */
private fun SceneState.clearLight(hour: Float): Light {
    val day = sunset - sunrise
    // Without a sunrise there is still a bluish twilight around noon.
    if (!sunRises) return Lights.Night.towards(Lights.Dusk, 1f - smooth(0.2f, 1.8f, abs(hour - noon)))
    val keys = listOf(
        sunrise - 1.3f to Lights.Night,
        sunrise - 0.45f to Lights.Dusk,
        sunrise + 0.25f to Lights.Dawn,
        sunrise + minOf(day * 0.075f, 0.95f) to Lights.GoldenMorning,
        sunrise + minOf(day * 0.115f, 1.4f) to Lights.MildMorning,
        sunrise + minOf(day * 0.155f, 1.9f) to Lights.Early,
        sunrise + minOf(day * 0.24f, 3.2f) to Lights.Morning,
        sunrise + day * 0.42f to Lights.Noon,
        sunrise + day * 0.68f to Lights.Noon,
        sunset - minOf(day * 0.2f, 1.9f) to Lights.Evening,
        sunset - minOf(day * 0.15f, 1.5f) to Lights.MildEvening,
        sunset - minOf(day * 0.1f, 1.1f) to Lights.GoldenEvening,
        sunset - minOf(day * 0.05f, 0.65f) to Lights.Sunset,
        sunset - 0.1f to Lights.Sunset,
        sunset + 0.25f to Lights.Afterglow,
        sunset + 0.6f to Lights.Dusk,
        sunset + 1.3f to Lights.Night,
    ).runningReduce { before, key -> if (key.first > before.first) key else before.first + 0.02f to key.second }
    if (hour <= keys.first().first || hour >= keys.last().first) return Lights.Night
    val i = keys.indexOfFirst { it.first >= hour }
    val (t0, from) = keys[i - 1]
    val (t1, to) = keys[i]
    return from.towards(to, (hour - t0) / (t1 - t0))
}

internal fun SceneState.light(): Light {
    val look = preferences.look
    return natural().let { it.recolored((look.mood.palette ?: it.palette).deeper(look.contrast.depth)) }
}

private fun SceneState.natural(): Light {
    val clear = clearLight()
    var light = clear.towards(Lights.OvercastNight.towards(Lights.OvercastDay, daylight), weather.cover)
    val wetDay = Lights.DrizzleDay.towards(Lights.RainDay, smooth(0.3f, 0.75f, weather.rain))
    val wet = smooth(0f, 0.3f, weather.rain) * smooth(0.2f, 0.9f, weather.cover)
    light = light.towards(Lights.RainNight.towards(wetDay, daylight), wet)
    light = light.towards(Lights.SnowNight.towards(Lights.SnowDay, daylight), smooth(0f, 0.6f, weather.snow))
    light = light.towards(Lights.FogNight.towards(Lights.FogDay, daylight), weather.fog)
    // Morning and evening colours still shine through cloud, rain, snow and fog.
    val veil = maxOf(weather.cover, weather.fog, weather.snow)
    return if (veil * twilight > 0f) light.recolored(light.palette.towards(clear.palette, veil * twilight * 0.5f)) else light
}
