package app.zzoop.api.security;

import app.zzoop.api.config.AuthProperties;
import app.zzoop.api.domain.admin.Admin;
import app.zzoop.api.domain.admin.AdminRole;
import app.zzoop.api.domain.member.Role;
import app.zzoop.api.domain.member.SocialProvider;
import app.zzoop.api.domain.member.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.HexFormat;
import java.util.UUID;

/**
 * JWT 발급·검증.
 *
 * - 액세스 토큰: 30분. 사용자 식별자와 권한을 담아 무상태로 검증한다.
 * - 리프레시 토큰: 1년. JWT 이지만 jti 를 갖고, 원문 해시를 DB에 저장해
 *   회전·폐기·재사용 탐지가 가능하도록 했다. (무상태 JWT만으로는 폐기가 안 된다)
 * - 가입 토큰: 소셜 인증 결과를 휴대폰 인증 화면까지 안전하게 넘긴다.
 */
@Slf4j
@Component
public class JwtTokenProvider {

    private static final String CLAIM_TYPE = "typ";
    private static final String CLAIM_ROLE = "role";
    private static final String CLAIM_HANDLE = "handle";
    private static final String CLAIM_PROVIDER = "provider";
    private static final String CLAIM_PROVIDER_UID = "providerUid";
    private static final String CLAIM_EMAIL = "email";
    private static final String CLAIM_NAME = "name";
    private static final String CLAIM_USERNAME = "username";

    private final AuthProperties props;
    private final SecretKey key;
    private final SecureRandom random = new SecureRandom();

    public JwtTokenProvider(AuthProperties props) {
        this.props = props;
        byte[] secret = props.getJwtSecret() == null
                ? new byte[0]
                : props.getJwtSecret().getBytes(StandardCharsets.UTF_8);
        if (secret.length < 32) {
            throw new IllegalStateException(
                    "zzoop.auth.jwt-secret 이 너무 짧습니다. HS256 에는 최소 32바이트가 필요합니다. "
                            + "JWT_SECRET 환경변수를 설정하세요.");
        }
        this.key = Keys.hmacShaKeyFor(secret);
    }

    // ── 발급 ────────────────────────────────────────────────────────

