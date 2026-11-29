package app.zzoop.api.domain.member;

/**
 * 회원 권한.
 *
 * ⚠️ ADMIN 은 V7 에서 빠졌다. 운영자는 users 가 아니라 admins 테이블로
 * 분리되었고 등급은 {@link app.zzoop.api.domain.admin.AdminRole} 이 갖는다.
 * DB 에도 ck_users_role CHECK (role IN ('USER','PARTNER')) 가 걸려 있으므로
 * 여기에 ADMIN 을 되살리면 INSERT 가 실패한다.
 *
 * 프런트의 zzoop-web/src/app/lib/session.ts 의 Role 과 값이 정확히 일치해야 한다.
 */
public enum Role {
    /** 일반 회원 */
    USER,
    /** 제휴사·광고주 */
    PARTNER
}
