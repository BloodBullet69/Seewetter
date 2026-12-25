package app.seewetter.weather

import app.seewetter.scene.Almanac
import app.seewetter.scene.HourValue
import app.seewetter.scene.Note
import app.seewetter.scene.Preferences
import app.seewetter.scene.SceneState
import app.seewetter.scene.Sign
import app.seewetter.scene.Tongue
import app.seewetter.scene.Weather
import app.seewetter.scene.total
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** Turns a forecast into the picture of any moment of the day and into the 24 bars below it. */
class DayTimeline(private val forecast: Forecast) {
    private val hours = forecast.hours

    /** The scene at [moment], gliding between the full hours. */
    fun scene(moment: Instant, preferences: Preferences = Preferences()): SceneState {
        val next = hours.indexOfFirst { it.time > moment }.let { if (it < 0) hours.lastIndex else it.coerceAtLeast(1) }
        val a = hours[next - 1]
        val b = hours[next]
        val t = (Duration.between(a.time, moment).toMillis() / Duration.between(a.time, b.time).toMillis().toFloat()).coerceIn(0f, 1f)
        fun mix(value: (Hour) -> Float) = value(a) + (value(b) - value(a)) * t
        val local = moment.atZone(forecast.zone)
        val sun = forecast.sun[local.toLocalDate()] ?: nearestSun(local.toLocalDate())
        // Open-Meteo gives midnight for both when the sun stays down, and one midnight to the next when it stays up.
        fun Instant.hourOfToday() = atZone(forecast.zone).let { it.dayHour() + 24 * (it.toLocalDate().toEpochDay() - local.toLocalDate().toEpochDay()) }
        val down = sun.set <= sun.rise
        val rise = if (down) 12f else sun.rise.hourOfToday()
        val set = if (down) 12f else sun.set.hourOfToday()
        // The weather of an hour holds for most of it and changes over the last twenty minutes.
        val change = ((t - 0.67f) / 0.33f).coerceIn(0f, 1f)
        return SceneState(
            hour = local.dayHour(),
            sunrise = rise,
            sunset = set,
            weather = WeatherCodes.weather(a).towards(WeatherCodes.weather(b), change),
            moonPhase = Almanac.moonPhase(moment.epochSecond),
            temperature = mix { it.temperature },
            wind = wind(a) + (wind(b) - wind(a)) * t,
            date = local.toLocalDate(),
            snowCover = ramp(0.005f, 0.06f, mix { it.snowDepth }),
            ice = ice(moment),
            preferences = preferences,
        )
    }

    /**
     * The same for a lake that runs on all the time, where nothing may jump: sunrise and sunset are those of the day
     * whose noon is nearest, counted from this moment. So neither midnight nor the change to summer time moves the sun.
     */
    fun live(moment: Instant, preferences: Preferences = Preferences()): SceneState {
        val scene = scene(moment, preferences)
        fun until(other: Instant) = Duration.between(moment, other).toMillis() / 3_600_000f
        val sun = (-1L..1L).map { days ->
            val day = scene.date.plusDays(days)
            val known = forecast.sun[day] ?: nearestSun(day)
            if (known.set <= known.rise) momentOf(day, 12).let { Sun(it, it) } else known
        }.minBy { abs(until(it.rise) + until(it.set)) }
        return scene.copy(sunrise = scene.hour + until(sun.rise), sunset = scene.hour + until(sun.set))
    }

    /** Beyond the forecast the nearest known day has to do, moved to the day asked for. */
    private fun nearestSun(day: LocalDate): Sun {
        val (known, sun) = forecast.sun.entries.minBy { abs(it.key.toEpochDay() - day.toEpochDay()) }
        val shift = Duration.ofDays(day.toEpochDay() - known.toEpochDay())
        return Sun(sun.rise + shift, sun.set + shift)
    }

    /** What it feels like at [moment], in degrees Celsius. */
    fun felt(moment: Instant): Float {
        val next = hours.indexOfFirst { it.time > moment }.let { if (it < 0) hours.lastIndex else it.coerceAtLeast(1) }
        val t = (Duration.between(hours[next - 1].time, moment).toMillis() / 3_600_000f).coerceIn(0f, 1f)
        return hours[next - 1].felt + (hours[next].felt - hours[next - 1].felt) * t
    }

