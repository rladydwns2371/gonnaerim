package com.gonnaerim.app

import android.app.Application
import com.gonnaerim.app.data.ActiveTripStore
import com.gonnaerim.app.data.PrefsStore
import com.gonnaerim.app.domain.BusStops
import com.gonnaerim.app.domain.SubwayNetwork
import com.gonnaerim.app.notify.NotificationChannels
import com.gonnaerim.app.service.TripStatusHolder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async

/** 수동 의존성 컨테이너. 화면 수와 객체 그래프가 작아 DI 프레임워크를 쓰지 않는다. */
class GonnaerimApp : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    lateinit var prefs: PrefsStore private set
    lateinit var activeTrips: ActiveTripStore private set
    lateinit var network: Deferred<SubwayNetwork> private set
    /** 약 4MB라 앱을 켤 때가 아니라 내릴 곳을 찾기 시작할 때 읽는다. */
    val busStops: Deferred<BusStops> by lazy {
        appScope.async(Dispatchers.IO) { assets.open("busstops.bin").use { BusStops.parse(it.readBytes()) } }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        prefs = PrefsStore(this)
        activeTrips = ActiveTripStore(this)
        network = appScope.async(Dispatchers.IO) {
            assets.open("subway.json").bufferedReader().use { SubwayNetwork.parse(it.readText()) }
        }
        NotificationChannels.ensure(this)
        TripStatusHolder.restoreFrom(activeTrips)
    }

    companion object {
        lateinit var instance: GonnaerimApp private set
    }
}
