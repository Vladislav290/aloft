package io.github.aloft.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.location.LocationRequest
import android.os.CancellationSignal
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * One coarse fix when the app is opened, never continuous tracking. The network/fused provider at
 * balanced power answers from Wi-Fi and cell towers, so GPS normally stays off. Background refreshes
 * reuse the last saved fix, so the app never needs background location access.
 */
class Locator(private val context: Context) {
    private val lm = context.getSystemService(LocationManager::class.java)

    fun granted(): Boolean =
        context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** Whether location services are switched on for the phone as a whole. */
    fun enabled(): Boolean = lm?.isLocationEnabled == true

    suspend fun fix(): Location? {
        if (!granted() || lm == null) return null
        val provider = when {
            lm.hasProvider(LocationManager.FUSED_PROVIDER) && lm.isProviderEnabled(LocationManager.FUSED_PROVIDER) ->
                LocationManager.FUSED_PROVIDER
            lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
            else -> null
        }
        val recent = lastKnown()?.takeIf { System.currentTimeMillis() - it.time < 10 * 60_000 }
        if (recent != null || provider == null) return recent ?: lastKnown()

        val fresh = withTimeoutOrNull(8_000) {
            suspendCancellableCoroutine { cont ->
                val signal = CancellationSignal()
                cont.invokeOnCancellation { signal.cancel() }
                val request = LocationRequest.Builder(0)
                    .setQuality(LocationRequest.QUALITY_BALANCED_POWER_ACCURACY)
                    .setDurationMillis(8_000)
                    .build()
                try {
                    lm.getCurrentLocation(provider, request, signal, context.mainExecutor) { cont.resume(it) }
                } catch (e: SecurityException) {
                    cont.resume(null)
                }
            }
        }
        return fresh ?: lastKnown()
    }

    private fun lastKnown(): Location? = try {
        listOf(LocationManager.FUSED_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            .filter { lm?.hasProvider(it) == true }
            .mapNotNull { lm?.getLastKnownLocation(it) }
            .maxByOrNull { it.time }
    } catch (e: SecurityException) {
        null
    }
}
