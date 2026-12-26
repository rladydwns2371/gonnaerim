package com.gonnaerim.app.service

import android.content.Context
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * 알림이 언제·무엇을 근거로 울렸는지 남기는 기록(설정에서 켠 경우만).
 * 이 기기에만 저장되고, 사용자가 직접 공유할 때만 밖으로 나간다. 좌표는 적지 않는다.
 */
class TripLog(context: Context) {
    private val file = file(context)

    fun add(line: String) {
        runCatching {
            if (file.length() > MAX_BYTES) file.writeText(file.readText().takeLast(MAX_BYTES / 4))
            file.appendText("${LocalDateTime.now().format(FORMAT)} $line\n")
        }
    }

    companion object {
        private const val MAX_BYTES = 60_000
        private val FORMAT = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss")
        private fun file(context: Context) = File(context.filesDir, "trip_log.txt")
        fun read(context: Context): String = file(context).let { if (it.exists()) it.readText() else "" }
        fun clear(context: Context) { file(context).delete() }
    }
}
