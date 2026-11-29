package app.zzoop.api.security;

import app.zzoop.api.domain.admin.AdminRole;

import java.util.UUID;

/**
 * 관리자 토큰에서 복원한 인증 주체.
 *
 * 회원용 {@link AuthPrincipal} 과 타입이 다르다는 점이 핵심이다. 관리자
 * 엔드포인트는 이 타입만 받으므로, 회원 액세스 토큰을 들고 와도 주입되지 않는다.
 * (토큰 자체도 typ=ADMIN_ACCESS 로 구분되어 파싱 단계에서 걸러진다)
 */
public record AdminPrincipal(UUID uuid, AdminRole role, String username) {

    public boolean isSuperAdmin() {
        return role == AdminRole.SUPER_ADMIN;
    }
}
