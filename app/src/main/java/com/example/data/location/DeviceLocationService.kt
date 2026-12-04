package com.example.data.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.os.CancellationSignal
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

sealed interface DeviceLocationResult {
    data class Success(
        val latitude: Double,
        val longitude: Double,
        val accuracyMeters: Float? = null,
        val isApproximate: Boolean = false
    ) : DeviceLocationResult

    data class Imprecise(
        val accuracyMeters: Float,
        val isCoarseOnly: Boolean
    ) : DeviceLocationResult

    data object PermissionDenied : DeviceLocationResult
    data object Unavailable : DeviceLocationResult
}

interface DeviceLocationService {
    fun hasLocationPermission(): Boolean
    fun hasFineLocationPermission(): Boolean
    suspend fun getCurrentCoordinates(forceFresh: Boolean = true): DeviceLocationResult
    suspend fun reverseGeocodeAreaName(
        latitude: Double,
        longitude: Double,
        languageCode: String
    ): String?
}

/**
 * Android device location service using fresh FusedLocationProviderClient.getCurrentLocation
 * and LocationManagerCompat.getCurrentLocation with precise accuracy when permitted.
 * Never substitutes hardcoded coordinates, IP geolocation, or sample/default locations.
 */
class AndroidDeviceLocationService(
    private val appContext: Context
) : DeviceLocationService {

    override fun hasFineLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

    override fun hasLocationPermission(): Boolean =
        hasFineLocationPermission() ||
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    override suspend fun getCurrentCoordinates(forceFresh: Boolean): DeviceLocationResult {
        if (!hasLocationPermission()) {
            return DeviceLocationResult.PermissionDenied
        }
        val fineGranted = hasFineLocationPermission()

        // 1. Try fresh FusedLocationProviderClient current location (maxUpdateAgeMillis = 0 when refreshing)
        val freshFused = fetchFusedCurrentLocation(fineGranted = fineGranted, forceFresh = forceFresh)
        if (freshFused != null && isValidCoordinate(freshFused.latitude, freshFused.longitude)) {
            return evaluatePrecision(freshFused, fineGranted)
        }

        // 2. Try fresh active LocationManagerCompat fix (GPS when fineGranted, then Network)
        val freshManager = fetchActiveLocationManagerFix(fineGranted)
        if (freshManager != null && isValidCoordinate(freshManager.latitude, freshManager.longitude)) {
            return evaluatePrecision(freshManager, fineGranted)
        }

        // 3. Fallback ONLY to a very recently recorded location (<= 30s old) — never stale cached fixes
        val recentFused = fetchRecentFusedLastLocation()
        val recentManager = fetchRecentLocationManagerFix(fineGranted)
        val bestRecent = listOfNotNull(recentFused, recentManager)
            .filter { isValidCoordinate(it.latitude, it.longitude) && isLocationRecent(it) }
            .maxByOrNull { it.time }

        if (bestRecent != null) {
            return evaluatePrecision(bestRecent, fineGranted)
        }

        return DeviceLocationResult.Unavailable
    }

    private fun evaluatePrecision(location: Location, fineGranted: Boolean): DeviceLocationResult {
        val accuracy = if (location.hasAccuracy()) location.accuracy else null
        if (accuracy != null && accuracy > MAX_ACCEPTABLE_ACCURACY_METERS) {
            return DeviceLocationResult.Imprecise(
                accuracyMeters = accuracy,
                isCoarseOnly = !fineGranted
            )
        }
        if (!fineGranted && accuracy == null) {
            return DeviceLocationResult.Imprecise(
                accuracyMeters = DEFAULT_COARSE_UNKNOWN_METERS,
                isCoarseOnly = true
            )
        }
        return DeviceLocationResult.Success(
            latitude = location.latitude,
            longitude = location.longitude,
            accuracyMeters = accuracy,
            isApproximate = !fineGranted
        )
    }

    @SuppressLint("MissingPermission")
    private suspend fun fetchFusedCurrentLocation(
        fineGranted: Boolean,
        forceFresh: Boolean
    ): Location? {
        return try {
            val client = LocationServices.getFusedLocationProviderClient(appContext)
            val priority = if (fineGranted) {
                Priority.PRIORITY_HIGH_ACCURACY
            } else {
                Priority.PRIORITY_BALANCED_POWER_ACCURACY
            }
            val request = CurrentLocationRequest.Builder()
                .setPriority(priority)
                .setMaxUpdateAgeMillis(if (forceFresh) 0L else 10_000L)
                .setDurationMillis(8_000L)
                .build()

            withTimeoutOrNull(9_000L) {
                suspendCancellableCoroutine<Location?> { cont ->
                    val tokenSource = CancellationTokenSource()
                    cont.invokeOnCancellation { tokenSource.cancel() }
                    client.getCurrentLocation(request, tokenSource.token)
                        .addOnSuccessListener { loc ->
                            if (cont.isActive) cont.resume(loc)
                        }
                        .addOnFailureListener {
                            if (cont.isActive) cont.resume(null)
                        }
                }
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Location permission revoked while reading current location", e)
            null
        } catch (e: Exception) {
            Log.w(TAG, "Fused getCurrentLocation failed", e)
            null
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun fetchRecentFusedLastLocation(): Location? {
        return try {
            val client = LocationServices.getFusedLocationProviderClient(appContext)
            withTimeoutOrNull(2_500L) {
                suspendCancellableCoroutine<Location?> { cont ->
                    client.lastLocation
                        .addOnSuccessListener { loc ->
                            if (cont.isActive) cont.resume(loc)
                        }
                        .addOnFailureListener {
                            if (cont.isActive) cont.resume(null)
                        }
                }
            }?.takeIf { isLocationRecent(it) }
        } catch (_: Exception) {
            null
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun fetchActiveLocationManagerFix(fineGranted: Boolean): Location? {
        val manager = appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return null
        val providers = buildList {
            if (fineGranted && manager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                add(LocationManager.GPS_PROVIDER)
            }
            if (manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                add(LocationManager.NETWORK_PROVIDER)
            }
        }

        for (provider in providers) {
            val current = try {
                withTimeoutOrNull(5_000L) {
                    suspendCancellableCoroutine<Location?> { cont ->
                        val signal = CancellationSignal()
                        cont.invokeOnCancellation { signal.cancel() }
                        LocationManagerCompat.getCurrentLocation(
                            manager,
                            provider,
                            signal,
                            ContextCompat.getMainExecutor(appContext)
                        ) { loc ->
                            if (cont.isActive) cont.resume(loc)
                        }
                    }
                }
            } catch (_: Exception) {
                null
            }
            if (current != null && isValidCoordinate(current.latitude, current.longitude)) {
                return current
            }
        }
        return null
    }

    @SuppressLint("MissingPermission")
    private fun fetchRecentLocationManagerFix(fineGranted: Boolean): Location? {
        val manager = appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return null
        val providers = buildList {
            if (fineGranted) add(LocationManager.GPS_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
        }
        return providers.mapNotNull { provider ->
            try {
                manager.getLastKnownLocation(provider)
            } catch (_: Exception) {
                null
            }
        }.filter { isValidCoordinate(it.latitude, it.longitude) && isLocationRecent(it) }
            .maxByOrNull { it.time }
    }

    override suspend fun reverseGeocodeAreaName(
        latitude: Double,
        longitude: Double,
        languageCode: String
    ): String? = withContext(Dispatchers.IO) {
        if (!Geocoder.isPresent()) return@withContext null
        try {
            val locale = Locale.forLanguageTag(if (languageCode == "ar") "ar" else "en")
            val geocoder = Geocoder(appContext, locale)
            val addresses: List<Address> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                withTimeoutOrNull(4_000L) {
                    suspendCancellableCoroutine<List<Address>> { cont ->
                        geocoder.getFromLocation(latitude, longitude, 1) { list ->
                            if (cont.isActive) cont.resume(list)
                        }
                    }
                }.orEmpty()
            } else {
                @Suppress("DEPRECATION")
                geocoder.getFromLocation(latitude, longitude, 1).orEmpty()
            }
            val addr = addresses.firstOrNull() ?: return@withContext null
            listOfNotNull(
                addr.subLocality?.takeIf { it.isNotBlank() },
                addr.locality?.takeIf { it.isNotBlank() },
                addr.subAdminArea?.takeIf { it.isNotBlank() },
                addr.adminArea?.takeIf { it.isNotBlank() },
                addr.countryName?.takeIf { it.isNotBlank() }
            ).distinct().take(2).joinToString(", ").takeIf { it.isNotBlank() }
        } catch (e: Exception) {
            Log.d(TAG, "Android Geocoder reverse lookup skipped", e)
            null
        }
    }

    companion object {
        private const val TAG = "DeviceLocationSvc"
        const val MAX_ACCEPTABLE_ACCURACY_METERS = 2000f
        private const val DEFAULT_COARSE_UNKNOWN_METERS = 3000f
        private const val MAX_RECENT_FALLBACK_AGE_MS = 30_000L

        fun isValidCoordinate(lat: Double, lng: Double): Boolean {
            return lat.isFinite() && lng.isFinite() &&
                lat in -90.0..90.0 && lng in -180.0..180.0 &&
                !(lat == 0.0 && lng == 0.0)
        }

        fun isLocationRecent(location: Location): Boolean {
            val elapsedNs = location.elapsedRealtimeNanos
            if (elapsedNs > 0L) {
                val ageMs = (SystemClock.elapsedRealtimeNanos() - elapsedNs) / 1_000_000L
                if (ageMs in 0L..MAX_RECENT_FALLBACK_AGE_MS) return true
            }
            val wallAgeMs = System.currentTimeMillis() - location.time
            return location.time > 0L && wallAgeMs in 0L..MAX_RECENT_FALLBACK_AGE_MS
        }
    }
}
