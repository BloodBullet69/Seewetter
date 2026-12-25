package app.seewetter.desktop

import java.io.File
import java.time.LocalDate

/**
 * Writes a play, a list of calls of lake.h with everything they need, and what the JVM answers to it. Whoever plays the
 * same with lake.dll has to get the same answers. Started by hand; the argument is the folder.
 *
 * The lines: open width height | settings file | forecast file fetched offsets... | calm areas... |
 * draw from count step [how far this clock has been set] | blocks at | tip at | address latitude longitude. Every call gives a line, every picture of draw one of its own.
 */
object Play {
    private const val HASH = -0x340d631b7bdddcdbL
    private const val PRIME = 0x100000001b3L

    /** FNV-1a. */
    private fun hash(bytes: ByteArray, from: Long = HASH) = bytes.fold(from) { all, byte -> (all xor (byte.toLong() and 255)) * PRIME }

    private class Folder(private val folder: File) {
        val lines = ArrayList<String>()
        private var files = 0

        fun file(text: String): String = "${files++}.txt".also { File(folder, it).writeText(text) }
        fun forecast(answer: Answer, fetched: Long, text: String = answer.text) { lines += "forecast ${file(text)} $fetched ${answer.offsets.joinToString(" ")}" }
    }

    private fun write(folder: Folder) = folder.run {
        fun calls(vararg all: String) { lines += all }
        val zones = listOf("Europe/Berlin", "America/New_York", "Asia/Kolkata", "Australia/Lord_Howe", "America/St_Johns", "Pacific/Auckland", "America/Santiago", "Africa/Casablanca")
        val languages = Phrases.languages.toList()
        fun settings(i: Int) = calls("settings " + file("place = Žofín ${"o".repeat(i * 7 % 40)}\nlanguage = ${languages[i % 8]}\ndegrees = ${if (i % 5 == 1) "fahrenheit" else "celsius"}\nclock = ${if (i % 3 == 0) 12 else 24}\nstrip = ${listOf("12 hours", "20 hours", "day", "off")[i % 4]}\nanimals = ${i * 17 % 101}\n"))
        calls("open 512 288", "draw 1782000000000 30 200", "blocks 1782000000000", "tip 1782000000000")
        val known = listOf(Answer.summer(), Answer.autumn(), Answer.rain(), Answer.snow(), Answer.summer("Asia/Tokyo"))
        for ((i, answer) in known.withIndex()) {
            settings(i)
            forecast(answer, answer.at(9.0))
            for (hour in listOf(5.0, 12.4, 18.4, 21.5)) calls("draw ${answer.at(hour)} 120 200", "blocks ${answer.at(hour)}", "tip ${answer.at(hour)}", "blocks ${answer.at(hour)}")
        }
        // Any weather in any zone, above all around the days on which clocks change.
        val changes = listOf(LocalDate.of(2026, 3, 8), LocalDate.of(2026, 3, 29), LocalDate.of(2026, 4, 5), LocalDate.of(2026, 9, 27), LocalDate.of(2026, 10, 25), LocalDate.of(2026, 11, 1))
        for (seed in 0 until 64) {
            val answer = Answer.random(seed, zones[seed % 8], if (seed % 2 == 0) changes[seed / 2 % 6].plusDays(seed % 3L) else LocalDate.of(2026, 1, 1).plusDays(seed * 7L))
            settings(seed)
            if (seed % 4 == 0) forecast(answer, 0, "")
            // JSON may write the same in many ways.
            forecast(answer, answer.at(1.0), if (seed % 5 == 1) otherwise(answer.text) else answer.text)
            if (seed % 3 == 0) calls("calm 400 17 500 70 330 ${if (seed % 2 == 0) 80 else 215} 500 ${if (seed % 2 == 0) 140 else 275}")
            calls("draw ${answer.at(seed % 24 + 0.31)} 40 200")
            for (hour in -72..73 step 3) calls("blocks ${answer.at(hour + 0.77)}", "tip ${answer.at(hour + 0.77)}", "draw ${answer.at(hour + 0.77)} 2 200")
        }
        // Somebody sets the clock, forth and back, a little and much.
        val last = Answer.rain()
        forecast(last, last.at(15.0))
        var time = last.at(15.0)
        for (set in listOf(0, 7_000, 300_000, -120_000, 5_000_000, 0)) { calls("draw ${time + set} 60 200 $set"); time += 12_000 }
        // Other weather comes, writing is dragged about in the sky, and the lake is covered now and then for less than a minute, and for more.
        val other = Answer.random(11, "Europe/Berlin", last.day)
        forecast(other, last.at(15.1))
        for ((i, hidden) in listOf(0, 20_000, 53_000, 70_000, 6_000, 40_000).withIndex()) {
            time = last.at(15.1) + i * 100_000L + hidden
            for (x in 0..5) calls("calm ${200 + i * 9 + x * 4} ${17 + x} ${300 + i * 9 + x * 4} ${70 + x}", "draw ${time + x * 1_000} 5 200", "blocks ${time + x * 1_000}")
        }
        // A forecast of last week has run out.
        val old = Answer.snow()
        for (now in listOf(old.at(66.3), old.at(70.5), old.at(90.0))) calls("draw $now 20 200", "blocks $now")
        forecast(old, old.at(66.3))
        for (now in listOf(old.at(66.3), old.at(70.5), old.at(90.0))) calls("draw $now 20 200", "blocks $now")
        forecast(last, last.at(15.0))
        // What is broken changes nothing.
        forecast(last, last.at(15.0))
        for (text in listOf("{", "[]", "null", "Bad gateway", last.text.dropLast(1), last.text.take(4000), last.text.replace("sunrise", "x"), last.text.replace("temperature_2m", "x"), last.text.replace("65,", "6 5,"), last.text.replace("\"timezone\":\"", "\"timezone\":\"\\x"), last.text.replace("\"temperature_2m\":[", "\"temperature_2m\":[1e30,"), "[".repeat(100_000))) {
            forecast(last, last.at(15.0), text)
            calls("blocks ${last.at(15.0)}", "draw ${last.at(15.0)} 3 200")
        }
        for (place in listOf("52.52 13.405", "-33.8688 151.2093", "0.005 -0.005", "91 0", "64.146 -21.94")) calls("address $place")
        calls("open 100 100", "open 768 432", "draw ${last.at(15.0)} 20 200", "blocks ${last.at(15.0)}")
    }

