package app.zzoop.api.auth;

import app.zzoop.api.config.AuthProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * 리프레시 토큰 쿠키 생성.
 *
 * httpOnly 라 JS 가 읽을 수 없고, Path 를 인증 엔드포인트로 좁혀 일반 API
 * 요청에는 실려 나가지 않는다. 웹은 Next rewrites 로 동일 출처에서 호출하므로
 * SameSite=Lax 로도 정상 동작한다(별도 출처면 None + Secure 가 필요).
 */
@Component
@RequiredArgsConstructor
public class CookieFactory {

    private final AuthProperties props;

    public ResponseCookie create(String refreshToken) {
        return base(refreshToken)
                .maxAge(props.getRefreshTokenTtl())
                .build();
    }

    /** 로그아웃 시 즉시 만료시키는 쿠키 */
    public ResponseCookie expire() {
        return base("")
                .maxAge(Duration.ZERO)
                .build();
    }

    private ResponseCookie.ResponseCookieBuilder base(String value) {
        return ResponseCookie.from(props.getRefreshCookieName(), value)
                .httpOnly(true)
                .secure(props.isRefreshCookieSecure())
                .path(props.getRefreshCookiePath())
                .sameSite(props.getRefreshCookieSameSite());
    }

    public String cookieName() {
        return props.getRefreshCookieName();
    }

    // ── 관리자 세션 ─────────────────────────────────────────────────
    //
    // 회원 리프레시 쿠키와 이름·Path 가 다르다. 관리자 콘솔은 토큰을 JS 에
    // 두지 않고 이 쿠키 하나로만 인증한다(새로고침해도 세션이 유지된다).

    public ResponseCookie createAdminSession(String token) {
        return adminBase(token)
                .maxAge(props.getAdminTokenTtl())
                .build();
    }

    public ResponseCookie expireAdminSession() {
        return adminBase("")
                .maxAge(Duration.ZERO)
                .build();
    }

    private ResponseCookie.ResponseCookieBuilder adminBase(String value) {
        return ResponseCookie.from(props.getAdminCookieName(), value)
                .httpOnly(true)
                .secure(props.isRefreshCookieSecure())
                .path(props.getAdminCookiePath())
                .sameSite(props.getRefreshCookieSameSite());
    }
}
