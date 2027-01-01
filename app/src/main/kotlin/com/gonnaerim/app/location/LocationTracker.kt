package com.gonnaerim.app.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Looper
import androidx.core.content.ContextCompat
import com.gonnaerim.app.domain.GeoPoint
import com.gonnaerim.app.domain.LocationFix
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

val LOCATION_PERMISSIONS = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)

fun Context.hasLocationPermission(): Boolean =
    ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

fun Context.hasPreciseLocation(): Boolean =
    ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

fun Location.toFix(): LocationFix = LocationFix(
    point = GeoPoint(latitude, longitude),
    accuracyM = if (hasAccuracy()) accuracy else 999f,
    timeMs = time,
    speedMps = if (hasSpeed()) speed else null,
)

/**
 * 위치 수신. Google Play 서비스가 있으면 Fused Location, 없으면 플랫폼 LocationManager를 쓴다.
 * 간격은 목적지와의 거리에 따라 서비스가 조정한다(멀면 드물게).
 */
class LocationTracker(private val context: Context, private val onFix: (LocationFix) -> Unit) {
    private val gmsAvailable = GoogleApiAvailability.getInstance()
        .isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS
    private val fused by lazy { LocationServices.getFusedLocationProviderClient(context) }
    private val lm by lazy { context.getSystemService(LocationManager::class.java) }
    private var currentIntervalMs = 0L
    private var lowPower = false

    private val fusedCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            result.locations.forEach { onFix(it.toFix()) }
        }
    }
    private val platformListener = LocationListener { onFix(it.toFix()) }

    /** 같은 간격이어도 요청을 새로 건다(포그라운드 복귀 후 위치 접근 회복용). */
    fun restart() {
        val interval = currentIntervalMs.takeIf { it > 0 } ?: return
        stop(); start(interval, lowPower)
    }

    // 권한은 첫 줄 hasLocationPermission()에서 확인한다(lint는 헬퍼 함수 안의 확인을 못 본다).
    @SuppressLint("MissingPermission")
    /** @param saving 출발을 기다리는 동안: GPS 대신 와이파이·기지국 위주로 받는다 */
    fun start(intervalMs: Long, saving: Boolean = false) {
        if (!context.hasLocationPermission() || (intervalMs == currentIntervalMs && saving == lowPower)) return
        stop()
        currentIntervalMs = intervalMs
        lowPower = saving
        if (gmsAvailable) {
            val req = LocationRequest.Builder(if (saving) Priority.PRIORITY_BALANCED_POWER_ACCURACY else Priority.PRIORITY_HIGH_ACCURACY, intervalMs)
                .setMinUpdateIntervalMillis(intervalMs / 2)
                .setWaitForAccurateLocation(false)
                .build()
            fused.requestLocationUpdates(req, fusedCallback, Looper.getMainLooper())
        } else {
            val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
                .filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
            providers.forEach { lm.requestLocationUpdates(it, intervalMs, 0f, platformListener, Looper.getMainLooper()) }
        }
    }

    fun stop() {
        if (currentIntervalMs == 0L) return
        currentIntervalMs = 0L
        if (gmsAvailable) fused.removeLocationUpdates(fusedCallback) else lm.removeUpdates(platformListener)
    }

    companion object {
        /** 이미 알고 있는 최근 위치(기다리지 않는다). 권한이 없거나 오래됐으면 null. */
        @SuppressLint("MissingPermission")
        suspend fun recentLocation(context: Context, maxAgeMs: Long, timeoutMs: Long = 300): LocationFix? {
            if (!context.hasLocationPermission()) return null
            if (GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) != ConnectionResult.SUCCESS) return null
            return runCatching {
                withTimeoutOrNull(timeoutMs) { LocationServices.getFusedLocationProviderClient(context).lastLocation.await()?.toFix() }
            }.getOrNull()?.takeIf { System.currentTimeMillis() - it.timeMs < maxAgeMs && it.accuracyM <= 500f }
        }

        /** 현재 위치 1회. 권한이 없거나 시간 내에 못 받으면 null. */
        @SuppressLint("MissingPermission")
        suspend fun currentLocation(context: Context, timeoutMs: Long = 8_000): LocationFix? {
            if (!context.hasLocationPermission()) return null
            return withTimeoutOrNull(timeoutMs) {
                val gms = GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS
                if (gms) {
                    val client = LocationServices.getFusedLocationProviderClient(context)
                    // 방금 받은 위치가 있으면 기다리지 않는다(이동 중에는 1분이면 한 역이 지나므로 짧게)
                    client.lastLocation.await()?.toFix()?.let { if (System.currentTimeMillis() - it.timeMs < 15_000 && it.accuracyM <= 200f) return@withTimeoutOrNull it }
                    val req = CurrentLocationRequest.Builder()
                        .setPriority(Priority.PRIORITY_HIGH_ACCURACY)
                        .setMaxUpdateAgeMillis(15_000)
                        .build()
                    (client.getCurrentLocation(req, null).await() ?: client.lastLocation.await())?.toFix()
                } else {
                    val lm = context.getSystemService(LocationManager::class.java)
                    val provider = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
                        .firstOrNull { lm.isProviderEnabled(it) } ?: return@withTimeoutOrNull null
                    if (Build.VERSION.SDK_INT >= 30) {
                        kotlinx.coroutines.suspendCancellableCoroutine { cont ->
                            lm.getCurrentLocation(provider, null, context.mainExecutor) { loc -> cont.resume(loc?.toFix()) { } }
                        }
                    } else {
                        @Suppress("DEPRECATION")
                        lm.getLastKnownLocation(provider)?.toFix()
                    }
                }
            }
        }
    }
}
