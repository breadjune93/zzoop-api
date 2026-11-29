package app.zzoop.api.domain.game;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TreasureRepository extends JpaRepository<Treasure, Long> {

    Optional<Treasure> findByUuid(UUID uuid);

    long countByRoomId(Long roomId);

    long countByRoomIdAndFoundAtIsNotNull(Long roomId);

    /**
     * 방의 보물 전체. 인증 수단을 함께 가져온다 — 목록 응답이 항상 수단을
     * 포함하는데 따로 읽으면 보물 수만큼 쿼리가 더 나간다.
     */
    @Query("""
           select distinct t from Treasure t
             left join fetch t.verifyMethods
            where t.room.id = :roomId
            order by t.id
           """)
    List<Treasure> findAllWithMethodsByRoomId(@Param("roomId") Long roomId);
}
