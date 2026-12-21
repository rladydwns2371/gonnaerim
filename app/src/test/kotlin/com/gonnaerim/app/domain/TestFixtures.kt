package com.gonnaerim.app.domain

/**
 * 테스트용 가상 노선망. 위도 0.009도 ≈ 1km.
 *   A선: a1 - a2 - X - a4  (북쪽으로 1km 간격)
 *   B선: b1 - X - b3 - b4  (동쪽으로 1km 간격, X에서 환승)
 */
object TestFixtures {
    const val LAT0 = 37.5
    const val LON0 = 127.0
    const val STEP = 0.009

    val json = """
    {"version":"test","attribution":"test",
     "stations":[
      {"id":"a1","name":"가산","lat":${LAT0},"lon":${LON0}},
      {"id":"a2","name":"나루","lat":${LAT0 + STEP},"lon":${LON0}},
      {"id":"x","name":"다리역","lat":${LAT0 + 2 * STEP},"lon":${LON0}},
      {"id":"a4","name":"라온","lat":${LAT0 + 3 * STEP},"lon":${LON0}},
      {"id":"b1","name":"마을","lat":${LAT0 + 2 * STEP},"lon":${LON0 - 0.0113}},
      {"id":"b3","name":"바다","lat":${LAT0 + 2 * STEP},"lon":${LON0 + 0.0113}},
      {"id":"b4","name":"사과","lat":${LAT0 + 2 * STEP},"lon":${LON0 + 0.0226}}
     ],
     "lines":[
      {"id":"A","name":"A선","color":"#FF0000","patterns":[["a1","a2","x","a4"]]},
      {"id":"B","name":"B선","color":"#0000FF","patterns":[["b1","x","b3","b4"]]}
     ]}
    """.trimIndent()

    val network: SubwayNetwork by lazy { SubwayNetwork.parse(json) }

    fun pointNorth(km: Double) = GeoPoint(LAT0 + STEP * km, LON0)
}
