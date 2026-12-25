package app.seewetter.desktop

/**
 * How far the clock of a place is ahead of UTC. [pairs] are moments in milliseconds and seconds ahead from then on; the
 * first pair holds for everything before it as well.
 */
internal class Offsets(private val pairs: LongArray) {
    init {
        require(pairs.isNotEmpty() && pairs.size % 2 == 0)
        for (i in pairs.indices step 2) require(pairs[i + 1] in -LARGEST..LARGEST && (i == 0 || pairs[i] > pairs[i - 2]))
    }

    /** In seconds, at a moment in seconds since 1970. */
    fun at(second: Long): Int {
        var i = pairs.size - 2
        while (i > 0 && pairs[i].floorDiv(1000L) > second) i -= 2
        return pairs[i + 1].toInt()
    }

    companion object {
        private const val LARGEST = 18 * 3600L
        val UTC = Offsets(longArrayOf(0, 0))
    }
}
