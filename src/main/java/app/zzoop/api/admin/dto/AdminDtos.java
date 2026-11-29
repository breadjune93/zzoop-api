package app.zzoop.api.admin.dto;

import app.zzoop.api.domain.admin.Admin;
import app.zzoop.api.domain.admin.AdminRole;
import app.zzoop.api.domain.admin.AdminStatus;
import app.zzoop.api.domain.member.Role;
import app.zzoop.api.domain.member.SocialProvider;
import app.zzoop.api.domain.member.User;
import app.zzoop.api.domain.member.UserStatus;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.Page;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

/**
 * 관리자 콘솔 API 의 요청·응답 타입.
 *
 * 전부 record 이고, 엔티티를 그대로 노출하지 않는다. 특히 password_hash 처럼
 * 절대 나가면 안 되는 값이 실수로 실려 나가지 않도록 응답 타입을 따로 둔다.
 */
public final class AdminDtos {

    private AdminDtos() {}

    // ══════════════════════════════════════════════════════════════
    // 공통
    // ══════════════════════════════════════════════════════════════

    /**
     * 목록 응답. Spring 의 Page 를 그대로 직렬화하면 내부 구조가 응답 스펙이
     * 되어 버려 버전을 올리기 어렵다. 필요한 것만 담아 보낸다.
     */
    public record PageResponse<T>(
            List<T> content,
            int page,
            int size,
            long totalElements,
            int totalPages
    ) {
        public static <E, T> PageResponse<T> of(Page<E> page, Function<E, T> mapper) {
            return new PageResponse<>(
                    page.getContent().stream().map(mapper).toList(),
                    page.getNumber(),
                    page.getSize(),
                    page.getTotalElements(),
                    page.getTotalPages());
        }
    }

    // ══════════════════════════════════════════════════════════════
    // 관리자 인증
    // ══════════════════════════════════════════════════════════════

    public record AdminLoginRequest(
            @NotBlank(message = "아이디를 입력해 주세요.") String username,
            @NotBlank(message = "비밀번호를 입력해 주세요.") String password
    ) {}

    /** 관리자 본인 정보. 로그인·/me 응답에 공통으로 쓴다. */
    public record AdminResponse(
            UUID uuid,
            String username,
            String name,
            String email,
            AdminRole role,
            AdminStatus status,
            OffsetDateTime lastLoginAt,
            OffsetDateTime createdAt
    ) {
        public static AdminResponse from(Admin a) {
            return new AdminResponse(
                    a.getUuid(), a.getUsername(), a.getName(), a.getEmail(),
                    a.getRole(), a.getStatus(), a.getLastLoginAt(), a.getCreatedAt());
        }
    }

    // ══════════════════════════════════════════════════════════════
    // 관리자 관리
    // ══════════════════════════════════════════════════════════════

    public record AdminCreateRequest(
            @NotBlank(message = "아이디를 입력해 주세요.")
            @Size(min = 3, max = 50, message = "아이디는 3~50자여야 합니다.")
            String username,

            @NotBlank(message = "이름을 입력해 주세요.")
            @Size(max = 50)
            String name,

            @Email(message = "이메일 형식을 확인해 주세요.")
            @Size(max = 255)
            String email,

            @NotBlank(message = "비밀번호를 입력해 주세요.")
            @Size(min = 8, max = 72, message = "비밀번호는 8자 이상이어야 합니다.")
            String password,

            @NotNull(message = "등급을 선택해 주세요.")
            AdminRole role
    ) {}

    /**
     * 부분 수정. null 인 필드는 건드리지 않는다.
     * password 는 값이 있을 때만 재설정한다.
     */
    public record AdminUpdateRequest(
            @Size(max = 50) String name,
            @Email(message = "이메일 형식을 확인해 주세요.") @Size(max = 255) String email,
            AdminRole role,
            AdminStatus status,
            @Size(min = 8, max = 72, message = "비밀번호는 8자 이상이어야 합니다.") String password
    ) {}

    // ══════════════════════════════════════════════════════════════
    // 사용자 관리
    // ══════════════════════════════════════════════════════════════

    /**
     * 사용자 목록 한 줄.
     *
     * ⚠️ 목업에 있던 '참여 게임 수'·'보상 수령 수'는 담지 않는다. game_participants /
     * coupon_issues 를 집계해야 하는데 해당 엔티티가 아직 없다. 없는 값을 0 으로
     * 채워 보내면 "게임을 한 번도 안 한 사용자"와 구분이 안 되므로 아예 뺐다.
     */
    public record AdminUserSummary(
            UUID uuid,
            String handle,
            String name,
            String email,
            String phone,
            boolean phoneVerified,
            Role role,
            String title,
            int level,
            int exp,
            int expMax,
            long pointBalance,
            UserStatus status,
            SocialProvider socialProvider,
            OffsetDateTime lastLoginAt,
            OffsetDateTime createdAt
    ) {
        public static AdminUserSummary from(User u) {
            return new AdminUserSummary(
                    u.getUuid(), u.getHandle(), u.getName(), u.getEmail(), u.getPhone(),
                    u.isPhoneVerified(), u.getRole(), u.getTitle(),
                    u.getLevel(), u.getExp(), u.getExpMax(), u.getPointBalance(),
                    u.getStatus(), u.getSocialProvider(),
                    u.getLastLoginAt(), u.getCreatedAt());
        }
    }

    /** 상세. 목록 항목에 가입 경로·탈퇴 시각을 더한다. */
    public record AdminUserDetailResponse(
            AdminUserSummary user,
            String signupMethod,
            OffsetDateTime socialLinkedAt,
            OffsetDateTime deletedAt,
            OffsetDateTime updatedAt
    ) {
        public static AdminUserDetailResponse from(User u) {
            String method = u.getSocialProvider() != null
                    ? u.getSocialProvider().name()
                    : "EMAIL";
            return new AdminUserDetailResponse(
                    AdminUserSummary.from(u), method,
                    u.getSocialLinkedAt(), u.getDeletedAt(), u.getUpdatedAt());
        }
    }

    public record UserStatusUpdateRequest(
            @NotNull(message = "변경할 상태를 선택해 주세요.") UserStatus status
    ) {}
}
