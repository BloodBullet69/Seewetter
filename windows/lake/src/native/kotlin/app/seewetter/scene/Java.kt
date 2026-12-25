@file:Suppress("unused", "NOTHING_TO_INLINE")
package app.seewetter.scene

import java.util.Locale
import kotlin.math.pow

/** What Kotlin finds without an import on the JVM: java.lang.Math, @JvmInline, @Volatile, String.format. */
internal object Math {
    const val PI = kotlin.math.PI
    fun floorMod(a: Int, b: Int): Int = a.mod(b)
    fun floorMod(a: Long, b: Long): Long = a.mod(b)
    fun floorDiv(a: Int, b: Int): Int = a.floorDiv(b)
    fun floorDiv(a: Long, b: Long): Long = a.floorDiv(b)
    inline fun min(a: Int, b: Int): Int = kotlin.math.min(a, b)
    inline fun max(a: Int, b: Int): Int = kotlin.math.max(a, b)

    /** Plain comparisons, which LLVM can do for eight pixels at once; the lake knows neither NaN nor -0 here. */
    inline fun min(a: Float, b: Float): Float = if (a < b) a else b
    inline fun max(a: Float, b: Float): Float = if (a > b) a else b

    fun pow(a: Double, b: Double): Double = a.pow(b)

    /** java.lang.Math.round(float): the nearest whole number, halves go up. */
    fun round(x: Float): Int {
        val up = x + 0.5
        val i = up.toInt()
        return if (i > up && i != Int.MIN_VALUE) i - 1 else i
    }
}

internal typealias Volatile = kotlin.concurrent.Volatile

internal fun String.format(locale: Locale, vararg args: Any?): String = java.lang.Format.format(this, args)
internal fun String.Companion.format(locale: Locale, format: String, vararg args: Any?): String = java.lang.Format.format(format, args)

@Target(AnnotationTarget.CLASS) internal annotation class JvmInline

/** java.util.TreeMap for the few entries of the bars: a new key is sorted in. */
private class Sorted<K : Comparable<K>, V>(private val all: LinkedHashMap<K, V>) : MutableMap<K, V> by all {
    override fun put(key: K, value: V): V? {
        if (key in all || all.keys.all { it < key }) return all.put(key, value)
        val later = all.entries.filter { it.key > key }.map { it.key to it.value }
        later.forEach { all.remove(it.first) }
        all[key] = value
        all.putAll(later)
        return null
    }

    override fun putAll(from: Map<out K, V>) = from.forEach { (key, value) -> put(key, value) }
}

internal fun <K : Comparable<K>, V> sortedMapOf(): MutableMap<K, V> = Sorted(LinkedHashMap())
