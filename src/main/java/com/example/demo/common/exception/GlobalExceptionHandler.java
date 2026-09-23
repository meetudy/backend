package com.example.demo.common.exception;

import com.example.demo.common.response.ApiResponse;
import org.apache.tomcat.util.http.InvalidParameterException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.lang.Nullable;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * 컨트롤러에서 튀어나온 예외를 응답으로 바꾸는 곳. <b>에러 처리가 여기 한 곳에 모인다.</b>
 *
 * <h3>왜 ResponseEntityExceptionHandler 를 상속하나</h3>
 * 처음엔 {@code @ExceptionHandler(Exception.class)} 하나만 뒀는데, 그러면
 * <b>스프링이 이미 제대로 분류해둔 예외까지 전부 삼켜서 500 으로 만든다.</b>
 * 예를 들어 필수 파라미터가 빠지면 스프링은 {@code MissingServletRequestParameterException}
 * 을 던지고 이건 원래 <b>400</b> 이다. 그런데 {@code Exception} 핸들러가 먼저 낚아채면
 * "클라이언트가 잘못 보냈다"가 "서버가 터졌다"로 둔갑한다.
 *
 * 모니터링에서 5xx 만 보고 장애를 판단하는데, 이러면 <b>오타 난 요청 하나가 장애로 잡힌다.</b>
 * 상태코드를 제대로 쓰기로 한 이유가 사라지는 것이다.
 *
 * {@link ResponseEntityExceptionHandler} 는 표준 MVC 예외 20여 개를 이미 알맞은 상태코드로
 * 매핑해둔 부모 클래스다. 우리는 <b>응답 본문 모양만</b> {@link #handleExceptionInternal} 에서
 * {@link ApiResponse} 로 갈아끼운다.
 *
 * <b>여기서는 {@code ResponseEntity} 를 쓴다.</b> §4 의 "컨트롤러에서 ResponseEntity 금지" 는
 * 컨트롤러 얘기고, 여기는 상태코드를 직접 정해야 하는 자리다.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /** 예상된 4xx는 WARN, 운영자가 확인해야 하는 5xx는 원인 추적과 오류 알림을 위해 ERROR로 남긴다. */
    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ApiResponse<Void>> handleBusiness(BusinessException e) {
        ErrorCode code = e.getErrorCode();
        if (code.getStatus().is5xxServerError()) {
            log.error("HTTP {} | {} | {}", code.getStatus().value(), code.name(), e.getMessage(), e);
        } else {
            log.warn("BusinessException: {} - {}", code.name(), e.getMessage());
        }
        return ResponseEntity.status(code.getStatus())
                .body(ApiResponse.fail(code, e.getMessage()));
    }

    /**
     * 쿼리 파라미터를 UTF-8 로 못 읽었을 때. <b>클라이언트가 잘못 인코딩해 보낸 것이므로 400 이다.</b>
     *
     * 예: 터미널 로케일이 cp949 인 채로 curl 을 쓰면 `강남` 이 `%b0%ad%b3%b2`(cp949) 로 나가고,
     * 톰캣이 UTF-8 로 읽으려다 실패한다. 브라우저는 항상 UTF-8 로 인코딩하므로 이 경로로 오지 않는다.
     *
     * 톰캣 전용 예외를 직접 잡는 게 마음에 걸리지만, 스프링 MVC 계층까지 올라오지 않고
     * 서블릿 컨테이너에서 터지는 것이라 다른 방법이 없다.
     * 나중에 Jetty 등으로 바꾸면 이 핸들러는 다시 봐야 한다.
     */
    @ExceptionHandler(InvalidParameterException.class)
    public ResponseEntity<ApiResponse<Void>> handleBadEncoding(InvalidParameterException e) {
        log.warn("파라미터 디코딩 실패 (UTF-8 아님): {}", e.getMessage());
        ErrorCode code = ErrorCode.INVALID_PARAMETER;
        return ResponseEntity.status(code.getStatus())
                .body(ApiResponse.fail(code, "요청 파라미터를 UTF-8 로 읽을 수 없다"));
    }

    /**
     * 예상 못 한 것. <b>스택트레이스는 로그에만</b> 남기고 클라이언트에는 안 내보낸다 —
     * 내부 구조(클래스명, 쿼리, 경로)가 그대로 노출되면 공격에 쓰인다.
     *
     * 여기까지 오는 건 <b>진짜 우리 버그</b>다. 위 핸들러들과 부모 클래스가 걸러내고 남은 것이므로,
     * 이 로그가 찍히면 고칠 곳이 있다는 뜻이다.
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleUnexpected(Exception e) {
        ErrorCode code = ErrorCode.INTERNAL_ERROR;
        log.error("HTTP {} | {} | 예상하지 못한 예외", code.getStatus().value(), code.name(), e);
        return ResponseEntity.status(code.getStatus())
                .body(ApiResponse.fail(code, code.getDefaultMessage()));
    }

    /**
     * 부모가 처리한 표준 MVC 예외들의 <b>본문만</b> 우리 봉투로 바꾼다.
     * 상태코드는 부모가 이미 알맞게 정해뒀으므로 건드리지 않는다.
     */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception ex, @Nullable Object body, HttpHeaders headers,
            HttpStatusCode statusCode, WebRequest request) {

        ErrorCode code = statusCode.is5xxServerError()
                ? ErrorCode.INTERNAL_ERROR
                : ErrorCode.INVALID_PARAMETER;

        if (statusCode.is5xxServerError()) {
            log.error("HTTP {} | {} | MVC 예외: {}", statusCode.value(), code.name(), ex.getMessage(), ex);
        } else {
            log.warn("MVC 예외 ({}): {}", statusCode.value(), ex.getMessage());
        }
        return ResponseEntity.status(statusCode)
                .headers(headers)
                .body(ApiResponse.fail(code, ex.getMessage()));
    }
}
