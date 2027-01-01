package com.gonnaerim.app.data

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.gonnaerim.app.domain.AlertSettings
import com.gonnaerim.app.domain.DailyAlarm
import com.gonnaerim.app.domain.LegacyAlarm
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

private val Context.dataStore by preferencesDataStore(name = "settings")

val AppJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

/** 설정·즐겨찾기·최근 목적지(DataStore). */
class PrefsStore(private val context: Context) {
    private object K {
        // 알림 기준을 바꾸면서(D-023) 새 키를 쓴다: 이전 "1역 전/3분 전" 값은 뜻이 달라 이어받지 않는다
        val earlyStops = intPreferencesKey("early_stops")
        val roomy = booleanPreferencesKey("roomy")
        val alarmSound = booleanPreferencesKey("alarm_sound")
        val speak = booleanPreferencesKey("speak")
        val diagnostics = booleanPreferencesKey("diagnostics")
        val setupSeen = booleanPreferencesKey("setup_seen")
        val routes = stringPreferencesKey("routes")
        val alarms = stringPreferencesKey("daily_alarms")
        /** 갈 때·올 때가 한 알림에 있던 0.3.x 형식 */
        val legacyAlarms = stringPreferencesKey("alarms")
        val alarmsDone = stringSetPreferencesKey("alarms_done")
        val fencedHere = booleanPreferencesKey("fenced_here")
        val legacyFavorites = stringPreferencesKey("favorites")
        val legacyRecents = stringPreferencesKey("recents")
    }

    private val routeSer = ListSerializer(SavedRoute.serializer())
    private val legacySer = ListSerializer(SavedTrip.serializer())

    val settings: Flow<UserSettings> = context.dataStore.data.map { p ->
        val d = AlertSettings()
        UserSettings(
            alerts = AlertSettings(
                earlyStops = p[K.earlyStops] ?: d.earlyStops,
                roomy = p[K.roomy] ?: d.roomy,
                alarmSound = p[K.alarmSound] ?: d.alarmSound,
                speak = p[K.speak] ?: d.speak,
            ),
            diagnostics = p[K.diagnostics] ?: false,
            setupSeen = p[K.setupSeen] ?: false,
        )
    }

    val routes: Flow<List<SavedRoute>> = context.dataStore.data.map(::readRoutes)

    /** 아직 옮기지 않았으면 이전 형식(즐겨찾기·최근)을 읽어 합친다. 다음 저장 때 새 형식으로 굳는다. */
    private fun readRoutes(p: Preferences): List<SavedRoute> {
        p[K.routes]?.let { s -> return runCatching { AppJson.decodeFromString(routeSer, s) }.getOrDefault(emptyList()) }
        fun legacy(s: String?) = if (s.isNullOrBlank()) emptyList() else runCatching { AppJson.decodeFromString(legacySer, s) }.getOrDefault(emptyList())
        return (legacy(p[K.legacyFavorites]).mapNotNull { SavedRoute.fromLegacy(it, pinned = true) } +
            legacy(p[K.legacyRecents]).mapNotNull { SavedRoute.fromLegacy(it, pinned = false) }).distinctBy { it.key }
    }

    private val alarmSer = ListSerializer(DailyAlarm.serializer())
    private val legacyAlarmSer = ListSerializer(LegacyAlarm.serializer())

    /** 아직 옮기지 않았으면 이전 형식을 읽는다. 다음 저장 때 새 형식으로 굳는다. */
    private fun readAlarms(p: Preferences): List<DailyAlarm> {
        p[K.alarms]?.let { s -> return runCatching { AppJson.decodeFromString(alarmSer, s) }.getOrDefault(emptyList()) }
        return p[K.legacyAlarms]?.let { s -> runCatching { AppJson.decodeFromString(legacyAlarmSer, s).flatMap { it.toAlarms() } }.getOrNull() }.orEmpty()
    }

    /** 매일 저절로 켜지는 알림들 */
    val alarms: Flow<List<DailyAlarm>> = context.dataStore.data.map(::readAlarms)
    /** 그날 이미 울렸거나 "오늘은 끄기"를 누른 것(AlarmTurn.key) */
    val alarmsDone: Flow<Set<String>> = context.dataStore.data.map { it[K.alarmsDone].orEmpty() }

    /** 지금 있는 곳에 울타리를 쳤고 아직 벗어나지 않았다(좌표는 저장하지 않는다) */
    val fencedHere: Flow<Boolean> = context.dataStore.data.map { it[K.fencedHere] ?: false }
    suspend fun setFencedHere(on: Boolean) { context.dataStore.edit { it[K.fencedHere] = on } }

