package app.zzoop.api.domain.member;

/**
 * 소셜 로그인 제공자.
 * 현재 구현된 것은 GOOGLE / FACEBOOK 이고 나머지는 스키마 호환을 위해 남겨 둔다.
 */
public enum SocialProvider {
    GOOGLE,
    FACEBOOK,
    KAKAO,
    APPLE,
    NAVER
}
