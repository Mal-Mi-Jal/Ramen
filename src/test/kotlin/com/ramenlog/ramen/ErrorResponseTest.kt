package com.ramenlog.ramen

import com.ramenlog.ramen.api.auth.security.JwtProvider
import com.ramenlog.ramen.domain.restaurant.Restaurant
import com.ramenlog.ramen.domain.restaurant.RestaurantRepository
import com.ramenlog.ramen.domain.review.Review
import com.ramenlog.ramen.domain.review.ReviewRepository
import com.ramenlog.ramen.domain.user.User
import com.ramenlog.ramen.domain.user.UserRepository
import com.ramenlog.ramen.domain.visit.VerificationStatus
import com.ramenlog.ramen.domain.visit.VisitVerification
import com.ramenlog.ramen.domain.visit.VisitVerificationRepository
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.whenever
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.LocalDateTime
import java.util.UUID

/**
 * 진짜 서버(톰캣)를 띄우고 HTTP로 요청해서, 에러마다 상태 코드·code·message가 맞는지 본다.
 *
 * MockMvc가 아니라 진짜 서버인 이유: 처리기가 없는 예외는 톰캣이 /error로 한 번 더 요청을 보내는데,
 * 그 요청이 Security에 막혀 "빈 403"이 되는 문제는 진짜 서버에서만 보인다.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = [
        "spring.datasource.url=jdbc:h2:mem:errors;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.hikari.connection-init-sql=SELECT 1",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false", // 마이그레이션 SQL은 PostgreSQL용이라 H2에서는 엔티티로 만든다
        "spring.jpa.show-sql=false",
        "jwt.secret=test-secret-key-for-unit-test-only-32bytes!!",
        "kakao.api.key=not-used",
        "verification.radius-meters=100", // 기본값(50)과 다르게 두어 메시지가 설정을 따르는지 본다
    ]
)
class ErrorResponseTest {

    @LocalServerPort var port: Int = 0
    @Autowired lateinit var json: ObjectMapper
    @Autowired lateinit var jwtProvider: JwtProvider
    @Autowired lateinit var passwordEncoder: PasswordEncoder
    @Autowired lateinit var userRepository: UserRepository
    @Autowired lateinit var verificationRepository: VisitVerificationRepository
    @Autowired lateinit var reviewRepository: ReviewRepository
    @MockitoSpyBean lateinit var restaurantRepository: RestaurantRepository

    private val http = HttpClient.newHttpClient()
    private lateinit var me: User
    private lateinit var other: User
    private lateinit var shop: Restaurant

    @BeforeEach
    fun setUp() {
        me = userRepository.save(User(email = "me@test.com", passwordHash = passwordEncoder.encode("password1")!!, nickname = "나"))
        other = userRepository.save(User(email = "other@test.com", passwordHash = "x", nickname = "남"))
        shop = restaurantRepository.save(
            Restaurant(kakaoPlaceId = "p1", name = "라멘집", address = "서울", latitude = 37.5665, longitude = 126.9780)
        )
    }

    @AfterEach
    fun cleanUp() {
        reviewRepository.deleteAll()
        verificationRepository.deleteAll()
        restaurantRepository.deleteAll()
        userRepository.deleteAll()
    }

    private data class Result(val status: Int, val raw: String, val body: JsonNode?)

    private fun call(method: String, path: String, body: String? = null, user: User? = null, token: String? = null): Result {
        val builder = HttpRequest.newBuilder(URI("http://localhost:$port$path"))
            .header("Content-Type", "application/json")
            .method(method, body?.let { HttpRequest.BodyPublishers.ofString(it) } ?: HttpRequest.BodyPublishers.noBody())
        val bearer = token ?: user?.let { jwtProvider.createAccessToken(it.id!!, it.email) }
        bearer?.let { builder.header("Authorization", "Bearer $it") }
        val response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString())
        val raw = response.body()
        return Result(response.statusCode(), raw, if (raw.isBlank()) null else json.readTree(raw))
    }

    /** 모든 에러 응답은 { success: false, code, message } 모양이어야 한다 */
    private fun assertError(status: Int, code: String, actual: Result): String {
        assertEquals("$status $code", "${actual.status} ${actual.body?.path("code")?.asString("(code 없음)") ?: "(빈 응답)"}", actual.raw)
        assertFalse(actual.body!!.path("success").asBoolean(true))
        val message = actual.body.path("message").asString("")
        assertTrue(message.isNotBlank(), "message가 비어 있음")
        return message
    }

    private fun verification(owner: User, status: VerificationStatus = VerificationStatus.PENDING, verifiedAt: LocalDateTime? = null) =
        verificationRepository.save(
            VisitVerification(user = owner, restaurant = shop, enteredAt = LocalDateTime.now(), status = status, verifiedAt = verifiedAt)
        )

    private fun review(owner: User) = reviewRepository.save(
        Review(
            user = owner, restaurant = shop, rating = 5, revisitIntention = true,
            verification = verification(owner, VerificationStatus.VERIFIED, LocalDateTime.now())
        )
    )

    private val reviewBody = """{"rating":3,"content":"수정","revisit_intention":true}"""
    private val atShop = """{"latitude":37.5665,"longitude":126.9780}"""
    private fun signup(email: String, nickname: String, password: String = "password1") =
        call("POST", "/auth/signup", """{"email":"$email","password":"$password","nickname":"$nickname"}""")

    // ---------- 401: 누구인지 모름 ----------

    @Test
    fun `토큰 없이 로그인이 필요한 API를 부르면 401`() {
        assertError(401, "UNAUTHORIZED", call("GET", "/users/me"))
        assertError(401, "UNAUTHORIZED", call("GET", "/users/me", token = "broken.token.value"))
    }

    @Test
    fun `비밀번호가 틀리거나 없는 계정이면 똑같이 401`() {
        val wrongPassword = call("POST", "/auth/login", """{"email":"me@test.com","password":"wrong"}""")
        val noAccount = call("POST", "/auth/login", """{"email":"nobody@test.com","password":"wrong"}""")
        assertError(401, "LOGIN_FAILED", wrongPassword)
        // 계정이 있는지 없는지 알 수 없게 응답이 완전히 같아야 한다
        assertEquals(wrongPassword.raw, noAccount.raw)
    }

    @Test
    fun `못 쓰는 토큰으로 재발급이나 로그아웃을 하면 401`() {
        assertError(401, "INVALID_TOKEN", call("POST", "/auth/refresh", """{"refresh_token":"broken"}"""))
        assertError(401, "INVALID_TOKEN", call("POST", "/auth/logout", token = "broken"))
    }

    @Test
    fun `이메일이 길어도 로그인된다`() {
        // 토큰 안에 이메일이 들어가서, refresh_token 칸이 255자일 때는 긴 이메일이면 저장하다 실패했다
        val email = "a".repeat(60) + "@test.com"
        assertEquals(201, signup(email, "긴이메일").status)
        val result = call("POST", "/auth/login", """{"email":"$email","password":"password1"}""")
        assertEquals(200, result.status, result.raw)
    }

    // ---------- 403: 누구인지는 알지만 권한이 없음 ----------

    @Test
    fun `남의 리뷰를 고치거나 지우면 403`() {
        val id = review(other).id
        assertError(403, "NOT_REVIEW_OWNER", call("PATCH", "/reviews/$id", reviewBody, me))
        assertError(403, "NOT_REVIEW_OWNER", call("DELETE", "/reviews/$id", user = me))
    }

    @Test
    fun `남의 방문 인증을 완료하려 하면 403`() {
        val id = verification(other).id
        assertError(403, "NOT_VERIFICATION_OWNER", call("POST", "/verifications/$id/verify", atShop, me))
    }

    // ---------- 404: 없는 것 ----------

    @Test
    fun `없는 가게는 어느 API에서든 404`() {
        val none = UUID.randomUUID()
        assertError(404, "RESTAURANT_NOT_FOUND", call("GET", "/restaurants/$none"))
        assertError(404, "RESTAURANT_NOT_FOUND", call("POST", "/restaurants/$none/favorite", user = me))
    }

    @Test
    fun `없는 리뷰, 방문 인증, 방문 기록은 404`() {
        val none = UUID.randomUUID()
        assertError(404, "REVIEW_NOT_FOUND", call("DELETE", "/reviews/$none", user = me))
        assertError(404, "VERIFICATION_NOT_FOUND", call("POST", "/verifications/$none/verify", atShop, me))
        assertError(404, "VISIT_HISTORY_NOT_FOUND", call("GET", "/restaurants/${shop.id}/visit-history/me", user = me))
    }

    // ---------- 409: 이미 있음 ----------

    @Test
    fun `이미 있는 이메일이나 닉네임으로 가입하면 409`() {
        assertError(409, "DUPLICATE_EMAIL", signup("me@test.com", "새이름"))
        assertError(409, "DUPLICATE_NICKNAME", signup("new@test.com", "나"))
    }

    @Test
    fun `이미 완료된 인증을 다시 완료하면 409`() {
        val id = verification(me, VerificationStatus.VERIFIED, LocalDateTime.now()).id
        assertError(409, "ALREADY_VERIFIED", call("POST", "/verifications/$id/verify", atShop, me))
    }

    // ---------- 400: 입력이 잘못됨 ----------

    @Test
    fun `가입 입력값이 틀리면 400과 함께 이유를 알려 준다`() {
        assertEquals("닉네임은 최대 20자까지 가능합니다.", assertError(400, "INVALID_INPUT", signup("new@test.com", "가".repeat(21))))
        assertEquals("올바른 이메일 형식이 아닙니다.", assertError(400, "INVALID_INPUT", signup("이메일아님", "새이름")))
    }

    @Test
    fun `본문이 깨졌거나 필수 값이 빠지면 400`() {
        assertError(400, "INVALID_INPUT", call("POST", "/auth/login", """{"email":"""))
        assertError(400, "INVALID_INPUT", call("POST", "/auth/login", """{"email":"me@test.com"}"""))
        assertError(400, "INVALID_INPUT", call("GET", "/restaurants/nearby"))
    }

    @Test
    fun `별점이 범위를 벗어나면 수정할 때도 INVALID_RATING`() {
        val id = review(me).id
        assertError(400, "INVALID_RATING", call("PATCH", "/reviews/$id", reviewBody.replace("3", "6"), me))
    }

    @Test
    fun `반경 밖 메시지는 설정한 반경을 따른다`() {
        val far = """{"restaurant_id":"${shop.id}","latitude":37.60,"longitude":127.05}"""
        val message = assertError(400, "OUT_OF_RANGE", call("POST", "/verifications/enter", far, me))
        assertTrue(message.contains("100m"), message)
    }

    @Test
    fun `컨트롤러 전에 거부된 요청도 로그인 오류로 바뀌지 않는다`() {
        // 주소에 //가 있으면 Security 방화벽이 400으로 거부하고 톰캣이 /error로 다시 보낸다
        assertEquals(400, call("GET", "/restaurants//nearby").status)
    }

    // ---------- 405·500 ----------

    @Test
    fun `없는 메서드로 부르면 405`() {
        assertError(405, "METHOD_NOT_ALLOWED", call("GET", "/auth/login"))
    }

    @Test
    fun `예상 못 한 오류는 500이고 내부 사정은 응답에 안 나온다`() {
        doThrow(IllegalStateException("비밀: DB 비번 틀림")).whenever(restaurantRepository).findById(any())
        val result = call("GET", "/restaurants/${shop.id}")
        assertError(500, "INTERNAL_ERROR", result)
        assertFalse(result.raw.contains("비밀"), result.raw)
    }
}
