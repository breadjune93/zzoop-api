package app.zzoop.api.domain.admin;

/**
 * 관리자 등급. 회원의 {@link app.zzoop.api.domain.member.Role} 과는 별개다.
 * DDL 의 admins.role 값과 정확히 일치해야 한다.
 */
public enum AdminRole {
    /** 관리자 계정을 만들고 지울 수 있다 */
    SUPER_ADMIN,
    /** 운영 업무만. 관리자 관리 화면은 읽기만 가능하다 */
    OPERATOR
}
