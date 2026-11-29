package app.zzoop.api.domain.admin;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface AdminRepository extends JpaRepository<Admin, Long> {

    /** 로그인 진입점. username 이 관리자의 로그인 키다. */
    Optional<Admin> findByUsernameAndDeletedAtIsNull(String username);

    Optional<Admin> findByUuidAndDeletedAtIsNull(UUID uuid);

    boolean existsByUsername(String username);

    boolean existsByEmail(String email);

    /**
     * 관리자 목록. keyword 가 비어 있으면 전체.
     * 소프트 삭제된 계정은 제외한다.
     */
    @Query("""
           select a from Admin a
            where a.deletedAt is null
              and (:keyword is null or :keyword = ''
                   or a.username like concat('%', :keyword, '%')
                   or a.name     like concat('%', :keyword, '%')
                   or a.email    like concat('%', :keyword, '%'))
           """)
    Page<Admin> search(@Param("keyword") String keyword, Pageable pageable);

    /** 마지막 SUPER_ADMIN 을 지우거나 강등하지 못하게 막을 때 쓴다. */
    long countByRoleAndStatusAndDeletedAtIsNull(AdminRole role, AdminStatus status);
}
