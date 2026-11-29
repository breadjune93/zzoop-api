package app.zzoop.api.auth.social;

import app.zzoop.api.domain.member.SocialProvider;

/**
 * 소셜 프로바이더가 확인해 준 사용자 정보.
 * email 은 제공되지 않을 수 있다(페이스북에서 이메일 권한 미동의 등).
 */
public record SocialProfile(SocialProvider provider, String providerUid, String email, String name) {}
