package app.zzoop.api.security;

import app.zzoop.api.domain.member.Role;

import java.util.UUID;

/**
 * 액세스 토큰에서 복원한 인증 주체.
 * DB 조회 없이 토큰만으로 만들어지므로, 권한 판단 이상의 정보가 필요하면
 * 서비스에서 UUID로 사용자를 다시 조회한다.
 */
public record AuthPrincipal(UUID uuid, Role role, String handle) {

    // 관리자는 admins 테이블로 분리되었다(V7). 관리자 주체는
    // app.zzoop.api.security.AdminPrincipal 이며 여기에는 등장하지 않는다.

    public boolean isPartner() {
        return role == Role.PARTNER;
    }
}
