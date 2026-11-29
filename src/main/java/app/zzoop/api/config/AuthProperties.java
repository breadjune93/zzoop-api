package app.zzoop.api.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.List;

/**
 * 인증 관련 설정 (zzoop.auth.*).
 * 기본값은 application.properties 에 있고, 운영에서는 환경변수로 덮어쓴다.
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "zzoop.auth")
public class AuthProperties {

    /** HS256 서명 키. 최소 32바이트. 반드시 환경변수로 주입할 것. */
    private String jwtSecret;

    private String issuer = "zzoop-api";

    /** 액세스 토큰 수명 (요구사항: 30분) */
    private Duration accessTokenTtl = Duration.ofMinutes(30);

    /** 리프레시 토큰 수명 (요구사항: 1년) */
    private Duration refreshTokenTtl = Duration.ofDays(365);

    /** 소셜 인증 통과 후 휴대폰 인증까지 이어 주는 임시 토큰 수명 */
    private Duration registrationTokenTtl = Duration.ofMinutes(15);

    private String refreshCookieName = "zzoop_rt";

    /**
     * 리프레시 쿠키의 Path.
     * 인증 엔드포인트에만 실려 나가도록 좁혀 두면 다른 API 요청에 토큰이 붙지 않는다.
     */
    private String refreshCookiePath = "/api/v1/auth";

    private String refreshCookieSameSite = "Lax";

    /** HTTPS 배포 시 true */
    private boolean refreshCookieSecure = false;

    // ── 관리자 세션 ──────────────────────────────────────────────────

    /**
     * 관리자 세션 토큰 수명.
     * 관리자는 리프레시 회전을 쓰지 않고 이 토큰 하나로 버틴다.
     * 만료되면 다시 로그인한다. (근거는 AdminAuthService 클래스 주석)
     */
    private Duration adminTokenTtl = Duration.ofHours(8);

    /** 관리자 세션 쿠키 이름. 회원 리프레시 쿠키(zzoop_rt)와 다르다. */
    private String adminCookieName = "zzoop_at";

    /** 관리자 API 에만 실려 나가도록 Path 를 좁힌다. */
    private String adminCookiePath = "/api/v1/admin";

    // ── 휴대폰 인증 ──────────────────────────────────────────────────

    private Duration verificationCodeTtl = Duration.ofMinutes(3);

    private int verificationMaxAttempts = 5;

    private Duration verificationTokenTtl = Duration.ofMinutes(10);

    /**
     * ⚠️ SMS 외부 API 미연동 단계 스위치.
     * true 면 발송 응답과 /api/v1/dev/verification-codes 로 인증번호를 볼 수 있다.
     * 운영 배포 전 반드시 false.
     */
    private boolean exposeVerificationCode = false;

    // ── 소셜 ────────────────────────────────────────────────────────

    /** 허용할 Google OAuth client ID 목록 (웹·iOS·Android 각각 다를 수 있다) */
    private List<String> googleClientIds = List.of();

    private String facebookAppId;

    private String facebookAppSecret;
}
