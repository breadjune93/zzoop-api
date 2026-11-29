package app.zzoop.api.system;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.OffsetDateTime;
import java.util.Map;

/**
 * 서버 상태 확인용 예시 컨트롤러.
 * SpringDoc + Scalar 동작 확인이 끝나면 삭제하거나 실제 도메인 컨트롤러로 대체하세요.
 */
@Tag(name = "System", description = "서버 상태/헬스 체크")
@RestController
@RequestMapping("/api/system")
public class SystemController {

    @Operation(summary = "헬스 체크", description = "서버가 정상 동작하는지 확인합니다.")
    @ApiResponse(responseCode = "200", description = "정상")
    @GetMapping("/health")
    public Map<String, Object> health() {
        return Map.of(
                "status", "UP",
                "service", "zzoop-api",
                "time", OffsetDateTime.now()
        );
    }

    @Operation(summary = "핑", description = "간단한 응답 확인(pong)")
    @GetMapping("/ping")
    public Map<String, String> ping() {
        return Map.of("message", "pong");
    }
}
