package app.zzoop.api.auth;

import app.zzoop.api.auth.dto.AuthDtos.*;
import app.zzoop.api.auth.social.SocialProfile;
import app.zzoop.api.auth.social.SocialTokenVerifier;
import app.zzoop.api.common.ApiException;
import app.zzoop.api.common.ErrorCode;
import app.zzoop.api.domain.auth.PhoneVerificationPurpose;
import app.zzoop.api.domain.auth.RefreshToken;
import app.zzoop.api.domain.auth.RefreshTokenRepository;
import app.zzoop.api.domain.member.*;
import app.zzoop.api.security.JwtTokenProvider;
import app.zzoop.api.security.JwtTokenProvider.IssuedToken;
import app.zzoop.api.security.JwtTokenProvider.RegistrationClaims;
import app.zzoop.api.security.TokenType;
import io.jsonwebtoken.JwtException;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 회원가입·로그인·토큰 회전.
 *
 * 규칙 두 가지가 이 클래스 전체를 관통한다.
 *   1) 어떤 경로로 가입하든 휴대폰 인증 증명 토큰이 있어야 계정이 만들어진다.
 *   2) 로그인은 phoneVerified 가 true 인 계정에만 발급된다. 아니면
 *      휴대폰 인증 화면으로 보낸다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PhoneVerificationService phoneVerificationService;
    private final JwtTokenProvider tokenProvider;
    private final PasswordEncoder passwordEncoder;
    private final List<SocialTokenVerifier> socialVerifiers;

    /** 기동 시 한 번만 만든다 (요청 시점 지연 초기화는 동시성 문제를 만든다) */
    private Map<SocialProvider, SocialTokenVerifier> verifierByProvider;

    @PostConstruct
    void indexVerifiers() {
        Map<SocialProvider, SocialTokenVerifier> map = new EnumMap<>(SocialProvider.class);
        socialVerifiers.forEach(v -> map.put(v.provider(), v));
        this.verifierByProvider = Map.copyOf(map);
    }

    private SocialTokenVerifier verifierFor(SocialProvider provider) {
        SocialTokenVerifier verifier = verifierByProvider.get(provider);
        if (verifier == null) {
            throw new ApiException(ErrorCode.SOCIAL_PROVIDER_NOT_CONFIGURED,
                    provider + " 로그인은 아직 지원하지 않습니다.");
        }
        return verifier;
    }

    // ══════════════════════════════════════════════════════════════
    // 가입
    // ══════════════════════════════════════════════════════════════

    /** 이메일 회원가입. 휴대폰 인증 증명 토큰이 반드시 필요하다. */
    @Transactional
    public Issued signupWithEmail(EmailSignupRequest req, String userAgent, String clientIp) {
        String phone = phoneVerificationService.consumeToken(
                req.verificationToken(), PhoneVerificationPurpose.SIGNUP);

        if (userRepository.existsByEmail(req.email())) {
            throw new ApiException(ErrorCode.EMAIL_ALREADY_USED);
        }
        if (userRepository.existsByHandle(req.handle())) {
            throw new ApiException(ErrorCode.HANDLE_ALREADY_USED);
        }
        if (userRepository.existsByPhone(phone)) {
            throw new ApiException(ErrorCode.PHONE_ALREADY_USED);
        }

        User user = userRepository.save(User.builder()
                .handle(req.handle())
                .name(req.name())
                .email(req.email())
                .phone(phone)
                .phoneVerified(true)
                .passwordHash(passwordEncoder.encode(req.password()))
                .role(Role.USER)
                .title("새내기 탐험가")
                .build());

        return issueTokens(user, userAgent, clientIp);
    }

    /**
     * 소셜 회원가입. 소셜 인증(registrationToken)과 휴대폰 인증(verificationToken)을
     * 둘 다 통과해야 계정이 생긴다.
     */
    @Transactional
    public Issued signupWithSocial(SocialSignupRequest req, String userAgent, String clientIp) {
        RegistrationClaims claims;
        try {
            claims = tokenProvider.parseRegistrationToken(req.registrationToken());
        } catch (JwtException | IllegalArgumentException e) {
            throw new ApiException(ErrorCode.REGISTRATION_TOKEN_INVALID);
        }

        String phone = phoneVerificationService.consumeToken(
                req.verificationToken(), PhoneVerificationPurpose.SIGNUP);

        // 인증 화면에 머무는 동안 다른 창에서 먼저 가입했을 수 있다.
        if (userRepository.existsBySocialProviderAndSocialUid(claims.provider(), claims.providerUid())) {
            throw new ApiException(ErrorCode.SOCIAL_ALREADY_LINKED);
        }

        if (userRepository.existsByPhone(phone)) {
            throw new ApiException(ErrorCode.PHONE_ALREADY_USED);
        }

        String handle = req.handle() != null && !req.handle().isBlank()
                ? req.handle()
                : suggestHandle(claims.email(), claims.name());
        if (userRepository.existsByHandle(handle)) {
            throw new ApiException(ErrorCode.HANDLE_ALREADY_USED);
        }

        String name = firstNonBlank(req.name(), claims.name(), "탐험가");
        // 소셜 이메일이 이미 다른 계정에 쓰이고 있으면 이메일 없이 계정을 만든다.
        String email = claims.email();
        if (email != null && userRepository.existsByEmail(email)) {
            log.info("소셜 이메일이 이미 사용 중이라 이메일 없이 가입합니다. provider={}", claims.provider());
            email = null;
        }

        // 소셜 정보가 users 안에 함께 들어가므로 저장은 한 번이면 된다.
        User user = userRepository.save(User.builder()
                .handle(handle)
                .name(name)
                .email(email)
                .phone(phone)
                .phoneVerified(true)
                .role(Role.USER)
                .title("새내기 탐험가")
                .socialProvider(claims.provider())
                .socialUid(claims.providerUid())
                .socialEmail(claims.email())
                .build());

        return issueTokens(user, userAgent, clientIp);
    }

    // ══════════════════════════════════════════════════════════════
    // 로그인
    // ══════════════════════════════════════════════════════════════

    @Transactional
    public Issued loginWithEmail(LoginRequest req, String userAgent, String clientIp) {
        User user = userRepository.findByEmail(req.email())
                .orElseThrow(() -> new ApiException(ErrorCode.INVALID_CREDENTIALS));

        if (!user.hasPassword()) {
            // 소셜로만 가입한 계정에 비밀번호 로그인을 시도한 경우
            throw new ApiException(ErrorCode.SOCIAL_ONLY_ACCOUNT,
                    "소셜 로그인으로 가입된 계정입니다. Google 또는 Facebook 으로 로그인해 주세요.");
        }
        if (!passwordEncoder.matches(req.password(), user.getPasswordHash())) {
            throw new ApiException(ErrorCode.INVALID_CREDENTIALS);
        }
        assertLoginAllowed(user);

        if (!user.isPhoneVerified()) {
            // 과거에 만들어진 계정 등 휴대폰 인증 이력이 없는 경우
            throw new ApiException(ErrorCode.PHONE_VERIFICATION_REQUIRED);
        }

        return issueTokens(user, userAgent, clientIp);
    }

    /**
     * 소셜 로그인.
     * 연동된 계정이 없으면 가입 토큰을 발급해 휴대폰 인증 화면으로 유도한다.
     */
    @Transactional
    public SocialLoginResult loginWithSocial(SocialLoginRequest req, String userAgent, String clientIp) {
        SocialTokenVerifier verifier = verifierFor(req.provider());
        SocialProfile profile = verifier.verify(req.token());

        var linked = userRepository
                .findBySocialProviderAndSocialUid(profile.provider(), profile.providerUid());

        if (linked.isPresent()) {
            User user = linked.get();
            assertLoginAllowed(user);

            if (!user.isPhoneVerified()) {
                // 연동은 돼 있는데 휴대폰 인증이 끊긴 계정 — 다시 인증받는다.
                return SocialLoginResult.needsPhoneVerification(
                        buildRegistrationResponse(profile));
            }
            return SocialLoginResult.loggedIn(issueTokens(user, userAgent, clientIp));
        }

        // 미연동 = 신규 가입 경로. 반드시 휴대폰 인증을 거친다.
        return SocialLoginResult.needsPhoneVerification(buildRegistrationResponse(profile));
    }

    private PhoneVerificationRequiredResponse buildRegistrationResponse(SocialProfile profile) {
        String registrationToken = tokenProvider.createRegistrationToken(
                profile.provider(), profile.providerUid(), profile.email(), profile.name());
        return PhoneVerificationRequiredResponse.of(
                registrationToken, profile.email(), profile.name(),
                suggestHandle(profile.email(), profile.name()));
    }

    private void assertLoginAllowed(User user) {
        if (user.isDeleted()) {
            throw new ApiException(ErrorCode.INVALID_CREDENTIALS);
        }
        if (user.getStatus() == UserStatus.BLOCKED) {
            throw new ApiException(ErrorCode.ACCOUNT_BLOCKED);
        }
    }

    // ══════════════════════════════════════════════════════════════
    // 토큰
    // ══════════════════════════════════════════════════════════════

    /**
     * 리프레시 토큰 회전.
     * 요구사항대로 액세스·리프레시를 모두 새로 발급하고 기존 리프레시는 폐기한다.
     *
     * 이미 폐기된 토큰이 다시 들어오면 탈취로 간주해 해당 사용자의 모든 토큰을
     * 무효화한다(재사용 탐지). 정상 클라이언트는 폐기된 토큰을 다시 쓸 일이 없다.
     *
     * noRollbackFor 가 필요한 이유: 재사용을 감지하면 전체 토큰을 폐기한 뒤 예외를
     * 던지는데, 기본 설정이면 롤백되어 폐기가 취소된다. 그러면 탈취 대응이
     * 아무 일도 하지 않은 것이 된다. 이 메서드는 예외를 던지기 전에 DB를 바꾸는
     * 지점이 이 한 곳뿐이라 커밋시켜도 안전하다.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public Issued refresh(String refreshToken, String userAgent, String clientIp) {
        if (refreshToken == null || refreshToken.isBlank()) {
            throw new ApiException(ErrorCode.REFRESH_TOKEN_MISSING);
        }

        try {
            tokenProvider.parse(refreshToken, TokenType.REFRESH);
        } catch (JwtException | IllegalArgumentException e) {
            throw new ApiException(ErrorCode.REFRESH_TOKEN_INVALID);
        }

        String hash = tokenProvider.sha256(refreshToken);
        RefreshToken stored = refreshTokenRepository.findByTokenHash(hash)
                .orElseThrow(() -> new ApiException(ErrorCode.REFRESH_TOKEN_INVALID));

        OffsetDateTime now = OffsetDateTime.now();

        if (stored.isRevoked()) {
            Long userId = stored.getUser().getId();
            log.warn("폐기된 리프레시 토큰 재사용 감지. userId={} — 전체 세션을 종료합니다.", userId);
            refreshTokenRepository.revokeAllByUserId(userId, now);
            throw new ApiException(ErrorCode.REFRESH_TOKEN_REUSED);
        }
        if (stored.isExpired(now)) {
            throw new ApiException(ErrorCode.REFRESH_TOKEN_INVALID);
        }

        User user = stored.getUser();
        assertLoginAllowed(user);

        stored.revoke(now);
        return issueTokens(user, userAgent, clientIp);
    }

    /** 현재 기기만 로그아웃 */
    @Transactional
    public void logout(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) return;
        refreshTokenRepository.findByTokenHash(tokenProvider.sha256(refreshToken))
                .ifPresent(rt -> rt.revoke(OffsetDateTime.now()));
    }

    /** 모든 기기에서 로그아웃 */
    @Transactional
    public void logoutAll(UUID userUuid) {
        userRepository.findByUuid(userUuid).ifPresent(
                user -> refreshTokenRepository.revokeAllByUserId(user.getId(), OffsetDateTime.now()));
    }

    private Issued issueTokens(User user, String userAgent, String clientIp) {
        user.recordLogin(OffsetDateTime.now());

        String accessToken = tokenProvider.createAccessToken(user);
        IssuedToken refresh = tokenProvider.createRefreshToken(user);

        refreshTokenRepository.save(RefreshToken.builder()
                .user(user)
                .tokenHash(refresh.tokenHash())
                .expiresAt(refresh.expiresAt().atOffset(OffsetDateTime.now().getOffset()))
                .userAgent(userAgent)
                .clientIp(clientIp)
                .build());

        return new Issued(
                new AuthResponse(accessToken,
                        tokenProvider.getAccessTokenTtl().getSeconds(),
                        UserResponse.from(user)),
                refresh.token());
    }

    // ══════════════════════════════════════════════════════════════
    // 조회
    // ══════════════════════════════════════════════════════════════

    @Transactional(readOnly = true)
    public UserResponse me(UUID uuid) {
        return userRepository.findByUuid(uuid)
                .map(UserResponse::from)
                .orElseThrow(() -> new ApiException(ErrorCode.UNAUTHORIZED));
    }

    // ══════════════════════════════════════════════════════════════
    // 계정 찾기 / 비밀번호 재설정
    // ══════════════════════════════════════════════════════════════

    /**
     * 아이디 찾기. FIND_ID 용도로 휴대폰 인증을 마친 토큰이 필요하다.
     * 인증된 번호로 가입된 계정을 돌려주며, 이메일은 마스킹해서 내보낸다.
     */
    @Transactional
    public List<FoundAccount> findAccounts(String verificationToken) {
        String phone = phoneVerificationService.consumeToken(
                verificationToken, PhoneVerificationPurpose.FIND_ID);

        return userRepository.findByPhone(phone)
                .filter(u -> !u.isDeleted())
                .map(u -> List.of(new FoundAccount(
                        "@" + u.getHandle(),
                        maskEmail(u.getEmail()),
                        u.hasPassword(),
                        u.getCreatedAt())))
                .orElseGet(List::of);
    }

    /**
     * 비밀번호 재설정. RESET_PASSWORD 용도로 인증을 마친 토큰이 필요하다.
     * 재설정 후에는 모든 리프레시 토큰을 폐기해 다른 기기의 세션을 끊는다.
     */
    @Transactional
    public void resetPassword(String verificationToken, String newPassword) {
        String phone = phoneVerificationService.consumeToken(
                verificationToken, PhoneVerificationPurpose.RESET_PASSWORD);

        User user = userRepository.findByPhone(phone)
                .filter(u -> !u.isDeleted())
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND,
                        "해당 번호로 가입된 계정을 찾을 수 없습니다."));

        user.updatePassword(passwordEncoder.encode(newPassword));
        refreshTokenRepository.revokeAllByUserId(user.getId(), OffsetDateTime.now());
    }

    /** seoyeon.lee@gmail.com → se*******@gmail.com */
    private static String maskEmail(String email) {
        if (email == null || !email.contains("@")) return email;
        int at = email.indexOf('@');
        String local = email.substring(0, at);
        String head = local.length() <= 2 ? local : local.substring(0, 2);
        return head + "*".repeat(Math.max(local.length() - head.length(), 1)) + email.substring(at);
    }

    // ── 헬퍼 ────────────────────────────────────────────────────────

    /** 이메일 앞부분이나 이름으로 사용 가능한 핸들을 만들어 준다. */
    private String suggestHandle(String email, String name) {
        String base = null;
        if (email != null && email.contains("@")) {
            base = email.substring(0, email.indexOf('@'));
        } else if (name != null) {
            base = name;
        }
        base = base == null ? "" : base.toLowerCase().replaceAll("[^a-z0-9_]", "");
        if (base.length() < 3) base = "zzoop_" + base;
        if (base.length() > 16) base = base.substring(0, 16);

        String candidate = base;
        for (int i = 1; i <= 50 && userRepository.existsByHandle(candidate); i++) {
            candidate = base + i;
        }
        return candidate;
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) return v;
        }
        return null;
    }

    // ── 반환 타입 ───────────────────────────────────────────────────

    /** 응답 본문 + 쿠키로 내려갈 리프레시 토큰 */
    public record Issued(AuthResponse response, String refreshToken) {}

    /** 소셜 로그인 결과: 바로 로그인되었거나, 휴대폰 인증이 필요하거나 */
    public record SocialLoginResult(Issued issued, PhoneVerificationRequiredResponse pending) {

        public static SocialLoginResult loggedIn(Issued issued) {
            return new SocialLoginResult(issued, null);
        }

        public static SocialLoginResult needsPhoneVerification(PhoneVerificationRequiredResponse pending) {
            return new SocialLoginResult(null, pending);
        }

        public boolean requiresPhoneVerification() {
            return pending != null;
        }
    }
}
