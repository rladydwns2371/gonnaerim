package com.gonnaerim.app.ui.screens

import android.graphics.Rect
import android.os.SystemClock
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.gonnaerim.app.service.Ringing
import com.gonnaerim.app.ui.theme.GonnaerimTheme
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 밀어서 끄기(F-047). 실제 손가락처럼 마지막 이동과 손 떼기가 한 번에 들어와도 꺼져야 한다.
 * Compose 테스트 규칙은 예약된 일을 곧바로 실행해 이 버그를 숨기므로, 실제 액티비티에 터치를 직접 넣는다.
 */
class RingScreenTest {
    private val stops = AtomicInteger()

    private fun slide(vararg fractions: Float) {
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { a ->
                a.enableEdgeToEdge()
                a.setContent { GonnaerimTheme { RingScreen(Ringing(1, "곧 시험역, 내릴 준비하세요", "580m 남았어요."), "시험역", { stops.incrementAndGet() }, {}) } }
            }
            val track = findTrack()
            // 화면 스레드를 놓지 않고 모두 넣는다: 사이에 예약된 일이 끼어들지 못하는 가장 나쁜 경우
            scenario.onActivity { a ->
                val t0 = SystemClock.uptimeMillis()
                var t = t0
                fun send(action: Int, x: Float) {
                    val e = MotionEvent.obtain(t0, t, action, x, track.exactCenterY(), 0)
                    a.window.decorView.dispatchTouchEvent(e); e.recycle(); t += 16
                }
                val start = track.left + track.height() / 2f
                fun at(f: Float) = start + (track.right - start) * f
                send(MotionEvent.ACTION_DOWN, start)
                fractions.forEach { send(MotionEvent.ACTION_MOVE, at(it)) }
                send(MotionEvent.ACTION_UP, at(fractions.last()))
            }
            SystemClock.sleep(700) // 되돌아가는 움직임까지 끝나기를 기다린다
        }
    }

    private fun findTrack(): Rect {
        val ui = InstrumentationRegistry.getInstrumentation().uiAutomation
        fun find(n: AccessibilityNodeInfo?): AccessibilityNodeInfo? = when {
            n == null -> null
            n.contentDescription == "알람 끄기" -> n
            else -> (0 until n.childCount).firstNotNullOfOrNull { find(n.getChild(it)) }
        }
        val until = SystemClock.uptimeMillis() + 10_000
        while (SystemClock.uptimeMillis() < until) {
            find(ui.rootInActiveWindow)?.let { n -> return Rect().also(n::getBoundsInScreen) }
            SystemClock.sleep(100)
        }
        error("손잡이를 찾지 못함(에뮬레이터 화면이 켜지고 잠금이 풀려 있어야 한다)")
    }

    @Test fun stopsWhenReleasedTogetherWithTheLastMove() { slide(0.2f, 0.4f, 0.6f, 0.8f, 1f); assertEquals(1, stops.get()) }

    @Test fun staysWhenReleasedHalfway() { slide(0.1f, 0.2f, 0.3f, 0.4f); assertEquals(0, stops.get()) }
}
