package app.seewetter.weather

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Weather from one full hour on; [precipitation] in millimetres, thunder, [gusts] and [uv] are those of the hour that follows. */
data class Hour(
    val time: Instant,
    val temperature: Float,
    val code: Int,
    val precipitation: Float,
    val cloudCover: Float,
    val visibility: Float?,
    val windSpeed: Float,
    val gusts: Float,
    val windFrom: Float,
    val snowDepth: Float,
    /** What the temperature feels like; equal to [temperature] in answers without it. */
    val felt: Float = temperature,
    /** Centimetres of fresh snow in the hour that follows. */
    val freshSnow: Float = 0f,
    val uv: Float = 0f,
    /** In percent; the widget does not ask for it. */
    val humidity: Float? = null,
)

data class Sun(val rise: Instant, val set: Instant)

/** Three days back, today and the two days to come, in the time zone of the place. */
class Forecast(val zone: ZoneId, val hours: List<Hour>, val sun: Map<LocalDate, Sun>, val fetched: Instant) {
    /** Still good enough to show; the days to come are included so that a night without network does no harm. */
    fun covers(now: Instant): Boolean = hours.isNotEmpty() && now >= hours.first().time && now <= hours.last().time
}

data class Place(val name: String, val region: String, val latitude: Double, val longitude: Double)
