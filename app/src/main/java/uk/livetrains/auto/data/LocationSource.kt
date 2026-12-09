package uk.livetrains.auto.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Looper
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import uk.livetrains.auto.domain.LatLon

/** Device location via the Fused Location Provider. */
class LocationSource(context: Context) {
    private val appContext = context.applicationContext
    private val client = LocationServices.getFusedLocationProviderClient(appContext)

    fun hasPermission(): Boolean = listOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION,
    ).any { appContext.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    /**
     * Last known location (if any) then updates. Updates stop when collection stops,
     * so collect it only while the screen is visible. Completes immediately if the
     * permission is missing or revoked.
     */
    @SuppressLint("MissingPermission") // checked by hasPermission(); SecurityException handled below
    fun updates(intervalMillis: Long = 30_000, minDistanceMetres: Float = 100f): Flow<LatLon> = callbackFlow {
        if (!hasPermission()) {
            close()
            return@callbackFlow
        }
        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                result.lastLocation?.let { trySend(LatLon(it.latitude, it.longitude)) }
            }
        }
        try {
            client.lastLocation.addOnSuccessListener { loc -> loc?.let { trySend(LatLon(it.latitude, it.longitude)) } }
            val request = LocationRequest.Builder(Priority.PRIORITY_BALANCED_POWER_ACCURACY, intervalMillis)
                .setMinUpdateDistanceMeters(minDistanceMetres)
                .build()
            client.requestLocationUpdates(request, callback, Looper.getMainLooper())
        } catch (e: SecurityException) {
            close()
        }
        awaitClose { client.removeLocationUpdates(callback) }
    }
}
