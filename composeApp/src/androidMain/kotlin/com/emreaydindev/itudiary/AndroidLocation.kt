package com.emreaydindev.itudiary

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.emreaydindev.itudiary.data.LocationAccess
import com.emreaydindev.itudiary.data.Position
import com.emreaydindev.itudiary.data.checkAt
import com.emreaydindev.itudiary.data.findLecture
import com.emreaydindev.itudiary.data.inIstanbul
import com.emreaydindev.itudiary.data.key
import com.emreaydindev.itudiary.data.lectureToAsk
import com.emreaydindev.itudiary.data.model.AppState
import com.emreaydindev.itudiary.data.upcomingChecks
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.time.Clock
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

private const val TAG_CHECK_IN = "check-in"

class AndroidLocation(private val context: Context) : LocationAccess {

    override suspend fun requestBackgroundPermission(): Boolean {
        val activity = MainActivity.open ?: return hasBackgroundPermission()
        if (!granted(Manifest.permission.ACCESS_FINE_LOCATION)) {
            activity.askFor(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        }
        // "All the time" has to be asked separately, after location itself is allowed.
        if (granted(Manifest.permission.ACCESS_FINE_LOCATION) && !hasBackgroundPermission() && Build.VERSION.SDK_INT >= 29) {
            activity.askFor(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        }
        return hasBackgroundPermission()
    }

    override fun hasBackgroundPermission(): Boolean = granted(Manifest.permission.ACCESS_FINE_LOCATION) &&
        (Build.VERSION.SDK_INT < 29 || granted(Manifest.permission.ACCESS_BACKGROUND_LOCATION))

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    override suspend fun current(): Position? {
        // Setting a building's position only needs location while the app is open.
        if (!granted(Manifest.permission.ACCESS_FINE_LOCATION)) {
            MainActivity.open?.askFor(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            if (!granted(Manifest.permission.ACCESS_FINE_LOCATION)) return null
        }
        val manager = context.getSystemService(LocationManager::class.java)
        // Indoors, wifi-based positions beat GPS, so GPS comes last.
        val providers = listOfNotNull(
            if (Build.VERSION.SDK_INT >= 31) LocationManager.FUSED_PROVIDER else null,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.GPS_PROVIDER,
        ).filter { it in manager.allProviders && manager.isProviderEnabled(it) }
        var best: Location? = null
        for (provider in providers) {
            val found = withTimeoutOrNull(25_000) { read(manager, provider) } ?: continue
            if (best == null || found.accuracy < best.accuracy) best = found
            if (best.accuracy <= 60) break
        }
        return best?.let { Position(it.latitude, it.longitude, it.accuracy.toDouble()) }
    }

    @SuppressLint("MissingPermission") // Checked in current().
    private suspend fun read(manager: LocationManager, provider: String): Location? = suspendCancellableCoroutine { waiting ->
        val signal = CancellationSignal()
        waiting.invokeOnCancellation { signal.cancel() }
        LocationManagerCompat.getCurrentLocation(manager, provider, signal, ContextCompat.getMainExecutor(context)) {
            if (waiting.isActive) waiting.resume(it)
        }
    }

    override suspend fun updateCheckIns(state: AppState) {
        val work = WorkManager.getInstance(context)
        if (!state.settings.locationCheckIn || !hasBackgroundPermission()) {
            work.cancelAllWorkByTag(TAG_CHECK_IN)
            return
        }
        // Checks already set are kept, as one may be running late. The worker looks at the current program
        // before asking, so a check for a class that changed since does nothing.
        for (lecture in upcomingChecks(state, Clock.System.now().inIstanbul())) {
            val request = OneTimeWorkRequestBuilder<CheckInWorker>()
                .setInitialDelay(delayUntil(lecture.checkAt), TimeUnit.MILLISECONDS)
                .setInputData(workDataOf("lecture" to lecture.key))
                .addTag(TAG_CHECK_IN)
                .build()
            work.enqueueUniqueWork("check-in-${lecture.key}", ExistingWorkPolicy.KEEP, request)
        }
    }

    override fun openAppSettings() {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

/** Runs around the middle of a class: if the phone is near the building, asks whether the user is in class. */
class CheckInWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val graph = applicationContext.graph
        val state = graph.repository.load()
        val lecture = findLecture(inputData.getString("lecture").orEmpty(), state) ?: return Result.success()
        // Android may run jobs late to save power. Once the class is over there is nothing to ask.
        if (Clock.System.now().inIstanbul() > lecture.endsAt || !graph.platform.location.hasBackgroundPermission()) return Result.success()
        val position = graph.platform.location.current()
            ?: return if (runAttemptCount < 3) Result.retry() else Result.success()
        lectureToAsk(state, Clock.System.now().inIstanbul(), position)?.let { askAboutLecture(applicationContext, it) }
        return Result.success()
    }
}
