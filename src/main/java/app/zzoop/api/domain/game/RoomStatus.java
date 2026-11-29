package app.zzoop.api.domain.game;

/**
 * 방 생명주기.
 * DRAFT → WAITING → LIVE → ENDED 가 정상 흐름이고, 시작 전에는
 * CANCELED 로 빠질 수 있다. ENDED/CANCELED 에서는 되돌아오지 않는다.
 */
public enum RoomStatus {
    /** 설정 중. 아직 아무에게도 노출하지 않는다 */
    DRAFT,
    /** 대기방. 참가 신청을 받는다 */
    WAITING,
    /** 진행 중 */
    LIVE,
    ENDED,
    CANCELED;

    /** 설정을 바꿔도 게임에 영향이 없는 단계인지 */
    public boolean isEditable() {
        return this == DRAFT || this == WAITING;
    }

    /** 새 참가자를 받을 수 있는 단계인지 (지각 참가를 허용해 LIVE 도 포함한다) */
    public boolean isJoinable() {
        return this == WAITING || this == LIVE;
    }
}
