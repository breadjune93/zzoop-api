package app.zzoop.api.auth;

import app.zzoop.api.common.ApiException;
import app.zzoop.api.common.ErrorCode;
import app.zzoop.api.config.AuthProperties;
import app.zzoop.api.domain.auth.PhoneVerification;
import app.zzoop.api.domain.auth.PhoneVerificationPurpose;
import app.zzoop.api.domain.auth.PhoneVerificationRepository;
import app.zzoop.api.security.JwtTokenProvider;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.OffsetDateTime;

/**
 * 휴대폰 본인확인.
 *
 * 이메일·구글·페이스북 어느 경로로 가입하든 이 서비스를 통과해야 한다.
 * 인증에 성공하면 1회용 verificationToken 이 발급되고, 가입 API 는 그 토큰을
 * 받아야만 계정을 만든다.
 *
 * ⚠️ SMS 외부 API 미연동 단계다. {@code sendCode} 는 실제 발송 대신 로그를 남기고,
 * expose-verification-code 가 켜져 있으면 응답으로 인증번호를 내려준다.
 * 실제 발송이 붙으면 {@link #dispatch} 안쪽만 교체하면 된다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PhoneVerificationService {

    /** 같은 번호로 이 시간 안에 보낼 수 있는 최대 횟수 */
    private static final Duration RESEND_WINDOW = Duration.ofMinutes(10);
    private static final int RESEND_LIMIT = 5;

    private final PhoneVerificationRepository repository;
    private final AuthProperties props;
    private final JwtTokenProvider tokenProvider;
    private final SecureRandom random = new SecureRandom();

    /** 하이픈·공백을 제거해 숫자만 남긴다. 저장·조회 모두 이 형태로 통일한다. */
    public static String normalize(String phone) {
        return phone == null ? null : phone.replaceAll("\\D", "");
    }

    // ── 발송 ────────────────────────────────────────────────────────

    @Transactional
    public Issued sendCode(String rawPhone, PhoneVerificationPurpose purpose) {
        String phone = normalize(rawPhone);
        OffsetDateTime now = OffsetDateTime.now();

        long recent = repository.countRecentByPhone(phone, now.minus(RESEND_WINDOW));
        if (recent >= RESEND_LIMIT) {
            throw new ApiException(ErrorCode.VERIFICATION_TOO_FREQUENT);
        }

        String code = generateCode();
        PhoneVerification verification = repository.save(PhoneVerification.builder()
                .phone(phone)
                .code(code)
                .purpose(purpose)
                .expiresAt(now.plus(props.getVerificationCodeTtl()))
                .build());

        dispatch(phone, code);

        return new Issued(
                verification.getExpiresAt(),
                props.getVerificationCodeTtl().getSeconds(),
                props.isExposeVerificationCode() ? code : null);
    }

    /**
     * 실제 발송 지점.
     * TODO: SMS 사업자(NHN Cloud / 알리고 등) 연동 시 이 메서드만 구현을 바꾸고
     *       application.properties 의 expose-verification-code 를 false 로 내릴 것.
     */
    private void dispatch(String phone, String code) {
        if (props.isExposeVerificationCode()) {
            log.warn("[DEV] SMS 미연동 — 인증번호를 응답/로그로 노출합니다. phone={}, code={}", phone, code);
        } else {
            log.info("인증번호 발송 요청. phone={}", phone);
        }
    }

    // ── 확인 ────────────────────────────────────────────────────────

    /**
     * noRollbackFor 가 중요하다. 코드가 틀렸을 때 attemptCount 를 올린 뒤 예외를 던지는데,
     * 기본 설정이면 RuntimeException 에 트랜잭션이 롤백되어 증가분이 사라진다.
     * 그러면 시도 횟수 제한이 영원히 걸리지 않아 6자리 코드를 무제한으로 때려볼 수 있다.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public Verified verifyCode(String rawPhone, String code, PhoneVerificationPurpose purpose) {
        String phone = normalize(rawPhone);
        OffsetDateTime now = OffsetDateTime.now();

        // 항상 가장 최근 발송 건만 대상으로 한다. 이전 코드는 자동으로 무효가 된다.
        PhoneVerification verification = repository
                .findFirstByPhoneAndPurposeOrderByIdDesc(phone, purpose)
                .orElseThrow(() -> new ApiException(ErrorCode.VERIFICATION_NOT_FOUND));

        if (verification.isExpired(now)) {
            throw new ApiException(ErrorCode.VERIFICATION_EXPIRED);
        }
        if (verification.exceededAttempts(props.getVerificationMaxAttempts())) {
            throw new ApiException(ErrorCode.VERIFICATION_ATTEMPTS_EXCEEDED);
        }

        if (!verification.getCode().equals(code)) {
            verification.increaseAttempt();
            throw new ApiException(ErrorCode.VERIFICATION_CODE_MISMATCH);
        }

        String token = tokenProvider.randomToken();
        OffsetDateTime tokenExpiresAt = now.plus(props.getVerificationTokenTtl());
        verification.markVerified(now, token, tokenExpiresAt);

        return new Verified(token, tokenExpiresAt);
    }

    // ── 소비 ────────────────────────────────────────────────────────

    /**
     * 가입/재설정 시점에 증명 토큰을 소비한다.
     * 성공하면 인증된 휴대폰 번호를 돌려준다. 토큰은 1회만 쓸 수 있다.
     */
    @Transactional
    public String consumeToken(String verificationToken, PhoneVerificationPurpose purpose) {
        OffsetDateTime now = OffsetDateTime.now();
        PhoneVerification verification = repository.findByVerificationToken(verificationToken)
                .orElseThrow(() -> new ApiException(ErrorCode.VERIFICATION_TOKEN_INVALID));

        if (verification.getPurpose() != purpose) {
            throw new ApiException(ErrorCode.VERIFICATION_TOKEN_INVALID,
                    "이 인증은 다른 용도로 발급되었습니다. 다시 인증해 주세요.");
        }
        if (!verification.isTokenUsable(now)) {
            throw new ApiException(ErrorCode.VERIFICATION_TOKEN_INVALID);
        }

        verification.consume(now);
        return verification.getPhone();
    }

    // ── 개발 전용 ───────────────────────────────────────────────────

    /** ⚠️ expose-verification-code 가 켜져 있을 때만 호출할 것 */
    @Transactional(readOnly = true)
    public java.util.List<PhoneVerification> recentForDev() {
        return repository.findTop20ByOrderByIdDesc();
    }

    public boolean isCodeExposed() {
        return props.isExposeVerificationCode();
    }

    private String generateCode() {
        return String.format("%06d", random.nextInt(1_000_000));
    }

    public record Issued(OffsetDateTime expiresAt, long expiresInSeconds, String devCode) {}

    public record Verified(String verificationToken, OffsetDateTime expiresAt) {}
}
