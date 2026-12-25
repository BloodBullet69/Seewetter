package java.lang

/** java.util.Formatter for %s, %d, %0Nd, %.Nf and %N\$..., with the root locale and halves rounded up on the shortest decimal digits, as the JDK does. */
object Format {
    private val PART = Regex("%(?:(\\d+)\\$)?(0?)(\\d*)(?:\\.(\\d+))?([sdf%])")

    fun format(text: String, args: Array<out Any?>): String {
        var next = 0
        return PART.replace(text) { m ->
            val (at, zero, width, decimals, kind) = m.destructured
            if (kind == "%") return@replace "%"
            val value = args[if (at.isEmpty()) next++ else at.toInt() - 1]
            val plain = if (kind == "f") fixed((value as Number).toDouble(), decimals.ifEmpty { "6" }.toInt()) else value.toString()
            if (width.isEmpty()) plain else plain.padStart(width.toInt(), if (zero.isEmpty()) ' ' else '0')
        }
    }

    private fun fixed(value: Double, decimals: Int): String {
        val text = kotlin.math.abs(value).toString()
        val mantissa = text.substringBefore('E')
        val point = mantissa.indexOf('.').let { if (it < 0) mantissa.length else it } + (text.substringAfter('E', "0").toInt())
        val digits = mantissa.replace(".", "")
        // digits as 0.d1d2d3... times ten to the point
        val wanted = point + decimals
        fun at(i: Int) = if (i in digits.indices) digits[i] - '0' else 0
        val kept = IntArray(maxOf(wanted, 0) + 1)
        for (i in 0 until wanted) kept[i + 1] = at(i)
        if (wanted >= 0 && at(wanted) >= 5) { var i = kept.lastIndex; while (true) { if (kept[i] == 9) kept[i--] = 0 else { kept[i]++; break } } }
        val all = kept.joinToString("").padStart(decimals + 1, '0').let { if (it.length > decimals + 1) it.trimStart('0').padStart(decimals + 1, '0') else it }
        val body = if (decimals == 0) all else all.dropLast(decimals) + "." + all.takeLast(decimals)
        return if (value < 0) "-$body" else body
    }
}
