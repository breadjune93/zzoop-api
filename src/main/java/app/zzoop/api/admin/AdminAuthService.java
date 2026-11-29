package app.zzoop.api.admin;

import app.zzoop.api.admin.dto.AdminDtos.AdminLoginRequest;
import app.zzoop.api.common.ApiException;
import app.zzoop.api.common.ErrorCode;
import app.zzoop.api.domain.admin.Admin;
import app.zzoop.api.domain.admin.AdminRepository;
import app.zzoop.api.security.AdminPrincipal;
import app.zzoop.api.security.JwtTokenProvider;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 관리자 인증.
 *
 * 회원 인증(AuthService)과 완전히 분리되어 있다. 저장소도 다르고(admins),
 * 로그인 키도 다르며(username), 토큰 종류도 다르다(typ=ADMIN_ACCESS).
 *
 * 회원 쪽과 달리 리프레시 토큰 회전을 두지 않았다. 관리자 토큰은 8시간짜리
 * httpOnly 쿠키 하나로 끝난다 — 관리자 수가 적고 접속 기기가 고정적이라
 * 회전·재사용 탐지 테이블을 하나 더 유지하는 비용이 이득보다 크다.
 * 만료되면 다시 로그인한다.
 */
@Service
@RequiredArgsConstructor
public class AdminAuthService {

    private final AdminRepository adminRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider tokenProvider;

    /** 아이디/비밀번호가 틀렸을 때 어느 쪽이 틀렸는지 알려 주지 않는다. */
    private static final String CREDENTIALS_MESSAGE = "아이디 또는 비밀번호가 올바르지 않습니다.";

    @Transactional
    public LoggedIn login(AdminLoginRequest req) {
        Admin admin = adminRepository.findByUsernameAndDeletedAtIsNull(req.username())
                .orElseThrow(() -> new ApiException(ErrorCode.INVALID_CREDENTIALS, CREDENTIALS_MESSAGE));

        if (!passwordEncoder.matches(req.password(), admin.getPasswordHash())) {
            throw new ApiException(ErrorCode.INVALID_CREDENTIALS, CREDENTIALS_MESSAGE);
        }
        if (admin.isBlocked()) {
            throw new ApiException(ErrorCode.ACCOUNT_BLOCKED, "이용이 제한된 관리자 계정입니다.");
        }

        admin.touchLogin();
        return new LoggedIn(admin, tokenProvider.createAdminToken(admin));
    }

    /**
     * 토큰의 주체를 DB에서 다시 확인한다.
     *
     * 토큰만 믿으면 등급을 강등하거나 계정을 차단해도 최대 8시간 동안 그대로
     * 통한다. /me 와 권한이 필요한 작업에서는 반드시 이 메서드로 되짚는다.
     */
    @Transactional(readOnly = true)
    public Admin require(AdminPrincipal principal) {
        Admin admin = adminRepository.findByUuidAndDeletedAtIsNull(principal.uuid())
                .orElseThrow(() -> new ApiException(ErrorCode.UNAUTHORIZED, "관리자 계정을 찾을 수 없습니다."));
        if (admin.isBlocked()) {
            throw new ApiException(ErrorCode.ACCOUNT_BLOCKED, "이용이 제한된 관리자 계정입니다.");
        }
        return admin;
    }

    public record LoggedIn(Admin admin, String token) {}
}
