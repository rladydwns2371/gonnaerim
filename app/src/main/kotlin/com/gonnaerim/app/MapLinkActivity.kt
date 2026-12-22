package com.gonnaerim.app

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import com.gonnaerim.app.domain.GeoPoint
import com.gonnaerim.app.domain.metrics.AppEvent
import com.gonnaerim.app.domain.metrics.MapSource
import com.gonnaerim.app.metrics.Telemetry
import com.gonnaerim.app.service.TripService
import com.gonnaerim.app.service.TripStatusHolder
import java.util.Locale

/**
 * 알림의 "지도" 버튼용 화면 없는 Activity: 누른 순간의 현재 위치를 휴대폰 지도 앱으로 연다.
 * (알림을 만들 때 좌표를 넣으면 금방 낡기 때문에 누를 때 계산한다. 리시버에서는 Android 12+에서 화면을 띄울 수 없다.)
 * 좌표는 사용자가 고른 지도 앱으로만 넘어가고, 이 앱은 아무 데도 보내지 않는다.
 */
class MapLinkActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as GonnaerimApp
        val status = TripStatusHolder.status.value
            ?: app.activeTrips.load()?.let { TripStatusHolder.snapshot(it, System.currentTimeMillis()) }
        if (status == null) {
            Toast.makeText(this, "진행 중인 이동이 없어요", Toast.LENGTH_SHORT).show()
        } else {
            // 알람이 울리는 중이면 멈추고 지도를 연다
            TripService.send(this, TripService.ACTION_SILENCE)
            Telemetry.log(AppEvent.MapOpen(MapSource.NOTIFICATION))
            openMap(this, status.currentPoint, if (status.currentIsEstimate) "추정 위치" else "현재 위치")
        }
        finish()
    }

    companion object {
        /** geo: 링크로 지도 앱을 연다. @return 열 수 있는 앱이 있었는지 */
        fun openMap(context: Context, p: GeoPoint, label: String): Boolean {
            val ll = String.format(Locale.US, "%.6f,%.6f", p.lat, p.lon)
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:$ll?q=$ll(${Uri.encode(label)})"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return try {
                context.startActivity(intent); true
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(context, "지도 앱이 없어요", Toast.LENGTH_SHORT).show(); false
            }
        }

        fun intent(context: Context): Intent = Intent(context, MapLinkActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
    }
}
