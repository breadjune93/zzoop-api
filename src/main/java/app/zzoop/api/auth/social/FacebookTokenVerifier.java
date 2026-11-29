package app.zzoop.api.auth.social;

import app.zzoop.api.common.ApiException;
import app.zzoop.api.common.ErrorCode;
import app.zzoop.api.config.AuthProperties;
import app.zzoop.api.domain.member.SocialProvider;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.Map;

/**
 * Facebook 액세스 토큰 검증.
 *
 * 두 단계로 나뉜다.
 *   1) debug_token — 이 토큰이 정말 우리 앱(app_id)에서 발급됐고 유효한지 확인.
 *      이 단계를 건너뛰면 다른 앱의 토큰으로 로그인할 수 있게 되므로 필수다.
 *   2) /me — 검증된 토큰으로 프로필(id, name, email)을 읽는다.
 *
 * 페이스북은 사용자가 이메일 제공에 동의하지 않으면 email 이 비어서 온다.
 * 그래서 이메일을 계정 식별자로 쓰지 않고 provider_uid 를 기준으로 연동한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FacebookTokenVerifier implements SocialTokenVerifier {

    private static final String DEBUG_TOKEN_URL =
            "https://graph.facebook.com/debug_token?input_token={inputToken}&access_token={appToken}";
    private static final String ME_URL =
            "https://graph.facebook.com/v19.0/me?fields=id,name,email&access_token={accessToken}";

    private final RestClient socialRestClient;
    private final AuthProperties props;

    @Override
    public SocialProvider provider() {
        return SocialProvider.FACEBOOK;
    }

    @Override
    public boolean isConfigured() {
        return notBlank(props.getFacebookAppId()) && notBlank(props.getFacebookAppSecret());
    }

    @Override
    @SuppressWarnings("unchecked")
    public SocialProfile verify(String accessToken) {
        if (!isConfigured()) {
            throw new ApiException(ErrorCode.SOCIAL_PROVIDER_NOT_CONFIGURED,
                    "Facebook 로그인이 설정되지 않았습니다. FACEBOOK_APP_ID/SECRET 환경변수를 확인하세요.");
        }

        String appToken = props.getFacebookAppId() + "|" + props.getFacebookAppSecret();

        // 1) 토큰이 우리 앱 것인지 검증
        Map<String, Object> debug;
        try {
            debug = socialRestClient.get()
                    .uri(DEBUG_TOKEN_URL, accessToken, appToken)
                    .retrieve()
                    .body(Map.class);
        } catch (RestClientException e) {
            log.debug("Facebook debug_token 호출 실패: {}", e.getMessage());
            throw new ApiException(ErrorCode.SOCIAL_TOKEN_INVALID, "Facebook 토큰 검증에 실패했습니다.");
        }

        Map<String, Object> data = debug == null ? null : (Map<String, Object>) debug.get("data");
        if (data == null) {
            throw new ApiException(ErrorCode.SOCIAL_TOKEN_INVALID, "Facebook 토큰 검증에 실패했습니다.");
        }
        if (!Boolean.TRUE.equals(data.get("is_valid"))) {
            throw new ApiException(ErrorCode.SOCIAL_TOKEN_INVALID, "유효하지 않은 Facebook 토큰입니다.");
        }
        if (!props.getFacebookAppId().equals(asString(data.get("app_id")))) {
            log.warn("Facebook 토큰의 app_id 불일치: {}", data.get("app_id"));
            throw new ApiException(ErrorCode.SOCIAL_TOKEN_INVALID, "이 앱에서 발급된 Facebook 토큰이 아닙니다.");
        }

        // 2) 프로필 조회
        Map<String, Object> me;
        try {
            me = socialRestClient.get()
                    .uri(ME_URL, accessToken)
                    .retrieve()
                    .body(Map.class);
        } catch (RestClientException e) {
            log.debug("Facebook /me 호출 실패: {}", e.getMessage());
            throw new ApiException(ErrorCode.SOCIAL_TOKEN_INVALID, "Facebook 프로필 조회에 실패했습니다.");
        }

        String id = me == null ? null : asString(me.get("id"));
        if (id == null || id.isBlank()) {
            throw new ApiException(ErrorCode.SOCIAL_TOKEN_INVALID, "Facebook 계정 식별자를 확인할 수 없습니다.");
        }

        return new SocialProfile(SocialProvider.FACEBOOK, id,
                asString(me.get("email")), asString(me.get("name")));
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }

    private static String asString(Object value) {
        return value == null ? null : String.valueOf(value);
    }
}
