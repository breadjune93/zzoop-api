package app.zzoop.api.domain.game;

/** 참가 상태. approvalRequired 방은 PENDING 에서 시작한다. */
public enum RoomMemberStatus {
    PENDING,
    APPROVED,
    REJECTED,
    LEFT
}
