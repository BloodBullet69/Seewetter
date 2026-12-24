package app.seewetter.weather

import app.seewetter.scene.Clock
import app.seewetter.scene.HourValue
import app.seewetter.scene.Tongue
import app.seewetter.scene.Word
import app.seewetter.scene.say
import app.seewetter.scene.shared
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/**
 * One day at a glance. [typical] is the moment whose picture stands for it, [trend] tells that it is too far off to be
 * sure. What falls only in the dark, [nightly], does not give the day its name.
 */
class DayGlance(val date: LocalDate, val low: Float, val high: Float, val litres: Float, val fresh: Float, val wet: Boolean, val sky: String, val typical: Instant, val trend: Boolean, val nightly: Boolean = false, private val namedSnow: Boolean? = null) {
    /** Whether most of what falls is snow: a litre of water makes about seven millimetres of it. */
    val snowy: Boolean get() = fresh >= 0.3f && fresh / 0.7f > litres / 2

    /** The amount is of something the name does not speak of: rain in the evening of a sunny day, or by day rain, but most of it snow at night. */
    val mixed: Boolean get() = wet && when (namedSnow) {
        null -> true
        true -> !snowy && fresh / 0.7f <= litres / 2
        false -> snowy
    }
}

/** One hour of the strip; at [night] its bar is dark. The sun rises or sets when the part [sun] of the hour has passed. */
class HourGlance(val time: Instant, val clock: Int, val value: HourValue, val night: Boolean, val sun: Float? = null)

/** What else there is to know about a moment, or about a whole day: then wind and UV are the strongest, and [felt] is the lowest up to [feltMost]. */
class Facts(val felt: Float, val wind: Float, val from: String, val gusts: Float, val humidity: Float?, val uv: Int, val visibility: Float?, val rise: LocalTime?, val set: LocalTime?, val feltMost: Float = felt)

/** Everything the weather page tells in numbers and words. */
class Outlook(private val forecast: Forecast, private val now: Instant, private val clock: (Int) -> String = Clock.GERMAN.label) {
    val zone = forecast.zone
    private fun Instant.day(): LocalDate = atZone(zone).toLocalDate()
    private fun Instant.clock(): Int = atZone(zone).hour
    val today: LocalDate = now.day()
    private val byDay = forecast.hours.groupBy { it.time.day() }

    /** Today and all days to come of which nearly every hour is known. */
    val days: List<DayGlance> = byDay.filter { it.key >= today && it.value.size >= 20 }.toSortedMap().entries.take(DAYS).mapIndexed { i, (date, hours) -> glance(date, hours, i >= SURE) }

    private fun fresh(hour: Hour) = if (WeatherCodes.isSnow(hour)) maxOf(hour.freshSnow, if (hour.freshSnow == 0f) hour.precipitation * 0.7f else 0f) else 0f

    /** What really falls; a code alone, without any amount, is no reason to take an umbrella. */
    private fun falls(hour: Hour) = hour.precipitation >= 0.1f || fresh(hour) >= 0.05f || hour.code >= 95

    private fun glance(date: LocalDate, hours: List<Hour>, trend: Boolean): DayGlance {
        val sun = forecast.sun[date]?.takeIf { it.set > it.rise }
        val bright = hours.filter { h -> if (sun == null) h.time.clock() in 9..15 else h.time >= sun.rise + Duration.ofMinutes(40) && h.time <= sun.set - Duration.ofMinutes(60) }.ifEmpty { hours }
        val litres = hours.sumOf { it.precipitation.toDouble() }.toFloat()
        val snow = hours.sumOf { fresh(it).toDouble() }.toFloat()
        val falling = hours.filter(::falls)
        val foggy = bright.filter { WeatherCodes.weather(it).fog > 0.6f }
        val cover = bright.map { it.cloudCover }.average().toFloat()
        val thunder = falling.filter { it.code >= 95 }
        val wet = thunder.isNotEmpty() || litres >= 0.3f || snow >= 0.3f
        val seen = hours.filter { h -> falls(h) && if (sun == null) h.time.clock() in 7..18 else h.time > sun.rise - Duration.ofMinutes(60) && h.time < sun.set && h.time.clock() >= MORNING }
        val nightly = wet && seen.none { it.code >= 95 } && seen.sumOf { (it.precipitation + fresh(it)).toDouble() } < 0.3
        val sky = when {
            wet && !nightly -> kind(seen).first.say()
            foggy.size >= 3 -> Word.FOG.say()
            cover < 25f -> Word.SUNNY.say()
            cover < 50f -> Word.FAIR.say()
            cover < 85f -> Word.CLOUDY.say()
            else -> Word.OVERCAST.say()
        }
        fun near(all: List<Hour>, clock: Int) = all.minBy { kotlin.math.abs(it.time.clock() - clock) }
        // Whatever gives the day its name should be seen in its picture, by daylight if possible.
        val typical = when {
            wet && !nightly -> seen.filter { it.code >= 95 }.ifEmpty { null }?.let { near(it, 15) } ?: (bright.filter { it in seen }.ifEmpty { seen }).maxBy { it.precipitation + fresh(it) }
            foggy.size >= 3 -> foggy.first()
            else -> bright.minBy { kotlin.math.abs(it.cloudCover - cover) / 12f + kotlin.math.abs(it.time.clock() - 13) + if (falls(it)) 20f else 0f }
        }
        return DayGlance(date, hours.minOf { it.temperature }, hours.maxOf { it.temperature }, litres, snow, wet, sky, lit(typical.time, sun), trend, nightly && falling.none { it.time.clock() in MORNING..23 }, if (wet && !nightly) kind(seen).first in listOf(Word.SNOW, Word.SOME_SNOW) else null)
    }

