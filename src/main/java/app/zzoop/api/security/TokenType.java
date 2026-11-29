package app.zzoop.api.security;

/**
 * JWT 용도 구분. typ 클레임으로 실어 서로 바꿔치기해 쓰지 못하게 한다.
 * (액세스 토큰을 리프레시로 쓰거나 그 반대를 막는다)
 */
public enum TokenType {
    ACCESS,
    REFRESH,
    /** 소셜 인증은 끝났지만 휴대폰 인증이 남은 상태를 이어 주는 토큰 */
    REGISTRATION,
    /**
     * 관리자 세션 토큰. 회원 토큰과 typ 이 달라 서로 바꿔 쓸 수 없다 —
     * 회원 액세스 토큰으로 관리자 API 를 부르면 파싱 단계에서 걸린다.
     */
    ADMIN_ACCESS
}
