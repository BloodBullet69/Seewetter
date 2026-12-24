package app.seewetter.weather

import app.seewetter.scene.Weather

/** WMO weather codes as Open-Meteo uses them. */
object WeatherCodes {
    /** The sky is known only by how much of it is covered. */
    private const val UNKNOWN = -1

    /**
     * The code of the hour that begins. A code tells clouds and fog as they are at that moment, [now], but rain, snow
     * and thunder of the hour before: so what falls is told by the [next] one. Where most of the [litres] came down as
     * [snow], in centimetres, it is snow, whatever kind of rain the code names.
     */
    fun during(now: Int?, next: Int?, litres: Float, snow: Float?): Int = when {
        next == null || next < FALLING -> now?.takeIf { it < FALLING } ?: UNKNOWN
        snow == null || snow < 0.05f || snow < litres * 0.35f -> next
        next in 51..61 || next == 66 || next == 80 -> 71
        next == 63 || next == 81 -> 73
        next in 65..67 || next == 82 -> 75
        else -> next
    }

    /**
     * Fog is the weak spot of the forecast. Against two weeks of DWD observations the code alone was right in 38 of
     * 100 hours; together with the visibility every second time. The code without poor visibility means haze.
     */
    fun weather(hour: Hour): Weather {
        val visibility = hour.visibility ?: if (hour.code in FOG) 0f else Float.MAX_VALUE
        return when {
            hour.code in FOG && visibility < 1000f || hour.code <= 3 && visibility < 300f -> Weather.Fog
            hour.code in FOG -> bySky(hour).copy(fog = 0.35f)
            else -> byCode(hour)
        }
    }

    private val FOG = setOf(45, 48)

    /** From this code on something falls from the sky. */
    private const val FALLING = 51

    private fun bySky(hour: Hour) = when {
        hour.cloudCover > 85f -> Weather.Overcast
        hour.cloudCover > 45f -> Weather.Partly
        else -> Weather.Clear
    }

    private fun byCode(hour: Hour): Weather = when (hour.code) {
        0 -> Weather.Clear
        1 -> Weather.Clear.copy(clouds = 0.6f)
        2 -> Weather.Partly
        3 -> Weather.Overcast
        51, 53, 56 -> Weather.Drizzle
        55, 57 -> Weather.Drizzle.copy(rain = 0.36f)
        61, 66 -> Weather.LightRain
        63 -> Weather.Rain
        65, 67 -> Weather.HeavyRain
        71, 77 -> Weather.LightSnow
        73 -> Weather.Snow
        75 -> Weather.HeavySnow
        // Showers leave gaps for the sun unless the sky is closed.
        80, 81 -> if (hour.cloudCover < 85f) Weather.Shower.copy(rain = if (hour.code == 80) 0.35f else 0.55f) else if (hour.code == 80) Weather.LightRain else Weather.Rain
        82 -> Weather.HeavyRain
        85 -> Weather.LightSnow
        86 -> Weather.HeavySnow
        95, 96, 99 -> Weather.Thunder
        else -> bySky(hour)
    }

    fun isSnow(hour: Hour): Boolean = hour.code in 71..77 || hour.code in 85..86

    fun isWet(hour: Hour): Boolean = hour.precipitation >= 0.1f || hour.code in 51..67 || hour.code in 71..77 || hour.code in 80..86 || hour.code >= 95
}
