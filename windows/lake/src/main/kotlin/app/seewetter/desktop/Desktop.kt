package app.seewetter.desktop

import app.seewetter.scene.Areas
import app.seewetter.scene.LiveLake
import app.seewetter.scene.View
import app.seewetter.weather.OpenMeteo
import java.time.Instant

/**
 * All that lake.h offers, but for the pointers: a lake for a picture of [width] x [height] scene pixels, its weather and
 * its writing. Whatever goes wrong inside gives [FAILED] and leaves everything as it was.
 */
class Desktop(private val width: Int, private val height: Int) {
    init { require(width in SMALLEST..LARGEST && height in SMALLEST..LARGEST) }

    private var settings = Settings.of("")
    private var news = News()
    private var areas = IntArray(0)
    private val writing = Writing()
    private var lake = lake()
    private val blocks = Told()
    private val tip = Told()

    /** Whether the next forecast is the first one for its place. */
    private var strange = true

    /** The moment of the last picture. */
    private var shown = 0L

    /** Without the strip less of the meadow is seen, which takes another lake. */
    private fun lake() = LiveLake(View.desktop(width, height, settings.strip)) { news.scene(it, settings.preferences) }.also { place(it) }

    /** Always the same until [settings] are called. */
    val levels: ByteArray get() = lake.levels.data
    fun colour(level: Int): Int = lake.palette[level] and 0xffffff

    fun settings(text: String): Int = safely {
        val strip = settings.strip
        settings = Settings.of(text)
        if (settings.strip != strip) lake = lake()
        writing.renew()
        0
    }

    /** An empty answer forgets the weather. */
    fun forecast(answer: String, fetched: Long, pairs: LongArray): Int = safely {
        val offsets = if (pairs.isEmpty()) null else Offsets(pairs)
        if (answer.isEmpty()) {
            news = news.forgotten(offsets)
            strange = true
        } else {
            val before = news
            news = News.of(answer, fetched, offsets ?: Offsets(longArrayOf(0, AHEAD.find(answer)!!.groupValues[1].toLong())))
            // Of another place the lake shows the present at once, and after fair weather that was only made up, because the last
            // forecast had run out. To other weather in the same place it glides.
            if (strange || !before.known(Instant.ofEpochMilli(shown))) lake.forget()
            strange = false
        }
        writing.renew()
        0
    }

    fun calm(areas: IntArray) {
        if (areas.contentEquals(this.areas)) return
        this.areas = areas
        place(lake)
    }

    /** Tells the lake and the writing where the writing stands, in rows and columns of the scene. */
    private fun place(lake: LiveLake) = lake.view.run {
        val fields = areas.toList().chunked(4) { (x0, y0, x1, y1) -> Areas.Field(left + x0.toFloat(), top + y0.toFloat(), left + x1.toFloat(), top + y1.toFloat()) }
        lake.calm(fields)
        writing.place(fields)
    }

    /** First changed row | last changed row << 16, or -1. The picture moves by a [steady] clock that nobody sets. */
    fun draw(now: Long, steady: Long = now): Int = try {
        shown = now
        if (lake.draw(now, steady)) (lake.changedFrom - lake.view.top) or (lake.changedTo - lake.view.top shl 16) else -1
    } catch (e: Throwable) {
        // Half a picture is no ground for the next one.
        lake.forget()
        FAILED
    }

    fun blocks(now: Long, room: Int, take: (ByteArray) -> Unit): Int = safely { blocks.tell(writing.blocks(now, news, settings), room, take) }

    fun tip(now: Long, room: Int, take: (ByteArray) -> Unit): Int = safely { tip.tell(writing.tip(now, news, settings), room, take) }

    /** Always answers in full, for another place has another address. */
    fun address(latitude: Double, longitude: Double, room: Int, take: (ByteArray) -> Unit): Int = safely {
        require(latitude in -90.0..90.0 && longitude in -180.0..180.0)
        Told().tell(OpenMeteo.forecastUrl(latitude, longitude).encodeToByteArray(), room, take)
    }

    private inline fun safely(body: () -> Int): Int = try { body() } catch (e: Throwable) { FAILED }

    /** Remembers what the other side has been told already. */
    private class Told {
        private var last: ByteArray? = null

        fun tell(now: ByteArray, room: Int, take: (ByteArray) -> Unit): Int {
            if (now === last || now.contentEquals(last)) return 0
            // A little more than needed, so that it cannot be taken for a failure.
            if (now.size > room) return -maxOf(now.size, 16)
            take(now)
            last = now
            return now.size
        }
    }

    companion object {
        const val FAILED = -2

        /** Less would show neither sky nor writing, more would only cost memory. */
        private const val SMALLEST = 200
        private const val LARGEST = 2048

        /** Without offsets the one of the day of the answer has to do. */
        private val AHEAD = Regex("\"utc_offset_seconds\"\\s*:\\s*(-?\\d+)")
    }
}
