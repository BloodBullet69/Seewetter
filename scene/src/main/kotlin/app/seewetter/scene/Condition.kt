package app.seewetter.scene

import java.time.LocalDate
import java.time.MonthDay

/**
 * The line under the place. It names the weather and nothing else, as any weather app would; what happens to be
 * going on at the lake is never mentioned. Sunrise and sunset come with their time, and a special day may follow.
 */
object Condition {
    /** Longest line with a special day. Beside wide digits the day gives way again, see [Card]. */
    private const val ROOM = 26

    /** Hours for which the picture still shows the sun going down. */
    internal const val AFTERGLOW = 0.9f

    fun text(state: SceneState): String {
        val weather = weather(state)
        val day = (if (state.preferences.shows(Feature.HOLIDAY_NAMES)) specialDay(state.date) else null) ?: return weather
        val both = "$weather · $day"
        // Sun and moon give way to it, so the day keeps its name from morning till night.
        return if (both.length <= ROOM) both else weather
    }

    fun weather(state: SceneState): String {
        val w = state.weather
        val storm = state.breeze >= 0.65f
        val night = state.daylight < 0.3f
        return when {
            w.thunder > 0.3f -> Word.THUNDERSTORM.say()
            w.snow > 0.08f && storm -> Word.BLIZZARD.say()
            w.snow > 0.75f && w.snow > w.rain -> Word.HEAVY_SNOW.say()
            w.snow > 0.35f && w.snow > w.rain -> Word.SNOWFALL.say()
            w.snow > 0.08f && w.rain > 0.08f -> Word.SLEET.say()
            w.snow > 0.08f -> Word.LIGHT_SNOW.say()
            w.rain > 0.08f && storm -> Word.STORM_AND_RAIN.say()
            w.rain > 0.08f && w.cover < 0.7f -> Word.SHOWERS.say()
            w.rain > 0.88f -> Word.HEAVY_RAIN.say()
            w.rain > 0.6f -> Word.RAIN.say()
            w.rain > 0.38f -> Word.LIGHT_RAIN.say()
            w.rain > 0.08f -> Word.DRIZZLE.say()
            storm -> Word.STORM.say()
            w.fog > 0.5f -> Word.FOG.say()
            state.sunChanges && state.hour in state.sunrise - 0.5f..state.sunrise + 0.25f && w.cover < 0.6f -> Word.SUNRISE.say() + at(state, Sign.SUNRISE, state.sunrise)
            state.sunChanges && state.hour in state.sunset - 1f..state.sunset + 0.1f && w.cover < 0.6f -> Word.SUNSET.say() + at(state, Sign.SUNSET, state.sunset)
            w.fog > 0.2f -> Word.HAZE.say()
            w.cover > 0.6f -> Word.OVERCAST.say()
            state.breeze >= 0.5f -> Word.WINDY.say()
            w.clouds > 0.7f -> Word.CLOUDY.say()
            // The sun has set, but its light and a part of it are still there.
            !state.sunRises || state.sunChanges && state.hour > state.sunset && state.hour < state.sunset + AFTERGLOW -> Word.CLEAR.say()
            night -> Word.CLEAR_NIGHT.say()
            w.clouds > 0.5f -> Word.FAIR.say()
            else -> Word.SUNNY.say()
        }
    }

    /** The time, unless a sign beside it tells it already. After the event that sign is about the next one. */
    private fun at(state: SceneState, sign: Sign, hour: Float): String = state.preferences.look.let { if (it.signs != SignSpot.NONE && sign in it.signKinds && state.hour < hour) "" else " " + it.clock.exact(java.time.LocalTime.ofSecondOfDay(Math.floorMod((hour * 60 + 0.01f).toInt(), 1440) * 60L)) }

    fun specialDay(date: LocalDate): String? = when (MonthDay.from(date)) {
        MonthDay.of(1, 1) -> Word.NEW_YEAR.say()
        MonthDay.of(10, 31) -> Word.HALLOWEEN.say()
        MonthDay.of(12, 6) -> Word.SAINT_NICHOLAS.say()
        MonthDay.of(12, 24) -> Word.CHRISTMAS_EVE.say()
        MonthDay.of(12, 25), MonthDay.of(12, 26) -> Word.CHRISTMAS.say()
        MonthDay.of(12, 31) -> Word.NEW_YEARS_EVE.say()
        else -> if (easter(date.year).let { date == it || date == it.plusDays(1) }) Word.EASTER.say() else null
    }

    /** Gregorian computus after Gauss, Butcher and Meeus. */
    internal fun easter(year: Int): LocalDate {
        val a = year % 19
        val b = year / 100
        val c = year % 100
        val h = (19 * a + b - b / 4 - (b - (b + 8) / 25 + 1) / 3 + 15) % 30
        val l = (32 + 2 * (b % 4) + 2 * (c / 4) - h - c % 4) % 7
        val m = (a + 11 * h + 22 * l) / 451
        val n = h + l - 7 * m + 114
        return LocalDate.of(year, n / 31, n % 31 + 1)
    }
}
