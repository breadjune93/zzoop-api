package app.zzoop.api.domain.game;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface RoomMemberRepository extends JpaRepository<RoomMember, Long> {

    Optional<RoomMember> findByRoomIdAndUserId(Long roomId, Long userId);

    List<RoomMember> findByRoomIdOrderByIdAsc(Long roomId);

    List<RoomMember> findByRoomIdAndRole(Long roomId, RoomRole role);

    long countByRoomIdAndRoleAndStatus(Long roomId, RoomRole role, RoomMemberStatus status);

    long countByRoomIdAndStatus(Long roomId, RoomMemberStatus status);

    /**
     * 방 목록 화면용 인원 집계.
     * 방마다 count 쿼리를 돌리면 목록 길이만큼 쿼리가 늘어나므로 한 번에 묶는다.
     * 반환은 [roomId, count] 배열이다.
     */
    @Query("""
           select m.room.id, count(m.id) from RoomMember m
            where m.room.id in :roomIds
              and m.role = :role
              and m.status = :status
            group by m.room.id
           """)
    List<Object[]> countByRoomIds(@Param("roomIds") Collection<Long> roomIds,
                                  @Param("role") RoomRole role,
                                  @Param("status") RoomMemberStatus status);

    /**
     * 내가 지금 들어가 있는 진행 중인 방.
     * 주최자도 room_members 에 있으므로 같은 쿼리로 잡힌다.
     */
    @Query("""
           select m.room from RoomMember m
            where m.user.id = :userId
              and m.status = :memberStatus
              and m.room.status = :roomStatus
            order by m.room.startedAt desc, m.room.id desc
           """)
    List<GameRoom> findRoomsOfUser(@Param("userId") Long userId,
                                   @Param("memberStatus") RoomMemberStatus memberStatus,
                                   @Param("roomStatus") RoomStatus roomStatus,
                                   Pageable pageable);
}
