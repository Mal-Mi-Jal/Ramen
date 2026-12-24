package com.ramenlog.ramen.api.common

import org.springframework.http.HttpStatus

/** 에러의 HTTP 상태 코드와 기본 메시지를 한곳에 모은 표. 이름(name)이 응답의 code로 나간다. */
enum class ErrorCode(val status: HttpStatus, val message: String) {

    // 400: 입력이 잘못됨
    INVALID_INPUT(HttpStatus.BAD_REQUEST, "잘못된 요청입니다."),
    INVALID_RATING(HttpStatus.BAD_REQUEST, "별점은 1~5 사이여야 합니다."),
    EMPTY_COMMENT(HttpStatus.BAD_REQUEST, "댓글 내용을 입력해주세요."),
    OUT_OF_RANGE(HttpStatus.BAD_REQUEST, "라멘집 반경 밖에 있습니다."),
    RESTAURANT_MISMATCH(HttpStatus.BAD_REQUEST, "식당 정보가 일치하지 않습니다."),
    VERIFICATION_REQUIRED(HttpStatus.BAD_REQUEST, "방문 인증이 완료되지 않았습니다."),
    REVIEW_PERIOD_EXPIRED(HttpStatus.BAD_REQUEST, "리뷰 작성 가능 기간이 지났습니다."),

    // 401: 누구인지 확인이 안 됨
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "로그인이 필요합니다."),
    LOGIN_FAILED(HttpStatus.UNAUTHORIZED, "이메일 또는 비밀번호가 일치하지 않습니다."),
    INVALID_TOKEN(HttpStatus.UNAUTHORIZED, "유효하지 않거나 만료된 토큰입니다."),

    // 403: 누구인지는 알지만 권한이 없음
    FORBIDDEN(HttpStatus.FORBIDDEN, "권한이 없습니다."),
    NOT_REVIEW_OWNER(HttpStatus.FORBIDDEN, "본인 리뷰만 수정하거나 삭제할 수 있습니다."),
    NOT_COMMENT_OWNER(HttpStatus.FORBIDDEN, "본인 댓글만 수정하거나 삭제할 수 있습니다."),
    NOT_VERIFICATION_OWNER(HttpStatus.FORBIDDEN, "본인 인증만 가능합니다."),

    // 404: 없음
    NOT_FOUND(HttpStatus.NOT_FOUND, "요청한 주소를 찾을 수 없습니다."),
    USER_NOT_FOUND(HttpStatus.NOT_FOUND, "존재하지 않는 유저입니다."),
    RESTAURANT_NOT_FOUND(HttpStatus.NOT_FOUND, "식당을 찾을 수 없습니다."),
    VERIFICATION_NOT_FOUND(HttpStatus.NOT_FOUND, "방문 인증 정보가 없습니다."),
    VISIT_HISTORY_NOT_FOUND(HttpStatus.NOT_FOUND, "방문 기록이 없습니다."),
    REVIEW_NOT_FOUND(HttpStatus.NOT_FOUND, "리뷰를 찾을 수 없습니다."),
    COMMENT_NOT_FOUND(HttpStatus.NOT_FOUND, "댓글을 찾을 수 없습니다."),
    LIKE_NOT_FOUND(HttpStatus.NOT_FOUND, "추천하지 않은 리뷰입니다."),

    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "지원하지 않는 요청 방식입니다."),

    // 409: 지금 상태와 부딪힘 (이미 있음, 이미 함)
    DUPLICATE_EMAIL(HttpStatus.CONFLICT, "이미 사용중인 이메일입니다."),
    DUPLICATE_NICKNAME(HttpStatus.CONFLICT, "이미 사용중인 닉네임입니다."),
    ALREADY_VERIFIED(HttpStatus.CONFLICT, "이미 인증 완료된 방문입니다."),
    ALREADY_REVIEWED(HttpStatus.CONFLICT, "이미 리뷰를 작성했습니다."),
    ALREADY_LIKED(HttpStatus.CONFLICT, "이미 추천한 리뷰입니다."),
    CANNOT_LIKE_OWN(HttpStatus.CONFLICT, "본인 리뷰는 추천할 수 없습니다."),

    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "서버 오류가 발생했습니다. 잠시 후 다시 시도해주세요."),
}
