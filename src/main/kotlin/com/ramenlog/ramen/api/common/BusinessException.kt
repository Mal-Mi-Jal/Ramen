package com.ramenlog.ramen.api.common

/** 서비스가 "이 요청은 이런 이유로 안 된다"고 알릴 때 던지는 예외. 상태 코드는 ErrorCode가 정한다. */
class BusinessException(
    val errorCode: ErrorCode,
    override val message: String = errorCode.message
) : RuntimeException(message)
