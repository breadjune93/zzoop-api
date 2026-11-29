package app.zzoop.api.domain.game;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface QuestMissionRepository extends JpaRepository<QuestMission, Long> {

    List<QuestMission> findByRoomIdOrderByOrderNoAsc(Long roomId);

    long countByRoomId(Long roomId);

    /**
     * 미션 목록 통째 교체(PUT)의 앞부분.
     * (room_id, order_no) 유일 제약 때문에 새 목록을 넣기 전에 기존 행이
     * 먼저 사라져야 한다. flush 옵션으로 삭제가 INSERT 보다 앞서게 한다.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from QuestMission m where m.room.id = :roomId")
    int deleteAllByRoomId(@Param("roomId") Long roomId);
}
