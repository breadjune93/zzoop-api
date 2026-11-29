package app.zzoop.api.domain.game;

import app.zzoop.api.domain.common.BaseTimeEntity;
import app.zzoop.api.domain.member.User;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * 게임 방(game_rooms). 보물찾기와 퀘스트런이 이 테이블을 공유한다.
 * DDL: db/migration/mysql/V9__game_rooms.sql
 */
@Entity
@Table(name = "game_rooms")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class GameRoom extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * 외부 노출용 식별자.
     *
     * ⚠️ User.uuid 와 같은 이유로 @JdbcTypeCode(CHAR) 가 필요하다.
     * Hibernate 6+ 는 UUID 를 BINARY(16) 으로 바인딩하는데 컬럼은 CHAR(36) 이다.
     */
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "uuid", nullable = false, unique = true, updatable = false, length = 36)
    private UUID uuid;

    /** 방을 만든 사람. 공동 주최자는 room_members 로 관리한다. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "host_user_id", nullable = false)
    private User host;

    @Column(name = "title", nullable = false, length = 60)
    private String title;

    @Enumerated(EnumType.STRING)
    @Column(name = "room_type", nullable = false, length = 20)
    private RoomType roomType = RoomType.PRIVATE;

    @Enumerated(EnumType.STRING)
    @Column(name = "game_type", nullable = false, length = 20)
    private GameType gameType;

    @Enumerated(EnumType.STRING)
    @Column(name = "team_mode", nullable = false, length = 20)
    private TeamMode teamMode = TeamMode.SOLO;

    /** null 이면 무제한. 0 을 무제한으로 쓰면 "0분 방"과 구분되지 않는다. */
    @Column(name = "time_limit_minutes")
    private Integer timeLimitMinutes;

    @Column(name = "radius_m", nullable = false)
    private int radiusM;

    @Column(name = "max_players", nullable = false)
    private int maxPlayers;

    /** PRIVATE 방에서만 true 가 될 수 있다 (검증은 서비스에서) */
    @Column(name = "invite_code_enabled", nullable = false)
    private boolean inviteCodeEnabled = true;

    @Column(name = "approval_required", nullable = false)
    private boolean approvalRequired = false;

    @Column(name = "invite_code", unique = true, length = 10)
    private String inviteCode;

    /** 위도는 ±90 이라 정수부가 2자리, 경도는 ±180 이라 3자리다 */
    @Column(name = "latitude", precision = 10, scale = 7)
    private BigDecimal latitude;

    @Column(name = "longitude", precision = 11, scale = 7)
    private BigDecimal longitude;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private RoomStatus status = RoomStatus.DRAFT;

    @Column(name = "started_at")
    private OffsetDateTime startedAt;

    @Column(name = "ended_at")
    private OffsetDateTime endedAt;

    @Builder
    private GameRoom(User host, String title, RoomType roomType, GameType gameType, TeamMode teamMode,
                     Integer timeLimitMinutes, Integer radiusM, Integer maxPlayers,
                     Boolean inviteCodeEnabled, Boolean approvalRequired,
                     BigDecimal latitude, BigDecimal longitude) {
        this.uuid = UUID.randomUUID();
        this.host = host;
        this.title = title;
        this.roomType = roomType != null ? roomType : RoomType.PRIVATE;
        this.gameType = gameType;
        this.teamMode = teamMode != null ? teamMode : TeamMode.SOLO;
        this.timeLimitMinutes = timeLimitMinutes;
        this.radiusM = radiusM != null ? radiusM : 1000;
        this.maxPlayers = maxPlayers != null ? maxPlayers : 10;
        this.inviteCodeEnabled = inviteCodeEnabled != null && inviteCodeEnabled;
        this.approvalRequired = approvalRequired != null && approvalRequired;
        this.latitude = latitude;
        this.longitude = longitude;
        this.status = RoomStatus.DRAFT;
    }

    // ── 도메인 행위 ──────────────────────────────────────────────────

    /**
     * 초대코드 부여. 유일 제약에 걸리면 서비스가 다시 뽑아 호출한다.
     * 공개방도 코드를 갖는다 — 코드 입장 허용 여부는 inviteCodeEnabled 가
     * 판단하고, 코드 자체는 QR·링크 공유의 식별자로 늘 필요하다.
     */
    public void assignInviteCode(String inviteCode) {
        this.inviteCode = inviteCode;
    }

    /**
     * 방 설정 변경. null 인 항목은 건드리지 않는다(부분 수정).
     * 상태 전이는 changeStatus 로 따로 다룬다.
     */
    public void changeSettings(String title, TeamMode teamMode, Integer timeLimitMinutes,
                               Integer radiusM, Integer maxPlayers,
                               Boolean inviteCodeEnabled, Boolean approvalRequired,
                               BigDecimal latitude, BigDecimal longitude) {
        if (title != null) this.title = title;
        if (teamMode != null) this.teamMode = teamMode;
        if (radiusM != null) this.radiusM = radiusM;
        if (maxPlayers != null) this.maxPlayers = maxPlayers;
        if (inviteCodeEnabled != null) this.inviteCodeEnabled = inviteCodeEnabled;
        if (approvalRequired != null) this.approvalRequired = approvalRequired;
        if (latitude != null) this.latitude = latitude;
        if (longitude != null) this.longitude = longitude;
        // 제한 시간은 "무제한으로 바꾸기"가 정상 입력이라 null 을 값으로 다뤄야 한다.
        // 그래서 부분 수정 규칙에서 빼고 clearTimeLimit() 로 분리했다.
        if (timeLimitMinutes != null) this.timeLimitMinutes = timeLimitMinutes;
    }

    /** 제한 시간 해제(무제한) */
    public void clearTimeLimit() {
        this.timeLimitMinutes = null;
    }

    /** 공개방은 초대코드·승인 입장을 쓰지 않는다 */
    public void forcePublicDefaults() {
        this.inviteCodeEnabled = false;
        this.approvalRequired = false;
    }

    public void changeStatus(RoomStatus next, OffsetDateTime at) {
        this.status = next;
        if (next == RoomStatus.LIVE && this.startedAt == null) this.startedAt = at;
        if (next == RoomStatus.ENDED || next == RoomStatus.CANCELED) this.endedAt = at;
    }

    public boolean isPublic() {
        return this.roomType == RoomType.PUBLIC;
    }

    public boolean isQuest() {
        return this.gameType == GameType.QUEST;
    }
}
