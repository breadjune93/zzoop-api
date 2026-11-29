package app.zzoop.api.domain.game;

import app.zzoop.api.domain.common.BaseTimeEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 퀘스트런 미션(quest_missions).
 *
 * 목록은 부분 수정이 아니라 통째로 교체된다. 화면이 목록 전체를 편집하는
 * 방식이라, 서버가 부분 갱신 규칙을 따로 만들면 양쪽이 함께 복잡해진다.
 */
@Entity
@Table(name = "quest_missions")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class QuestMission extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "room_id", nullable = false)
    private GameRoom room;

    /** 1부터 시작하는 진행 순서. 방 안에서 유일하다 */
    @Column(name = "order_no", nullable = false)
    private int orderNo;

    @Enumerated(EnumType.STRING)
    @Column(name = "mission_type", nullable = false, length = 20)
    private MissionType missionType;

    @Column(name = "title", nullable = false, length = 100)
    private String title;

    @Column(name = "place", length = 100)
    private String place;

    @Builder
    private QuestMission(GameRoom room, int orderNo, MissionType missionType, String title, String place) {
        this.room = room;
        this.orderNo = orderNo;
        this.missionType = missionType;
        this.title = title;
        this.place = place;
    }
}
