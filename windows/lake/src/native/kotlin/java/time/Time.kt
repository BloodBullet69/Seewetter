@file:Suppress("unused")
package java.time

/** Stand-in for the parts of java.time that scene and weather use. Same results as the JDK for the proleptic ISO calendar. */
enum class DayOfWeek { MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY, SATURDAY, SUNDAY }

class DateTimeException(message: String) : RuntimeException(message)

private fun leap(year: Int) = year and 3 == 0 && (year % 100 != 0 || year % 400 == 0)
private fun monthLength(year: Int, month: Int) = when (month) { 2 -> if (leap(year)) 29 else 28; 4, 6, 9, 11 -> 30; else -> 31 }

class LocalDate private constructor(val year: Int, val monthValue: Int, val dayOfMonth: Int) : Comparable<LocalDate> {
    fun toEpochDay(): Long {
        val y = if (monthValue <= 2) year - 1L else year.toLong()
        val era = y.floorDiv(400L)
        val yoe = y - era * 400
        val doy = (153 * (monthValue + if (monthValue > 2) -3 else 9) + 2) / 5 + dayOfMonth - 1
        return era * 146097 + yoe * 365 + yoe / 4 - yoe / 100 + doy - 719468
    }

    val dayOfYear: Int get() = (toEpochDay() - of(year, 1, 1).toEpochDay()).toInt() + 1
    val dayOfWeek: DayOfWeek get() = DayOfWeek.entries[(toEpochDay() + 3).mod(7L).toInt()]
    fun plusDays(days: Long): LocalDate = if (days == 0L) this else ofEpochDay(toEpochDay() + days)
    fun minusDays(days: Long): LocalDate = plusDays(-days)
    fun atStartOfDay(): LocalDateTime = LocalDateTime(this, LocalTime.of(0, 0))
    fun atStartOfDay(zone: ZoneId): ZonedDateTime = ZonedDateTime.of(this, LocalTime.of(0, 0), zone)
    fun atTime(hour: Int, minute: Int): LocalDateTime = LocalDateTime(this, LocalTime.of(hour, minute))
    override fun compareTo(other: LocalDate): Int = (year - other.year).let { if (it != 0) it else (monthValue - other.monthValue).let { m -> if (m != 0) m else dayOfMonth - other.dayOfMonth } }
    override fun equals(other: Any?) = other is LocalDate && compareTo(other) == 0
    override fun hashCode() = (year and -0x800) xor ((year shl 11) + (monthValue shl 6) + dayOfMonth)
    override fun toString() = "${year.toString().padStart(4, '0')}-${monthValue.toString().padStart(2, '0')}-${dayOfMonth.toString().padStart(2, '0')}"

    companion object {
        fun of(year: Int, month: Int, day: Int): LocalDate {
            if (month !in 1..12 || day !in 1..monthLength(year, month)) throw DateTimeException("Invalid date $year-$month-$day")
            return LocalDate(year, month, day)
        }

        fun ofEpochDay(day: Long): LocalDate {
            val z = day + 719468
            val era = z.floorDiv(146097L)
            val doe = z - era * 146097
            val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
            val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
            val mp = (5 * doy + 2) / 153
            val m = if (mp < 10) mp + 3 else mp - 9
            return LocalDate((yoe + era * 400 + if (m <= 2) 1 else 0).toInt(), m.toInt(), (doy - (153 * mp + 2) / 5 + 1).toInt())
        }
    }
}

class MonthDay private constructor(val monthValue: Int, val dayOfMonth: Int) : Comparable<MonthDay> {
    override fun compareTo(other: MonthDay) = (monthValue - other.monthValue).let { if (it != 0) it else dayOfMonth - other.dayOfMonth }
    override fun equals(other: Any?) = other is MonthDay && compareTo(other) == 0
    override fun hashCode() = (monthValue shl 6) + dayOfMonth

    companion object {
        fun of(month: Int, day: Int) = MonthDay(month, day)
        fun from(date: LocalDate) = MonthDay(date.monthValue, date.dayOfMonth)
    }
}

class LocalTime private constructor(val hour: Int, val minute: Int, val second: Int, val nano: Int = 0) : Comparable<LocalTime> {
    fun toSecondOfDay(): Int = hour * 3600 + minute * 60 + second
    override fun compareTo(other: LocalTime) = toSecondOfDay().compareTo(other.toSecondOfDay()).let { if (it != 0) it else nano.compareTo(other.nano) }
    override fun equals(other: Any?) = other is LocalTime && compareTo(other) == 0
    override fun hashCode() = toSecondOfDay() * 31 + nano
    override fun toString() = "${hour.toString().padStart(2, '0')}:${minute.toString().padStart(2, '0')}" + if (second > 0) ":${second.toString().padStart(2, '0')}" else ""

    companion object {
        fun of(hour: Int, minute: Int) = LocalTime(hour, minute, 0)
        fun ofSecondOfDay(second: Long) = second.toInt().let { LocalTime(it / 3600, it / 60 % 60, it % 60) }
        internal fun ofDay(secondOfDay: Int, nano: Int) = LocalTime(secondOfDay / 3600, secondOfDay / 60 % 60, secondOfDay % 60, nano)
    }
}

