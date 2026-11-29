package app.zzoop.api.domain.game;

/** 게임 종류. 방 구조는 같고 자식 데이터(보물 / 미션)만 다르다. */
public enum GameType {
    /** 보물찾기 */
    TREASURE,
    /** 퀘스트런 */
    QUEST
}
