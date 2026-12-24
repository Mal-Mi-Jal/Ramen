package com.ramenlog.ramen

import com.ramenlog.ramen.util.BoundingBox
import com.ramenlog.ramen.util.LocationUtils
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** DB에서 먼저 거르는 네모가 반경 안의 가게를 하나도 빠뜨리지 않는지 본다 (스프링·DB 없음) */
class BoundingBoxTest {

    private val radius = 20_000.0

    private fun BoundingBox.contains(lat: Double, lng: Double) =
        lat in minLatitude..maxLatitude && lng in minLongitude..maxLongitude

    /** (lat, lng)에서 bearing 방향으로 meters만큼 간 곳. 경도는 -180..180으로 맞춘다 */
    private fun move(lat: Double, lng: Double, bearing: Double, meters: Double): Pair<Double, Double> {
        val d = meters / 6371000.0
        val b = Math.toRadians(bearing)
        val lat1 = Math.toRadians(lat)
        val lat2 = asin(sin(lat1) * cos(d) + cos(lat1) * sin(d) * cos(b))
        val dLng = atan2(sin(b) * sin(d) * cos(lat1), cos(d) - sin(lat1) * sin(lat2))
        val lng2 = (lng + Math.toDegrees(dLng) + 540.0) % 360.0 - 180.0
        return Math.toDegrees(lat2) to lng2
    }

    @Test
    fun `어느 방향이든 반경 안의 곳은 모두 네모 안이다`() {
        // 서울, 부산, 적도, 남반구, 고위도, 북극 근처, 날짜 변경선
        val origins = listOf(
            37.5665 to 126.9780, 35.1796 to 129.0756, 0.0 to 0.0, -33.8688 to 151.2093,
            69.6492 to 18.9553, 89.95 to 10.0, 10.0 to 179.95, 10.0 to -179.95,
        )
        for ((lat, lng) in origins) {
            val box = LocationUtils.boundingBox(lat, lng, radius)
            for (step in 0 until 3600) {
                val (pLat, pLng) = move(lat, lng, step / 10.0, radius)
                assertTrue(box.contains(pLat, pLng), "($lat, $lng)에서 ${step / 10.0}도 방향이 네모 밖: $box")
            }
        }
    }

    @Test
    fun `한국에서는 네모가 필요 이상으로 넓지 않다`() {
        val box = LocationUtils.boundingBox(37.5665, 126.9780, radius)
        val north = LocationUtils.calculateDistance(37.5665, 126.9780, box.maxLatitude, 126.9780)
        val east = LocationUtils.calculateDistance(37.5665, 126.9780, 37.5665, box.maxLongitude)
        assertEquals(radius, north, 1.0)
        assertEquals(radius, east, 1.0)
    }
}