    /** The nearest moment to [time] at which the sun stands clear above the hills. */
    private fun lit(time: Instant, sun: Sun?): Instant {
        if (sun == null || Duration.between(sun.rise, sun.set) < Duration.ofHours(3)) return time
        return time.coerceIn(sun.rise + Duration.ofMinutes(50), sun.set - Duration.ofMinutes(75))
    }

    /** What falls in these hours, in one word or two: as it begins a sentence, and as it stands in one. */
    private fun kind(hours: List<Hour>): Pair<Word, Word> = when {
        hours.any { it.code >= 95 } -> if (hours.count { it.code >= 95 } * 2 < hours.size) Word.RAIN_AND_THUNDER to Word.IN_RAIN_AND_THUNDER else Word.THUNDERSTORM to Word.IN_THUNDERSTORM
        hours.count { WeatherCodes.isSnow(it) } * 2 > hours.size -> if (hours.sumOf { fresh(it).toDouble() } < 0.5) Word.SOME_SNOW to Word.IN_SOME_SNOW else Word.SNOW to Word.IN_SNOW
        hours.count { it.code in 80..82 } * 2 > hours.size -> Word.SHOWERS to Word.IN_SHOWERS
        hours.sumOf { it.precipitation.toDouble() } < 1.0 -> Word.SOME_RAIN to Word.IN_SOME_RAIN
        else -> Word.RAIN to Word.IN_RAIN
    }

    /** The hours of [day], or for today those from now on, for a day and a night. */
    fun hours(day: LocalDate): List<HourGlance> {
        val chosen = if (day == today) forecast.hours.filter { it.time > now - Duration.ofHours(1) }.take(AHEAD) else byDay[day].orEmpty()
        val line = DayTimeline(forecast)
        return chosen.mapIndexed { i, h ->
            val sun = forecast.sun[h.time.day()]
            // The middle of the hour decides whether it is dark.
            val middle = h.time + Duration.ofMinutes(30)
            val night = sun != null && if (sun.set <= sun.rise) true else sun != null && (middle < sun.rise || middle > sun.set)
            // Of the hour that has begun the rest is of interest, and the temperature of this moment, as in the large number.
            val value = if (i > 0 || day != today) null else line.current(now)?.let { HourValue(line.scene(now).temperature, falls(h), it.snow, it.litres, it.fresh) }
            HourGlance(h.time, h.time.clock(), value ?: HourValue(h.temperature, falls(h), WeatherCodes.isSnow(h), h.precipitation, fresh(h)), night, sun?.takeIf { it.set > it.rise }?.let { listOf(it.rise, it.set) }?.firstOrNull { it >= h.time && it < h.time + Duration.ofHours(1) && it > now }?.let { Duration.between(h.time, it).seconds / 3600f })
        }
    }

