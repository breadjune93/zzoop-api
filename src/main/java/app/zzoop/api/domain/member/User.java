package app.zzoop.api.domain.member;

import app.zzoop.api.domain.common.BaseTimeEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * 회원(users). 파트너(role=PARTNER)도 이 테이블로 관리한다.
 * 관리자(role=ADMIN)는 더 이상 여기 없다 — V7 에서 admins 테이블로 분리했다.
 * DDL: db/migration/{vendor} / 문서: docs/DATABASE_DESIGN.md
 */
@Entity
@Table(name = "users")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class User extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * 외부 노출용 식별자 (애플리케이션에서 생성)
     *
     * ⚠️ @JdbcTypeCode(CHAR) 를 빼면 안 된다. Hibernate 6+ 는 java.util.UUID 를
     * 기본적으로 BINARY(16) 으로 바인딩하는데, 이 스키마의 uuid 컬럼은
     * CHAR(36) 이다. 그대로 두면 INSERT 시 MySQL 이 16바이트를 utf8mb4
     * 문자열로 해석하다 "Incorrect string value ... for column 'uuid'" 로 터지고,
     * 읽을 때도 36바이트를 UUID 바이트로 해석해 값이 깨진다.
     */
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "uuid", nullable = false, unique = true, updatable = false, length = 36)
    private UUID uuid;

    /** 사용자 핸들 (@seoyeon_lee) */
    @Column(name = "handle", nullable = false, unique = true, length = 50)
    private String handle;

    @Column(name = "name", nullable = false, length = 50)
    private String name;

    @Column(name = "email", unique = true, length = 255)
    private String email;

    @Column(name = "phone", length = 20)
    private String phone;

    /**
     * 휴대폰 본인확인 완료 여부.
     * 이메일·구글·페이스북 어느 경로로 가입했든 이 값이 true 여야 로그인이 완료된다.
     */
    @Column(name = "phone_verified", nullable = false)
    private boolean phoneVerified = false;

    /** 소셜 전용 계정은 null 가능 */
    @Column(name = "password_hash", length = 255)
    private String passwordHash;

    // ── 소셜 연동 ────────────────────────────────────────────────────
    //
    // 원래는 user_social_accounts 별도 테이블이었으나 users 안으로 합쳤다.
    // 가입 로직이 "휴대폰 번호 1개 = 계정 1개"를 강제하고 있어 한 계정에
    // 소셜을 여러 개 붙이는 경우가 실제로 생기지 않기 때문이다.
    // (provider, uid) 에 유일 인덱스가 걸려 있어 같은 소셜 계정으로 두 개의
    // zzoop 계정이 만들어지는 것은 DB가 막는다.

    @Enumerated(EnumType.STRING)
    @Column(name = "social_provider", length = 20)
    private SocialProvider socialProvider;

    /** 제공자가 발급한 고유 식별자 (Google sub, Facebook id) */
    @Column(name = "social_uid", length = 255)
    private String socialUid;

    /**
     * 연동 시점에 제공자가 알려준 이메일. 참고용이며 로그인 키로 쓰지 않는다.
     * email 이 이미 다른 계정에 쓰이고 있으면 users.email 은 null 로 두기 때문에
     * "소셜에서는 뭐라고 왔는지"를 남겨 둘 자리가 따로 필요하다.
     */
    @Column(name = "social_email", length = 255)
    private String socialEmail;

    @Column(name = "social_linked_at")
    private OffsetDateTime socialLinkedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 20)
    private Role role = Role.USER;

    /** 칭호 (보물 사냥꾼 등) */
    @Column(name = "title", length = 50)
    private String title;

    @Column(name = "level", nullable = false)
    private int level = 1;

    @Column(name = "exp", nullable = false)
    private int exp = 0;

    @Column(name = "exp_max", nullable = false)
    private int expMax = 100;

    /** 포인트 잔액(원장 집계 캐시) */
    @Column(name = "point_balance", nullable = false)
    private long pointBalance = 0L;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private UserStatus status = UserStatus.ACTIVE;

    @Column(name = "last_login_at")
    private OffsetDateTime lastLoginAt;

    @Column(name = "deleted_at")
    private OffsetDateTime deletedAt;

    @Builder
    private User(String handle, String name, String email, String phone,
                 Boolean phoneVerified, String passwordHash, Role role, String title,
                 Integer level, Integer exp, Integer expMax,
                 Long pointBalance, UserStatus status,
                 SocialProvider socialProvider, String socialUid, String socialEmail) {
        this.uuid = UUID.randomUUID();
        this.handle = handle;
        this.name = name;
        this.email = email;
        this.phone = phone;
        this.phoneVerified = phoneVerified != null && phoneVerified;
        this.passwordHash = passwordHash;
        if (socialUid != null && socialProvider != null) {
            linkSocial(socialProvider, socialUid, socialEmail);
        }
        this.role = role != null ? role : Role.USER;
        this.title = title;
        this.level = level != null ? level : 1;
        this.exp = exp != null ? exp : 0;
        this.expMax = expMax != null ? expMax : 100;
        this.pointBalance = pointBalance != null ? pointBalance : 0L;
        this.status = status != null ? status : UserStatus.ACTIVE;
    }

    // ── 도메인 행위 ──────────────────────────────────────────────────

    public void changeProfile(String name, String title) {
        if (name != null) this.name = name;
        if (title != null) this.title = title;
    }

    public void updatePassword(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    /** 휴대폰 본인확인 완료 처리. 번호가 바뀌면 함께 갱신한다. */
    public void verifyPhone(String phone) {
        this.phone = phone;
        this.phoneVerified = true;
    }

    public void recordLogin(OffsetDateTime at) {
        this.lastLoginAt = at;
    }

    public void addPoints(long amount) {
        this.pointBalance += amount;
    }

    public void block() {
        this.status = UserStatus.BLOCKED;
    }

    public void unblock() {
        this.status = UserStatus.ACTIVE;
    }

    public void softDelete(OffsetDateTime at) {
        this.deletedAt = at;
    }

    /**
     * 관리자 콘솔의 상태 변경(정상 / 차단 / 휴면).
     * block()/unblock() 은 두 상태만 다루므로 DORMANT 까지 필요한 곳에서 쓴다.
     */
    public void changeStatus(UserStatus status) {
        if (status != null) this.status = status;
    }

    public boolean isDeleted() {
        return this.deletedAt != null;
    }

    /** 로그인 가능한 상태인지 (탈퇴/차단이 아닌지) */
    public boolean isLoginAllowed() {
        return !isDeleted() && this.status == UserStatus.ACTIVE;
    }

    /** 비밀번호 로그인이 가능한 계정인지 (소셜 전용 계정은 false) */
    public boolean hasPassword() {
        return this.passwordHash != null && !this.passwordHash.isBlank();
    }

    /** 소셜 계정이 연동돼 있는지 */
    public boolean hasSocial() {
        return this.socialProvider != null && this.socialUid != null;
    }

    /** 소셜 계정 연동(또는 교체). email 은 참고용이라 null 이어도 된다. */
    public void linkSocial(SocialProvider provider, String uid, String email) {
        this.socialProvider = provider;
        this.socialUid = uid;
        this.socialEmail = email;
        this.socialLinkedAt = OffsetDateTime.now();
    }

    public void unlinkSocial() {
        this.socialProvider = null;
        this.socialUid = null;
        this.socialEmail = null;
        this.socialLinkedAt = null;
    }
}
