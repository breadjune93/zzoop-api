package app.zzoop.api.domain.game;

/** 보물 인증 수단. 한 보물에 여러 개를 걸 수 있다. */
public enum VerifyMethod {
    /** 숫자 코드 입력 */
    CODE,
    /** QR 스캔 */
    QR,
    /** 사진 촬영 */
    PHOTO
}
