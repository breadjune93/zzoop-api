package app.zzoop.api.domain.auth;

import app.zzoop.api.domain.member.User;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;

/**
 * 리프레시 토큰 (refresh_tokens).
 *
 * 토큰 원문(JWT)은 저장하지 않고 SHA-256 해시만 보관한다. DB가 유출돼도
 * 토큰을 복원할 수 없고, 회전·폐기는 해시 조회만으로 가능하다.
 */
@Entity
@Table(name = "refresh_tokens")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RefreshToken {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    /** 토큰 원문의 SHA-256 (hex 64자) */
    @Column(name = "token_hash", nullable = false, unique = true, length = 64)
    private String tokenHash;

    @Column(name = "expires_at", nullable = false)
    private OffsetDateTime expiresAt;

    @Column(name = "revoked", nullable = false)
    private boolean revoked = false;

    @Column(name = "revoked_at")
    private OffsetDateTime revokedAt;

    /** 어떤 기기에서 발급됐는지 (세션 목록·이상 감지용) */
    @Column(name = "user_agent", length = 255)
    private String userAgent;

    @Column(name = "client_ip", length = 45)
    private String clientIp;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Builder
    private RefreshToken(User user, String tokenHash, OffsetDateTime expiresAt,
                         String userAgent, String clientIp) {
        this.user = user;
        this.tokenHash = tokenHash;
        this.expiresAt = expiresAt;
        this.userAgent = truncate(userAgent, 255);
        this.clientIp = truncate(clientIp, 45);
        this.createdAt = OffsetDateTime.now();
    }

    private static String truncate(String value, int max) {
        if (value == null) return null;
        return value.length() <= max ? value : value.substring(0, max);
    }

    public void revoke(OffsetDateTime at) {
        this.revoked = true;
        this.revokedAt = at;
    }

    public boolean isExpired(OffsetDateTime at) {
        return this.expiresAt.isBefore(at);
    }

    /** 회전에 쓸 수 있는 유효한 토큰인지 */
    public boolean isUsable(OffsetDateTime at) {
        return !this.revoked && !isExpired(at);
    }
}
