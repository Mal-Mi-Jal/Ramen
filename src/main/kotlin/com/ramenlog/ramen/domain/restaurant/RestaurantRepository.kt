package com.ramenlog.ramen.domain.restaurant

import org.springframework.data.jpa.repository.JpaRepository
import java.util.UUID

interface RestaurantRepository : JpaRepository<Restaurant, UUID> {
    fun findByKakaoPlaceId(kakaoPlaceId: String) : Restaurant?

    /** 위경도 네모 안의 가게. 가게 1만 곳까지 재 보니 (위도, 경도) 인덱스의 효과가 0.2ms 정도라 인덱스는 두지 않았다 */
    fun findByLatitudeBetweenAndLongitudeBetween(
        minLatitude: Double,
        maxLatitude: Double,
        minLongitude: Double,
        maxLongitude: Double,
    ): List<Restaurant>

    fun findByNameContainingIgnoreCase(keyword: String): List<Restaurant>
}