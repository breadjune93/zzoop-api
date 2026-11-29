package app.zzoop.api.domain.auth;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.Optional;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    Optional<RefreshToken> findByTokenHash(String tokenHash);

    /**
     * 특정 사용자의 살아 있는 토큰을 전부 폐기한다.
     * 로그아웃(전체 기기), 비밀번호 변경, 토큰 재사용 탐지 시 호출한다.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update RefreshToken rt
               set rt.revoked = true, rt.revokedAt = :now
             where rt.user.id = :userId
               and rt.revoked = false
            """)
    int revokeAllByUserId(@Param("userId") Long userId, @Param("now") OffsetDateTime now);

    /** 만료된 지 오래된 토큰 정리용 (배치에서 호출) */
    @Modifying
    @Query("delete from RefreshToken rt where rt.expiresAt < :before")
    int deleteExpiredBefore(@Param("before") OffsetDateTime before);
}
