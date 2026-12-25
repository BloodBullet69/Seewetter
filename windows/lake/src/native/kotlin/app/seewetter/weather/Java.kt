package app.seewetter.weather

import java.util.Locale

/** As in the scene. */
internal typealias Math = app.seewetter.scene.Math

internal fun String.Companion.format(locale: Locale, format: String, vararg args: Any?): String = java.lang.Format.format(format, args)

/** java.util.SortedMap is only read in order. */
internal fun <K : Comparable<K>, V> Map<K, V>.toSortedMap(): Map<K, V> = entries.sortedBy { it.key }.associate { it.key to it.value }
