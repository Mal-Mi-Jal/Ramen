package com.ramenlog.ramen.api.application.user

import com.ramenlog.ramen.api.common.BusinessException
import com.ramenlog.ramen.api.common.ErrorCode
import com.ramenlog.ramen.api.application.verification.VerificationService
import com.ramenlog.ramen.api.review.dto.PendingReviewData
import com.ramenlog.ramen.api.review.dto.PendingReviewResponse
import com.ramenlog.ramen.api.user.dto.MyProfileResponse
import com.ramenlog.ramen.api.user.dto.UpdateProfileRequest
import com.ramenlog.ramen.domain.review.ReviewLikeRepository
import com.ramenlog.ramen.domain.review.ReviewRepository
import com.ramenlog.ramen.domain.user.UserRepository
import com.ramenlog.ramen.domain.visit.VerificationStatus
import com.ramenlog.ramen.domain.visit.VisitHistoryRepository
import com.ramenlog.ramen.domain.visit.VisitVerificationRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Duration
import java.time.LocalDateTime

@Service
class UserService (
    private val userRepository: UserRepository,
    private val reviewRepository: ReviewRepository,
    private val reviewLikeRepository: ReviewLikeRepository,
    private val visitHistoryRepository: VisitHistoryRepository,
    private val visitVerificationRepository: VisitVerificationRepository,
    private val verificationService: VerificationService
){
    @Transactional(readOnly=true)
    fun getMyProfile(email: String): MyProfileResponse {

        val user = userRepository.findByEmail(email)
            ?: throw BusinessException(ErrorCode.USER_NOT_FOUND)

        val reviewCount =
            reviewRepository.countByUserId(
                user.id!!
            ).toInt()

        val visitCount =
            visitHistoryRepository.countByUserId(
                user.id!!
            ).toInt()

        val receivedLikeCount =
            reviewLikeRepository.countByReviewUserId(
                user.id!!
            ).toInt()

        return MyProfileResponse.fromWithStats(
            user,
            reviewCount,
            visitCount,
            receivedLikeCount
        )
    }

    @Transactional
    fun updateProfile(email : String, request: UpdateProfileRequest): MyProfileResponse{
        val user = userRepository.findByEmail(email)
            ?: throw BusinessException(ErrorCode.USER_NOT_FOUND)

        if(user.nickname != request.nickname && userRepository.findByNickname(request.nickname) != null){
            throw BusinessException(ErrorCode.DUPLICATE_NICKNAME)
        }

        user.updateProfile(request.nickname, request.profile_image_url)

        return MyProfileResponse.from(user)
    }

    // 읽기 전용이면 안 됨: 시간 지난 PENDING을 여기서 완료(UPDATE)하고 방문 기록도 남긴다
    @Transactional
    fun getPendingReviews(
        email: String
    ): PendingReviewResponse {

        val user =
            userRepository.findByEmail(email)
                ?: throw BusinessException(ErrorCode.USER_NOT_FOUND)

        val now =
            LocalDateTime.now()

        visitVerificationRepository
            .findByUserIdAndStatusOrderByEnteredAtDesc(
                user.id!!,
                VerificationStatus.PENDING
            )
            .forEach {
                verificationService.autoCompleteVerification(it)
            }

        val pending =

            visitVerificationRepository
                .findByUserIdAndStatusOrderByVerifiedAtDesc(
                    user.id!!,
                    VerificationStatus.VERIFIED
                )

                .filter {

                    it.reviewedAt == null

                }

                .filter {

                    val verifiedAt =
                        it.verifiedAt ?: return@filter false

                    verifiedAt.isAfter(
                        now.minusDays(3)
                    )

                }

                .map {

                    PendingReviewData(

                        verification_id = it.id!!,

                        restaurant_id = it.restaurant.id!!,

                        restaurant_name = it.restaurant.name,

                        days_left =

                            Duration.between(
                                now,
                                it.verifiedAt!!
                                    .plusDays(3)
                            ).toDays()

                    )

                }

        return PendingReviewResponse(

            success = true,

            data = pending

        )

    }
}