    suspend fun saveAlarm(a: DailyAlarm) = context.dataStore.edit { p ->
        val list = readAlarms(p)
        p.remove(K.legacyAlarms)
        p[K.alarms] = AppJson.encodeToString(alarmSer, if (list.any { it.id == a.id }) list.map { if (it.id == a.id) a else it } else list + a)
    }

    suspend fun removeAlarm(id: String) = context.dataStore.edit { p ->
        p[K.alarms] = AppJson.encodeToString(alarmSer, readAlarms(p).filterNot { it.id == id })
        p.remove(K.legacyAlarms)
    }

    /** 키 끝이 날짜라 정렬하면 오래된 것이 앞에 온다. */
    suspend fun markAlarmDone(key: String) = context.dataStore.edit { p ->
        p[K.alarmsDone] = (p[K.alarmsDone].orEmpty() + key).sortedBy { it.substringAfterLast(':') }.takeLast(MAX_DONE).toSet()
    }

    private suspend fun editRoutes(f: (List<SavedRoute>) -> List<SavedRoute>) = context.dataStore.edit { p ->
        val list = f(readRoutes(p))
        val (pinned, recent) = list.partition { it.pinned }
        p[K.routes] = AppJson.encodeToString(routeSer, pinned.take(MAX_PINNED) + recent.sortedByDescending { it.lastUsedMs }.take(MAX_RECENTS))
        p.remove(K.legacyFavorites); p.remove(K.legacyRecents)
    }

    suspend fun updateAlerts(a: AlertSettings) = context.dataStore.edit {
        it[K.earlyStops] = a.earlyStops
        it[K.roomy] = a.roomy
        it[K.alarmSound] = a.alarmSound
        it[K.speak] = a.speak
    }

    suspend fun setSetupSeen() = context.dataStore.edit { it[K.setupSeen] = true }
    suspend fun setDiagnostics(on: Boolean) = context.dataStore.edit { it[K.diagnostics] = on }

    /** 이용한 길을 기록한다. 이미 있으면 이름·고정은 그대로 두고 이용 시각만 더한다. */
    suspend fun recordUse(r: SavedRoute, nowMs: Long) = editRoutes { list ->
        val old = list.firstOrNull { it.key == r.key }
        val used = (old ?: r).let { it.copy(kind = r.kind, uses = (it.uses + nowMs).takeLast(SavedRoute.MAX_USES)) }
        if (old == null) list + used else list.map { if (it.id == old.id) used else it }
    }

    /** 이름을 붙이면 자동으로 고정된다. 빈 이름이면 이름만 지운다. */
    suspend fun rename(id: String, name: String) = editRoutes { list ->
        list.map { if (it.id == id) it.copy(name = name.trim().ifEmpty { null }, pinned = it.pinned || name.isNotBlank()) else it }
    }

    suspend fun setPinned(id: String, pinned: Boolean) = editRoutes { list -> list.map { if (it.id == id) it.copy(pinned = pinned) else it } }

    suspend fun removeRoute(id: String) = editRoutes { list -> list.filterNot { it.id == id } }

    /** 이전 버전에서 저장한 길. 지금 화면에서는 쓰지 않는다(D-038) */
    suspend fun clearRoutes() = editRoutes { emptyList() }

    companion object {
        const val MAX_PINNED = 12
        const val MAX_RECENTS = 8
        private const val MAX_DONE = 60
    }
}

/**
 * 진행 중인 이동. 서비스가 자주 쓰고 프로세스 재시작 시 동기적으로 읽어야 하므로 AtomicFile을 쓴다.
 */
class ActiveTripStore(context: Context) {
    private val file = AtomicFile(File(context.filesDir, "active_trip.json"))

    @Synchronized
    fun load(): ActiveTrip? = runCatching {
        if (!file.baseFile.exists()) return null
        AppJson.decodeFromString(ActiveTrip.serializer(), file.readFully().decodeToString())
    }.onFailure { Log.w(TAG, "active trip unreadable, discarding", it); clear() }.getOrNull()

    @Synchronized
    fun save(trip: ActiveTrip) {
        val out = file.startWrite()
        try {
            out.write(AppJson.encodeToString(ActiveTrip.serializer(), trip).encodeToByteArray())
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            Log.w(TAG, "save failed", e)
        }
    }

    @Synchronized
    fun clear() = file.delete()

    private companion object { const val TAG = "ActiveTripStore" }
}
