package com.gonnaerim.app.notify

import androidx.compose.ui.graphics.toArgb
import com.gonnaerim.app.ui.theme.Brand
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
import com.gonnaerim.app.RingActivity
import com.gonnaerim.app.domain.AlarmTurn
import com.gonnaerim.app.domain.AlertEvent
import com.gonnaerim.app.domain.AlertType
import com.gonnaerim.app.domain.TripPlan
import com.gonnaerim.app.domain.TripProgress
import com.gonnaerim.app.location.hasLocationPermission
import com.gonnaerim.app.service.Ringing
import com.gonnaerim.app.service.TripActionReceiver
import com.gonnaerim.app.service.TripService
import kotlin.math.roundToInt

object TripNotifications {
    const val PROGRESS_ID = 1001
    const val ALERT_ID = 1002
    const val ERROR_ID = 1003
    const val EARLY_ID = 1004
    const val ASK_ID = 1005
    private val NAVY = Brand.Navy.toArgb()
    /** 버스·도보 구간과 갈아타는 점 */
    private val FREE = Brand.Steel.toArgb()
    private val URGENT = Brand.Urgent.toArgb()
    private const val SCALE = 1000

    private fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** 밀어서 끄는 화면(잠금 화면 위에서도 열린다). */
    private fun openRing(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 8,
        Intent(context, RingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun action(context: Context, action: String, code: Int, stopIndex: Int = -1): PendingIntent = PendingIntent.getBroadcast(
        context, code,
        Intent(context, TripActionReceiver::class.java).setAction(action).putExtra(TripService.EXTRA_INDEX, stopIndex),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun openMap(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 7, com.gonnaerim.app.MapLinkActivity.intent(context),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** [ringing]이면 여기서도 바로 끌 수 있게 버튼과 제목을 바꾼다(위로 뜬 알림이 사라진 뒤에도 끄는 곳이 보이도록). */
    fun progress(context: Context, plan: TripPlan, p: TripProgress, nowMs: Long, ringing: Ringing? = null): Notification {
        val pct = (p.fraction * 100).roundToInt()
        val b = NotificationCompat.Builder(context, NotificationChannels.PROGRESS)
            .setSmallIcon(R.drawable.ic_stat_gonnaerim)
            .setContentTitle(ringing?.title ?: TripFormat.headline(plan, p))
            .setContentText(TripFormat.detail(plan, p, nowMs))
            .setColor(if (ringing != null) URGENT else NAVY)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(if (ringing != null) openRing(context) else openApp(context))
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .apply {
                when {
                    ringing != null -> addAction(0, "알람 끄기", action(context, TripActionReceiver.ACTION_SILENCE, 2))
                    p.beforeDeparture -> addAction(0, "방금 탔어요", action(context, TripActionReceiver.ACTION_DEPARTED, 5))
                    else -> addAction(0, "지도", openMap(context))
                }
                if (ringing == null) addAction(0, "이동 종료", action(context, TripActionReceiver.ACTION_STOP, 1))
            }
            // Android 16+: Live Update로 승격 요청(상태 표시줄 칩). 조건이 안 맞으면 시스템이 일반 알림으로 보여준다.
            .setRequestPromotedOngoing(true)
            .setShortCriticalText(if (ringing != null) "내려요" else TripFormat.chip(plan, p))

        if (Build.VERSION.SDK_INT >= 36) {
            b.setStyle(progressStyle(plan, p))
        } else {
            b.setProgress(100, pct, false)
            b.setStyle(NotificationCompat.BigTextStyle().bigText(TripFormat.detail(plan, p, nowMs)))
        }
        return b.build()
    }

    /** 매일 알림이 켜져 출발을 기다리는 중. [w]가 null이면 막 켜지는 중(잠깐). */
    fun watching(context: Context, w: AlarmTurn?): Notification = NotificationCompat.Builder(context, NotificationChannels.PROGRESS)
        .setSmallIcon(R.drawable.ic_stat_gonnaerim)
        .setContentTitle(w?.let { "${it.alarm.name} 알림 켜짐" } ?: "알림을 켜는 중")
        .setContentText(w?.let { "출발하면 따라가서 ${it.dest.name}에서 알려드려요" })
        .setColor(NAVY)
        .setOngoing(true).setOnlyAlertOnce(true).setSilent(true).setShowWhen(false)
        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        .setContentIntent(openApp(context))
        .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        .addAction(0, "오늘은 끄기", action(context, TripActionReceiver.ACTION_STOP, 1))
        .build()

    /** 저절로 켤 수 없을 때(위치 "항상 허용"이 아니거나 시스템이 막음): 한 번 누르면 켜진다. */
    fun askToStart(context: Context, w: AlarmTurn): Notification = NotificationCompat.Builder(context, NotificationChannels.ASK)
        .setSmallIcon(R.drawable.ic_stat_gonnaerim)
        .setContentTitle("${w.alarm.name} 알림을 켤까요?")
        .setContentText("누르면 켜지고, ${w.dest.name}에서 알려드려요")
        .setColor(NAVY)
        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        .setAutoCancel(true)
        .setTimeoutAfter(18 * 60 * 60_000L)
        .setContentIntent(if (!context.hasLocationPermission()) openApp(context) else PendingIntent.getForegroundService(
            context, 9, Intent(context, TripService::class.java).setAction(TripService.ACTION_WATCH),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        .build()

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
            val color = if (plan.segmentIsFree(i - 1)) FREE else lineColor(s.lineId)
            segments += NotificationCompat.ProgressStyle.Segment(len).setColor(color)
            segStart = s.cumMeters
            if (i != plan.stops.lastIndex) {
                points += NotificationCompat.ProgressStyle.Point((s.cumMeters / total * SCALE).roundToInt().coerceIn(1, SCALE - 1))
                    .setColor(FREE)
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
    private val lineNames = mutableMapOf<String, String>()
    fun registerLineNames(names: Map<String, String>) { lineNames.putAll(names) }
    private fun lineColor(id: String?): Int = id?.let { lineColors[it] } ?: FREE

    /** 미리 알림: 버튼 없이 한 번 보이고 만다. */
    fun early(context: Context, r: Ringing): Notification = base(context, NotificationChannels.EARLY, r)
        .setAutoCancel(true)
        .setTimeoutAfter(3 * 60_000L)
        .setContentIntent(openApp(context))
        .build()

    /** 내릴 때 알림: 화면이 꺼졌거나 잠겨 있으면 끄는 화면이 저절로 뜬다. 쓰는 중이면 위에 뜬 알림의 버튼으로 끈다. */
    fun alert(context: Context, r: Ringing): Notification = base(context, NotificationChannels.ALERT, r)
        .setPriority(NotificationCompat.PRIORITY_MAX)
        .setCategory(NotificationCompat.CATEGORY_ALARM)
        .setTimeoutAfter(10 * 60_000L)
        .setContentIntent(openRing(context))
        .setFullScreenIntent(openRing(context), true)
        .setDeleteIntent(action(context, TripActionReceiver.ACTION_SILENCE, 3))
        .addAction(0, "알람 끄기", action(context, TripActionReceiver.ACTION_SILENCE, 2))
        .apply { if (r.canPostpone) addAction(0, "아직이에요", action(context, TripActionReceiver.ACTION_NOT_YET, 6, r.stopIndex)) }
        .build()

    private fun base(context: Context, channel: String, r: Ringing) = NotificationCompat.Builder(context, channel)
        .setSmallIcon(R.drawable.ic_stat_gonnaerim)
        .setContentTitle(r.title)
        .setContentText(r.text)
        .setStyle(NotificationCompat.BigTextStyle().bigText(r.text))
        .setColor(if (channel == NotificationChannels.ALERT) URGENT else NAVY)
        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)

    /** 제목은 한눈에 읽고 바로 움직일 수 있게. 추정이면 단정하지 않는다. */
    fun alertText(plan: TripPlan, e: AlertEvent, p: TripProgress): Pair<String, String> {
        val name = e.stop.name
        val k = e.stopIndex
        // 이 지점으로 오는 구간이 좌표 구간(버스·도보)인지, 여기서 내려 좌표 구간으로 갈아타는지
        val byFree = plan.segmentIsFree(k - 1)
        val toFree = !e.isFinal && plan.segmentIsFree(k)
        val after = if (e.isFinal) null else plan.alertStopIndices.firstOrNull { it > k }?.let { plan.stops[it].name }
        val nextLine = if (e.isFinal || toFree) null else plan.stops[k + 1].lineId?.let { lineNames[it] }
        val left = TripFormat.distance((plan.stops[k].cumMeters - p.alongMeters).coerceAtLeast(0.0))
        val stops = (k - p.passedIndex).coerceAtLeast(1)
        val change = when {
            e.isFinal -> null
            toFree -> "내려서 ${after}까지 가요."
            nextLine != null -> "${nextLine}으로 갈아타요.".fixJosa()
            else -> "여기서 갈아타요."
        }
        if (e.type == AlertType.PREPARE) {
            val verb = if (e.isFinal || toFree || byFree) "내려요" else "갈아타요"
            return when {
                byFree && e.estimated -> "곧 ${name}에서 내려요" to ("위치가 안 잡혀 시간으로 추정했어요. " + (change ?: "안내 방송도 확인해 주세요."))
                byFree -> "${name}까지 $left" to (change ?: "슬슬 내릴 준비를 해 주세요.")
                e.estimated -> "곧 ${name}에서 $verb" to (change ?: "위치가 안 잡혀 시간으로 추정했어요. 안내 방송도 확인해 주세요.")
                else -> "$stops 역 뒤 ${name}에서 $verb".replace(" 역 뒤", "역 뒤") to (change ?: "슬슬 내릴 준비를 해 주세요.")
            }
        }
        return when {
            byFree && e.estimated -> "곧 $name, 정류장을 확인하세요" to ("위치가 안 잡혀 시간으로 추정했어요. " + (change ?: "맞으면 하차 벨을 눌러 주세요."))
            byFree -> "곧 $name, 내릴 준비하세요" to ("$left 남았어요. " + (change ?: "하차 벨을 눌러 주세요."))
            e.estimated -> "곧 $name, 역 이름을 확인하세요" to ("위치가 안 잡혀 시간으로 추정했어요. " + (change ?: "맞으면 내리세요."))
            e.isFinal || toFree -> "다음은 $name, 내리세요" to (change ?: "문 쪽으로 이동해 주세요.")
            else -> "다음은 $name, 갈아타세요" to change!!
        }
    }

    /** "2호선으로"는 맞지만 "신분당선으로"처럼 받침(ㄴ)이 있으면 "으로" 그대로다. 받침이 없거나 ㄹ이면 "로". */
    private fun String.fixJosa(): String = replace(Regex("(.)으로")) { m ->
        val c = m.groupValues[1][0]
        val jong = if (c in '가'..'힣') (c - '가') % 28 else 1
        if (jong == 0 || jong == 8) "${c}로" else m.value
    }

    fun missedText(plan: TripPlan): Pair<String, String> =
        "${plan.destination.name}을 지나친 것 같아요".let { it.replace(plan.destination.name + "을", plan.destination.name + eulReul(plan.destination.name)) } to
            "멀어지고 있어요. 다음 역이나 정류장에서 내려 확인해 주세요."

    private fun eulReul(s: String): String = s.lastOrNull()?.takeIf { it in '가'..'힣' }?.let { if ((it - '가') % 28 == 0) "를" else "을" } ?: "을(를)"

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
        nm.cancel(PROGRESS_ID); nm.cancel(ALERT_ID); nm.cancel(EARLY_ID)
    }
}
