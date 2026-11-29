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
 * Google ID 토큰 검증.
 *
 * 클라이언트(웹 GIS / 모바일 SDK)가 받은 ID 토큰을 Google 의 tokeninfo
 * 엔드포인트로 검증한다. 서명·만료 검증을 구글이 대신 해 주므로 JWKS 캐싱
 * 로직 없이 정확한 결과를 얻을 수 있다.
 *
 * 트래픽이 늘면 tokeninfo 는 호출당 왕복 비용과 레이트 리밋이 있으므로,
 * https://www.googleapis.com/oauth2/v3/certs 를 캐싱해 로컬에서 RS256 서명을
 * 검증하는 방식으로 교체하는 것이 좋다. 인터페이스는 그대로 두면 된다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GoogleTokenVerifier implements SocialTokenVerifier {

    private static final String TOKEN_INFO_URL = "https://oauth2.googleapis.com/tokeninfo?id_token={idToken}";

    private final RestClient socialRestClient;
    private final AuthProperties props;

    @Override
    public SocialProvider provider() {
        return SocialProvider.GOOGLE;
    }

    @Override
    public boolean isConfigured() {
        return props.getGoogleClientIds() != null && !props.getGoogleClientIds().isEmpty();
    }

    @Override
    @SuppressWarnings("unchecked")
    public SocialProfile verify(String idToken) {
        if (!isConfigured()) {
            throw new ApiException(ErrorCode.SOCIAL_PROVIDER_NOT_CONFIGURED,
                    "Google 로그인이 설정되지 않았습니다. GOOGLE_CLIENT_IDS 환경변수를 확인하세요.");
        }

        Map<String, Object> body;
        try {
            body = socialRestClient.get()
                    .uri(TOKEN_INFO_URL, idToken)
                    .retrieve()
                    .body(Map.class);
        } catch (RestClientException e) {
            log.debug("Google tokeninfo 호출 실패: {}", e.getMessage());
            throw new ApiException(ErrorCode.SOCIAL_TOKEN_INVALID, "Google 토큰 검증에 실패했습니다.");
        }

        if (body == null) {
            throw new ApiException(ErrorCode.SOCIAL_TOKEN_INVALID, "Google 토큰 검증에 실패했습니다.");
        }

        // aud 가 우리 앱의 client id 인지 확인해야 다른 앱 토큰 재사용을 막을 수 있다.
        String aud = asString(body.get("aud"));
        if (aud == null || !props.getGoogleClientIds().contains(aud)) {
            log.warn("Google 토큰의 aud 불일치: {}", aud);
            throw new ApiException(ErrorCode.SOCIAL_TOKEN_INVALID, "이 앱에서 발급된 Google 토큰이 아닙니다.");
        }

        String sub = asString(body.get("sub"));
        if (sub == null || sub.isBlank()) {
            throw new ApiException(ErrorCode.SOCIAL_TOKEN_INVALID, "Google 계정 식별자를 확인할 수 없습니다.");
        }

        // email_verified 가 false 인 이메일은 신뢰하지 않는다.
        String email = asString(body.get("email"));
        if (!"true".equalsIgnoreCase(asString(body.get("email_verified")))) {
            email = null;
        }

        return new SocialProfile(SocialProvider.GOOGLE, sub, email, asString(body.get("name")));
    }

    private static String asString(Object value) {
        return value == null ? null : String.valueOf(value);
    }
}
