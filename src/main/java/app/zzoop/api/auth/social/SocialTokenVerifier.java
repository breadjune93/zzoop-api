package app.zzoop.api.auth.social;

import app.zzoop.api.domain.member.SocialProvider;

/**
 * 클라이언트가 넘긴 소셜 토큰을 검증해 프로필을 돌려준다.
 * 검증 실패는 ApiException(SOCIAL_TOKEN_INVALID) 로 던진다.
 */
public interface SocialTokenVerifier {

    SocialProvider provider();

    /** 설정(client id / app secret)이 갖춰졌는지 */
    boolean isConfigured();

    SocialProfile verify(String token);
}