    /** One value per clock hour. In spring the missing hour borrows from its neighbour, in autumn the first of the two counts. */
    fun bars(day: LocalDate): List<HourValue> {
        val byHour = hours.map { it to it.time.atZone(forecast.zone) }.filter { it.second.toLocalDate() == day }.distinctBy { it.second.hour }.associate { it.second.hour to it.first }
        check(byHour.isNotEmpty()) { "no hours for $day" }
        return List(24) { h ->
            val hour = byHour[h] ?: byHour.entries.minBy { abs(it.key - h) }.value
            HourValue(hour.temperature, WeatherCodes.isWet(hour), WeatherCodes.isSnow(hour), hour.precipitation, fresh(hour))
        }
    }

    /** The [count] hours after clock hour [after] of [day], fewer when the forecast ends before; null when hardly any are left, fewer than [least]. */
    fun ahead(day: LocalDate, after: Int, count: Int, least: Int = 8): List<HourValue>? {
        val steps = (after + 1..after + count).takeWhile { momentOf(day.plusDays(it / 24L), it % 24) <= hours.last().time }
        if (steps.size < least) return null
        val days = steps.map { it / 24L }.distinct().associateWith { bars(day.plusDays(it)) }
        return steps.map { days.getValue(it / 24L)[it % 24] }
    }

    /** Answers from before version 1.1 lack fresh snow; a litre of water makes about seven millimetres of it, as Open-Meteo counts. */
    private fun fresh(hour: Hour): Float = if (!WeatherCodes.isSnow(hour)) 0f else maxOf(hour.freshSnow, if (hour.freshSnow == 0f) hour.precipitation * 0.7f else 0f)

    /**
     * What is worth a number in the rest of the day, but at least in the next twelve hours: thunder, snow, rain and
     * strong gusts, each with the hour at which it begins or, if it is there already, ends. None is followed for longer
     * than the twenty hours below it: "until five" always means the next five o'clock.
     */
    fun notes(moment: Instant): List<Note> {
        val midnight = moment.atZone(forecast.zone).toLocalDate().plusDays(1).atStartOfDay(forecast.zone).toInstant()
        val end = maxOf(midnight, moment + Duration.ofHours(12))
        val coming = hours.filter { it.time > moment - Duration.ofHours(1) }
        val far = (coming.firstOrNull()?.time ?: moment) + Duration.ofHours(21)
        /** The first spell that begins in time and is worth telling; a break of an hour does not end it. */
        fun note(sign: Sign, amount: (List<Hour>) -> String?, wanted: (Hour) -> Boolean): Note? {
            val spells = coming.indices.filter { wanted(coming[it]) }.fold(emptyList<List<Int>>()) { all, i -> if (all.lastOrNull()?.let { i - it.last() <= 2 } == true) all.dropLast(1).plusElement(all.last() + i) else all.plusElement(listOf(i)) }
            for (all in spells.filter { coming[it.first()].time < end }) {
                val spell = all.filter { coming[it].time < far }.ifEmpty { all.filter { coming[it].time < end } }
                val told = amount(spell.map { coming[it] })?.ifEmpty { null } ?: if (sign == Sign.THUNDER) null else continue
                if (spell.first() > 0) return Note(sign, told, from = coming[spell.first()].time.atZone(forecast.zone).hour)
                return Note(sign, told, until = if (spell.size < all.size || spell.last() == coming.lastIndex) null else (coming[spell.last()].time + Duration.ofHours(1)).atZone(forecast.zone).hour)
            }
            return null
        }
        // Of the hour that has begun only the rest is still to come.
        fun left(hour: Hour) = if (hour.time < moment) 1f - Duration.between(hour.time, moment).seconds / 3600f else 1f
        fun sum(all: List<Hour>, snow: Boolean, value: (Hour) -> Float) = all.sumOf { (value(it) * left(it)).toDouble() }.toFloat().let { if (it < 0.15f) null else total(it, snow) + " " + Tongue.unit(snow) }
        return listOfNotNull(
            note(Sign.THUNDER, { "" }) { it.code >= 95 },
            note(Sign.SNOW, { sum(it, true, ::fresh) }) { fresh(it) >= 0.05f },
            note(Sign.RAIN, { sum(it, false) { hour -> hour.precipitation } }) { it.precipitation >= 0.1f && !WeatherCodes.isSnow(it) },
            note(Sign.WIND, { all -> Tongue.speed(all.maxOf { it.gusts }, gusts = true) }) { it.gusts >= STRONG },
            note(Sign.UV, { all -> "UV ${Math.round(all.maxOf { it.uv })}" }) { Math.round(it.uv) >= BURNING },
            nextSun(moment),
        )
    }