    /** 액세스 토큰. subject 는 사용자 UUID. */
    public String createAccessToken(User user) {
        Instant now = Instant.now();
        return Jwts.builder()
                .issuer(props.getIssuer())
                .subject(user.getUuid().toString())
                .id(UUID.randomUUID().toString())
                .claim(CLAIM_TYPE, TokenType.ACCESS.name())
                .claim(CLAIM_ROLE, user.getRole().name())
                .claim(CLAIM_HANDLE, user.getHandle())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(props.getAccessTokenTtl())))
                .signWith(key)
                .compact();
    }

    /**
     * 리프레시 토큰. 반환값의 해시를 DB에 저장해야 한다.
     * jti 를 넣어 같은 사용자·같은 초에 발급돼도 토큰이 겹치지 않게 한다.
     */
    public IssuedToken createRefreshToken(User user) {
        Instant now = Instant.now();
        Instant expiresAt = now.plus(props.getRefreshTokenTtl());
        String token = Jwts.builder()
                .issuer(props.getIssuer())
                .subject(user.getUuid().toString())
                .id(UUID.randomUUID().toString())
                .claim(CLAIM_TYPE, TokenType.REFRESH.name())
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiresAt))
                .signWith(key)
                .compact();
        return new IssuedToken(token, sha256(token), expiresAt);
    }

    /** 소셜 인증 결과를 휴대폰 인증 단계로 넘기는 임시 토큰 */
    public String createRegistrationToken(SocialProvider provider, String providerUid,
                                          String email, String name) {
        Instant now = Instant.now();
        return Jwts.builder()
                .issuer(props.getIssuer())
                .subject(provider.name() + ":" + providerUid)
                .id(UUID.randomUUID().toString())
                .claim(CLAIM_TYPE, TokenType.REGISTRATION.name())
                .claim(CLAIM_PROVIDER, provider.name())
                .claim(CLAIM_PROVIDER_UID, providerUid)
                .claim(CLAIM_EMAIL, email)
                .claim(CLAIM_NAME, name)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(props.getRegistrationTokenTtl())))
                .signWith(key)
                .compact();
    }

    // ── 검증 ────────────────────────────────────────────────────────

    /** 서명·만료·용도를 모두 확인한다. 실패하면 JwtException 을 던진다. */
    public Claims parse(String token, TokenType expected) {
        Claims claims = Jwts.parser()
                .verifyWith(key)
                .requireIssuer(props.getIssuer())
                .build()
                .parseSignedClaims(token)
                .getPayload();
        String typ = claims.get(CLAIM_TYPE, String.class);
        if (!expected.name().equals(typ)) {
            throw new JwtException("토큰 용도가 올바르지 않습니다. expected=" + expected + ", actual=" + typ);
        }
        return claims;
    }

    /** 액세스 토큰에서 인증 주체를 뽑는다. 유효하지 않으면 null. */
    public AuthPrincipal resolveAccessToken(String token) {
        try {
            Claims claims = parse(token, TokenType.ACCESS);
            return new AuthPrincipal(
                    UUID.fromString(claims.getSubject()),
                    Role.valueOf(claims.get(CLAIM_ROLE, String.class)),
                    claims.get(CLAIM_HANDLE, String.class));
        } catch (JwtException | IllegalArgumentException e) {
            log.debug("액세스 토큰 검증 실패: {}", e.getMessage());
            return null;
        }
    }

    public RegistrationClaims parseRegistrationToken(String token) {
        Claims claims = parse(token, TokenType.REGISTRATION);
        return new RegistrationClaims(
                SocialProvider.valueOf(claims.get(CLAIM_PROVIDER, String.class)),
                claims.get(CLAIM_PROVIDER_UID, String.class),
                claims.get(CLAIM_EMAIL, String.class),
                claims.get(CLAIM_NAME, String.class));
    }

    // ── 관리자 ──────────────────────────────────────────────────────

    /**
     * 관리자 세션 토큰. httpOnly 쿠키로만 오간다.
     *
     * 회원 쪽과 달리 리프레시 회전이 없다. 대신 수명이 길고(기본 8시간),
     * 등급·차단 여부는 매 요청 DB 로 되짚는다(AdminAuthService.require).
     */
    public String createAdminToken(Admin admin) {
        Instant now = Instant.now();
        return Jwts.builder()
                .issuer(props.getIssuer())
                .subject(admin.getUuid().toString())
                .id(UUID.randomUUID().toString())
                .claim(CLAIM_TYPE, TokenType.ADMIN_ACCESS.name())
                .claim(CLAIM_ROLE, admin.getRole().name())
                .claim(CLAIM_USERNAME, admin.getUsername())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(props.getAdminTokenTtl())))
                .signWith(key)
                .compact();
    }

    /** 관리자 토큰에서 주체를 뽑는다. 유효하지 않으면 null. */
    public AdminPrincipal resolveAdminToken(String token) {
        try {
            Claims claims = parse(token, TokenType.ADMIN_ACCESS);
            return new AdminPrincipal(
                    UUID.fromString(claims.getSubject()),
                    AdminRole.valueOf(claims.get(CLAIM_ROLE, String.class)),
                    claims.get(CLAIM_USERNAME, String.class));
        } catch (JwtException | IllegalArgumentException e) {
            log.debug("관리자 토큰 검증 실패: {}", e.getMessage());
            return null;
        }
    }

    // ── 유틸 ────────────────────────────────────────────────────────

    /** 리프레시 토큰 원문 → DB 저장용 해시 */
    public String sha256(String value) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 을 사용할 수 없습니다", e);
        }
    }

    /** 휴대폰 인증 증명 토큰 등에 쓰는 랜덤 hex 64자 */
    public String randomToken() {
        byte[] buf = new byte[32];
        random.nextBytes(buf);
        return HexFormat.of().formatHex(buf);
    }

    public Duration getAccessTokenTtl() {
        return props.getAccessTokenTtl();
    }

    /** 발급된 리프레시 토큰과 그 해시·만료시각 */
    public record IssuedToken(String token, String tokenHash, Instant expiresAt) {}

    /** 가입 토큰에 담긴 소셜 프로필 */
    public record RegistrationClaims(SocialProvider provider, String providerUid,
                                     String email, String name) {}
}