    /** When it stays dry and when it does not, in one sentence. */
    fun sentence(day: LocalDate): String {
        val current = day == today
        val midnight = day.plusDays(1).atStartOfDay(zone).toInstant()
        // Twelve hours ahead, and if that leads into the night, then through all of it.
        val far = now + Duration.ofHours(12)
        val end = if (!current || far <= midnight) midnight else maxOf(far, day.plusDays(1).atTime(MORNING, 0).atZone(zone).toInstant())
        val span = forecast.hours.filter { it.time < end && if (current) it.time > now - Duration.ofHours(1) else it.time.day() == day }
        if (span.isEmpty()) return ""
        // A dry hour or two do not end the rain.
        val all = span.indices.filter { falls(span[it]) }.fold(emptyList<List<Int>>()) { all, i -> if (all.lastOrNull()?.let { i - it.last() <= 2 } == true) all.dropLast(1).plusElement(all.last() + i) else all.plusElement(listOf(i)) }
            .map { spell -> spell.first()..spell.last() }
        fun amount(spell: IntRange) = spell.sumOf { (span[it].precipitation + fresh(span[it])).toDouble() }
        // A few drops are not worth a word, unless they add up to a day that is called wet.
        val every = all.filter { spell -> spell.any { span[it].code >= 95 } || amount(spell) >= 0.15 }.ifEmpty { if (all.sumOf(::amount) >= 0.29) all else emptyList() }
        val gusts = span.maxOf { it.gusts }
        // Of a day to come one wants to know how it will be while one is up.
        fun awake(spell: IntRange) = current || spell.any { span[it].time.clock() in MORNING..23 }
        val spells = every.filter(::awake)
        if (spells.isEmpty() && every.isNotEmpty()) return kind(every.flatten().map { span[it] }.filter(::falls)).let { (first, within) -> Word.WET_AT_NIGHT.say(within.say(), first.say()) }
        if (spells.isEmpty()) {
            val dry = (if (!current) Word.DRY_ALL_DAY else if (end > midnight) Word.DRY_TILL_MORNING else Word.DRY_TODAY).say()
            return if (gusts >= STORM) Word.BUT_GUSTS.say(dry, Tongue.speed(gusts, gusts = true)) else dry
        }
        val first = spells.first()
        val (begun, within) = kind((if (spells.size > 1 && first.first > 0) spells.flatten() else first.toList()).map { span[it] }.filter(::falls)).let { it.first.say() to it.second.say() }
        val from = clock(span[first.first].time.clock())
        val until = clock((span[first.last].time + Duration.ofHours(1)).clock())
        val lasting = first.last == span.lastIndex
        return when {
            first.first == 0 && lasting -> if (!current) Word.WET_ALL_DAY.say(within, begun) else if (end == midnight) Word.INTO_NIGHT.say(begun) else Word.NO_END.say(begun)
            first.first == 0 && spells.size == 1 -> Word.ENDS.say(begun, until)
            first.first == 0 -> Word.PAUSES.say(begun, until)
            spells.size > 1 -> Word.ON_AND_OFF.say(from, within, begun)
            lasting -> Word.BEGINS.say(from, within, begun)
            else -> Word.LASTS.say(begun, shared(from, until), until)
        }
    }

    fun facts(moment: Instant): Facts {
        val hour = forecast.hours.lastOrNull { it.time <= moment } ?: forecast.hours.first()
        val sun = forecast.sun[moment.day()]?.takeIf { it.set > it.rise && Duration.between(it.rise, it.set) < Duration.ofMinutes(1420) }
        fun Instant.time() = atZone(zone).toLocalTime()
        return Facts(DayTimeline(forecast).felt(moment), hour.windSpeed, FROM[Math.round(hour.windFrom / 45f) % 8].say(), hour.gusts, hour.humidity, Math.round(hour.uv), hour.visibility, sun?.rise?.time(), sun?.set?.time())
    }

    fun facts(day: LocalDate): Facts? {
        val hours = byDay[day] ?: return null
        val windy = hours.maxBy { it.windSpeed }
        val some = facts(windy.time)
        return Facts(
            hours.minOf { it.felt }, windy.windSpeed, some.from, hours.maxOf { it.gusts }, hours.mapNotNull { it.humidity }.ifEmpty { null }?.average()?.toFloat(),
            Math.round(hours.maxOf { it.uv }), hours.mapNotNull { it.visibility }.minOrNull(), some.rise, some.set, hours.maxOf { it.felt },
        )
    }

    companion object {
        /** Two weeks, today included. */
        const val DAYS = 14

        /** The first week is a forecast, the second only a trend. */
        const val SURE = 7
        private const val AHEAD = 30

        /** Rain that ends before this hour is one of the night. */
        private const val MORNING = 6
        private const val STORM = 60f
        private val FROM = listOf(Word.NORTH, Word.NORTHEAST, Word.EAST, Word.SOUTHEAST, Word.SOUTH, Word.SOUTHWEST, Word.WEST, Word.NORTHWEST)
    }
}
