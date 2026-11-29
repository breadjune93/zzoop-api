package app.zzoop.api.admin;

import app.zzoop.api.admin.dto.AdminDtos.AdminUserDetailResponse;
import app.zzoop.api.admin.dto.AdminDtos.AdminUserSummary;
import app.zzoop.api.admin.dto.AdminDtos.PageResponse;
import app.zzoop.api.admin.dto.AdminDtos.UserStatusUpdateRequest;
import app.zzoop.api.domain.member.UserStatus;
import app.zzoop.api.security.AdminAuth;
import app.zzoop.api.security.AdminPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/**
 * 사용자 관리 API. 모든 엔드포인트가 관리자 세션을 요구한다
 * (@AdminAuth 가 붙은 파라미터에서 인가가 이뤄진다).
 */
@Tag(name = "Admin Users", description = "관리자 콘솔 — 사용자 관리")
@RestController
@RequestMapping("/api/v1/admin/users")
@RequiredArgsConstructor
public class AdminUserController {

    private final AdminUserService adminUserService;

    @Operation(summary = "사용자 목록",
            description = "keyword 는 아이디·이름·이메일·휴대폰을 부분 일치로 찾습니다. "
                    + "탈퇴한 계정은 목록에서 제외됩니다.")
    @GetMapping
    public PageResponse<AdminUserSummary> list(
            @AdminAuth AdminPrincipal admin,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) UserStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return PageResponse.of(
                adminUserService.search(keyword, status, page, size),
                AdminUserSummary::from);
    }

    @Operation(summary = "사용자 상세")
    @GetMapping("/{uuid}")
    public AdminUserDetailResponse detail(@AdminAuth AdminPrincipal admin, @PathVariable UUID uuid) {
        return AdminUserDetailResponse.from(adminUserService.get(uuid));
    }

    @Operation(summary = "사용자 상태 변경", description = "ACTIVE(정상) / BLOCKED(차단) / DORMANT(휴면)")
    @PatchMapping("/{uuid}/status")
    public AdminUserDetailResponse changeStatus(@AdminAuth AdminPrincipal admin,
                                                @PathVariable UUID uuid,
                                                @Valid @RequestBody UserStatusUpdateRequest req) {
        return AdminUserDetailResponse.from(adminUserService.changeStatus(uuid, req.status()));
    }
}
