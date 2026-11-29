package app.zzoop.api.game.dto;

import app.zzoop.api.domain.game.*;
import app.zzoop.api.domain.member.User;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 방·보물·미션 API 요청/응답 DTO 모음.
 * AuthDtos 와 같은 이유로 한 파일에 모았다 — 흐름을 한 화면에서 따라갈 수 있다.
 *
 * ⚠️ 보물의 좌표·verifyCode·couponCode 는 주최자용 DTO 에만 있다.
 *    참가자에게 내려가면 게임 자체가 성립하지 않으므로 타입을 분리했다.
 */
public final class RoomDtos {

    private RoomDtos() {}

    // ── 방 생성 / 수정 ──────────────────────────────────────────────

    @Schema(description = "방 만들기 요청")
    public record RoomCreateRequest(
            @Schema(example = "성수동 보물찾기")
            @NotBlank(message = "방 제목을 입력해 주세요.")
            @Size(max = 60, message = "방 제목은 60자 이내입니다.")
            String title,

            @Schema(description = "PRIVATE / PUBLIC", example = "PRIVATE")
            @NotNull(message = "방 공개 범위를 선택해 주세요.")
            RoomType roomType,

            @Schema(description = "TREASURE(보물찾기) / QUEST(퀘스트런)", example = "TREASURE")
            @NotNull(message = "게임 종류를 선택해 주세요.")
            GameType gameType,

            @Schema(description = "SOLO / TEAM. 퀘스트런에서만 의미가 있고 생략하면 SOLO")
            TeamMode teamMode,

            @Schema(description = "제한 시간(분). 생략하거나 null 이면 제한 없음", example = "60")
            @Min(value = 1, message = "제한 시간은 1분 이상이어야 합니다.")
            @Max(value = 1440, message = "제한 시간은 24시간을 넘을 수 없습니다.")
            Integer timeLimitMinutes,

            @Schema(description = "탐색 반경(m)", example = "1000")
            @NotNull(message = "탐색 반경을 입력해 주세요.")
            @Min(value = 50, message = "탐색 반경은 50m 이상이어야 합니다.")
            @Max(value = 20000, message = "탐색 반경은 20km 이하여야 합니다.")
            Integer radiusM,

            @Schema(example = "10")
            @NotNull(message = "최대 인원을 입력해 주세요.")
            @Min(value = 2, message = "최대 인원은 2명 이상이어야 합니다.")
            @Max(value = 500, message = "최대 인원은 500명 이하여야 합니다.")
            Integer maxPlayers,

            @Schema(description = "초대코드/QR 입장 허용. PRIVATE 방에서만 true 가 될 수 있다")
            Boolean inviteCodeEnabled,

            @Schema(description = "주최자 승인 후 입장. PRIVATE 방에서만 true 가 될 수 있다")
            Boolean approvalRequired,

            @Schema(description = "공동 주최자. @handle 또는 휴대폰 번호. 없는 사용자가 있으면 400",
                    example = "[\"seoyeon_lee\", \"010-1234-5678\"]")
            List<String> coHosts,

            @Schema(description = "게임 중심 위도(생성 시점 주최자 위치)", example = "37.5445")
            BigDecimal latitude,

            @Schema(description = "게임 중심 경도", example = "127.0557")
            BigDecimal longitude
    ) {}

    @Schema(description = "방 설정 수정 요청 (보내지 않은 항목은 유지된다)")
    public record RoomUpdateRequest(
            @Size(max = 60, message = "방 제목은 60자 이내입니다.") String title,

            TeamMode teamMode,

            @Schema(description = "제한 시간(분)")
            @Min(value = 1, message = "제한 시간은 1분 이상이어야 합니다.")
            @Max(value = 1440, message = "제한 시간은 24시간을 넘을 수 없습니다.")
            Integer timeLimitMinutes,

            @Schema(description = "true 로 보내면 제한 시간을 없앤다. JSON 에서 null 은 "
                    + "'변경 없음'과 구분되지 않아 별도 플래그를 둔다.")
            Boolean unlimitedTime,

            @Min(value = 50, message = "탐색 반경은 50m 이상이어야 합니다.")
            @Max(value = 20000, message = "탐색 반경은 20km 이하여야 합니다.")
            Integer radiusM,

            @Min(value = 2, message = "최대 인원은 2명 이상이어야 합니다.")
            @Max(value = 500, message = "최대 인원은 500명 이하여야 합니다.")
            Integer maxPlayers,

            Boolean inviteCodeEnabled,
            Boolean approvalRequired,
            BigDecimal latitude,
            BigDecimal longitude,

            @Schema(description = "상태 전이. WAITING(대기방 열기) / LIVE(게임 시작) / CANCELED 만 허용")
            RoomStatus status
    ) {}

