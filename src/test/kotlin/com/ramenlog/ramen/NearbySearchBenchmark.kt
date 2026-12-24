package com.ramenlog.ramen

import com.ramenlog.ramen.api.application.shop.RestaurantService
import com.ramenlog.ramen.domain.favorite.FavoriteRestaurantRepository
import com.ramenlog.ramen.domain.restaurant.Restaurant
import com.ramenlog.ramen.domain.restaurant.RestaurantRepository
import com.ramenlog.ramen.domain.review.ReviewRepository
import com.ramenlog.ramen.util.LocationUtils
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.jdbc.core.JdbcTemplate

/**
 * 주변 가게 조회 속도 재기. 평소 테스트에서는 돌지 않는다.
 * 비어 있는 PostgreSQL에서 NEARBY_BENCH=true 로만 실행한다. 가게 표를 비우고 가짜 가게로 채우므로,
 * 가짜가 아닌 가게가 하나라도 있으면 아무것도 지우지 않고 멈춘다.
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "NEARBY_BENCH", matches = "true")
class NearbySearchBenchmark {

    @Autowired lateinit var jdbc: JdbcTemplate
    @Autowired lateinit var restaurants: RestaurantRepository
    @Autowired lateinit var reviews: ReviewRepository
    @Autowired lateinit var favorites: FavoriteRestaurantRepository

    private val lat = 37.5665
    private val lng = 126.9780

    /** 예전처럼 가게를 모두 읽는 저장소. 나머지 코드는 똑같이 둔다 */
    private class ReadAll(private val real: RestaurantRepository) : RestaurantRepository by real {
        override fun findByLatitudeBetweenAndLongitudeBetween(
            minLatitude: Double, maxLatitude: Double, minLongitude: Double, maxLongitude: Double,
        ): List<Restaurant> = real.findAll()
    }

    /** 가게 count곳: seoulPercent%는 서울 중심 약 15km 네모에, 나머지는 전국 네모에 고르게 */
    private fun seed(count: Int, seoulPercent: Int) {
        jdbc.execute("truncate restaurants cascade")
        jdbc.queryForObject("select setseed(0.42)::text", String::class.java)
        jdbc.update(
            """
            insert into restaurants(id, kakao_place_id, name, address, latitude, longitude, created_at)
            select gen_random_uuid(), 'bench-' || i, '라멘집 ' || i, '주소',
                   case when i % 100 < ? then 37.5665 + (random() - 0.5) * 0.27 else 34.5 + random() * 3.5 end,
                   case when i % 100 < ? then 126.978 + (random() - 0.5) * 0.34 else 126.5 + random() * 2.8 end,
                   now()
            from generate_series(1, ?) i
            """, seoulPercent, seoulPercent, count
        )
        jdbc.execute("analyze restaurants")
    }

    private fun service(repo: RestaurantRepository) = RestaurantService("not-used", repo, reviews, favorites)

    @Test
    fun `전부 읽기와 범위만 읽기 비교`() {
        val realShops = jdbc.queryForObject(
            "select count(*) from restaurants where kakao_place_id not like 'bench-%'", Long::class.java
        )
        check(realShops == 0L) { "진짜 가게 데이터가 있는 DB라 멈춤 (${realShops}곳)" }

        val old = service(ReadAll(restaurants))
        val new = service(restaurants)
        for ((count, seoul) in listOf(1_000 to 10, 10_000 to 10, 10_000 to 50)) {
            seed(count, seoul)
            assertEquals(
                old.searchNearbyRamenShops(lat, lng).data.restaurants.map { it.id },
                new.searchNearbyRamenShops(lat, lng).data.restaurants.map { it.id },
                "결과가 같아야 한다"
            )
            val box = LocationUtils.boundingBox(lat, lng, 20_000.0)
            val read = restaurants.findByLatitudeBetweenAndLongitudeBetween(
                box.minLatitude, box.maxLatitude, box.minLongitude, box.maxLongitude
            ).size
            val times = listOf(old, new).map { mutableListOf<Double>() }
            repeat(WARMUP + ROUNDS) { round ->
                listOf(old, new).forEachIndexed { i, s ->
                    val start = System.nanoTime()
                    s.searchNearbyRamenShops(lat, lng)
                    if (round >= WARMUP) times[i] += (System.nanoTime() - start) / 1e6
                }
            }
            val (o, n) = times.map { it.sorted()[ROUNDS / 2] }
            println("[측정] 가게 $count 곳(서울 $seoul%%): 읽은 가게 $count -> $read, 중앙값 %.1fms -> %.1fms".format(o, n))
            // DB 안에서 걸린 시간만, 인덱스가 있을 때와 없을 때
            val sql = "explain (analyze, buffers) select * from restaurants where latitude between " +
                "${box.minLatitude} and ${box.maxLatitude} and longitude between ${box.minLongitude} and ${box.maxLongitude}"
            for (index in listOf("없음", "있음")) {
                if (index == "있음") {
                    jdbc.execute("create index bench_location_idx on restaurants (latitude, longitude)")
                    jdbc.execute("analyze restaurants")
                }
                jdbc.execute { c: java.sql.Connection ->
                    c.createStatement().use { st ->
                        var best = Double.MAX_VALUE; var plan = ""
                        repeat(20) {
                            val lines = mutableListOf<String>()
                            st.executeQuery(sql).use { rs -> while (rs.next()) lines += rs.getString(1) }
                            best = minOf(best, lines.last { "Execution Time" in it }.filter { it.isDigit() || it == '.' }.toDouble())
                            plan = lines.first().substringBefore(" on ").substringBefore(" using ")
                        }
                        println("[측정]   DB 실행 시간(가장 빠른 값) 인덱스 $index: %.2fms ($plan)".format(best))
                    }
                }
            }
            jdbc.execute("drop index bench_location_idx")
        }
    }

    companion object {
        const val WARMUP = 60
        const val ROUNDS = 101
    }
}
