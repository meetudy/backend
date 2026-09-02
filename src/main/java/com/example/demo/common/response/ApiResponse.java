package com.example.demo.common.response;

import com.example.demo.common.exception.ErrorCode;
import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 모든 API 응답의 봉투. 컨트롤러는 이걸 반환하고 {@code ResponseEntity} 는 쓰지 않는다 (CLAUDE.md §4).
 *
 * <pre>
 * 성공  HTTP 200  { "success": true,  "data": { ... } }
 * 실패  HTTP 4xx  { "success": false, "error": { "code": "...", "message": "..." } }
 * </pre>
 *
 * <b>HTTP 상태코드를 제대로 쓴다.</b> 에러를 전부 200 으로 내보내면 프론트가 axios/fetch 의
 * 기본 에러 처리를 못 쓰고, 무엇보다 모니터링에서 4xx/5xx 가 안 잡혀 <b>장애가 안 보인다.</b>
 * 상태코드는 {@link ErrorCode} 가 들고 있고 {@code GlobalExceptionHandler} 가 붙인다.
 *
 * {@code @JsonInclude(NON_NULL)} 이 있어서 성공 응답에는 {@code "error": null} 이 안 실린다.
 * 없으면 두 키가 항상 나가서 프론트 타입이 지저분해진다.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiResponse<T>(boolean success, T data, ErrorBody error) {

    /** 에러 본문. code 는 프론트가 분기용으로, message 는 사람이 읽는 용도. */
    public record ErrorBody(String code, String message) {}

    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(true, data, null);
    }

    public static <T> ApiResponse<T> fail(ErrorCode errorCode, String message) {
        return new ApiResponse<>(false, null, new ErrorBody(errorCode.name(), message));
    }
}
