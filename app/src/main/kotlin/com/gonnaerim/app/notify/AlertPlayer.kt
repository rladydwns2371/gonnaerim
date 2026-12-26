package com.gonnaerim.app.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.VolumeProvider
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import android.util.Log
import androidx.core.content.ContextCompat
import java.util.Locale

/**
 * 소리·진동·음성. 무음/진동 모드에서도 들리도록 알람 스트림을 쓴다.
 * - 미리 알림: 짧은 진동 한 번(음악은 그대로).
 * - 내릴 때 알림: 끌 때까지 반복 진동 + 점점 커지는 알람음. 듣던 음악은 잠시 멈춘다.
 *   이어폰을 끼고 있으면 처음 [HEADSET_ONLY_MS] 동안은 이어폰으로만 울리고, 끄지 않으면 스피커로도 울린다.
 * - 끄기: 화면·알림 버튼 외에 **볼륨 버튼**으로도 꺼진다(주머니 속에서 바로).
 */
class AlertPlayer(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private val audio = context.getSystemService(AudioManager::class.java)
    private var player: MediaPlayer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var focus: AudioFocusRequest? = null
    private var volumeReceiver: BroadcastReceiver? = null
    private var volumeSession: MediaSession? = null
    /** 볼륨 버튼·시간 초과처럼 플레이어 쪽에서 꺼졌을 때 */
    var onStopped: (() -> Unit)? = null

    private val vibrator: Vibrator =
        if (Build.VERSION.SDK_INT >= 31) context.getSystemService(VibratorManager::class.java).defaultVibrator
        else @Suppress("DEPRECATION") context.getSystemService(Vibrator::class.java)

    private val alarmAttrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    fun prepareTts() {
        if (tts != null) return
        tts = TextToSpeech(context.applicationContext) { status ->
            ttsReady = status == TextToSpeech.SUCCESS && tts?.setLanguage(Locale.KOREAN)?.let { it >= 0 } == true
            tts?.setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
            )
        }
    }

    fun prepare(speech: String?, speak: Boolean) {
        vibrate(longArrayOf(0, 250, 150, 250), repeat = -1)
        if (speak && speech != null) speakIfHeadset(speech)
    }

    fun ring(speech: String?, sound: Boolean, speak: Boolean, maxMs: Long) {
        silence()
        vibrate(longArrayOf(0, 800, 400, 800, 400, 800, 800), repeat = 0)
        requestFocus()
        if (sound) playAlarm()
        if (speak && speech != null) speakIfHeadset(speech)
        captureVolumeKeys()
        listenVolumeKeys()
        main.postDelayed({ stopFromPlayer() }, maxMs)
    }

    fun silence() {
        main.removeCallbacksAndMessages(null)
        runCatching { vibrator.cancel() }
        player?.runCatching { stop() }
        player?.runCatching { release() }
        player = null
        focus?.let { audio.abandonAudioFocusRequest(it) }
        focus = null
        volumeReceiver?.let { r -> runCatching { context.unregisterReceiver(r) } }
        volumeReceiver = null
        volumeSession?.runCatching { isActive = false; release() }
        volumeSession = null
    }

    fun release() {
        silence()
        tts?.shutdown(); tts = null; ttsReady = false
    }

    private fun stopFromPlayer() { silence(); onStopped?.invoke() }

    /** 듣던 음악·영상을 잠시 멈추게 한다. 끄면 다시 이어진다. */
    private fun requestFocus() {
        val r = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(alarmAttrs).build()
        focus = r
        runCatching { audio.requestAudioFocus(r) }
    }

    /**
     * 울리는 동안만 볼륨 버튼을 직접 받는다. 화면이 꺼져 있거나 다른 앱을 쓰는 중에도 한 번 누르면 꺼진다.
     * (볼륨 변화만 보면 첫 번째 누름은 볼륨 창만 띄우고 값이 그대로라 두 번 눌러야 했다)
     */
    private fun captureVolumeKeys() {
        val since = SystemClock.elapsedRealtime()
        volumeSession = runCatching {
            MediaSession(context, "gonnaerim-alarm").apply {
                // 콜백이 없으면 볼륨 키도 전달되지 않는다
                setCallback(object : MediaSession.Callback() {}, main)
                setPlaybackToRemote(object : VolumeProvider(VOLUME_CONTROL_RELATIVE, 10, 5) {
                    override fun onAdjustVolume(direction: Int) {
                        if (direction != 0 && SystemClock.elapsedRealtime() - since > 700) main.post { if (volumeSession != null) stopFromPlayer() }
                    }
                })
                setPlaybackState(PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING, 0, 1f).build())
                isActive = true
            }
        }.onFailure { Log.w(TAG, "volume key capture failed", it) }.getOrNull()
    }

    /** 위 방법이 통하지 않는 기기를 위한 보조: 볼륨이 실제로 바뀌면 끈다. 우리는 볼륨을 직접 바꾸지 않으므로 변화 = 사용자 조작이다. */
    private fun listenVolumeKeys() {
        val since = SystemClock.elapsedRealtime()
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                val stream = i.getIntExtra(EXTRA_STREAM, -1)
                val changed = i.getIntExtra(EXTRA_VALUE, -1) != i.getIntExtra(EXTRA_PREV, -1)
                if (changed && stream in VOLUME_STREAMS && SystemClock.elapsedRealtime() - since > 700) stopFromPlayer()
            }
        }
        volumeReceiver = r
        ContextCompat.registerReceiver(context, r, IntentFilter(VOLUME_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    private fun vibrate(pattern: LongArray, repeat: Int) {
        if (!vibrator.hasVibrator()) return
        val effect = VibrationEffect.createWaveform(pattern, repeat)
        @Suppress("DEPRECATION")
        runCatching { vibrator.vibrate(effect, alarmAttrs) }
    }

    private fun playAlarm() {
        val uri = RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            ?: return
        val headset = headset()
        player = runCatching {
            MediaPlayer().apply {
                setAudioAttributes(alarmAttrs)
                setDataSource(context, uri)
                isLooping = true
                if (Build.VERSION.SDK_INT >= 28) headset?.let { setPreferredDevice(it) }
                setVolume(RAMP_START, RAMP_START)
                prepare()
                start()
            }
        }.onFailure { Log.w(TAG, "alarm playback failed", it) }.getOrNull()
        // 깜짝 놀라지 않게 몇 초에 걸쳐 커진다
        for (i in 1..RAMP_STEPS) main.postDelayed({
            val v = RAMP_START + (1f - RAMP_START) * i / RAMP_STEPS
            player?.runCatching { setVolume(v, v) }
        }, i * RAMP_MS / RAMP_STEPS)
        if (Build.VERSION.SDK_INT >= 28 && headset != null) main.postDelayed({ player?.runCatching { setPreferredDevice(null) } }, HEADSET_ONLY_MS)
    }

    private fun speakIfHeadset(text: String) {
        if (!ttsReady || headset() == null) return
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "alert")
    }

    private fun headset(): AudioDeviceInfo? {
        val types = buildSet {
            add(AudioDeviceInfo.TYPE_WIRED_HEADSET); add(AudioDeviceInfo.TYPE_WIRED_HEADPHONES)
            add(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP); add(AudioDeviceInfo.TYPE_USB_HEADSET)
            if (Build.VERSION.SDK_INT >= 31) { add(AudioDeviceInfo.TYPE_BLE_HEADSET) }
        }
        return audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.type in types }
    }

    companion object {
        private const val TAG = "AlertPlayer"
        /** 목적지 알람은 내릴 때까지 이어지도록 길게, 환승은 짧게 */
        const val FINAL_MAX_MS = 60_000L
        const val TRANSFER_MAX_MS = 30_000L
        private const val HEADSET_ONLY_MS = 10_000L
        private const val RAMP_START = 0.25f
        private const val RAMP_STEPS = 6
        private const val RAMP_MS = 6_000L
        private const val VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION"
        private const val EXTRA_STREAM = "android.media.EXTRA_VOLUME_STREAM_TYPE"
        private const val EXTRA_VALUE = "android.media.EXTRA_VOLUME_STREAM_VALUE"
        private const val EXTRA_PREV = "android.media.EXTRA_PREV_VOLUME_STREAM_VALUE"
        private val VOLUME_STREAMS = setOf(AudioManager.STREAM_ALARM, AudioManager.STREAM_MUSIC, AudioManager.STREAM_RING)
    }
}
