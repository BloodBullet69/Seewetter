package app.seewetter.desktop

import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale
import kotlin.math.cos

/** Made-up answers of the weather service: six days with [day] as the fourth, as if asked on that day. */
class Answer(private val zone: String, val day: LocalDate, private val sunrise: Float, private val sunset: Float, private val hours: (Int) -> Hourly) {
    /** [snow] in centimetres and [litres] fall in the hour that begins. */
    class Hourly(val temperature: Float, val code: Int = 0, val litres: Float = 0f, val snow: Float = 0f, val cover: Int = 0, val wind: Float = 8f, val from: Int = 250, val depth: Float = 0f, val sight: Float? = 24_000f)

    private val here = ZoneId.of(zone)
    private val first = day.minusDays(3).atStartOfDay(here).toEpochSecond()

    /** The moment, in milliseconds, at which the clock shows [hour] on [day]. */
    fun at(hour: Double): Long = day.atStartOfDay(here).toEpochSecond() * 1000 + (hour * 3_600_000).toLong()

    /** What the player has to know about the zone: its offset at the beginning and every change within a month. */
    val offsets: LongArray = here.rules.run {
        val from = java.time.Instant.ofEpochSecond(first - 86_400L * 30)
        val changes = generateSequence(nextTransition(from)) { nextTransition(it.instant) }.takeWhile { it.instant.epochSecond < first + 86_400L * 60 }
        longArrayOf(from.toEpochMilli(), getOffset(from).totalSeconds.toLong()) + changes.flatMap { listOf(it.instant.toEpochMilli(), it.offsetAfter.totalSeconds.toLong()) }.toList().toLongArray()
    }

    /** Hours are counted from midnight of the first day; what falls is told an hour later, as the service does. */
    val text: String by lazy {
        val all = List(HOURS) { hours(it - 72) }
        fun column(name: String, value: (Int) -> Any?) = "\"$name\":[" + all.indices.joinToString(",") { "${value(it)}" } + "]"
        fun tenth(x: Float) = "%.1f".format(Locale.ROOT, x)
        fun before(i: Int) = all[maxOf(i - 1, 0)]
        val hourly = listOf(
            column("time") { first + it * 3600L }, column("temperature_2m") { tenth(all[it].temperature) }, column("apparent_temperature") { tenth(all[it].temperature - 2) },
            column("weather_code") { if (before(it).code >= 51) before(it).code else all[it].code }, column("precipitation") { tenth(before(it).litres) }, column("cloud_cover") { all[it].cover },
            column("visibility") { all[it].sight }, column("wind_speed_10m") { tenth(all[it].wind) }, column("wind_gusts_10m") { tenth(all[it].wind * 1.5f) }, column("wind_direction_10m") { all[it].from },
            column("snow_depth") { "%.2f".format(Locale.ROOT, all[it].depth) }, column("snowfall") { tenth(before(it).snow) }, column("uv_index") { "0.0" },
        )
        fun daily(hour: Float) = (-3L..2L).joinToString(",") { "${day.plusDays(it).atStartOfDay(here).toEpochSecond() + (hour * 3600).toLong()}" }
        "{\"latitude\":50.0,\"longitude\":8.0,\"utc_offset_seconds\":${ZoneOffset.from(day.atStartOfDay(here)).totalSeconds},\"timezone\":\"$zone\",\"hourly\":{${hourly.joinToString(",")}},\"daily\":{\"time\":[${daily(0f)}],\"sunrise\":[${daily(sunrise)}],\"sunset\":[${daily(sunset)}]}}"
    }

    companion object {
        const val HOURS = 144
        private fun warmth(low: Float, high: Float, hour: Int) = (low + high) / 2 - (high - low) / 2 * cos((Math.floorMod(hour, 24) - 3.5f) / 12f * 3.1416f)

        fun summer(zone: String = "Europe/Berlin") = Answer(zone, LocalDate.of(2026, 6, 12), 5.1f, 21.6f) { Hourly(warmth(11f, 24f, it), code = if (it % 24 in 11..17) 1 else 0, cover = 20) }
        fun autumn() = Answer("Europe/Berlin", LocalDate.of(2026, 9, 20), 7.05f, 19.4f) { Hourly(warmth(6f, 18f, it), code = 1, cover = 25, wind = 14f) }
        fun rain() = Answer("Europe/Berlin", LocalDate.of(2026, 5, 3), 5.8f, 20.6f) { Hourly(warmth(6f, 15f, it), code = if (it in 12..17) 65 else 3, litres = if (it in 12..17) 4f else 0f, cover = 95, wind = 24f) }
        fun snow() = Answer("Europe/Berlin", LocalDate.of(2026, 12, 26), 8.3f, 16.4f) { Hourly(warmth(-9f, -2f, it), code = if (it in 16..23) 73 else 2, litres = if (it in 16..23) 0.8f else 0f, snow = if (it in 16..23) 0.9f else 0f, cover = 90, depth = 0.12f) }

        /** Anything the sky can do, in any zone. */
        fun random(seed: Int, zone: String, day: LocalDate): Answer {
            fun dice(i: Int, what: Int) = kotlin.random.Random(seed * 1_000_003 + i * 1009 + what).nextFloat()
            val codes = listOf(0, 1, 2, 3, 45, 48, 51, 55, 57, 61, 63, 65, 66, 71, 73, 75, 77, 80, 81, 82, 85, 86, 95, 99)
            val mild = dice(0, 1) * 40 - 14
            return Answer(zone, day, 4f + dice(0, 2) * 4, 16f + dice(0, 3) * 6) {
                val slow = it.floorDiv(4)
                val code = codes[(dice(slow, 4) * codes.size).toInt()]
                Hourly(mild + dice(slow, 5) * 9 + dice(it, 6), code, if (code >= 51) dice(it, 7) * 5 else 0f, if (code in 71..86 && mild < 2) dice(it, 8) * 3 else 0f, (dice(slow, 9) * 100).toInt(), dice(slow, 10) * 60, (dice(slow, 11) * 360).toInt(), if (mild < 0) 0.1f else 0f, if (it % 17 == 3) null else dice(slow, 12) * 24_000)
            }
        }
    }
}
