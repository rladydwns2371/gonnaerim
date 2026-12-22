package com.gonnaerim.app.domain

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class GeoPoint(val lat: Double, val lon: Double)

private const val EARTH_RADIUS_M = 6_371_000.0

/** 두 좌표 사이의 대원 거리(m). */
fun distanceMeters(a: GeoPoint, b: GeoPoint): Double {
    val dLat = toRad(b.lat - a.lat)
    val dLon = toRad(b.lon - a.lon)
    val lat1 = toRad(a.lat)
    val lat2 = toRad(b.lat)
    val h = sin(dLat / 2) * sin(dLat / 2) + cos(lat1) * cos(lat2) * sin(dLon / 2) * sin(dLon / 2)
    return 2 * EARTH_RADIUS_M * atan2(sqrt(h), sqrt(1 - h))
}

/**
 * 선분 a→b 위로 p를 투영한다. 수도권 규모에서는 등장방형 근사로 충분하다.
 * @return 0..1 사이 비율 t 와 투영점까지의 거리(m)
 */
fun projectOntoSegment(p: GeoPoint, a: GeoPoint, b: GeoPoint): Pair<Double, Double> {
    val k = cos(toRad((a.lat + b.lat) / 2))
    val ax = a.lon * k; val ay = a.lat
    val bx = b.lon * k; val by = b.lat
    val px = p.lon * k; val py = p.lat
    val dx = bx - ax; val dy = by - ay
    val len2 = dx * dx + dy * dy
    val t = if (len2 == 0.0) 0.0 else (((px - ax) * dx + (py - ay) * dy) / len2).coerceIn(0.0, 1.0)
    val proj = GeoPoint(a.lat + (b.lat - a.lat) * t, a.lon + (b.lon - a.lon) * t)
    return t to distanceMeters(p, proj)
}

/** 도→라디안. java.lang.Math 대신(멀티플랫폼 대비). */
internal fun toRad(deg: Double): Double = deg * PI / 180.0
