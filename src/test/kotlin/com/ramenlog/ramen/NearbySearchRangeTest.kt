package com.ramenlog.ramen

import com.ramenlog.ramen.api.application.shop.RestaurantService
import com.ramenlog.ramen.domain.favorite.FavoriteRestaurantRepository
import com.ramenlog.ramen.domain.restaurant.Restaurant
import com.ramenlog.ramen.domain.restaurant.RestaurantRepository
import com.ramenlog.ramen.domain.review.ReviewRepository
import jakarta.persistence.EntityManager
import org.hibernate.SessionFactory
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * 주변 가게 조회가 20km 안의 가게만 돌려주는지, 그리고 먼 가게는 DB에서 아예 읽지 않는지 본다.
 * 예전 코드: findAll()로 전국 가게를 모두 읽은 뒤 서버 메모리에서 걸렀다.
 */
@DataJpaTest(
    properties = [
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false", // 마이그레이션 SQL은 PostgreSQL용이라 H2에서는 엔티티로 만든다
        "spring.jpa.show-sql=false",
        "spring.jpa.properties.hibernate.generate_statistics=true",
    ]
)
class NearbySearchRangeTest {

    @Autowired lateinit var em: EntityManager
    @Autowired lateinit var restaurantRepository: RestaurantRepository
    @Autowired lateinit var reviewRepository: ReviewRepository
    @Autowired lateinit var favoriteRestaurantRepository: FavoriteRestaurantRepository

    private val baseLat = 37.5665
    private val baseLng = 126.9780

    /** 기준점에서 bearing(북 0도, 동 90도) 방향으로 meters만큼 떨어진 곳에 가게를 만든다 */
    private fun shop(name: String, bearing: Double, meters: Double) {
        val d = meters / 6371000.0
        val b = Math.toRadians(bearing)
        val lat1 = Math.toRadians(baseLat)
        val lat2 = asin(sin(lat1) * cos(d) + cos(lat1) * sin(d) * cos(b))
        val dLng = atan2(sin(b) * sin(d) * cos(lat1), cos(d) - sin(lat1) * sin(lat2))
        em.persist(
            Restaurant(
                kakaoPlaceId = name, name = name, address = "주소",
                latitude = Math.toDegrees(lat2), longitude = baseLng + Math.toDegrees(dLng),
            )
        )
    }

    @Test
    fun `20km 안의 가게만 가까운 순으로 나오고 먼 가게는 읽지 않는다`() {
        val directions = mapOf("북" to 0.0, "동" to 90.0, "남" to 180.0, "서" to 270.0)
        directions.forEach { (name, bearing) ->
            shop("$name 바로 안", bearing, 19_990.0)
            shop("$name 바로 밖", bearing, 20_100.0)
        }
        shop("가까운 곳", 45.0, 300.0)
        // 네모(위경도 범위) 안이지만 원(20km) 밖인 모서리 → 마지막 거리 계산에서 빠져야 한다
        shop("모서리", 45.0, 25_000.0)
        repeat(50) { shop("부산 $it", 143.0, 325_000.0 + it) }
        em.flush()
        em.clear()

        val stats = em.entityManagerFactory.unwrap(SessionFactory::class.java).statistics
        stats.clear()
        val service = RestaurantService(
            "test-key", restaurantRepository, reviewRepository, favoriteRestaurantRepository
        )
        val result = service.searchNearbyRamenShops(baseLat, baseLng).data.restaurants

        assertEquals("가까운 곳", result.first().name)
        assertEquals(directions.keys.map { "$it 바로 안" }.toSet() + "가까운 곳", result.map { it.name }.toSet())
        assertEquals(result.map { it.distanceMeters }.sortedBy { it }, result.map { it.distanceMeters })
        // 20km 안 5곳 + 네모 모서리 1곳만 읽는다 (예전 코드는 60곳 전부)
        assertEquals(6, stats.entityLoadCount, "DB에서 읽은 가게 수")
    }
}
