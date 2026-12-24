package com.ramenlog.ramen.util

import kotlin.math.pow

/** 위경도로 만든 네모 범위 */
data class BoundingBox(
    val minLatitude: Double,
    val maxLatitude: Double,
    val minLongitude: Double,
    val maxLongitude: Double,
)

object LocationUtils {

    private const val EARTH_RADIUS_METERS = 6371000.0

    /**
     * 기준점에서 radiusMeters 안의 모든 곳을 빠짐없이 담는 네모. DB에서 먼저 거를 때 쓴다.
     * 네모의 모서리는 반경보다 멀어서, 정확한 거리는 calculateDistance로 한 번 더 확인해야 한다.
     */
    fun boundingBox(latitude: Double, longitude: Double, radiusMeters: Double): BoundingBox {
        val angle = radiusMeters / EARTH_RADIUS_METERS // 지구 중심에서 본 각도(라디안)
        val dLat = Math.toDegrees(angle) + MARGIN_DEGREES
        // 위도가 높을수록 경도 1도의 길이가 짧아져 더 넓게 잡아야 한다.
        // 흔히 쓰는 angle / cos(위도)는 실제보다 조금 좁아서 경계의 가게가 빠질 수 있다
        val ratio = kotlin.math.sin(angle) / kotlin.math.cos(Math.toRadians(latitude))
        val dLng = if (ratio in 0.0..1.0) Math.toDegrees(kotlin.math.asin(ratio)) + MARGIN_DEGREES else 180.0

        val minLng = longitude - dLng
        val maxLng = longitude + dLng
        // 극지방이거나 날짜 변경선(경도 180도)에 걸치면 경도로는 거르지 않는다
        val wraps = dLng >= 180.0 || minLng < -180.0 || maxLng > 180.0
        return BoundingBox(
            minLatitude = latitude - dLat,
            maxLatitude = latitude + dLat,
            minLongitude = if (wraps) -180.0 else minLng,
            maxLongitude = if (wraps) 180.0 else maxLng,
        )
    }

    // 소수 계산 오차로 경계의 가게가 빠지지 않게 두는 여유 (약 0.1mm)
    private const val MARGIN_DEGREES = 1e-9

    fun calculateDistance(
        lat1: Double,
        lon1: Double,
        lat2: Double,
        lon2: Double
    ): Double {

        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)

        val a =
            kotlin.math.sin(dLat / 2).pow(2) +
                    kotlin.math.cos(Math.toRadians(lat1)) *
                    kotlin.math.cos(Math.toRadians(lat2)) *
                    kotlin.math.sin(dLon / 2).pow(2)

        val c =
            2 * kotlin.math.atan2(
                kotlin.math.sqrt(a),
                kotlin.math.sqrt(1 - a)
            )

        return EARTH_RADIUS_METERS * c
    }
}