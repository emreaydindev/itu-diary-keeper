@file:OptIn(ExperimentalForeignApi::class)

package com.emreaydindev.itudiary

import com.emreaydindev.itudiary.data.AppGraph
import com.emreaydindev.itudiary.data.LocationAccess
import com.emreaydindev.itudiary.data.Position
import com.emreaydindev.itudiary.data.buildingsToWatch
import com.emreaydindev.itudiary.data.inIstanbul
import com.emreaydindev.itudiary.data.model.AppState
import com.emreaydindev.itudiary.data.questionsAt
import com.emreaydindev.itudiary.data.radius
import kotlin.time.Clock
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import platform.CoreLocation.CLCircularRegion
import platform.CoreLocation.CLLocation
import platform.CoreLocation.CLLocationCoordinate2DMake
import platform.CoreLocation.CLLocationManager
import platform.CoreLocation.CLLocationManagerDelegateProtocol
import platform.CoreLocation.CLRegion
import platform.CoreLocation.CLRegionState
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedAlways
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedWhenInUse
import platform.CoreLocation.kCLAuthorizationStatusNotDetermined
import platform.CoreLocation.kCLLocationAccuracyNearestTenMeters
import platform.Foundation.NSError
import platform.Foundation.NSURL
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationOpenSettingsURLString
import platform.darwin.NSObject

/** iOS allows an app 20 watched regions. */
private const val MAX_REGIONS = 20

/**
 * iOS doesn't run jobs at a chosen minute. Instead it reports, even to a closed app, when the phone
 * arrives at or leaves a watched building. On arrival, a question is set for the middle of each class
 * there today; on leaving, those not asked yet are taken back.
 */
class IosLocation(private val graph: () -> AppGraph) : LocationAccess {
    private val manager = CLLocationManager()
    private val delegate = Delegate()
    private val scope = CoroutineScope(Dispatchers.Main)
    private var permissionAnswer: CompletableDeferred<Unit>? = null
    private var positionAnswer: CompletableDeferred<Position?>? = null

    private val reminders get() = graph().platform.reminders as IosReminders

    fun listen() {
        manager.delegate = delegate
    }

    override fun hasBackgroundPermission(): Boolean = manager.authorizationStatus == kCLAuthorizationStatusAuthorizedAlways

    override suspend fun requestBackgroundPermission(): Boolean = withContext(Dispatchers.Main) {
        when (manager.authorizationStatus) {
            kCLAuthorizationStatusNotDetermined -> {
                val answer = CompletableDeferred<Unit>().also { permissionAnswer = it }
                manager.requestAlwaysAuthorization()
                answer.await()
            }
            kCLAuthorizationStatusAuthorizedWhenInUse -> {
                // iOS offers this upgrade once and reports nothing if it stays silent, hence the time limit.
                val answer = CompletableDeferred<Unit>().also { permissionAnswer = it }
                manager.requestAlwaysAuthorization()
                withTimeoutOrNull(20_000) { answer.await() }
            }
        }
        permissionAnswer = null
        hasBackgroundPermission()
    }

    override suspend fun current(): Position? = withContext(Dispatchers.Main) {
        if (manager.authorizationStatus == kCLAuthorizationStatusNotDetermined) {
            val answer = CompletableDeferred<Unit>().also { permissionAnswer = it }
            manager.requestWhenInUseAuthorization()
            answer.await()
        }
        positionAnswer?.complete(null)
        val answer = CompletableDeferred<Position?>().also { positionAnswer = it }
        manager.desiredAccuracy = kCLLocationAccuracyNearestTenMeters
        manager.requestLocation()
        withTimeoutOrNull(30_000) { answer.await() }
    }

    override suspend fun updateCheckIns(state: AppState) = withContext(Dispatchers.Main) {
        val wanted = if (hasBackgroundPermission()) buildingsToWatch(state).take(MAX_REGIONS) else emptyList()
        manager.monitoredRegions.filterIsInstance<CLRegion>().forEach(manager::stopMonitoringForRegion)
        if (wanted.isEmpty()) reminders.withdrawQuestions()
        for (building in wanted) {
            val region = CLCircularRegion(
                center = CLLocationCoordinate2DMake(building.latitude, building.longitude),
                radius = building.radius(),
                identifier = building.code,
            )
            manager.startMonitoringForRegion(region)
        }
    }

    override fun openAppSettings() {
        NSURL.URLWithString(UIApplicationOpenSettingsURLString)?.let {
            UIApplication.sharedApplication.openURL(it, emptyMap<Any?, Any>(), null)
        }
    }

    private inner class Delegate : NSObject(), CLLocationManagerDelegateProtocol {
        /** Called for every arrival and departure, and in answer to requestStateForRegion. */
        override fun locationManager(manager: CLLocationManager, didDetermineState: CLRegionState, forRegion: CLRegion) {
            val building = forRegion.identifier
            val inside = didDetermineState == CLRegionState.CLRegionStateInside
            scope.launch {
                reminders.withdrawQuestions(building)
                if (!inside) return@launch
                val state = graph().repository.load()
                for ((lecture, at) in questionsAt(building, state, Clock.System.now().inIstanbul())) reminders.ask(building, lecture, at)
            }
        }

        /** Already there? iOS reports only changes, so ask once it is watching. */
        override fun locationManager(manager: CLLocationManager, didStartMonitoringForRegion: CLRegion) =
            manager.requestStateForRegion(didStartMonitoringForRegion)

        override fun locationManager(manager: CLLocationManager, didUpdateLocations: List<*>) {
            val location = didUpdateLocations.lastOrNull() as? CLLocation ?: return
            positionAnswer?.complete(location.coordinate.useContents { Position(latitude, longitude, location.horizontalAccuracy) })
        }

        override fun locationManager(manager: CLLocationManager, didFailWithError: NSError) {
            positionAnswer?.complete(null)
        }

        override fun locationManagerDidChangeAuthorization(manager: CLLocationManager) {
            // Also called once at start, before the user has answered.
            if (manager.authorizationStatus != kCLAuthorizationStatusNotDetermined) permissionAnswer?.complete(Unit)
        }
    }
}
