package app.zzoop.api.domain.game;

/**
 * 방 안에서의 역할.
 * 주최자(HOST)와 공동 주최자(COHOST)는 게임에 참가하지 않는다.
 * 보물 위치를 아는 사람이 점수를 얻으면 게임이 성립하지 않기 때문이다.
 */
public enum RoomRole {
    HOST,
    COHOST,
    PLAYER;

    /** 방 설정·보물·미션을 다룰 수 있는 역할인지 */
    public boolean isOrganizer() {
        return this == HOST || this == COHOST;
    }
}
