package com.ramenlog.ramen.api.application.auth

import com.ramenlog.ramen.api.common.BusinessException
import com.ramenlog.ramen.api.common.ErrorCode
import com.ramenlog.ramen.api.auth.dto.LoginRequest
import com.ramenlog.ramen.api.auth.dto.RefreshRequest
import com.ramenlog.ramen.api.auth.dto.SignupRequest
import com.ramenlog.ramen.api.auth.dto.TokenData
import com.ramenlog.ramen.api.auth.security.JwtProvider
import com.ramenlog.ramen.domain.user.User
import com.ramenlog.ramen.domain.user.UserRepository
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class AuthService (
    private val userRepository: UserRepository,
    private val jwtProvider: JwtProvider,
    private val passwordEncoder: PasswordEncoder
){

    @Transactional
    fun signup(request: SignupRequest){
        if(userRepository.findByEmail(request.email) != null){
            throw BusinessException(ErrorCode.DUPLICATE_EMAIL)
        }

        if(userRepository.findByNickname(request.nickname) != null){
            throw BusinessException(ErrorCode.DUPLICATE_NICKNAME)
        }

        val newUser = User(
            email = request.email,
            passwordHash = passwordEncoder.encode(request.password)!!,
            nickname = request.nickname
        )

        userRepository.save(newUser)
    }

    @Transactional
    fun login(request: LoginRequest): TokenData {
        val user = userRepository.findByEmail(request.email)
            ?: throw BusinessException(ErrorCode.LOGIN_FAILED)

        if (!passwordEncoder.matches(request.password, user.passwordHash)) {
            throw BusinessException(ErrorCode.LOGIN_FAILED)
        }

        val accessToken = jwtProvider.createAccessToken(user.id!!, user.email)
        // 2. 리프레시 토큰 굽기 (14일짜리)
        val refreshToken = jwtProvider.createRefreshToken(user.id!!, user.email)


        user.updateRefreshToken(refreshToken)
        userRepository.saveAndFlush(user)


        // 3. 가방에 이쁘게 담아서 던지기
        return TokenData(
            access_token = accessToken,
            refresh_token = refreshToken,
            expires_in = jwtProvider.getExpiresInSeconds()
        )
    }

    @Transactional
    fun logout(accessToken: String){
        val email = try {
            jwtProvider.getEmailFromAccessToken(accessToken)
        } catch (e: Exception) {
            throw BusinessException(ErrorCode.INVALID_TOKEN)
        }

        val user = userRepository.findByEmail(email)
            ?: throw BusinessException(ErrorCode.USER_NOT_FOUND)

        if (user.refreshToken == null) {
            throw BusinessException(ErrorCode.INVALID_TOKEN)
        }

        user.updateRefreshToken(null)
        userRepository.saveAndFlush(user)
        // 나중에 Redis 블랙리스트로 구현할 예정

        println("${user.nickname}님 로그아웃 완료!")
    }

    @Transactional
    fun refresh(request: RefreshRequest): TokenData {
        // 1. refresh_token에서 이메일 추출
        val email = try {
            jwtProvider.getEmailFromRefreshToken(request.refresh_token)
        } catch (e: Exception) {
            throw BusinessException(ErrorCode.INVALID_TOKEN)
        }

        // 2. 유저 조회
        val user = userRepository.findByEmail(email)
            ?: throw BusinessException(ErrorCode.USER_NOT_FOUND)

        // 3. DB에 저장된 refresh_token과 일치하는지 검증
        if (user.refreshToken != request.refresh_token) {
            throw BusinessException(ErrorCode.INVALID_TOKEN)
        }

        // 4. 새 access_token 발급
        val newAccessToken = jwtProvider.createAccessToken(user.id!!, user.email)

        // 5. refresh_token도 새로 발급 (rotation 방식 — 보안 강화)
        val newRefreshToken = jwtProvider.createRefreshToken(user.id!!, user.email)

        user.updateRefreshToken(newRefreshToken)
        userRepository.saveAndFlush(user)

        return TokenData(
            access_token = newAccessToken,
            refresh_token = newRefreshToken,
            expires_in = jwtProvider.getExpiresInSeconds()
        )
    }
}