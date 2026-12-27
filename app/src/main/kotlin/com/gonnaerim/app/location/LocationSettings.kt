package com.gonnaerim.app.location

import android.content.Context
import android.content.IntentSender
import android.location.LocationManager
import androidx.core.location.LocationManagerCompat
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.api.ResolvableApiException
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.LocationSettingsRequest
import com.google.android.gms.location.Priority

/** 휴대폰의 위치 기능(GPS)이 켜져 있는지 확인한다. */
object LocationSettings {
    /**
     * @param accuracy 저절로 켜기에 필요한 "위치 정확도"까지 확인한다(사용자가 켜려고 눌렀을 때만)
     * @param onResult 켜야 하면 시스템 팝업을 띄울 IntentSender, 이미 켜져 있거나 확인할 수 없으면 null
     */
    fun check(context: Context, accuracy: Boolean = false, onResult: (IntentSender?) -> Unit) {
        // 켜져 있으면 묻지 않는다. '위치 정확도'까지 요구하면 끈 사람은 출발할 때마다 팝업에 막힌다(급한 출근길에 최악).
        val on = context.getSystemService(LocationManager::class.java)?.let(LocationManagerCompat::isLocationEnabled) ?: true
        if ((on && !accuracy) || GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) != ConnectionResult.SUCCESS) return onResult(null)
        val req = LocationSettingsRequest.Builder()
            .addLocationRequest(LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 10_000).build()).build()
        LocationServices.getSettingsClient(context).checkLocationSettings(req)
            .addOnSuccessListener { onResult(null) }
            .addOnFailureListener { e -> onResult((e as? ResolvableApiException)?.resolution?.intentSender) }
    }
}
