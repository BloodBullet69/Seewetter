package app.seewetter.scene

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.util.zip.CRC32
import java.util.zip.Deflater

/** Frames of equal size side by side in one PNG with six colours: the four of the palette, clear and white. */
class PngAtlas private constructor(val png: ByteArray, val width: Int, val height: Int, val columns: Int, val frameWidth: Int, val frameHeight: Int) {
    companion object {
        private const val WIDEST = 2048

        fun of(frames: List<Levels>, palette: Palette): PngAtlas {
            val w = frames.first().view.width
            val h = frames.first().view.height
            val columns = minOf(frames.size, maxOf(1, WIDEST / w))
            val rows = (frames.size + columns - 1) / columns
            val width = columns * w
            val height = rows * h
            // Four bits per pixel, one filter byte per line.
            val stride = (width + 1) / 2 + 1
            val raw = ByteArray(stride * height) { if (it % stride == 0) 0 else 0x44 }
            for ((n, frame) in frames.withIndex()) {
                val x0 = n % columns * w
                val y0 = n / columns * h
                for (y in 0 until h) for (x in 0 until w) {
                    val at = (y0 + y) * stride + 1 + (x0 + x) / 2
                    val level = frame.data[y * w + x].toInt()
                    raw[at] = (if ((x0 + x) % 2 == 0) raw[at].toInt() and 0x0F or (level shl 4) else raw[at].toInt() and 0xF0 or level).toByte()
                }
            }
            return PngAtlas(encode(raw, width, height, palette), width, height, columns, w, h)
        }

        private fun encode(raw: ByteArray, width: Int, height: Int, palette: Palette): ByteArray {
            val out = ByteArrayOutputStream(raw.size / 4)
            out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
            fun chunk(type: String, content: ByteArray) {
                val name = type.toByteArray(Charsets.US_ASCII)
                DataOutputStream(out).run {
                    writeInt(content.size); write(name); write(content)
                    writeInt(CRC32().apply { update(name); update(content) }.value.toInt())
                }
            }
            val header = ByteArrayOutputStream()
            DataOutputStream(header).run { writeInt(width); writeInt(height); write(byteArrayOf(4, 3, 0, 0, 0)) }
            chunk("IHDR", header.toByteArray())
            chunk("PLTE", ByteArray(18) { i -> if (i / 3 == Levels.CLEAR.toInt()) 0 else (palette[i / 3] shr (16 - i % 3 * 8)).toByte() })
            chunk("tRNS", byteArrayOf(-1, -1, -1, -1, 0, -1))
            val packed = ByteArrayOutputStream(raw.size / 4)
            val deflater = Deflater(6).apply { setInput(raw); finish() }
            val buffer = ByteArray(32_768)
            while (!deflater.finished()) packed.write(buffer, 0, deflater.deflate(buffer))
            deflater.end()
            chunk("IDAT", packed.toByteArray())
            chunk("IEND", ByteArray(0))
            return out.toByteArray()
        }
    }
}
