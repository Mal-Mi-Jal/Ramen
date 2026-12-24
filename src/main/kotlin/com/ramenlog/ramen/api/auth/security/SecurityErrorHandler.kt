package com.ramenlog.ramen.api.auth.security

import com.ramenlog.ramen.api.common.ErrorCode
import com.ramenlog.ramen.api.common.ErrorResponse
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.MediaType
import org.springframework.security.access.AccessDeniedException
import org.springframework.security.core.AuthenticationException
import org.springframework.security.web.AuthenticationEntryPoint
import org.springframework.security.web.access.AccessDeniedHandler
import org.springframework.stereotype.Component
import tools.jackson.databind.ObjectMapper

/**
 * Security 필터에서 막힌 요청의 응답. 컨트롤러 앞에서 끝나서 GlobalExceptionHandler가 못 잡는다.
 * 설정하지 않으면 Spring Security 기본값대로 로그인 안 한 요청도 "빈 403"이 된다.
 */
@Component
class SecurityErrorHandler(
    private val objectMapper: ObjectMapper
) : AuthenticationEntryPoint, AccessDeniedHandler {

    /** 로그인하지 않았거나 토큰이 잘못됨 → 401 */
    override fun commence(request: HttpServletRequest, response: HttpServletResponse, e: AuthenticationException) =
        write(response, ErrorCode.UNAUTHORIZED)

    /** 로그인은 했지만 권한이 없음 → 403 */
    override fun handle(request: HttpServletRequest, response: HttpServletResponse, e: AccessDeniedException) =
        write(response, ErrorCode.FORBIDDEN)

    private fun write(response: HttpServletResponse, errorCode: ErrorCode) {
        response.status = errorCode.status.value()
        response.contentType = MediaType.APPLICATION_JSON_VALUE
        response.characterEncoding = "UTF-8"
        response.writer.write(objectMapper.writeValueAsString(ErrorResponse(errorCode)))
    }
}