    private fun otherwise(json: String) = json.replace(Regex("\"timezone\":\"(.)(\\w+)/")) { "\"timezone\" : \"\\u%04x%s\\/".format(it.groupValues[1][0].code, it.groupValues[2]) }
        .replace(Regex("(\\d)\\.0,"), "$1.00000000000000000000,").replace(Regex(",(\\d)(\\d)\\.(\\d),"), ",\n $1.$2$3e+01 ,").replace("[0,", "[-0.0,")

    private fun play(folder: File, say: (String) -> Unit) {
        var desktop: Desktop? = null
        fun told(size: Int, bytes: ByteArray?) = say("$size ${bytes?.let { "%016x".format(hash(it)) } ?: ""}")
        for (line in File(folder, "play.txt").readLines()) {
            val (what, about) = line.split(' ').let { it[0] to it.drop(1) }
            var bytes: ByteArray? = null
            val lake = desktop
            if (lake == null && what != "open") { say("closed"); continue }
            when (what) {
                "open" -> { desktop = try { Desktop(about[0].toInt(), about[1].toInt()) } catch (e: IllegalArgumentException) { null }; say(if (desktop == null) "-2" else "0") }
                "settings" -> say("${lake!!.settings(File(folder, about[0]).readText())}")
                "forecast" -> say("${lake!!.forecast(File(folder, about[0]).readText(), about[1].toLong(), about.drop(2).map { it.toLong() }.toLongArray())}")
                "calm" -> { lake!!.calm(about.map { it.toInt() }.toIntArray()); say("calm") }
                "draw" -> for (i in 0 until about[1].toInt()) {
                    val now = about[0].toLong() + i * about[2].toLong()
                    val rows = lake!!.draw(now, now - (about.getOrNull(3)?.toLong() ?: 0L))
                    say("$rows ${"%016x".format((0..3).fold(hash(lake.levels)) { all, n -> (all xor lake.colour(n).toLong()) * PRIME })}")
                }
                "blocks" -> told(lake!!.blocks(about[0].toLong(), 1 shl 20) { bytes = it }, bytes)
                "tip" -> told(lake!!.tip(about[0].toLong(), 1 shl 20) { bytes = it }, bytes)
                "address" -> told(lake!!.address(about[0].toDouble(), about[1].toDouble(), 1 shl 20) { bytes = it }, bytes)
            }
        }
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val folder = File(args[0]).apply { mkdirs() }
        File(folder, "play.txt").writeText(Folder(folder).also(::write).lines.joinToString("\n"))
        File(folder, "jvm.txt").printWriter().use { out -> play(folder) { out.print(it.trimEnd() + "\n") } }
    }
}
