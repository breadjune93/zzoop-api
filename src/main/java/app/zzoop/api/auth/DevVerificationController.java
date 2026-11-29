package app.zzoop.api.auth;

import app.zzoop.api.common.ApiException;
import app.zzoop.api.common.ErrorCode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * ⚠️ 개발 전용 — SMS 외부 API 미연동 단계에서 웹으로 인증번호를 확인하기 위한 조회.
 *
 * zzoop.auth.expose-verification-code=false 면 404 로 막힌다.
 * SMS 연동이 끝나면 이 컨트롤러 파일째로 삭제하세요.
 */
@Tag(name = "Dev", description = "⚠️ 개발 전용. 운영에서는 비활성화됩니다.")
@RestController
@RequestMapping("/api/v1/dev")
@RequiredArgsConstructor
public class DevVerificationController {

    private final PhoneVerificationService phoneVerificationService;

    @Operation(summary = "최근 인증번호 조회",
            description = "가장 최근 발급된 인증번호 20건을 봅니다. phone 을 주면 해당 번호만 거릅니다.")
    @GetMapping("/verification-codes")
    public List<CodeView> recentCodes(@RequestParam(required = false) String phone) {
        if (!phoneVerificationService.isCodeExposed()) {
            throw new ApiException(ErrorCode.DEV_ENDPOINT_DISABLED);
        }
        String normalized = PhoneVerificationService.normalize(phone);
        OffsetDateTime now = OffsetDateTime.now();

        return phoneVerificationService.recentForDev().stream()
                .filter(v -> normalized == null || normalized.isBlank() || v.getPhone().equals(normalized))
                .map(v -> new CodeView(
                        v.getPhone(),
                        v.getCode(),
                        v.getPurpose().name(),
                        v.getExpiresAt(),
                        v.isExpired(now),
                        v.isVerified(),
                        v.getCreatedAt()))
                .toList();
    }

    public record CodeView(String phone, String code, String purpose,
                           OffsetDateTime expiresAt, boolean expired,
                           boolean verified, OffsetDateTime createdAt) {}
}