    /** Clock hour after which the row of coming hours begins, -1 for yesterday's last: in some countries the hours of the forecast begin at half past. */
    fun begun(moment: Instant): Int = moment.atZone(forecast.zone).let { here ->
        val hour = hours.lastOrNull { it.time <= moment }?.time?.atZone(forecast.zone) ?: here
        if (hour.toLocalDate() < here.toLocalDate()) -1 else hour.hour
    }

    /** What is left of the hour that has begun, with the temperature of this moment, as in the large number. */
    fun current(moment: Instant): HourValue? = hours.lastOrNull { it.time <= moment }?.let {
        val left = (1f - Duration.between(it.time, moment).seconds / 3600f).coerceIn(0f, 1f)
        HourValue(scene(moment).temperature, WeatherCodes.isWet(it), WeatherCodes.isSnow(it), it.precipitation * left, fresh(it) * left)
    }

    /** Sunrise or sunset, whichever comes next; nothing where the sun does not change. */
    private fun nextSun(moment: Instant): Note? {
        val today = moment.atZone(forecast.zone).toLocalDate()
        return (0L..1L).mapNotNull { forecast.sun[today.plusDays(it)] }.filter { it.set > it.rise && Duration.between(it.rise, it.set) < Duration.ofMinutes(1420) }
            .flatMap { listOf(it.rise to Sign.SUNRISE, it.set to Sign.SUNSET) }.firstOrNull { it.first > moment }?.let { (at, sign) -> Note(sign, null, at = at.atZone(forecast.zone).toLocalTime()) }
    }

    /** The moment a clock hour of [day] begins, for looking ahead or back. */
    fun momentOf(day: LocalDate, hour: Int): Instant = ZonedDateTime.of(day, LocalTime.of(hour, 0), forecast.zone).toInstant()

    /** A lake freezes after days of frost, not in one cold hour, and does not thaw at noon either. */
    private fun ice(moment: Instant): Float {
        val past = hours.filter { it.time <= moment && it.time > moment.minus(Duration.ofHours(72)) }.map { it.temperature }
        return if (past.isEmpty()) 0f else 1f - ramp(-5.5f, -1.5f, past.average().toFloat())
    }

    private companion object {
        /** Gusts in km/h that are worth a sign. */
        const val STRONG = 40f

        /** From this index on the sun is called strong and burns within half an hour. */
        const val BURNING = 6

        fun ZonedDateTime.dayHour(): Float = hour + minute / 60f + second / 3600f

        fun ramp(from: Float, to: Float, value: Float): Float = ((value - from) / (to - from)).coerceIn(0f, 1f)

        /** The picture looks south, so wind from the west blows to the left. Windy from about 38 km/h, a storm from 62. */
        fun wind(hour: Hour): Float {
            val speed = maxOf(hour.windSpeed, hour.gusts * 0.62f)
            val strength = when {
                speed < 38f -> speed / 38f * 0.5f
                speed < 62f -> 0.5f + (speed - 38f) / 24f * 0.15f
                else -> 0.65f + (speed - 62f) / 50f * 0.35f
            }.coerceAtMost(1f)
            return if (sin(hour.windFrom * PI.toFloat() / 180f) < 0f) -strength else strength
        }
    }
}
