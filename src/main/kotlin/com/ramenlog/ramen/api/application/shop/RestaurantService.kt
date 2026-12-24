package com.ramenlog.ramen.api.application.shop

import com.ramenlog.ramen.api.common.BusinessException
import com.ramenlog.ramen.api.common.ErrorCode
import com.ramenlog.ramen.api.shop.dto.KakaoPlaceDocument
import com.ramenlog.ramen.api.shop.dto.KakaoPlaceResponse
import com.ramenlog.ramen.api.shop.dto.NearbyRestaurantsResponse
import com.ramenlog.ramen.api.shop.dto.RestaurantData
import com.ramenlog.ramen.api.shop.dto.RestaurantDetailData
import com.ramenlog.ramen.api.shop.dto.RestaurantDetailResponse
import com.ramenlog.ramen.api.shop.dto.RestaurantResponse
import com.ramenlog.ramen.domain.favorite.FavoriteRestaurantRepository
import com.ramenlog.ramen.domain.restaurant.Restaurant
import com.ramenlog.ramen.domain.restaurant.RestaurantRepository
import com.ramenlog.ramen.domain.review.ReviewRepository
import com.ramenlog.ramen.domain.user.User
import com.ramenlog.ramen.util.LocationUtils
import org.springframework.beans.factory.annotation.Value
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.stereotype.Service
import org.springframework.web.reactive.function.client.WebClient
import java.util.UUID

