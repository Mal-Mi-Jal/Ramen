package com.ramenlog.ramen

import com.ramenlog.ramen.api.application.review.ReviewService
import com.ramenlog.ramen.api.application.user.UserService
import com.ramenlog.ramen.api.application.verification.VerificationService
import com.ramenlog.ramen.api.application.verification.VisitCompletion
import com.ramenlog.ramen.domain.restaurant.Restaurant
import com.ramenlog.ramen.domain.restaurant.RestaurantRepository
import com.ramenlog.ramen.domain.review.Review
import com.ramenlog.ramen.domain.review.ReviewRepository
import com.ramenlog.ramen.domain.user.User
import com.ramenlog.ramen.domain.user.UserRepository
import com.ramenlog.ramen.domain.visit.VerificationStatus
import com.ramenlog.ramen.domain.visit.VisitVerification
import com.ramenlog.ramen.domain.visit.VisitVerificationRepository
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest
import org.springframework.context.annotation.Import
import java.time.LocalDateTime

/**
 * 추천을 받으면 프로필의 "받은 추천 수"도 같이 바뀌는지 본다.
 * 예전 코드: 추천은 review_likes에만 저장되는데 프로필은 아무도 올리지 않는 Review.likeCount를 더해서 늘 0이었다.
 */
@DataJpaTest(
    properties = [
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false", // 마이그레이션 SQL은 PostgreSQL용이라 H2에서는 엔티티로 만든다
        "spring.jpa.show-sql=false",
        "verification.required-stay-seconds=1200",
        "verification.radius-meters=50",
    ]
)
@Import(ReviewService::class, UserService::class, VerificationService::class, VisitCompletion::class)
class ReceivedLikeCountTest {

    @Autowired lateinit var reviewService: ReviewService
    @Autowired lateinit var userService: UserService
    @Autowired lateinit var userRepository: UserRepository
    @Autowired lateinit var restaurantRepository: RestaurantRepository
    @Autowired lateinit var verificationRepository: VisitVerificationRepository
    @Autowired lateinit var reviewRepository: ReviewRepository

    private fun user(name: String) = userRepository.save(User(email = "$name@test.com", passwordHash = "x", nickname = name))

    private fun receivedLikes(user: User) = userService.getMyProfile(user.email).data.received_like_count

    @Test
    fun `추천을 받거나 취소되면 받은 추천 수도 바뀐다`() {
        val writer = user("writer")
        val shop = restaurantRepository.save(
            Restaurant(kakaoPlaceId = "p", name = "라멘집", address = "서울", latitude = 37.5, longitude = 127.0)
        )
        val now = LocalDateTime.now()
        val review = reviewRepository.save(
            Review(
                user = writer, restaurant = shop, rating = 5, revisitIntention = true,
                verification = verificationRepository.save(
                    VisitVerification(user = writer, restaurant = shop, enteredAt = now, verifiedAt = now, status = VerificationStatus.VERIFIED)
                )
            )
        )
        val a = user("a")
        val b = user("b")
        assertEquals(0, receivedLikes(writer))

        reviewService.likeReview(review.id!!, a)
        assertEquals(2, reviewService.likeReview(review.id!!, b).data.likeCount.toInt())
        assertEquals(2, receivedLikes(writer))

        assertEquals(0, receivedLikes(a), "추천을 누른 사람의 수는 그대로여야 한다")

        reviewService.unlikeReview(review.id!!, a)
        assertEquals(1, receivedLikes(writer))
    }
}