    // ── 방 응답 ────────────────────────────────────────────────────

    @Schema(description = "사용자 요약")
    public record UserSummary(String uuid, String handle, String name) {
        public static UserSummary from(User user) {
            if (user == null) return null;
            return new UserSummary(user.getUuid().toString(), "@" + user.getHandle(), user.getName());
        }
    }

    @Schema(description = "방 상세")
    public record RoomResponse(
            String uuid,
            String title,
            RoomType roomType,
            GameType gameType,
            TeamMode teamMode,
            @Schema(description = "null 이면 제한 없음") Integer timeLimitMinutes,
            int radiusM,
            int maxPlayers,
            boolean inviteCodeEnabled,
            boolean approvalRequired,
            @Schema(description = "초대코드. 방을 볼 수 있는 사람에게만 내려간다") String inviteCode,
            BigDecimal latitude,
            BigDecimal longitude,
            RoomStatus status,
            UserSummary host,
            List<UserSummary> coHosts,
            @Schema(description = "승인된 참가자 수(주최진 제외)") long playerCount,
            @Schema(description = "승인 대기 인원") long pendingCount,
            long treasureCount,
            long foundTreasureCount,
            long missionCount,
            @Schema(description = "요청자의 역할. 방과 무관하면 null") RoomRole myRole,
            @Schema(description = "요청자의 참가 상태. 방과 무관하면 null") RoomMemberStatus myStatus,
            OffsetDateTime startedAt,
            OffsetDateTime endedAt,
            OffsetDateTime createdAt
    ) {}

    @Schema(description = "내가 진행 중인 방. 없으면 room 이 null")
    public record ActiveRoomResponse(RoomResponse room) {}

    @Schema(description = "주변 공개방")
    public record NearbyRoomResponse(
            String uuid,
            String title,
            GameType gameType,
            TeamMode teamMode,
            RoomStatus status,
            Integer timeLimitMinutes,
            int radiusM,
            int maxPlayers,
            long playerCount,
            BigDecimal latitude,
            BigDecimal longitude,
            @Schema(description = "내 위치에서의 직선 거리(m)") long distanceM,
            String hostHandle
    ) {}

    // ── 참가 ───────────────────────────────────────────────────────

    @Schema(description = "초대코드 참가 신청")
    public record JoinRequest(
            @Schema(example = "AB12CD")
            @NotBlank(message = "초대코드를 입력해 주세요.")
            @Pattern(regexp = "^[A-Za-z0-9]{6,10}$", message = "초대코드 형식을 확인해 주세요.")
            String inviteCode
    ) {}

    @Schema(description = "참가 신청 결과")
    public record JoinResponse(
            String roomUuid,
            String title,
            GameType gameType,
            RoomStatus roomStatus,
            RoomRole role,
            @Schema(description = "PENDING 이면 주최자 승인 대기 중") RoomMemberStatus status,
            boolean approvalRequired
    ) {}

    // ── 보물 ───────────────────────────────────────────────────────

    @Schema(description = "보물 등록 요청")
    public record TreasureCreateRequest(
            @NotBlank(message = "보물 이름을 입력해 주세요.")
            @Size(max = 100, message = "보물 이름은 100자 이내입니다.")
            String name,

            @Schema(description = "PHYSICAL(실물) / ETICKET(e티켓·쿠폰)")
            @NotNull(message = "보물 종류를 선택해 주세요.")
            TreasureType treasureType,

            @Schema(description = "ETICKET 일 때만 사용한다")
            @Size(max = 100) String couponCode,

            @Schema(description = "숨긴 위치 위도", example = "37.5446")
            @NotNull(message = "보물 위치를 지정해 주세요.")
            BigDecimal latitude,

            @NotNull(message = "보물 위치를 지정해 주세요.")
            BigDecimal longitude,

            @Size(max = 255, message = "힌트는 255자 이내입니다.") String hint,
            @Size(max = 500) String treasurePhotoUrl,
            @Size(max = 500) String hintPhotoUrl,

            @Schema(description = "인증 코드. CODE 인증인데 비워 두면 서버가 4자리를 만든다")
            @Pattern(regexp = "^\\d{4,6}$", message = "인증 코드는 숫자 4~6자리입니다.")
            String verifyCode,

            @Schema(description = "인증 수단. CODE / QR / PHOTO 를 여러 개 지정할 수 있다")
            List<VerifyMethod> verifyMethods
    ) {}

