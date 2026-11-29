package app.zzoop.api.domain.game;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GameRoomRepository extends JpaRepository<GameRoom, Long> {

    Optional<GameRoom> findByUuid(UUID uuid);

    Optional<GameRoom> findByInviteCode(String inviteCode);

    boolean existsByInviteCode(String inviteCode);

    /**
     * 주변 공개방 후보.
     *
     * 정확한 구면 거리는 서비스에서 계산하고, 여기서는 위경도 사각형으로
     * 후보만 좁힌다. 거리 함수를 WHERE 에 넣으면 모든 행을 계산해야 해서
     * 인덱스를 못 타지만, BETWEEN 은 idx_game_rooms_geo 를 그대로 쓴다.
     */
    @Query("""
           select r from GameRoom r
             join fetch r.host
            where r.roomType = :roomType
              and r.status in :statuses
              and r.latitude  between :minLat and :maxLat
              and r.longitude between :minLng and :maxLng
           """)
    List<GameRoom> findWithinBox(@Param("roomType") RoomType roomType,
                                 @Param("statuses") Collection<RoomStatus> statuses,
                                 @Param("minLat") BigDecimal minLat,
                                 @Param("maxLat") BigDecimal maxLat,
                                 @Param("minLng") BigDecimal minLng,
                                 @Param("maxLng") BigDecimal maxLng);
}
