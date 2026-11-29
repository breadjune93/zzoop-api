package app.zzoop.api.game;

import app.zzoop.api.game.dto.RoomDtos.*;
import app.zzoop.api.security.AuthPrincipal;
import app.zzoop.api.security.AuthUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/**
 * 게임 방 API — 방 만들기 · 보물 등록 · 퀘스트 미션 · 참가.
 *
 * 인증
 *   주변 공개방 목록(GET /nearby)만 로그인 없이 열려 있다. 지도 화면은
 *   가입 전에도 보여야 하기 때문이다. 나머지는 모두 액세스 토큰이 필요하다.
 *
 * 권한
 *   주최진(HOST/COHOST)만 되는 동작(설정 수정·보물·미션)과 참가자 동작은
 *   서비스에서 갈라진다. 컨트롤러는 인증 주체만 넘긴다.
 */
@Tag(name = "Rooms", description = "게임 방 · 보물 · 퀘스트 미션")
@RestController
@RequestMapping("/api/v1/rooms")
@RequiredArgsConstructor
public class RoomController {

    private final RoomService roomService;

    // ── 방 ──────────────────────────────────────────────────────────

    @Operation(summary = "방 만들기",
            description = "생성자는 HOST 로 자동 등록됩니다. coHosts 에 @handle 또는 휴대폰 번호를 "
                    + "넣으면 COHOST 로 등록되고, 없는 사용자가 하나라도 있으면 400 입니다. "
                    + "응답에 초대코드가 포함됩니다.")
    @ResponseStatus(HttpStatus.CREATED)
    @PostMapping
    public RoomResponse create(@AuthUser AuthPrincipal principal,
                               @Valid @RequestBody RoomCreateRequest req) {
        return roomService.create(principal.uuid(), req);
    }

    @Operation(summary = "방 상세",
            description = "보물 개수·참가자 수를 함께 내려줍니다. 비공개방은 주최진과 참가자만 조회할 수 있습니다.")
    @GetMapping("/{uuid}")
    public RoomResponse detail(@AuthUser AuthPrincipal principal, @PathVariable UUID uuid) {
        return roomService.get(principal.uuid(), uuid);
    }

    @Operation(summary = "방 설정 수정",
            description = "주최진만, DRAFT/WAITING 상태에서만 가능합니다. 보내지 않은 항목은 그대로 둡니다. "
                    + "status 로 대기방 열기(WAITING)·게임 시작(LIVE)·취소(CANCELED)를 할 수 있습니다.")
    @PatchMapping("/{uuid}")
    public RoomResponse update(@AuthUser AuthPrincipal principal,
                               @PathVariable UUID uuid,
                               @Valid @RequestBody RoomUpdateRequest req) {
        return roomService.update(principal.uuid(), uuid, req);
    }

    // ── 보물 ────────────────────────────────────────────────────────

    @Operation(summary = "보물 등록",
            description = "주최진만 가능합니다. 인증 수단에 CODE 가 있는데 verifyCode 가 비어 있으면 "
                    + "서버가 4자리를 만들고, QR 이 있으면 qrToken 을 만들어 응답에 담습니다.")
    @ResponseStatus(HttpStatus.CREATED)
    @PostMapping("/{uuid}/treasures")
    public HostTreasureResponse addTreasure(@AuthUser AuthPrincipal principal,
                                            @PathVariable UUID uuid,
                                            @Valid @RequestBody TreasureCreateRequest req) {
        return roomService.addTreasure(principal.uuid(), uuid, req);
    }

    @Operation(summary = "보물 목록",
            description = "주최진에게는 좌표·인증코드까지(hostItems), 참가자에게는 이름·힌트·발견 여부만"
                    + "(playerItems) 내려갑니다. view 필드로 어느 쪽인지 알 수 있습니다.")
    @GetMapping("/{uuid}/treasures")
    public TreasureListResponse treasures(@AuthUser AuthPrincipal principal, @PathVariable UUID uuid) {
        return roomService.listTreasures(principal.uuid(), uuid);
    }

    @Operation(summary = "보물 삭제", description = "주최진만, 아직 발견되지 않은 보물만 삭제할 수 있습니다.")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @DeleteMapping("/{uuid}/treasures/{treasureUuid}")
    public void deleteTreasure(@AuthUser AuthPrincipal principal,
                               @PathVariable UUID uuid,
                               @PathVariable UUID treasureUuid) {
        roomService.deleteTreasure(principal.uuid(), uuid, treasureUuid);
    }

    // ── 퀘스트 미션 ─────────────────────────────────────────────────

    @Operation(summary = "미션 목록 저장",
            description = "기존 목록을 통째로 대체합니다. 주최진만, 퀘스트런(QUEST) 방만 가능합니다. "
                    + "orderNo 는 보낸 순서대로 1부터 다시 매겨집니다.")
    @PutMapping("/{uuid}/missions")
    public List<MissionResponse> saveMissions(@AuthUser AuthPrincipal principal,
                                              @PathVariable UUID uuid,
                                              @Valid @RequestBody MissionSaveRequest req) {
        return roomService.saveMissions(principal.uuid(), uuid, req);
    }

    @Operation(summary = "미션 목록")
    @GetMapping("/{uuid}/missions")
    public List<MissionResponse> missions(@AuthUser AuthPrincipal principal, @PathVariable UUID uuid) {
        return roomService.listMissions(principal.uuid(), uuid);
    }

    // ── 참가 ────────────────────────────────────────────────────────

    @Operation(summary = "초대코드로 참가 신청",
            description = "승인 입장 방이면 status=PENDING(주최자 승인 대기), 아니면 APPROVED 로 바로 참가됩니다.")
    @PostMapping("/join")
    public JoinResponse join(@AuthUser AuthPrincipal principal, @Valid @RequestBody JoinRequest req) {
        return roomService.join(principal.uuid(), req.inviteCode());
    }

    // ── 조회 ────────────────────────────────────────────────────────

    @Operation(summary = "내 주변 공개방",
            description = "로그인 없이 호출할 수 있습니다. 반경(radiusM, 기본 3000m·최대 50km) 안의 "
                    + "대기·진행 중인 공개방을 가까운 순으로 돌려줍니다.")
    @GetMapping("/nearby")
    public List<NearbyRoomResponse> nearby(@RequestParam double lat,
                                           @RequestParam double lng,
                                           @RequestParam(required = false) Integer radiusM) {
        return roomService.nearby(lat, lng, radiusM);
    }

    @Operation(summary = "내가 참여 중인 방",
            description = "진행 중(LIVE)인 방 하나를 돌려줍니다. 없으면 room 이 null 입니다.")
    @GetMapping("/me/active")
    public ActiveRoomResponse activeRoom(@AuthUser AuthPrincipal principal) {
        return roomService.myActiveRoom(principal.uuid());
    }
}
