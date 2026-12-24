package com.ramenlog.ramen.api.common

import org.springframework.beans.TypeMismatchException
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatusCode
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.context.request.WebRequest
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler

/**
 * 컨트롤러까지 들어온 요청의 예외를 모두 ErrorResponse로 바꾼다.
 * 로그인 확인(Security 필터)에서 막힌 요청은 여기까지 오지 않아서 SecurityErrorHandler가 맡는다.
 *
 * 부모(ResponseEntityExceptionHandler)가 Spring이 던지는 예외(검증 실패, 깨진 본문, 405 등)를 잡아 준다.
 */
@RestControllerAdvice
class GlobalExceptionHandler : ResponseEntityExceptionHandler() {

    @ExceptionHandler(BusinessException::class)
    fun handleBusiness(e: BusinessException): ResponseEntity<ErrorResponse> =
        ResponseEntity.status(e.errorCode.status).body(ErrorResponse(e.errorCode, e.message))

    /** page=0, 없는 status 값처럼 라이브러리가 거부한 입력. 원래 메시지에는 클래스 이름 등이 있어 로그에만 남긴다 */
    @ExceptionHandler(IllegalArgumentException::class)
    fun handleIllegalArgument(e: IllegalArgumentException): ResponseEntity<ErrorResponse> {
        logger.warn("잘못된 인자", e)
        return ResponseEntity.badRequest().body(ErrorResponse(ErrorCode.INVALID_INPUT))
    }

    /** 예상 못 한 오류: 원인은 로그에만 남기고, 응답에는 내부 사정을 싣지 않는다 */
    @ExceptionHandler(Exception::class)
    fun handleUnexpected(e: Exception): ResponseEntity<ErrorResponse> {
        logger.error("처리하지 못한 예외", e)
        return ResponseEntity.internalServerError().body(ErrorResponse(ErrorCode.INTERNAL_ERROR))
    }

    /** @Valid 검증 실패: DTO에 적어 둔 메시지("닉네임은 최대 20자…")를 그대로 알려 준다 */
    override fun handleMethodArgumentNotValid(
        ex: MethodArgumentNotValidException, headers: HttpHeaders, status: HttpStatusCode, request: WebRequest
    ): ResponseEntity<Any>? {
        val message = ex.bindingResult.fieldErrors.firstOrNull()?.defaultMessage ?: ErrorCode.INVALID_INPUT.message
        return ResponseEntity.status(status).headers(headers).body(ErrorResponse(ErrorCode.INVALID_INPUT, message))
    }

    /** 숫자나 UUID 자리에 다른 글자가 온 경우 */
    override fun handleTypeMismatch(
        ex: TypeMismatchException, headers: HttpHeaders, status: HttpStatusCode, request: WebRequest
    ): ResponseEntity<Any>? =
        ResponseEntity.status(status).headers(headers)
            .body(ErrorResponse(ErrorCode.INVALID_INPUT, "${ex.propertyName} 파라미터 값이 올바르지 않습니다."))

    /** 나머지 Spring 예외: 상태 코드는 Spring이 정한 그대로, 본문만 우리 모양으로 */
    override fun handleExceptionInternal(
        ex: Exception, body: Any?, headers: HttpHeaders, statusCode: HttpStatusCode, request: WebRequest
    ): ResponseEntity<Any>? {
        val errorCode = when {
            statusCode.is5xxServerError -> ErrorCode.INTERNAL_ERROR.also { logger.error("처리하지 못한 예외", ex) }
            statusCode.value() == 404 -> ErrorCode.NOT_FOUND
            statusCode.value() == 405 -> ErrorCode.METHOD_NOT_ALLOWED
            else -> ErrorCode.INVALID_INPUT
        }
        return ResponseEntity.status(statusCode).headers(headers).body(ErrorResponse(errorCode))
    }
}
