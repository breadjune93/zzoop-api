package app.zzoop.api.domain.member;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface UserSocialAccountRepository extends JpaRepository<UserSocialAccount, Long> {

    Optional<UserSocialAccount> findByProviderAndProviderUid(SocialProvider provider, String providerUid);

    boolean existsByProviderAndProviderUid(SocialProvider provider, String providerUid);
}
