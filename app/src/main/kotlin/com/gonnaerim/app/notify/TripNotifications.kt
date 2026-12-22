package com.gonnaerim.app.notify

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.graphics.toColorInt
import com.gonnaerim.app.MainActivity
import com.gonnaerim.app.R
import com.gonnaerim.app.domain.AlertEvent
import com.gonnaerim.app.domain.AlertType
import com.gonnaerim.app.domain.TripPlan
import com.gonnaerim.app.domain.TripProgress
import com.gonnaerim.app.service.TripActionReceiver
import kotlin.math.roundToInt

object TripNotifications {
    const val PROGRESS_ID = 1001
    const val ALERT_ID = 1002
    const val ERROR_ID = 1003
    private const val BRAND = 0xFFFF5A36.toInt()
    private const val SCALE = 1000

    private fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun action(context: Context, action: String, code: Int): PendingIntent = PendingIntent.getBroadcast(
        context, code,
        Intent(context, TripActionReceiver::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun openMap(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 7, com.gonnaerim.app.MapLinkActivity.intent(context),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun progress(context: Context, plan: TripPlan, p: TripProgress, nowMs: Long): Notification {
        val pct = (p.fraction * 100).roundToInt()
        val b = NotificationCompat.Builder(context, NotificationChannels.PROGRESS)
            .setSmallIcon(R.drawable.ic_stat_gonnaerim)
            .setContentTitle(TripFormat.headline(plan, p))
            .setContentText(TripFormat.detail(plan, p, nowMs))
            .setSubText("$pct%")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openApp(context))
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, "지도", openMap(context))
            .addAction(0, "이동 종료", action(context, TripActionReceiver.ACTION_STOP, 1))
            // Android 16+: Live Update로 승격 요청(상태 표시줄 칩). 조건이 안 맞으면 시스템이 일반 알림으로 보여준다.
            .setRequestPromotedOngoing(true)
            .setShortCriticalText(TripFormat.chip(plan, p))

        if (Build.VERSION.SDK_INT >= 36) {
            b.setStyle(progressStyle(plan, p))
        } else {
            b.setProgress(100, pct, false)
            b.setStyle(NotificationCompat.BigTextStyle().bigText(TripFormat.detail(plan, p, nowMs)))
        }
        return b.build()
    }

    /** 노선 구간별 색 + 환승·도착 지점 표시. */
    private fun progressStyle(plan: TripPlan, p: TripProgress): NotificationCompat.ProgressStyle {
        val total = plan.totalMeters.coerceAtLeast(1.0)
        val style = NotificationCompat.ProgressStyle().setStyledByProgress(true)
        val segments = mutableListOf<NotificationCompat.ProgressStyle.Segment>()
        val points = mutableListOf<NotificationCompat.ProgressStyle.Point>()
        var segStart = 0.0
        for (i in plan.legEnds) {
            val s = plan.stops[i]
            val len = ((s.cumMeters - segStart) / total * SCALE).roundToInt().coerceAtLeast(1)
            val color = if (plan.segmentIsFree(i - 1)) BRAND else lineColor(s.lineId)
            segments += NotificationCompat.ProgressStyle.Segment(len).setColor(color)
            segStart = s.cumMeters
            if (i != plan.stops.lastIndex) {
                points += NotificationCompat.ProgressStyle.Point((s.cumMeters / total * SCALE).roundToInt().coerceIn(1, SCALE - 1))
                    .setColor(BRAND)
            }
        }
        style.setProgressSegments(segments)
        if (points.isNotEmpty()) style.setProgressPoints(points)
        style.setProgress((p.fraction * segments.sumOf { it.length }).roundToInt())
        return style
    }

    private val lineColors = mutableMapOf<String, Int>()
    fun registerLineColors(colors: Map<String, String>) {
        colors.forEach { (id, hex) -> runCatching { lineColors[id] = hex.toColorInt() } }
    }
    private fun lineColor(id: String?): Int = id?.let { lineColors[it] } ?: BRAND

    fun alert(context: Context, plan: TripPlan, e: AlertEvent): Notification {
        val (title, text) = alertText(plan, e)
        return NotificationCompat.Builder(context, NotificationChannels.ALERT)
            .setSmallIcon(R.drawable.ic_stat_gonnaerim)
            .setContentTitle(title)
            .setContentText(text)
            .setColor(BRAND)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setTimeoutAfter(if (e.type == AlertType.ARRIVE) 10 * 60_000L else 3 * 60_000L)
            .setContentIntent(openApp(context))
            .setDeleteIntent(action(context, TripActionReceiver.ACTION_SILENCE, 3))
            .addAction(0, "확인", action(context, TripActionReceiver.ACTION_SILENCE, 2))
            .addAction(0, "지도 보기", openMap(context))
            .apply { if (e.isFinal && e.type == AlertType.ARRIVE) addAction(0, "이동 종료", action(context, TripActionReceiver.ACTION_STOP, 4)) }
            .build()
    }

    fun alertText(plan: TripPlan, e: AlertEvent): Pair<String, String> {
        val name = e.stop.name
        val k = e.stopIndex
        // 이 지점으로 오는 구간이 좌표 구간(버스·도보)인지, 여기서 내려 좌표 구간으로 갈아타는지
        val byFree = plan.segmentIsFree(k - 1)
        val toFree = !e.isFinal && plan.segmentIsFree(k)
        val after = if (e.isFinal) null else plan.alertStopIndices.firstOrNull { it > k }?.let { plan.stops[it].name }
        return when {
            e.type == AlertType.PREPARE && e.isFinal ->
                if (byFree) "곧 $name 도착" to "${plan.alerts.minutesBefore}분 안쪽이에요. 내릴 준비를 하세요."
                else "곧 $name 도착" to "${plan.alerts.stopsBefore}역 남았어요. 내릴 준비를 하세요."
            e.type == AlertType.PREPARE -> when {
                byFree -> "곧 $name 도착" to "내려서 ${after}까지 갈아탈 준비를 하세요."
                toFree -> "곧 ${name}에서 내려요" to "내려서 ${after}까지 가요."
                else -> "곧 $name 환승" to "환승할 역이 다가와요."
            }
            e.isFinal ->
                if (byFree) "$name 근처예요, 내리세요" to "하차 벨을 누를 때예요."
                else "이번 역 ${name}에서 내리세요" to "목적지에 도착했어요."
            byFree -> "$name 근처예요, 내리세요" to "다음은 ${after}까지 가요."
            toFree -> "이번 역 ${name}에서 내리세요" to "다음은 ${after}까지 가요."
            else -> "${name}에서 환승하세요" to "이번 역에서 갈아타요."
        }
    }

    fun error(context: Context, text: String): Notification =
        NotificationCompat.Builder(context, NotificationChannels.ALERT)
            .setSmallIcon(R.drawable.ic_stat_gonnaerim)
            .setContentTitle("이동 추적이 멈췄어요")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(openApp(context))
            .build()

    fun locationPaused(context: Context): Notification =
        NotificationCompat.Builder(context, NotificationChannels.ALERT)
            .setSmallIcon(R.drawable.ic_stat_gonnaerim)
            .setContentTitle("앱을 한 번 열어 주세요")
            .setContentText("휴대폰이 앱을 다시 시작해서 위치를 못 받고 있어요. 그동안은 시간으로 추정해요.")
            .setStyle(NotificationCompat.BigTextStyle().bigText("휴대폰이 앱을 다시 시작해서 위치를 못 받고 있어요. 앱을 열면 바로 이어져요. 그동안은 시간으로 추정해 알려드려요."))
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setContentIntent(openApp(context))
            .build()

    fun cancelAll(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.cancel(PROGRESS_ID); nm.cancel(ALERT_ID)
    }
}
