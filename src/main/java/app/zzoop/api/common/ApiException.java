package app.zzoop.api.common;

import lombok.Getter;

/**
 * 의도적으로 던지는 업무 예외. {@link GlobalExceptionHandler} 가 JSON 으로 변환한다.
 */
@Getter
public class ApiException extends RuntimeException {

    private final ErrorCode errorCode;

    public ApiException(ErrorCode errorCode) {
        super(errorCode.getDefaultMessage());
        this.errorCode = errorCode;
    }

    public ApiException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }
}
