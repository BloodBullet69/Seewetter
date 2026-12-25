package kotlinx.serialization.json

/**
 * Stand-in for the few functions of kotlinx.serialization that read the weather. The library itself would add 0.8 MB to
 * lake.dll and would have to be fetched for the build. Whatever is not proper JSON throws.
 */
object Json {
    fun parseToJsonElement(text: String): JsonElement = Reader(text).run { value(0).also { end() } }
}

sealed class JsonElement
class JsonObject(private val all: Map<String, JsonElement>) : JsonElement(), Map<String, JsonElement> by all
class JsonArray(private val all: List<JsonElement>) : JsonElement(), List<JsonElement> by all

/** A text, a number, true, false or null, as it is written. It only knows where: an answer has some two thousand numbers. */
class JsonPrimitive internal constructor(private val text: String, private val from: Int, private val until: Int, internal val quoted: Boolean) : JsonElement() {
    val content: String get() = text.substring(from, until)

    /** The same as from [String.toDoubleOrNull]: up to 15 digits and a power of ten are exact, and so their quotient is rounded only once. */
    internal fun number(): Double? {
        val first = if (text[from] == '-') from + 1 else from
        if (until - first > 16) return content.toDoubleOrNull()
        var digits = 0L
        var point = -1
        for (i in first until until) when (val c = text[i]) {
            in '0'..'9' -> digits = digits * 10 + (c - '0')
            '.' -> point = i
            else -> return content.toDoubleOrNull()
        }
        if (until - first > (if (point < 0) 15 else 16) || point == until - 1 || point == first) return content.toDoubleOrNull()
        val size = if (point < 0) digits.toDouble() else digits / TENS[until - 1 - point]
        return if (first > from) -size else size
    }

    private companion object {
        val TENS = DoubleArray(17).also { tens -> tens[0] = 1.0; for (i in 1 until tens.size) tens[i] = tens[i - 1] * 10 }
    }
}

val JsonElement.jsonObject: JsonObject get() = this as? JsonObject ?: throw IllegalArgumentException("no object")
val JsonElement.jsonArray: JsonArray get() = this as? JsonArray ?: throw IllegalArgumentException("no array")
val JsonElement.jsonPrimitive: JsonPrimitive get() = this as? JsonPrimitive ?: throw IllegalArgumentException("no value")
val JsonPrimitive.contentOrNull: String? get() = content.takeIf { quoted || it != "null" }
val JsonPrimitive.doubleOrNull: Double? get() = number()
val JsonPrimitive.double: Double get() = content.toDouble()
val JsonPrimitive.long: Long get() = content.toLong()

private class Reader(private val text: String) {
    private var at = 0

    private fun fail(): Nothing = throw IllegalArgumentException("broken at $at")
    private fun next(): Char = if (at < text.length) text[at++] else fail()
    private fun blank() { while (at < text.length && text[at] in " \t\r\n") at++ }
    private fun take(c: Char): Boolean = (at < text.length && text[at] == c).also { if (it) at++ }

    fun end() {
        blank()
        if (at < text.length) fail()
    }

    /** [depth] keeps nonsense from using up the stack. */
    fun value(depth: Int): JsonElement {
        if (depth > 50) fail()
        blank()
        return when {
            take('{') -> JsonObject(LinkedHashMap<String, JsonElement>().also { all ->
                list('}') { blank(); if (!take('"')) fail(); val key = string(); blank(); if (!take(':')) fail(); all[key] = value(depth + 1) }
            })
            take('[') -> JsonArray(ArrayList<JsonElement>().also { all -> list(']') { all += value(depth + 1) } })
            take('"') -> string().let { JsonPrimitive(it, 0, it.length, true) }
            else -> at.let { from -> bare(); JsonPrimitive(text, from, at, false) }
        }
    }

    private inline fun list(end: Char, one: () -> Unit) {
        blank()
        if (take(end)) return
        do { one(); blank() } while (take(','))
        if (!take(end)) fail()
    }

    private fun bare() {
        for (word in WORDS) if (text.startsWith(word, at)) { at += word.length; return }
        take('-')
        digits()
        if (take('.')) digits()
        if (take('e') || take('E')) { take('-') || take('+'); digits() }
    }

    private fun digits() {
        val from = at
        while (at < text.length && text[at] in '0'..'9') at++
        if (at == from) fail()
    }

    private fun string(): String {
        val from = at
        while (true) when (next()) { '"' -> return text.substring(from, at - 1); '\\' -> break; in '\u0000'..'\u001f' -> fail(); else -> {} }
        // Only a few texts have signs that are written in another way.
        val all = StringBuilder(text.substring(from, --at))
        while (true) when (val c = next()) {
            '"' -> return all.toString()
            '\\' -> all.append(when (val sign = next()) {
                'n' -> '\n'; 't' -> '\t'; 'r' -> '\r'; 'b' -> '\b'; 'f' -> '\u000c'; '"', '\\', '/' -> sign
                'u' -> { at += 4; if (at > text.length) fail(); text.substring(at - 4, at).toInt(16).toChar() }
                else -> fail()
            })
            in '\u0000'..'\u001f' -> fail()
            else -> all.append(c)
        }
    }

    private companion object {
        val WORDS = listOf("null", "true", "false")
    }
}
