package app.seewetter.desktop

import app.seewetter.scene.Almanac
import app.seewetter.scene.Preferences
import app.seewetter.scene.SceneState
import app.seewetter.weather.DayTimeline
import app.seewetter.weather.Forecast
import app.seewetter.weather.OpenMeteo
import java.time.Instant
import java.time.LocalDate

/**
 * What is known about the weather, never changed but replaced as a whole. A [forecast] that is [over] belongs to a place
 * that nobody asks about any more: of it only sun and clock are left, so that the light does not jump.
 */
internal class News(private val forecast: Forecast? = null, private val offsets: Offsets = Offsets.UTC, private val over: Boolean = false) {
    /** Tells the weather at any moment that is [known]. */
    val timeline: DayTimeline? = forecast?.let(::DayTimeline)

    /** Whether there is a forecast for this moment. Beyond its last hour the app shows none either. */
    fun known(moment: Instant): Boolean = !over && forecast?.covers(moment) == true

    fun scene(millis: Long, preferences: Preferences): SceneState {
        val moment = Instant.ofEpochMilli(millis)
        return if (known(moment)) timeline!!.live(moment, preferences) else calm(moment, preferences)
    }

    /** Quiet fair weather by the clock. The sun keeps the hours of the last days known, if there are any. */
    private fun calm(moment: Instant, preferences: Preferences): SceneState {
        val second = moment.epochSecond + offsets.at(moment.epochSecond)
        val clock = second.mod(86_400L).toInt()
        val hour = clock / 3600 + clock / 60 % 60 / 60f + clock % 60 / 3600f
        // Counted from the moment, for its clock may be another one.
        val sun = timeline?.live(moment)?.run { sunrise - this.hour to sunset - this.hour }
        // Before one o'clock the noon of yesterday is the nearest, see [SceneState.live].
        val day = if (hour < 1f) 24f else 0f
        return SceneState(
            hour, if (sun != null) hour + sun.first else 7f - day, if (sun != null) hour + sun.second else 19f - day,
            date = LocalDate.ofEpochDay(second.floorDiv(86_400L)), moonPhase = Almanac.moonPhase(moment.epochSecond), preferences = preferences,
        )
    }

    /** Another place is wanted, of which nothing is known yet but perhaps its clock. */
    fun forgotten(clock: Offsets?) = News(forecast, clock ?: offsets, over = true)

    companion object {
        /** Reads an answer of the weather service; throws if it is none or makes no sense. */
        fun of(answer: String, fetched: Long, offsets: Offsets): News {
            val forecast = inZone(offsets) { OpenMeteo.parse(answer, Instant.ofEpochMilli(fetched)) }
            val hours = forecast.hours
            require(hours.size > 1 && forecast.sun.isNotEmpty() && hours.all { it.temperature in COLDEST..HOTTEST })
            // Every day has to have hours of its own, or there would be nothing to show for it.
            require(hours.zipWithNext().all { (a, b) -> b.time.epochSecond - a.time.epochSecond in 1..12 * 3600 })
            return News(forecast, offsets).also { it.timeline!!.scene(hours.first().time) }
        }

        /** More than was ever measured. */
        private const val COLDEST = -100f
        private const val HOTTEST = 70f
    }
}
