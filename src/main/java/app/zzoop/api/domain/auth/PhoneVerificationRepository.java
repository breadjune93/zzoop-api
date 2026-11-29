package app.zzoop.api.domain.auth;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

public interface PhoneVerificationRepository extends JpaRepository<PhoneVerification, Long> {

    /** 해당 번호·용도의 가장 최근 인증 건 (코드 확인은 항상 최신 건만 대상으로 한다) */
    Optional<PhoneVerification> findFirstByPhoneAndPurposeOrderByIdDesc(
            String phone, PhoneVerificationPurpose purpose);

    Optional<PhoneVerification> findByVerificationToken(String verificationToken);

    /** 재발송 도배 방지용 — 최근 n분 내 발송 건수 */
    @Query("""
            select count(pv) from PhoneVerification pv
             where pv.phone = :phone
               and pv.createdAt > :since
            """)
    long countRecentByPhone(@Param("phone") String phone, @Param("since") OffsetDateTime since);

    /**
     * ⚠️ 개발 전용 — SMS 미연동 단계에서 웹으로 인증번호를 확인하기 위한 조회.
     * expose-verification-code 가 꺼져 있으면 컨트롤러에서 차단된다.
     */
    List<PhoneVerification> findTop20ByOrderByIdDesc();
}
