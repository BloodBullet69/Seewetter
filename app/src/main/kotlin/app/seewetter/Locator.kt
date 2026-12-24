package app.seewetter

import android.Manifest
import android.app.Activity
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.CancellationSignal
import android.os.SystemClock
import androidx.activity.result.ActivityResultLauncher
import java.time.Duration
import java.util.Locale
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** The rough position of the phone, only for widgets that are to follow it. */
object Locator {
    fun allowed(context: Context) = context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun allowedInBackground(context: Context) = context.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED

    private var asked = 0L

    /** Asks for the rough position, or for it [always]; what comes of it is told to the launcher. */
    fun ask(launcher: ActivityResultLauncher<String>, always: Boolean = false) {
        asked = SystemClock.elapsedRealtime()
        launcher.launch(if (always) Manifest.permission.ACCESS_BACKGROUND_LOCATION else Manifest.permission.ACCESS_COARSE_LOCATION)
    }

    /** Answered faster than anybody can tap: the question was never shown. */
    val unasked: Boolean get() = SystemClock.elapsedRealtime() - asked < FASTEST_TAP

    /**
     * Right after a refusal: whether the system will not ask again. It gives no reason both then and when its question
     * was only closed.
     */
    fun refusedForGood(activity: Activity): Boolean {
        val record = activity.getSharedPreferences("permissions", Context.MODE_PRIVATE)
        if (activity.shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_COARSE_LOCATION)) return false.also { record.edit().putBoolean("refused", true).apply() }
        return record.getBoolean("refused", false) || unasked
    }

    /** In milliseconds, with the time the system takes to open its question. */
    private const val FASTEST_TAP = 900L

    /** Weather is the same a few streets further on, so a position this young is as good as a new one. */
    private val FRESH = Duration.ofMinutes(5)

    /** Somebody else has just asked for the position: then it is not worth waiting long for a better one. */
    private val RECENT = Duration.ofHours(1)

    /** Blocks for up to 20 seconds. Null when the position is not allowed or not known; then the last place stays. */
    @SuppressLint("MissingPermission")
    fun position(context: Context): Location? {
        if (!allowed(context)) return null
        val manager = context.getSystemService(LocationManager::class.java)
        val providers = listOf(LocationManager.FUSED_PROVIDER, LocationManager.NETWORK_PROVIDER).filter { manager.hasProvider(it) && manager.isProviderEnabled(it) }.ifEmpty { return null }
        val last = providers.mapNotNull { runCatching { manager.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.elapsedRealtimeNanos }
        val age = last?.let { Duration.ofNanos(SystemClock.elapsedRealtimeNanos() - it.elapsedRealtimeNanos) }
        if (age != null && age < FRESH) return last
        // Whichever answers first; nobody knows only when all of them say so.
        val answer = CompletableFuture<Location?>()
        val open = AtomicInteger(providers.size)
        val cancel = CancellationSignal()
        for (provider in providers) runCatching { manager.getCurrentLocation(provider, cancel, { it.run() }) { if (open.decrementAndGet() == 0 || it != null) answer.complete(it) } }.onFailure { if (open.decrementAndGet() == 0) answer.complete(null) }
        val found = answer.within(if (age != null && age < RECENT) 6 else 20)
        cancel.cancel()
        return found ?: last
    }

    /** The name of the town there, as soon as it is known; null when nobody knows. */
    fun town(context: Context, location: Location): CompletableFuture<String?> {
        val answer = CompletableFuture<String?>()
        if (!Geocoder.isPresent()) return answer.apply { complete(null) }
        Geocoder(context, Locale.getDefault()).getFromLocation(location.latitude, location.longitude, 1, object : Geocoder.GeocodeListener {
            override fun onGeocode(addresses: MutableList<android.location.Address>) {
                answer.complete(addresses.firstOrNull()?.let { it.locality ?: it.subAdminArea ?: it.adminArea })
            }

            override fun onError(message: String?) {
                answer.complete(null)
            }
        })
        return answer
    }
}

/** What has been answered within so many [seconds], or null. */
fun <T> CompletableFuture<T?>.within(seconds: Long): T? = runCatching { get(seconds, TimeUnit.SECONDS) }.getOrNull()