class LocalDateTime internal constructor(private val date: LocalDate, private val time: LocalTime) {
    fun toLocalDate() = date
    fun toLocalTime() = time
    fun atZone(zone: ZoneId): ZonedDateTime = ZonedDateTime.of(date, time, zone)
    fun toEpochSecond(offset: ZoneOffset): Long = date.toEpochDay() * 86400 + time.toSecondOfDay() - offset.totalSeconds
}

class Instant private constructor(val epochSecond: Long, val nano: Int) : Comparable<Instant> {
    fun atZone(zone: ZoneId): ZonedDateTime = ZonedDateTime.ofInstant(this, zone)
    operator fun plus(by: Duration): Instant = of(epochSecond + by.seconds, nano + by.nano)
    operator fun minus(by: Duration): Instant = of(epochSecond - by.seconds, nano - by.nano)
    fun toEpochMilli(): Long = epochSecond * 1000 + nano / 1_000_000
    override fun compareTo(other: Instant) = epochSecond.compareTo(other.epochSecond).let { if (it != 0) it else nano - other.nano }
    override fun equals(other: Any?) = other is Instant && compareTo(other) == 0
    override fun hashCode() = epochSecond.hashCode() + 51 * nano

    companion object {
        private fun of(second: Long, nano: Int) = Instant(second + nano.floorDiv(1_000_000_000), nano.mod(1_000_000_000))
        fun ofEpochSecond(second: Long) = Instant(second, 0)
        fun ofEpochMilli(milli: Long) = of(milli.floorDiv(1000L), (milli.mod(1000L) * 1_000_000).toInt())
        @OptIn(kotlin.time.ExperimentalTime::class)
        fun now(): Instant = kotlin.time.Clock.System.now().let { Instant(it.epochSeconds, it.nanosecondsOfSecond) }
    }
}

class Duration private constructor(val seconds: Long, val nano: Int) : Comparable<Duration> {
    fun toMillis(): Long = seconds * 1000 + nano / 1_000_000
    override fun compareTo(other: Duration) = seconds.compareTo(other.seconds).let { if (it != 0) it else nano - other.nano }
    override fun equals(other: Any?) = other is Duration && compareTo(other) == 0
    override fun hashCode() = seconds.hashCode() + 51 * nano

    companion object {
        fun ofDays(days: Long) = Duration(days * 86400, 0)
        fun ofHours(hours: Long) = Duration(hours * 3600, 0)
        fun ofMinutes(minutes: Long) = Duration(minutes * 60, 0)
        fun between(from: Instant, to: Instant): Duration = (to.nano - from.nano).let { Duration(to.epochSecond - from.epochSecond + it.floorDiv(1_000_000_000), it.mod(1_000_000_000)) }
    }
}

/** A zone knows its offset for a moment. The names of regions mean nothing here: each gets the [rules] in force when it is asked for. */
open class ZoneId internal constructor(val id: String, internal val offset: (Long) -> Int) {
    override fun equals(other: Any?) = other is ZoneId && id == other.id
    override fun hashCode() = id.hashCode()
    override fun toString() = id

    companion object {
        /** Offset in seconds at this epoch second. */
        var rules: (Long) -> Int = { 0 }
        fun of(id: String): ZoneId = ZoneId(id, rules)
    }
}

class ZoneOffset private constructor(val totalSeconds: Int) : ZoneId(if (totalSeconds == 0) "Z" else totalSeconds.toString(), { totalSeconds }) {
    companion object {
        val UTC = ZoneOffset(0)
        fun ofTotalSeconds(seconds: Int) = if (seconds == 0) UTC else ZoneOffset(seconds)
    }
}

class ZonedDateTime private constructor(private val date: LocalDate, private val time: LocalTime, val zone: ZoneId, private val offset: Int) {
    val hour get() = time.hour
    val minute get() = time.minute
    val second get() = time.second
    fun toLocalDate() = date
    fun toLocalTime() = time
    fun toEpochSecond(): Long = date.toEpochDay() * 86400 + time.toSecondOfDay() - offset
    fun toInstant(): Instant = Instant.ofEpochSecond(toEpochSecond())

    companion object {
        internal fun ofInstant(at: Instant, zone: ZoneId): ZonedDateTime {
            val offset = zone.offset(at.epochSecond)
            val local = at.epochSecond + offset
            return ZonedDateTime(LocalDate.ofEpochDay(local.floorDiv(86400L)), LocalTime.ofDay(local.mod(86400L).toInt(), at.nano), zone, offset)
        }

        /** In a gap the time moves on by its length, in an overlap the earlier offset counts, as in the JDK. */
        fun of(date: LocalDate, time: LocalTime, zone: ZoneId): ZonedDateTime {
            val local = date.toEpochDay() * 86400 + time.toSecondOfDay()
            val before = zone.offset(local - 86400)
            val after = zone.offset(local + 86400)
            if (zone.offset(local - before) == before) return ZonedDateTime(date, time, zone, before)
            if (zone.offset(local - after) == after) return ZonedDateTime(date, time, zone, after)
            return ofInstant(Instant.ofEpochSecond(local - before), zone)
        }
    }
}
