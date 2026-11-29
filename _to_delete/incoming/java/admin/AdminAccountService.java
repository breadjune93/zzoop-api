package app.zzoop.api.admin;

import app.zzoop.api.admin.dto.AdminDtos.AdminCreateRequest;
import app.zzoop.api.admin.dto.AdminDtos.AdminUpdateRequest;
import app.zzoop.api.common.ApiException;
import app.zzoop.api.common.ErrorCode;
import app.zzoop.api.domain.admin.Admin;
import app.zzoop.api.domain.admin.AdminRepository;
import app.zzoop.api.domain.admin.AdminRole;
import app.zzoop.api.domain.admin.AdminStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * 관리자 관리(관리자 계정 CRUD).
 *
 * 인가는 컨트롤러의 @AdminAuth(superOnly=true) 가 처리한다. 이 서비스는
 * 그 위에서 **자기 발등을 찍는 조작**만 막는다. 셋 다 실제로 겪을 수 있는 사고다.
 *   1. 자기 자신을 차단하거나 강등해 콘솔에서 튕겨 나가는 것
 *   2. 자기 자신을 삭제하는 것
 *   3. 마지막 남은 SUPER_ADMIN 을 없애 아무도 관리자를 만들 수 없게 되는 것
 */
@Service
@RequiredArgsConstructor
public class AdminAccountService {

    private static final int MAX_PAGE_SIZE = 100;

    private final AdminRepository adminRepository;
    private final PasswordEncoder passwordEncoder;

    @Transactional(readOnly = true)
    public Page<Admin> search(String keyword, int page, int size) {
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        int safePage = Math.max(page, 0);
        String normalized = (keyword == null || keyword.isBlank()) ? null : keyword.trim();
        return adminRepository.search(
                normalized,
                PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.ASC, "id")));
    }

    @Transactional
    public Admin create(AdminCreateRequest req) {
        if (adminRepository.existsByUsername(req.username())) {
            throw new ApiException(ErrorCode.HANDLE_ALREADY_USED, "이미 사용 중인 관리자 아이디입니다.");
        }
        String email = normalizeEmail(req.email());
        if (email != null && adminRepository.existsByEmail(email)) {
            throw new ApiException(ErrorCode.EMAIL_ALREADY_USED);
        }

        return adminRepository.save(Admin.builder()
                .username(req.username())
                .name(req.name())
                .email(email)
                .passwordHash(passwordEncoder.encode(req.password()))
                .role(req.role())
                .status(AdminStatus.ACTIVE)
                .build());
    }

    @Transactional
    public Admin update(UUID targetUuid, AdminUpdateRequest req, UUID actorUuid) {
        Admin target = get(targetUuid);
        boolean isSelf = target.getUuid().equals(actorUuid);

        // 이메일 중복은 값이 실제로 바뀔 때만 본다.
        String email = normalizeEmail(req.email());
        if (email != null && !email.equals(target.getEmail()) && adminRepository.existsByEmail(email)) {
            throw new ApiException(ErrorCode.EMAIL_ALREADY_USED);
        }

        if (req.name() != null || req.email() != null) {
            target.updateProfile(req.name(), email);
        }

        if (req.role() != null && req.role() != target.getRole()) {
            if (isSelf) {
                throw new ApiException(ErrorCode.INVALID_REQUEST, "자기 자신의 등급은 변경할 수 없습니다.");
            }
            if (target.isSuperAdmin()) {
                assertNotLastSuperAdmin(target);
            }
            target.changeRole(req.role());
        }

        if (req.status() != null && req.status() != target.getStatus()) {
            if (isSelf) {
                throw new ApiException(ErrorCode.INVALID_REQUEST, "자기 자신의 상태는 변경할 수 없습니다.");
            }
            if (req.status() == AdminStatus.BLOCKED && target.isSuperAdmin()) {
                assertNotLastSuperAdmin(target);
            }
            if (req.status() == AdminStatus.BLOCKED) {
                target.block();
            } else {
                target.unblock();
            }
        }

        if (req.password() != null && !req.password().isBlank()) {
            target.updatePassword(passwordEncoder.encode(req.password()));
        }

        return target;
    }

    @Transactional
    public void delete(UUID targetUuid, UUID actorUuid) {
        Admin target = get(targetUuid);
        if (target.getUuid().equals(actorUuid)) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "자기 자신은 삭제할 수 없습니다.");
        }
        if (target.isSuperAdmin()) {
            assertNotLastSuperAdmin(target);
        }
        target.softDelete();
    }

    @Transactional(readOnly = true)
    public Admin get(UUID uuid) {
        return adminRepository.findByUuidAndDeletedAtIsNull(uuid)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "관리자를 찾을 수 없습니다."));
    }

    // ── 내부 ────────────────────────────────────────────────────────

    /**
     * 대상이 마지막 활성 SUPER_ADMIN 이면 막는다.
     * 대상 본인이 활성 상태여야 카운트에 포함되므로, 이미 차단된 계정을
     * 지우는 것은 허용된다.
     */
    private void assertNotLastSuperAdmin(Admin target) {
        if (target.getStatus() != AdminStatus.ACTIVE) return;
        long activeSupers = adminRepository
                .countByRoleAndStatusAndDeletedAtIsNull(AdminRole.SUPER_ADMIN, AdminStatus.ACTIVE);
        if (activeSupers <= 1) {
            throw new ApiException(ErrorCode.INVALID_REQUEST,
                    "마지막 최고 관리자입니다. 다른 최고 관리자를 먼저 지정해 주세요.");
        }
    }

    private String normalizeEmail(String email) {
        return (email == null || email.isBlank()) ? null : email.trim();
    }
}