@Service
class RestaurantService (
    @Value("\${kakao.api.key}")
    private val kakaoApiKey: String,
    private val restaurantRepository: RestaurantRepository,
    private val reviewRepository: ReviewRepository,
    private val favoriteRestaurantRepository: FavoriteRestaurantRepository
){
    private val webClient = WebClient.builder()
        .baseUrl("https://dapi.kakao.com")
        .build()

    fun searchNearbyRamenShops(
        latitude: Double,
        longitude: Double
    ): NearbyRestaurantsResponse {

        // 20km를 담는 네모 안의 가게만 DB에서 읽는다 (전국 가게를 모두 읽지 않게)
        val box = LocationUtils.boundingBox(latitude, longitude, NEARBY_RADIUS_METERS)
        val nearby = restaurantRepository
            .findByLatitudeBetweenAndLongitudeBetween(
                box.minLatitude,
                box.maxLatitude,
                box.minLongitude,
                box.maxLongitude
            )

            // 거리 계산
            .map { restaurant ->

                val distance =
                    LocationUtils.calculateDistance(
                        latitude,
                        longitude,
                        restaurant.latitude,
                        restaurant.longitude
                    )

                Pair(restaurant, distance)
            }

            // 네모의 모서리는 20km보다 멀 수 있어 정확한 거리로 한 번 더 거른다
            .filter { it.second <= NEARBY_RADIUS_METERS }

            // 가까운 순
            .sortedBy { it.second }

            // 최대 30개만
            .take(NEARBY_LIMIT)

        // 리뷰 수·평균 별점을 가게마다 따로 묻지 않고(30곳 × 2번) 한 번에 모아 온다
        val statsById = if (nearby.isEmpty()) {
            emptyMap()
        } else {
            reviewRepository
                .getReviewStatsByRestaurantIds(nearby.map { it.first.id!! })
                .associateBy { it.restaurantId }
        }

        val restaurants = nearby
            // Response 변환
            .map { (restaurant, distance) ->

                val stats = statsById[restaurant.id]
                val reviewCount = stats?.reviewCount ?: 0L
                val averageRating = stats?.averageRating ?: 0.0

                RestaurantResponse(
                    id = restaurant.id.toString(),
                    kakaoPlaceId = restaurant.kakaoPlaceId,
                    name = restaurant.name,
                    address = restaurant.address,
                    latitude = restaurant.latitude,
                    longitude = restaurant.longitude,
                    phone = restaurant.phone,
                    distanceMeters = distance.toInt(),
                    reviewCount = reviewCount.toInt(),
                    averageRating = averageRating
                )
            }

        return NearbyRestaurantsResponse(
            success = true,
            data = RestaurantData(
                restaurants = restaurants
            )
        )
    }

    private fun currentUserOrNull(): User? {

        val authentication =
            SecurityContextHolder.getContext().authentication

        if (
            authentication == null ||
            !authentication.isAuthenticated
        ) {
            return null
        }

        return authentication.principal as? User
    }

    fun getRestaurantDetail(
        restaurantId: UUID
    ): RestaurantDetailResponse {
        val user = currentUserOrNull()

        val restaurant =
            restaurantRepository.findById(restaurantId)
                .orElseThrow {
                    BusinessException(ErrorCode.RESTAURANT_NOT_FOUND)
                }

        val reviewCount =
            reviewRepository.countByRestaurantId(
                restaurant.id!!
            )

        val averageRating =
            reviewRepository.getAverageRating(
                restaurant.id!!
            ) ?: 0.0

        val revisitCount =
            reviewRepository
                .countByRestaurantIdAndRevisitIntentionTrue(
                    restaurant.id!!
                )

        val revisitRate =
            if (reviewCount == 0L) {
                0.0
            } else {
                revisitCount.toDouble() /
                        reviewCount.toDouble() * 100
            }

        val isFavorite =
            if(user == null){
                false
            }else{
                favoriteRestaurantRepository.existsByUserIdAndRestaurantId(
                    user.id!!,
                    restaurant.id!!
                )
            }

        return RestaurantDetailResponse(
            success = true,

            data = RestaurantDetailData(
                id = restaurant.id.toString(),

                kakaoPlaceId = restaurant.kakaoPlaceId,

                name = restaurant.name,

                address = restaurant.address,

                latitude = restaurant.latitude,

                longitude = restaurant.longitude,

                phone = restaurant.phone,

                reviewCount = reviewCount.toInt(),

                averageRating = averageRating,

                revisitRate = revisitRate,

                isFavorite = isFavorite
            )
        )
    }

    fun searchRestaurants(
        keyword: String,
        latitude: Double,
        longitude: Double
    ): NearbyRestaurantsResponse {

        if (keyword.trim().length < 2) {
            return NearbyRestaurantsResponse(
                success = true,
                data = RestaurantData(
                    restaurants = emptyList()
                )
            )
        }

        val dbRestaurants =
            restaurantRepository.findByNameContainingIgnoreCase(keyword)

        val dbResults = dbRestaurants.map { restaurant ->

            val reviewCount =
                reviewRepository.countByRestaurantId(
                    restaurant.id!!
                )

            val averageRating =
                reviewRepository.getAverageRating(
                    restaurant.id!!
                ) ?: 0.0

            val distance =
                LocationUtils.calculateDistance(
                    latitude,
                    longitude,
                    restaurant.latitude,
                    restaurant.longitude
                ).toInt()

            RestaurantResponse(
                id = restaurant.id.toString(),
                kakaoPlaceId = restaurant.kakaoPlaceId,
                name = restaurant.name,
                address = restaurant.address,
                latitude = restaurant.latitude,
                longitude = restaurant.longitude,
                phone = restaurant.phone,
                distanceMeters = distance,
                reviewCount = reviewCount.toInt(),
                averageRating = averageRating
            )
        }

        // 💡 이미 "라멘"이 포함된 검색어는 중복 키워드를 만들지 않음 (불필요한 API 호출 방지)
        val keywords = if (keyword.contains("라멘")) {
            listOf(keyword)
        } else {
            listOf(keyword, "$keyword 라멘", "$keyword 일본라멘")
        }

        val allDocuments = mutableListOf<KakaoPlaceDocument>()

        for (searchKeyword in keywords) {

            for (page in 1..3) {

                val response = webClient.get()
                    .uri { uriBuilder ->
                        uriBuilder
                            .path("/v2/local/search/keyword.json")
                            .queryParam("query", searchKeyword)
                            .queryParam("x", longitude)
                            .queryParam("y", latitude)
                            .queryParam("sort", "distance")
                            .queryParam("page", page)
                            .build()
                    }
                    .header("Authorization", "KakaoAK ${kakaoApiKey.trim()}")
                    .retrieve()
                    .bodyToMono(KakaoPlaceResponse::class.java)
                    .block()

                if (response != null) {
                    allDocuments.addAll(response.documents)

                    if (response.meta.isEnd) {
                        break
                    }
                }
            }
        }

        val restaurants = allDocuments

            // 중복 제거
            .distinctBy { it.id }

            // 라멘 관련 업종만 (카테고리 경로의 마지막 분류로 정확히 일치 비교)
            .filter {
                val lastCategory = it.categoryName?.split(">")?.lastOrNull()?.trim()
                lastCategory == "일본식라면" &&
                        (
                                it.placeName.contains(keyword, ignoreCase = true) ||
                                        it.placeName.replace(" ", "")
                                            .contains(keyword.replace(" ", ""), ignoreCase = true)
                                )
            }

            .map { place ->

                val savedRestaurant =
                    restaurantRepository.findByKakaoPlaceId(place.id)

                        ?: restaurantRepository.save(
                            Restaurant(
                                kakaoPlaceId = place.id,
                                name = place.placeName,
                                address =
                                    if (place.roadAddressName.isNotBlank())
                                        place.roadAddressName
                                    else
                                        place.addressName,
                                latitude = place.y.toDouble(),
                                longitude = place.x.toDouble(),
                                phone = place.phone
                            )
                        )

                val reviewCount =
                    reviewRepository.countByRestaurantId(
                        savedRestaurant.id!!
                    )

                val averageRating =
                    reviewRepository.getAverageRating(
                        savedRestaurant.id!!
                    ) ?: 0.0

                val distance =
                    LocationUtils.calculateDistance(
                        latitude,
                        longitude,
                        savedRestaurant.latitude,
                        savedRestaurant.longitude
                    ).toInt()

                RestaurantResponse(
                    id = savedRestaurant.id.toString(),
                    kakaoPlaceId = savedRestaurant.kakaoPlaceId,
                    name = savedRestaurant.name,
                    address = savedRestaurant.address,
                    latitude = savedRestaurant.latitude,
                    longitude = savedRestaurant.longitude,
                    phone = savedRestaurant.phone,
                    distanceMeters = distance,
                    reviewCount = reviewCount.toInt(),
                    averageRating = averageRating
                )
            }

        val mergedRestaurants =
            (dbResults + restaurants)
                .distinctBy { it.kakaoPlaceId }
                .sortedWith(
                    compareByDescending<RestaurantResponse> {
                        it.name.contains(keyword, ignoreCase = true)
                    }.thenBy {
                        it.distanceMeters ?: Int.MAX_VALUE
                    }
                )

        return NearbyRestaurantsResponse(
            success = true,
            data = RestaurantData(
                restaurants = mergedRestaurants
            )
        )
    }

    companion object {
        private const val NEARBY_RADIUS_METERS = 20_000.0
        private const val NEARBY_LIMIT = 30
    }
}
