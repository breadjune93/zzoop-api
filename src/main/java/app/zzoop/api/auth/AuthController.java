package app.zzoop.api.auth;

import app.zzoop.api.auth.dto.AuthDtos.*;
import app.zzoop.api.domain.auth.PhoneVerificationPurpose;
import app.zzoop.api.security.AuthPrincipal;
import app.zzoop.api.security.AuthUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 인증 API.
 *
 * 토큰 전달 방식
 *   - 액세스 토큰(30분): 응답 본문. 클라이언트는 메모리에 두고 Authorization 헤더로 보낸다.
 *   - 리프레시 토큰(1년): httpOnly 쿠키. JS 가 읽을 수 없어 XSS 로 탈취되지 않는다.
 *
 * 갱신 시 액세스·리프레시가 모두 새로 발급되고 기존 리프레시는 폐기된다.
 */
@Tag(name = "Auth", description = "회원가입 · 로그인 · 토큰 갱신")
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final PhoneVerificationService phoneVerificationService;
    private final CookieFactory cookieFactory;

    // ── 휴대폰 인증 ─────────────────────────────────────────────────

    @Operation(summary = "인증번호 발송",
            description = "휴대폰으로 6자리 인증번호를 보냅니다. SMS 외부 API 미연동 단계에서는 "
                    + "응답의 devCode 로 번호를 확인할 수 있습니다.")
    @PostMapping("/phone/send")
    public SendCodeResponse sendCode(@Valid @RequestBody SendCodeRequest req) {
        var issued = phoneVerificationService.sendCode(req.phone(), parsePurpose(req.purpose()));
        return new SendCodeResponse(issued.expiresAt(), issued.expiresInSeconds(), issued.devCode());
    }

    @Operation(summary = "인증번호 확인",
            description = "성공하면 1회용 verificationToken 을 돌려줍니다. 가입 API에 그대로 전달하세요.")
    @PostMapping("/phone/verify")
    public VerifyCodeResponse verifyCode(@Valid @RequestBody VerifyCodeRequest req) {
        var verified = phoneVerificationService.verifyCode(
                req.phone(), req.code(), parsePurpose(req.purpose()));
        return new VerifyCodeResponse(verified.verificationToken(), verified.expiresAt());
    }

    // ── 가입 ────────────────────────────────────────────────────────

    @Operation(summary = "이메일 회원가입",
            description = "휴대폰 인증을 마친 verificationToken 이 필요합니다. 성공 시 바로 로그인됩니다.")
    @PostMapping("/signup")
    public ResponseEntity<AuthResponse> signup(@Valid @RequestBody EmailSignupRequest req,
                                               HttpServletRequest servletRequest) {
        var issued = authService.signupWithEmail(req, userAgent(servletRequest), clientIp(servletRequest));
        return withRefreshCookie(issued);
    }

    @Operation(summary = "소셜 회원가입",
            description = "소셜 로그인에서 받은 registrationToken 과 휴대폰 인증의 verificationToken 이 모두 필요합니다.")
    @PostMapping("/signup/social")
    public ResponseEntity<AuthResponse> signupSocial(@Valid @RequestBody SocialSignupRequest req,
                                                     HttpServletRequest servletRequest) {
        var issued = authService.signupWithSocial(req, userAgent(servletRequest), clientIp(servletRequest));
        return withRefreshCookie(issued);
    }

    // ── 로그인 ──────────────────────────────────────────────────────

    @Operation(summary = "이메일 로그인")
    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest req,
                                              HttpServletRequest servletRequest) {
        var issued = authService.loginWithEmail(req, userAgent(servletRequest), clientIp(servletRequest));
        return withRefreshCookie(issued);
    }

    @Operation(summary = "소셜 로그인 (Google / Facebook)",
            description = "연동된 계정이 없거나 휴대폰 미인증이면 200 과 함께 "
                    + "phoneVerificationRequired=true 및 registrationToken 을 돌려줍니다. "
                    + "이 경우 휴대폰 인증 후 /signup/social 을 호출하세요.")
    @ApiResponse(responseCode = "200", description = "로그인 성공 또는 휴대폰 인증 필요")
    @PostMapping("/login/social")
    public ResponseEntity<?> loginSocial(@Valid @RequestBody SocialLoginRequest req,
                                         HttpServletRequest servletRequest) {
        var result = authService.loginWithSocial(req, userAgent(servletRequest), clientIp(servletRequest));
        if (result.requiresPhoneVerification()) {
            return ResponseEntity.ok(result.pending());
        }
        return withRefreshCookie(result.issued());
    }

    // ── 토큰 ────────────────────────────────────────────────────────

    @Operation(summary = "액세스 토큰 갱신",
            description = "리프레시 쿠키로 새 액세스 토큰을 받습니다. 리프레시 토큰도 함께 회전되어 "
                    + "새 쿠키로 교체됩니다.")
    @PostMapping("/refresh")
    public ResponseEntity<AuthResponse> refresh(
            @CookieValue(name = "${zzoop.auth.refresh-cookie-name}", required = false) String refreshToken,
            HttpServletRequest servletRequest) {
        var issued = authService.refresh(refreshToken, userAgent(servletRequest), clientIp(servletRequest));
        return withRefreshCookie(issued);
    }

    @Operation(summary = "로그아웃", description = "현재 기기의 리프레시 토큰을 폐기하고 쿠키를 지웁니다.")
    @PostMapping("/logout")
    public ResponseEntity<Map<String, String>> logout(
            @CookieValue(name = "${zzoop.auth.refresh-cookie-name}", required = false) String refreshToken) {
        authService.logout(refreshToken);
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookieFactory.expire().toString())
                .body(Map.of("message", "로그아웃되었습니다."));
    }

    @Operation(summary = "모든 기기 로그아웃")
    @PostMapping("/logout/all")
    public ResponseEntity<Map<String, String>> logoutAll(@AuthUser AuthPrincipal principal) {
        authService.logoutAll(principal.uuid());
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookieFactory.expire().toString())
                .body(Map.of("message", "모든 기기에서 로그아웃되었습니다."));
    }

    // ── 계정 찾기 / 비밀번호 재설정 ─────────────────────────────────

    @Operation(summary = "아이디 찾기",
            description = "purpose=FIND_ID 로 휴대폰 인증을 마친 뒤 그 verificationToken 으로 호출합니다.")
    @PostMapping("/find-id")
    public List<FoundAccount> findId(@Valid @RequestBody FindIdRequest req) {
        return authService.findAccounts(req.verificationToken());
    }

    @Operation(summary = "비밀번호 재설정",
            description = "purpose=RESET_PASSWORD 로 휴대폰 인증을 마친 뒤 호출합니다. "
                    + "성공하면 모든 기기의 세션이 해제됩니다.")
    @PostMapping("/reset-password")
    public ResponseEntity<Map<String, String>> resetPassword(@Valid @RequestBody ResetPasswordRequest req) {
        authService.resetPassword(req.verificationToken(), req.newPassword());
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookieFactory.expire().toString())
                .body(Map.of("message", "비밀번호가 변경되었습니다."));
    }

    // ── 조회 ────────────────────────────────────────────────────────

    @Operation(summary = "내 정보", description = "액세스 토큰으로 현재 로그인 사용자를 조회합니다.")
    @GetMapping("/me")
    public UserResponse me(@AuthUser AuthPrincipal principal) {
        return authService.me(principal.uuid());
    }

    // ── 내부 ────────────────────────────────────────────────────────

    private ResponseEntity<AuthResponse> withRefreshCookie(AuthService.Issued issued) {
        ResponseCookie cookie = cookieFactory.create(issued.refreshToken());
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookie.toString())
                .body(issued.response());
    }

    private static PhoneVerificationPurpose parsePurpose(String raw) {
        if (raw == null || raw.isBlank()) return PhoneVerificationPurpose.SIGNUP;
        try {
            return PhoneVerificationPurpose.valueOf(raw.toUpperCase());
        } catch (IllegalArgumentException e) {
            return PhoneVerificationPurpose.SIGNUP;
        }
    }

    private static String userAgent(HttpServletRequest request) {
        return request.getHeader(HttpHeaders.USER_AGENT);
    }

    /** 프록시(Next rewrites / nginx) 뒤에 있으므로 X-Forwarded-For 를 먼저 본다. */
    private static String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
