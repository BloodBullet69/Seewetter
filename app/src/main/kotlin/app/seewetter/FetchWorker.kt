package app.seewetter

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import app.seewetter.weather.Place
import java.time.Duration
import java.time.Instant

/** Fetches the weather every now and then, whenever the system finds it convenient. Besides, only [LakeWidget] draws anew every quarter of an hour. */
class FetchWorker(context: Context, parameters: WorkerParameters) : Worker(context, parameters) {
    override fun doWork(): Result {
        val complete = Downloads.refresh(applicationContext)
        // Time passes even without news from outside.
        LakeWidget.redraw(applicationContext, LakeWidget.ids(applicationContext)).get()
        return if (complete) Result.success() else Result.retry()
    }

    companion object {
        private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        /** Sees to it that the weather is fetched regularly; [anew] after another rhythm has been chosen. */
        fun schedule(context: Context, anew: Boolean = false) {
            val regular = PeriodicWorkRequest.Builder(FetchWorker::class.java, Duration.ofMinutes(Store(context).rhythm.minutes)).setConstraints(online).setBackoffCriteria(BackoffPolicy.LINEAR, Duration.ofMinutes(10)).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("hourly", if (anew) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP, regular)
        }

        /** Once, as soon as there is a network. */
        fun now(context: Context) {
            val once = OneTimeWorkRequest.Builder(FetchWorker::class.java).setConstraints(online).build()
            WorkManager.getInstance(context).enqueueUniqueWork("now", ExistingWorkPolicy.REPLACE, once)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelAllWork()
        }
    }
}

object Downloads {
    /** One request per place, however many widgets show it. A place that fails does not hold up the others. */
    fun refresh(context: Context): Boolean {
        val store = Store(context)
        var complete = true
        fun attempt(work: () -> Unit) = try {
            work()
        } catch (e: Exception) {
            Log.w(LakeWidget.TAG, "no weather: ${e.javaClass.simpleName} ${e.message}")
            complete = false
        }
        for (id in LakeWidget.ids(context)) {
            // Without the permission for the background the position would only time out here.
            if (store.settings(id).follow && Locator.allowedInBackground(context)) attempt { follow(context, store, id) }
        }
        for (place in places(context, store)) if (store.fetched(place)?.isAfter(Instant.now().minusSeconds(600)) != true) attempt { fetch(store, place) }
        store.tidy(places(context, store))
        return complete
    }

    private fun places(context: Context, store: Store) = LakeWidget.ids(context).mapNotNull { store.settings(it).place }.distinctBy { "%.2f %.2f".format(it.latitude, it.longitude) }

    /**
     * Moves a widget to where the phone is. The old place stays until there is weather for the new one. Whoever looks on
     * is told when the phone has been [found], and when the widget has [moved]: its name may follow a little later.
     */
    fun follow(context: Context, store: Store, id: Int, found: () -> Unit = {}, moved: () -> Unit = {}): Boolean {
        val here = Locator.position(context) ?: return false
        found()
        val name = Locator.town(context, here)
        val before = store.settings(id).place
        val far = before != null && FloatArray(1).also { android.location.Location.distanceBetween(before.latitude, before.longitude, here.latitude, here.longitude, it) }[0] > 3000f
        // Without an answer about the name the old one still fits nearby.
        fun place(town: String?) = Place(town ?: before?.name?.takeIf { !far } ?: say(R.string.my_location), "", here.latitude, here.longitude)
        fetch(store, place(null))
        val town = name.within(2)
        store.moveTo(id, place(town))
        moved()
        if (town == null) name.within(8)?.let { store.moveTo(id, place(it)) }
        return true
    }

    /** Two weeks for the weather page, only while it is open. */
    fun outlook(store: Store, place: Place): app.seewetter.weather.Forecast {
        // Another one may be chosen before the answer is there.
        val source = store.source
        val answer = Web.get(app.seewetter.weather.OpenMeteo.outlookUrl(place.latitude, place.longitude, source))
        return app.seewetter.weather.OpenMeteo.parse(answer, Instant.now()).also { store.saveOutlook(place, source, answer) }
    }

    fun fetch(store: Store, place: Place) {
        val source = store.source
        val answer = Web.get(app.seewetter.weather.OpenMeteo.forecastUrl(place.latitude, place.longitude, source))
        // Only a readable answer may replace the last good one.
        app.seewetter.weather.OpenMeteo.parse(answer, Instant.now())
        store.saveForecast(place, source, answer)
    }
}
