package app.zzoop.api.domain.admin;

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
 * 운영자 계정(admins). 회원(users)과 저장소가 분리되어 있다.
 *
 * 분리 이유는 V7__split_admins.sql 헤더에 적어 두었다. 요약하면 관리자에게는
 * 휴대폰 인증·소셜 연동·레벨/포인트가 전부 무의미하고, 로그인 경로도 달라야
 * 하기 때문이다. 로그인 키는 email 이 아니라 {@link #username} 이다.
 */
@Entity
@Table(name = "admins")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Admin extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * 외부 노출용 식별자. JWT subject 로 쓴다.
     *
     * ⚠️ users.uuid 와 같은 이유로 @JdbcTypeCode(CHAR) 가 필요하다. Hibernate 는
     * UUID 를 기본적으로 BINARY(16) 으로 바인딩하는데 컬럼은 CHAR(36) 이다.
     */
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "uuid", nullable = false, unique = true, updatable = false, length = 36)
    private UUID uuid;

    /** 관리자 로그인 ID */
    @Column(name = "username", nullable = false, unique = true, length = 50)
    private String username;

    @Column(name = "name", nullable = false, length = 50)
    private String name;

    /** 연락용. 로그인 키가 아니다. */
    @Column(name = "email", unique = true, length = 255)
    private String email;

    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 20)
    private AdminRole role = AdminRole.OPERATOR;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private AdminStatus status = AdminStatus.ACTIVE;

    @Column(name = "last_login_at")
    private OffsetDateTime lastLoginAt;

    @Column(name = "deleted_at")
    private OffsetDateTime deletedAt;

    @Builder
    private Admin(String username, String name, String email, String passwordHash,
                  AdminRole role, AdminStatus status) {
        this.uuid = UUID.randomUUID();
        this.username = username;
        this.name = name;
        this.email = email;
        this.passwordHash = passwordHash;
        if (role != null) this.role = role;
        if (status != null) this.status = status;
    }

    // ── 상태 ────────────────────────────────────────────────────────

    public boolean isSuperAdmin() {
        return this.role == AdminRole.SUPER_ADMIN;
    }

    public boolean isBlocked() {
        return this.status == AdminStatus.BLOCKED;
    }

    public boolean isDeleted() {
        return this.deletedAt != null;
    }

    // ── 변경 ────────────────────────────────────────────────────────

    public void touchLogin() {
        this.lastLoginAt = OffsetDateTime.now();
    }

    public void updateProfile(String name, String email) {
        if (name != null && !name.isBlank()) this.name = name;
        this.email = (email == null || email.isBlank()) ? null : email;
    }

    public void updatePassword(String encodedPassword) {
        this.passwordHash = encodedPassword;
    }

    public void changeRole(AdminRole role) {
        if (role != null) this.role = role;
    }

    public void block() {
        this.status = AdminStatus.BLOCKED;
    }

    public void unblock() {
        this.status = AdminStatus.ACTIVE;
    }

    /**
     * 소프트 삭제. username·email 의 UNIQUE 를 비워 주기 위해 값 뒤에 uuid 를
     * 덧붙여 둔다. 그러지 않으면 같은 아이디로 다시 만들 수 없다.
     */
    public void softDelete() {
        this.deletedAt = OffsetDateTime.now();
        this.status = AdminStatus.BLOCKED;
        String suffix = "#" + this.uuid.toString().substring(0, 8);
        if (this.username.length() + suffix.length() <= 50) {
            this.username = this.username + suffix;
        }
        if (this.email != null && this.email.length() + suffix.length() <= 255) {
            this.email = this.email + suffix;
        }
    }
}
