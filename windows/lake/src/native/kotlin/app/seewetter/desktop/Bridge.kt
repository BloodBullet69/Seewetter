@file:OptIn(ExperimentalForeignApi::class, ExperimentalNativeApi::class, NativeRuntimeApi::class)

package app.seewetter.desktop

import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.CName
import kotlin.native.runtime.GC
import kotlin.native.runtime.NativeRuntimeApi
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.LongVar
import kotlinx.cinterop.Pinned
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.get
import kotlinx.cinterop.pin
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.set
import kotlinx.cinterop.usePinned
import platform.posix.memcpy

/* The functions of lake.h. */

/**
 * There is one desktop, and before it is opened nearly all functions fail. An object, because variables of a file would
 * put its path on the PC it was built on into the DLL.
 */
private object Here {
    var desktop: Desktop? = null

    /** The picture is the same array until the settings change: it is held in place, and the player reads it where it lies. */
    var held: Pinned<ByteArray>? = null
}

private inline fun safely(body: (Desktop) -> Int): Int = try { Here.desktop?.let(body) ?: Desktop.FAILED } catch (e: Throwable) { Desktop.FAILED }

private fun text(from: CPointer<ByteVar>?, length: Int) = if (from == null || length <= 0) "" else from.readBytes(length).decodeToString()

private fun into(out: CPointer<ByteVar>?): (ByteArray) -> Unit = { bytes -> bytes.usePinned { memcpy(out, it.addressOf(0), bytes.size.convert()) } }

private fun room(out: CPointer<ByteVar>?, room: Int) = if (out == null) 0 else room

@CName("lake_open")
fun open(width: Int, height: Int): Int = try {
    close()
    Here.desktop = Desktop(width, height)
    0
} catch (e: Throwable) { Desktop.FAILED }

@CName("lake_close")
fun close() {
    Here.held?.unpin()
    Here.held = null
    Here.desktop = null
    // Otherwise the memory of this lake would still be taken when the next one is opened. Whether there was one is not
    // asked here: whatever has been looked at in this function stays until its end.
    GC.collect()
}

@CName("lake_settings")
fun settings(from: CPointer<ByteVar>?, length: Int): Int {
    val done = safely { it.settings(text(from, length)) }
    // With or without the strip is another lake, and the one before is let go at once.
    levels()
    GC.collect()
    return done
}

@CName("lake_forecast")
fun forecast(json: CPointer<ByteVar>?, length: Int, fetched: Long, offsets: CPointer<LongVar>?, pairs: Int): Int =
    safely { it.forecast(text(json, length), fetched, LongArray(if (offsets == null) 0 else pairs * 2) { i -> offsets!![i] }) }

@CName("lake_calm")
fun calm(areas: CPointer<IntVar>?, count: Int) {
    safely { it.calm(IntArray(if (areas == null) 0 else count * 4) { i -> areas!![i] }); 0 }
}

@CName("lake_draw")
fun draw(now: Long, steady: Long): Int = safely { it.draw(now, steady) }

@CName("lake_levels")
fun levels(): CPointer<ByteVar>? {
    val now = Here.desktop?.levels
    if (now !== Here.held?.get()) {
        Here.held?.unpin()
        Here.held = now?.pin()
    }
    return Here.held?.addressOf(0)
}

@CName("lake_colours")
fun colours(four: CPointer<IntVar>?) {
    if (four != null) Here.desktop?.let { for (i in 0..3) four[i] = it.colour(i) }
}

@CName("lake_blocks")
fun blocks(now: Long, out: CPointer<ByteVar>?, room: Int): Int = safely { it.blocks(now, room(out, room), into(out)) }

@CName("lake_tip")
fun tip(now: Long, out: CPointer<ByteVar>?, room: Int): Int = safely { it.tip(now, room(out, room), into(out)) }

@CName("lake_address")
fun address(latitude: Double, longitude: Double, out: CPointer<ByteVar>?, room: Int): Int = safely { it.address(latitude, longitude, room(out, room), into(out)) }

@CName("lake_collect")
fun collect() = GC.collect()
