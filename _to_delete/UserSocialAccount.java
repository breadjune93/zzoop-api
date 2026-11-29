package app.zzoop.api.domain.member;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;

/**
 * 소셜 로그인 연동 계정 (user_social_accounts).
 * (provider, providerUid) 조합이 유일하다.
 */
@Entity
@Table(name = "user_social_accounts")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class UserSocialAccount {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 지연 로딩으로 두어 로그인 경로에서 불필요한 조인을 막는다. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(name = "provider", nullable = false, length = 20)
    private SocialProvider provider;

    /** 제공자가 발급한 고유 식별자 (Google sub, Facebook id) */
    @Column(name = "provider_uid", nullable = false, length = 255)
    private String providerUid;

    /** 연동 시점에 제공자가 알려준 이메일. 참고용이며 로그인 키로 쓰지 않는다. */
    @Column(name = "email", length = 255)
    private String email;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Builder
    private UserSocialAccount(User user, SocialProvider provider, String providerUid, String email) {
        this.user = user;
        this.provider = provider;
        this.providerUid = providerUid;
        this.email = email;
        this.createdAt = OffsetDateTime.now();
    }
}
