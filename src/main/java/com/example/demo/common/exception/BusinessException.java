package com.example.demo.common.exception;

/**
 * 우리가 의도적으로 던지는 예외. <b>서비스 로직에서는 이것만 던진다</b>.
 *
 * {@code RuntimeException} 을 상속하는 이유 — checked 예외로 만들면 호출부마다
 * try-catch 나 throws 가 붙어서 코드가 지저분해지고, 어차피 여기서 잡아 처리할 수 있는
 * 상황이 아니다. {@code GlobalExceptionHandler} 한 곳에서 받아 응답으로 바꾼다.
 *
 * detail 은 어떤 값 때문에 터졌는지를 담는다 — "그런 역이 없다" 보다
 * "그런 역이 없다: 강남역" 이 디버깅에 훨씬 낫다.
 */
public class BusinessException extends RuntimeException {

    private final ErrorCode errorCode;

    public BusinessException(ErrorCode errorCode) {
        super(errorCode.getDefaultMessage());
        this.errorCode = errorCode;
    }

    public BusinessException(ErrorCode errorCode, String detail) {
        super(errorCode.getDefaultMessage() + ": " + detail);
        this.errorCode = errorCode;
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }
}
