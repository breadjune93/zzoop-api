package app.zzoop.api.admin;

import app.zzoop.api.common.ApiException;
import app.zzoop.api.common.ErrorCode;
import app.zzoop.api.domain.member.User;
import app.zzoop.api.domain.member.UserRepository;
import app.zzoop.api.domain.member.UserStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * 관리자 콘솔의 사용자 관리.
 *
 * 목업 데이터를 걷어내고 users 테이블을 직접 읽는다. 여기서 다루는 것은
 * users 뿐이다 — 관리자는 V7 에서 admins 로 분리되었으므로 이 목록에
 * 섞여 나오지 않는다.
 */
@Service
@RequiredArgsConstructor
public class AdminUserService {

    /** 한 번에 너무 큰 페이지를 요청해 DB를 훑지 못하게 막는다. */
    private static final int MAX_PAGE_SIZE = 100;

    private final UserRepository userRepository;

    @Transactional(readOnly = true)
    public Page<User> search(String keyword, UserStatus status, int page, int size) {
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        int safePage = Math.max(page, 0);
        String normalized = (keyword == null || keyword.isBlank()) ? null : keyword.trim();

        return userRepository.searchForAdmin(
                normalized, status,
                PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "createdAt")));
    }

    @Transactional(readOnly = true)
    public User get(UUID uuid) {
        return userRepository.findByUuid(uuid)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "사용자를 찾을 수 없습니다."));
    }

    /**
     * 상태 변경(차단 / 해제 / 휴면).
     *
     * 탈퇴한 계정은 되살리지 않는다 — 상태만 바꿔 봐야 로그인은 여전히
     * 막히고(isLoginAllowed 가 deletedAt 을 함께 본다), 되살리기는 복구
     * 절차가 따로 필요한 일이다.
     */
    @Transactional
    public User changeStatus(UUID uuid, UserStatus status) {
        User user = get(uuid);
        if (user.isDeleted()) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "탈퇴한 계정은 상태를 변경할 수 없습니다.");
        }
        user.changeStatus(status);
        return user;
    }
}
