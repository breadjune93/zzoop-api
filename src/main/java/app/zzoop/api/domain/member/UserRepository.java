package app.zzoop.api.domain.member;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByUuid(UUID uuid);

    Optional<User> findByHandle(String handle);

    Optional<User> findByEmail(String email);

    /** phone 은 하이픈 없는 숫자만 저장한다 (PhoneVerificationService.normalize) */
    Optional<User> findByPhone(String phone);

    /** 소셜 로그인 진입점. user_social_accounts 조인을 대체한다. */
    Optional<User> findBySocialProviderAndSocialUid(SocialProvider socialProvider, String socialUid);

    boolean existsBySocialProviderAndSocialUid(SocialProvider socialProvider, String socialUid);

    boolean existsByHandle(String handle);

    boolean existsByEmail(String email);

    boolean existsByPhone(String phone);

    /**
     * 관리자 콘솔의 사용자 목록.
     *
     * keyword 는 아이디·이름·이메일·휴대폰을 부분 일치로 찾는다.
     * 탈퇴한 계정(deletedAt != null)은 제외한다 — 목록의 기본 관심사는
     * 현재 사용자이고, 탈퇴 계정은 상세 조회로 여전히 확인할 수 있다.
     */
    @Query("""
           select u from User u
            where u.deletedAt is null
              and (:keyword is null
                   or u.handle like concat('%', :keyword, '%')
                   or u.name   like concat('%', :keyword, '%')
                   or u.email  like concat('%', :keyword, '%')
                   or u.phone  like concat('%', :keyword, '%'))
              and (:status is null or u.status = :status)
           """)
    Page<User> searchForAdmin(@Param("keyword") String keyword,
                              @Param("status") UserStatus status,
                              Pageable pageable);
}
