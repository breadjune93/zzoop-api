package app.zzoop.api.domain.game;

import app.zzoop.api.domain.common.BaseTimeEntity;
import app.zzoop.api.domain.member.User;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;

/**
 * 방 구성원(room_members). 주최자·공동 주최자·참가자가 모두 여기 들어간다.
 *
 * 권한을 방 컬럼(host_user_id)과 별도 목록 두 곳에서 판단하면 규칙이
 * 갈라지므로, "이 방과 관계된 사람"은 이 테이블 한 곳에서 읽는다.
 */
@Entity
@Table(name = "room_members")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RoomMember extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "room_id", nullable = false)
    private GameRoom room;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 20)
    private RoomRole role = RoomRole.PLAYER;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private RoomMemberStatus status = RoomMemberStatus.APPROVED;

    /** 팀전에서의 팀 번호. 개인전이면 null */
    @Column(name = "team_no")
    private Integer teamNo;

    @Column(name = "score", nullable = false)
    private int score = 0;

    @Column(name = "joined_at")
    private OffsetDateTime joinedAt;

    @Builder
    private RoomMember(GameRoom room, User user, RoomRole role, RoomMemberStatus status, Integer teamNo) {
        this.room = room;
        this.user = user;
        this.role = role != null ? role : RoomRole.PLAYER;
        this.status = status != null ? status : RoomMemberStatus.APPROVED;
        this.teamNo = teamNo;
        this.score = 0;
        // 승인 대기 상태에서는 아직 방에 들어온 것이 아니므로 시각을 남기지 않는다.
        if (this.status == RoomMemberStatus.APPROVED) {
            this.joinedAt = OffsetDateTime.now();
        }
    }

    // ── 도메인 행위 ──────────────────────────────────────────────────

    public void approve(OffsetDateTime at) {
        this.status = RoomMemberStatus.APPROVED;
        if (this.joinedAt == null) this.joinedAt = at;
    }

    public void reject() {
        this.status = RoomMemberStatus.REJECTED;
    }

    public void leave() {
        this.status = RoomMemberStatus.LEFT;
    }

    /**
     * 나갔던 사람이 같은 초대코드로 다시 들어오는 경우.
     * (room_id, user_id) 가 유일해서 행을 새로 만들 수 없다.
     */
    public void rejoin(RoomMemberStatus status, OffsetDateTime at) {
        this.status = status;
        this.joinedAt = status == RoomMemberStatus.APPROVED ? at : null;
    }

    public boolean isOrganizer() {
        return this.role.isOrganizer();
    }

    public boolean isApproved() {
        return this.status == RoomMemberStatus.APPROVED;
    }
}
