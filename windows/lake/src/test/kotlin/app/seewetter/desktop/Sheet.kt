package app.seewetter.desktop

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Reads the bytes of lake_blocks as the player does. */
class Sheet(val what: Int, val width: Int, val height: Int, val tileWidth: Int, val tileHeight: Int, val tile: ByteArray, val lines: List<Line>) {
    class Line(val text: String, val x: Float, val baseline: Float, val size: Float, val level: Int, val align: Int)

    companion object {
        fun read(bytes: ByteArray): List<Sheet> {
            val data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            fun padded(size: Int) = ByteArray(size).also { data.get(it); data.position((data.position() + 3) / 4 * 4) }
            return List(data.getInt()) {
                val head = List(5) { data.getInt() }
                val tile = padded(head[3] * head[4])
                Sheet(head[0], head[1], head[2], head[3], head[4], tile, List(data.getInt()) {
                    val (x, baseline, size) = List(3) { data.getFloat() }
                    val (level, align, length) = List(3) { data.getInt() }
                    Line(padded(length).decodeToString(), x, baseline, size, level, align)
                })
            }.also { check(!data.hasRemaining()) }
        }
    }
}

/** What the desktop says at this moment, or null if there is nothing new. */
internal fun Desktop.told(now: Long): List<Sheet>? {
    var bytes: ByteArray? = null
    val size = blocks(now, 1 shl 20) { bytes = it }
    check(size == (bytes?.size ?: 0))
    return bytes?.let(Sheet::read)
}

internal fun Desktop.line(now: Long): String? {
    var line: String? = null
    tip(now, 1000) { line = it.decodeToString() }
    return line
}
