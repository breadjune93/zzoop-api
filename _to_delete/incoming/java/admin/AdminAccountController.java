package app.zzoop.api.admin;

import app.zzoop.api.admin.dto.AdminDtos.AdminCreateRequest;
import app.zzoop.api.admin.dto.AdminDtos.AdminResponse;
import app.zzoop.api.admin.dto.AdminDtos.AdminUpdateRequest;
import app.zzoop.api.admin.dto.AdminDtos.PageResponse;
import app.zzoop.api.security.AdminAuth;
import app.zzoop.api.security.AdminPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/**
 * 관리자 관리 API.
 *
 * 목록 조회는 모든 관리자가 볼 수 있고, 생성·수정·삭제는 SUPER_ADMIN 만
 * 가능하다(@AdminAuth(superOnly = true)).
 */
@Tag(name = "Admin Accounts", description = "관리자 콘솔 — 관리자 관리")
@RestController
@RequestMapping("/api/v1/admin/admins")
@RequiredArgsConstructor
public class AdminAccountController {

    private final AdminAccountService adminAccountService;

    @Operation(summary = "관리자 목록", description = "keyword 는 아이디·이름·이메일을 부분 일치로 찾습니다.")
    @GetMapping
    public PageResponse<AdminResponse> list(
            @AdminAuth AdminPrincipal admin,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return PageResponse.of(adminAccountService.search(keyword, page, size), AdminResponse::from);
    }

    @Operation(summary = "관리자 생성", description = "최고 관리자(SUPER_ADMIN)만 사용할 수 있습니다.")
    @PostMapping
    public AdminResponse create(@AdminAuth(superOnly = true) AdminPrincipal admin,
                                @Valid @RequestBody AdminCreateRequest req) {
        return AdminResponse.from(adminAccountService.create(req));
    }

    @Operation(summary = "관리자 수정",
            description = "이름·이메일·등급·상태·비밀번호를 부분 수정합니다. 자기 자신의 등급·상태는 "
                    + "바꿀 수 없고, 마지막 최고 관리자는 강등·차단할 수 없습니다.")
    @PatchMapping("/{uuid}")
    public AdminResponse update(@AdminAuth(superOnly = true) AdminPrincipal admin,
                                @PathVariable UUID uuid,
                                @Valid @RequestBody AdminUpdateRequest req) {
        return AdminResponse.from(adminAccountService.update(uuid, req, admin.uuid()));
    }

    @Operation(summary = "관리자 삭제", description = "소프트 삭제입니다. 자기 자신과 마지막 최고 관리자는 삭제할 수 없습니다.")
    @DeleteMapping("/{uuid}")
    public ResponseEntity<Void> delete(@AdminAuth(superOnly = true) AdminPrincipal admin,
                                       @PathVariable UUID uuid) {
        adminAccountService.delete(uuid, admin.uuid());
        return ResponseEntity.noContent().build();
    }
}