    @Schema(description = "보물 (주최자용 — 위치·코드 포함)")
    public record HostTreasureResponse(
            String uuid,
            String name,
            TreasureType treasureType,
            String couponCode,
            BigDecimal latitude,
            BigDecimal longitude,
            String hint,
            String treasurePhotoUrl,
            String hintPhotoUrl,
            String verifyCode,
            @Schema(description = "QR 인증용 토큰. QR 수단이 없으면 null") String qrToken,
            List<VerifyMethod> verifyMethods,
            boolean found,
            String foundByHandle,
            OffsetDateTime foundAt
    ) {
        public static HostTreasureResponse from(Treasure t) {
            return new HostTreasureResponse(
                    t.getUuid().toString(), t.getName(), t.getTreasureType(), t.getCouponCode(),
                    t.getLatitude(), t.getLongitude(), t.getHint(),
                    t.getTreasurePhotoUrl(), t.getHintPhotoUrl(),
                    t.getVerifyCode(), t.getQrToken(), methodsOf(t),
                    t.isFound(),
                    t.getFoundBy() == null ? null : "@" + t.getFoundBy().getHandle(),
                    t.getFoundAt());
        }
    }

    /**
     * 보물 (참가자용).
     * 좌표·verifyCode·couponCode 는 물론이고 보물 실물 사진도 넣지 않는다 —
     * 배경이 그대로 찍혀 위치가 드러나는 경우가 많다. 힌트 사진은 보여 준다.
     */
    @Schema(description = "보물 (참가자용 — 이름·힌트·발견 여부)")
    public record PlayerTreasureResponse(
            String uuid,
            String name,
            TreasureType treasureType,
            String hint,
            String hintPhotoUrl,
            List<VerifyMethod> verifyMethods,
            boolean found,
            String foundByHandle,
            OffsetDateTime foundAt
    ) {
        public static PlayerTreasureResponse from(Treasure t) {
            return new PlayerTreasureResponse(
                    t.getUuid().toString(), t.getName(), t.getTreasureType(),
                    t.getHint(), t.getHintPhotoUrl(), methodsOf(t),
                    t.isFound(),
                    t.getFoundBy() == null ? null : "@" + t.getFoundBy().getHandle(),
                    t.getFoundAt());
        }
    }

    /**
     * 보물 목록 응답.
     * 주최자와 참가자가 볼 수 있는 필드가 아예 다르므로 한 타입에 담아
     * 필드를 비우는 대신, 어느 쪽 목록인지 view 로 알리고 타입을 나눴다.
     * 채워지지 않은 쪽은 항상 null 이다.
     */
    @Schema(description = "보물 목록 (view 에 따라 한쪽만 채워진다)")
    public record TreasureListResponse(
            @Schema(description = "HOST / PLAYER") String view,
            List<HostTreasureResponse> hostItems,
            List<PlayerTreasureResponse> playerItems
    ) {
        public static TreasureListResponse forHost(List<HostTreasureResponse> items) {
            return new TreasureListResponse("HOST", items, null);
        }

        public static TreasureListResponse forPlayer(List<PlayerTreasureResponse> items) {
            return new TreasureListResponse("PLAYER", null, items);
        }
    }

    // ── 퀘스트 미션 ────────────────────────────────────────────────

    @Schema(description = "미션 한 건")
    public record MissionItem(
            @Schema(description = "생략하면 목록 순서대로 1부터 매겨진다") Integer orderNo,

            @Schema(description = "QUIZ / VERIFY / TREASURE")
            @NotNull(message = "미션 종류를 선택해 주세요.")
            MissionType missionType,

            @NotBlank(message = "미션 제목을 입력해 주세요.")
            @Size(max = 100, message = "미션 제목은 100자 이내입니다.")
            String title,

            @Size(max = 100, message = "장소는 100자 이내입니다.")
            String place
    ) {}

    @Schema(description = "미션 목록 저장 요청 (기존 목록을 통째로 대체한다)")
    public record MissionSaveRequest(
            @NotNull(message = "미션 목록이 필요합니다.")
            @Size(max = 100, message = "미션은 100개까지 등록할 수 있습니다.")
            @Valid List<MissionItem> missions
    ) {}

    @Schema(description = "미션")
    public record MissionResponse(int orderNo, MissionType missionType, String title, String place) {
        public static MissionResponse from(QuestMission m) {
            return new MissionResponse(m.getOrderNo(), m.getMissionType(), m.getTitle(), m.getPlace());
        }
    }

    // ── 내부 ───────────────────────────────────────────────────────

    private static List<VerifyMethod> methodsOf(Treasure t) {
        return t.getVerifyMethods().stream().map(TreasureVerifyMethod::getMethod).toList();
    }
}
