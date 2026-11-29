package app.zzoop.api.admin;

import app.zzoop.api.admin.dto.AdminDtos.AdminLoginRequest;
import app.zzoop.api.admin.dto.AdminDtos.AdminResponse;
import app.zzoop.api.auth.CookieFactory;
import app.zzoop.api.security.AdminAuth;
import app.zzoop.api.security.AdminPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * 관리자 인증 API.
 *
 * 토큰 전달 방식이 회원과 다르다. 관리자 토큰은 **httpOnly 쿠키**(zzoop_at)로만
 * 오간다. JS 가 토큰을 만질 일이 없어 XSS 로 새지 않고, 새로고침해도 세션이
 * 유지된다(회원 쪽은 액세스 토큰을 메모리에 두므로 리프레시가 필요하다).
 * Path 를 /api/v1/admin 으로 좁혀 일반 API 요청에는 실려 나가지 않는다.
 */
@Tag(name = "Admin Auth", description = "관리자 로그인")
@RestController
@RequestMapping("/api/v1/admin/auth")
@RequiredArgsConstructor
public class AdminAuthController {

    private final AdminAuthService adminAuthService;
    private final CookieFactory cookieFactory;

    @Operation(summary = "관리자 로그인", description = "username + password. 성공 시 관리자 세션 쿠키가 발급됩니다.")
    @PostMapping("/login")
    public ResponseEntity<AdminResponse> login(@Valid @RequestBody AdminLoginRequest req) {
        var loggedIn = adminAuthService.login(req);
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookieFactory.createAdminSession(loggedIn.token()).toString())
                .body(AdminResponse.from(loggedIn.admin()));
    }

    @Operation(summary = "관리자 로그아웃", description = "관리자 세션 쿠키를 지웁니다.")
    @PostMapping("/logout")
    public ResponseEntity<Void> logout() {
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, cookieFactory.expireAdminSession().toString())
                .build();
    }

    @Operation(summary = "현재 관리자", description = "세션 쿠키로 로그인한 관리자를 돌려줍니다. 콘솔 진입 가드에 씁니다.")
    @GetMapping("/me")
    public AdminResponse me(@AdminAuth AdminPrincipal principal) {
        return AdminResponse.from(adminAuthService.require(principal));
    }
}
