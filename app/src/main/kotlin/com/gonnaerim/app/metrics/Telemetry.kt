package com.gonnaerim.app.metrics

import android.util.Log
import com.gonnaerim.app.BuildConfig
import com.gonnaerim.app.domain.metrics.AppEvent
import com.gonnaerim.app.domain.metrics.EventPrivacy

/** 이벤트를 받아 처리하는 곳. 분석 도구(Firebase 등)를 붙일 때 이 인터페이스 구현 하나만 추가한다. */
fun interface EventSink { fun log(name: String, params: Map<String, String>) }

/**
 * 사업 검증 이벤트의 단일 입구(docs/ANALYTICS.md).
 * 현재: **기기 밖으로 아무것도 보내지 않는다.** 디버그 빌드는 logcat에만 남긴다(태그 GonnaerimEvent).
 * 분석 도구 연동은 사용자 승인·개인정보처리방침/데이터 보안 갱신·설정 화면 끄기 스위치와 함께 한다.
 */
object Telemetry {
    private const val TAG = "GonnaerimEvent"

    @Volatile var sink: EventSink = if (BuildConfig.DEBUG) EventSink { n, p -> Log.d(TAG, "$n $p") } else EventSink { _, _ -> }

    fun log(e: AppEvent) {
        val bad = EventPrivacy.violations(e)
        if (bad.isNotEmpty()) { Log.e(TAG, "blocked ${e.name}: $bad"); return }
        runCatching { sink.log(e.name, e.params) }.onFailure { Log.w(TAG, "sink failed", it) }
    }
}
