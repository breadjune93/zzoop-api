package app.zzoop.api.domain.auth;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;

/**
 * 휴대폰 본인확인 (phone_verifications).
 *
 * 흐름:
 *   1) 발송 — 6자리 코드 생성, expiresAt 설정
 *   2) 확인 — 코드 일치 시 verifiedAt 기록 + 1회용 verificationToken 발급
 *   3) 사용 — 가입/재설정 API가 토큰을 제시하면 consumedAt 을 찍어 재사용을 막는다
 *
 * ⚠️ SMS 외부 API 미연동 단계라 code 를 평문으로 들고 있다. 실제 발송이
 * 붙으면 code 는 해시로 바꾸고 응답 노출(expose-verification-code)을 끄세요.
 */
@Entity
@Table(name = "phone_verifications")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PhoneVerification {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 하이픈을 제거한 숫자만 저장한다 (01012345678) */
    @Column(name = "phone", nullable = false, length = 20)
    private String phone;

    @Column(name = "code", nullable = false, length = 6)
    private String code;

    @Enumerated(EnumType.STRING)
    @Column(name = "purpose", nullable = false, length = 20)
    private PhoneVerificationPurpose purpose;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount = 0;

    @Column(name = "expires_at", nullable = false)
    private OffsetDateTime expiresAt;

    @Column(name = "verified_at")
    private OffsetDateTime verifiedAt;

    /** 인증 성공 시 발급되는 1회용 증명 토큰 (랜덤 hex 64자) */
    @Column(name = "verification_token", unique = true, length = 64)
    private String verificationToken;

    @Column(name = "token_expires_at")
    private OffsetDateTime tokenExpiresAt;

    @Column(name = "consumed_at")
    private OffsetDateTime consumedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Builder
    private PhoneVerification(String phone, String code, PhoneVerificationPurpose purpose,
                              OffsetDateTime expiresAt) {
        this.phone = phone;
        this.code = code;
        this.purpose = purpose;
        this.expiresAt = expiresAt;
        this.createdAt = OffsetDateTime.now();
    }

    // ── 도메인 행위 ──────────────────────────────────────────────────

    public boolean isExpired(OffsetDateTime at) {
        return this.expiresAt.isBefore(at);
    }

    public boolean isVerified() {
        return this.verifiedAt != null;
    }

    public void increaseAttempt() {
        this.attemptCount++;
    }

    public boolean exceededAttempts(int max) {
        return this.attemptCount >= max;
    }

    /** 코드 확인 성공. 증명 토큰을 붙여 준다. */
    public void markVerified(OffsetDateTime at, String verificationToken, OffsetDateTime tokenExpiresAt) {
        this.verifiedAt = at;
        this.verificationToken = verificationToken;
        this.tokenExpiresAt = tokenExpiresAt;
    }

    /** 증명 토큰이 지금 사용 가능한 상태인지 */
    public boolean isTokenUsable(OffsetDateTime at) {
        return this.verifiedAt != null
                && this.consumedAt == null
                && this.tokenExpiresAt != null
                && !this.tokenExpiresAt.isBefore(at);
    }

    public void consume(OffsetDateTime at) {
        this.consumedAt = at;
    }
}
