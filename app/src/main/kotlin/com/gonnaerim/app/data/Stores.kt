package com.gonnaerim.app.data

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.gonnaerim.app.domain.AlertSettings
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
        val stopsBefore = intPreferencesKey("stops_before")
        val minutesBefore = intPreferencesKey("minutes_before")
        val alarmSound = booleanPreferencesKey("alarm_sound")
        val speak = booleanPreferencesKey("speak")
        val onboarding = booleanPreferencesKey("onboarding_done")
        val favorites = stringPreferencesKey("favorites")
        val recents = stringPreferencesKey("recents")
    }

    private val listSer = ListSerializer(SavedTrip.serializer())

    val settings: Flow<UserSettings> = context.dataStore.data.map { p ->
        UserSettings(
            alerts = AlertSettings(
                stopsBefore = p[K.stopsBefore] ?: 1,
                minutesBefore = p[K.minutesBefore] ?: 3,
                alarmSound = p[K.alarmSound] ?: true,
                speak = p[K.speak] ?: true,
            ),
            onboardingDone = p[K.onboarding] ?: false,
        )
    }

    val favorites: Flow<List<SavedTrip>> = context.dataStore.data.map { decode(it[K.favorites]) }
    val recents: Flow<List<SavedTrip>> = context.dataStore.data.map { decode(it[K.recents]) }

    private fun decode(s: String?): List<SavedTrip> =
        if (s.isNullOrBlank()) emptyList() else runCatching { AppJson.decodeFromString(listSer, s) }.getOrDefault(emptyList())

    suspend fun updateAlerts(a: AlertSettings) = context.dataStore.edit {
        it[K.stopsBefore] = a.stopsBefore
        it[K.minutesBefore] = a.minutesBefore
        it[K.alarmSound] = a.alarmSound
        it[K.speak] = a.speak
    }

    suspend fun setOnboardingDone() = context.dataStore.edit { it[K.onboarding] = true }

    suspend fun toggleFavorite(t: SavedTrip) = context.dataStore.edit { p ->
        val list = decode(p[K.favorites])
        val exists = list.any { it.routeKey == t.routeKey }
        val next = if (exists) list.filterNot { it.routeKey == t.routeKey } else (list + t).takeLast(MAX_FAVORITES)
        p[K.favorites] = AppJson.encodeToString(listSer, next)
    }

    suspend fun removeFavorite(id: String) = context.dataStore.edit { p ->
        p[K.favorites] = AppJson.encodeToString(listSer, decode(p[K.favorites]).filterNot { it.id == id })
    }

    suspend fun addRecent(t: SavedTrip) = context.dataStore.edit { p ->
        val list = decode(p[K.recents]).filterNot { it.routeKey == t.routeKey }
        p[K.recents] = AppJson.encodeToString(listSer, (listOf(t) + list).take(MAX_RECENTS))
    }

    suspend fun clearRecents() = context.dataStore.edit { it.remove(K.recents) }

    companion object {
        const val MAX_FAVORITES = 12
        const val MAX_RECENTS = 8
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
