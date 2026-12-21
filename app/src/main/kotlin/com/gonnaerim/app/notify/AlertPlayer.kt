package com.gonnaerim.app.notify

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import android.util.Log
import java.util.Locale

/**
 * 도착 알림 소리·진동·음성. 무음/진동 모드에서도 들리도록 알람 스트림을 쓴다.
 * 준비 알림은 짧은 진동, 도착 알림은 반복 진동 + 알람음(최대 [ALARM_MAX_MS]).
 */
class AlertPlayer(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private val stopRunnable = Runnable { silence() }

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
        vibrate(longArrayOf(0, 300, 150, 300), repeat = -1)
        if (speak && speech != null) speakIfHeadset(speech)
    }

    fun arrive(speech: String?, sound: Boolean, speak: Boolean) {
        vibrate(longArrayOf(0, 800, 400, 800, 400, 800), repeat = 0)
        if (sound) playAlarm()
        if (speak && speech != null) speakIfHeadset(speech)
        main.removeCallbacks(stopRunnable)
        main.postDelayed(stopRunnable, ALARM_MAX_MS)
    }

    fun silence() {
        main.removeCallbacks(stopRunnable)
        runCatching { vibrator.cancel() }
        player?.runCatching { stop(); release() }
        player = null
    }

    fun release() {
        silence()
        tts?.shutdown(); tts = null; ttsReady = false
    }

    private fun vibrate(pattern: LongArray, repeat: Int) {
        if (!vibrator.hasVibrator()) return
        val effect = VibrationEffect.createWaveform(pattern, repeat)
        @Suppress("DEPRECATION")
        runCatching { vibrator.vibrate(effect, alarmAttrs) }
    }

    private fun playAlarm() {
        if (player != null) return
        val uri = RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            ?: return
        player = runCatching {
            MediaPlayer().apply {
                setAudioAttributes(alarmAttrs)
                setDataSource(context, uri)
                isLooping = true
                prepare()
                start()
            }
        }.onFailure { Log.w(TAG, "alarm playback failed", it) }.getOrNull()
    }

    private fun speakIfHeadset(text: String) {
        if (!ttsReady || !headsetConnected()) return
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "alert")
    }

    private fun headsetConnected(): Boolean {
        val am = context.getSystemService(AudioManager::class.java)
        val types = buildSet {
            add(AudioDeviceInfo.TYPE_WIRED_HEADSET); add(AudioDeviceInfo.TYPE_WIRED_HEADPHONES)
            add(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP); add(AudioDeviceInfo.TYPE_USB_HEADSET)
            if (Build.VERSION.SDK_INT >= 31) { add(AudioDeviceInfo.TYPE_BLE_HEADSET) }
        }
        return am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type in types }
    }

    companion object {
        private const val TAG = "AlertPlayer"
        const val ALARM_MAX_MS = 30_000L
    }
}
