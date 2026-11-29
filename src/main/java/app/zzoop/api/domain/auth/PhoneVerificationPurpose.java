package app.zzoop.api.domain.auth;

/**
 * 휴대폰 인증 용도.
 * 같은 번호라도 용도가 다르면 별개의 인증으로 취급한다.
 */
public enum PhoneVerificationPurpose {
    /** 신규 가입 (이메일/구글/페이스북 공통) */
    SIGNUP,
    /** 아이디 찾기 */
    FIND_ID,
    /** 비밀번호 재설정 */
    RESET_PASSWORD
}
