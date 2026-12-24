package com.ramenlog.ramen.api.common

/** 모든 에러 응답의 모양 */
data class ErrorResponse(
    val code: String,
    val message: String,
    val success: Boolean = false
) {
    constructor(errorCode: ErrorCode, message: String = errorCode.message) : this(errorCode.name, message)
}
