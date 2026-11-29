package app.zzoop.api.common;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;
import java.util.Map;

/**
 * 오류 응답 본문. 프런트는 code 로 분기하고 message 를 그대로 노출한다.
 */
@Schema(description = "오류 응답")
public record ApiErrorResponse(
        @Schema(description = "오류 코드", example = "INVALID_CREDENTIALS") String code,
        @Schema(description = "사용자에게 보여줄 메시지") String message,
        @Schema(description = "필드별 검증 오류 (있을 때만)") Map<String, String> fieldErrors,
        OffsetDateTime timestamp
) {
    public static ApiErrorResponse of(ErrorCode code, String message) {
        return new ApiErrorResponse(code.name(), message, null, OffsetDateTime.now());
    }

    public static ApiErrorResponse of(ErrorCode code, String message, Map<String, String> fieldErrors) {
        return new ApiErrorResponse(code.name(), message, fieldErrors, OffsetDateTime.now());
    }
}
