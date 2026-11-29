package app.zzoop.api.domain.member;

/**
 * 회원 상태. DDL의 ck_users_status 제약(ACTIVE/BLOCKED/DORMANT)과 일치해야 한다.
 */
public enum UserStatus {
    ACTIVE,   // 정상
    BLOCKED,  // 차단
    DORMANT   // 휴면
}
