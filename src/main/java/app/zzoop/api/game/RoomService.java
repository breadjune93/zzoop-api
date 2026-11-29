package app.zzoop.api.game;

import app.zzoop.api.common.ApiException;
import app.zzoop.api.common.ErrorCode;
import app.zzoop.api.domain.game.*;
import app.zzoop.api.domain.member.User;
import app.zzoop.api.domain.member.UserRepository;
import app.zzoop.api.game.dto.RoomDtos.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.*;

/**
 * 방 만들기 · 보물 등록 · 퀘스트 미션 · 참가.
 *
 * 이 클래스를 관통하는 규칙 두 가지
 *   1) 주최진(HOST/COHOST)만 할 수 있는 일과 참가자가 하는 일을 섞지 않는다.
 *      방 설정·보물·미션은 전부 requireOrganizer 를 지나고, 위반은 FORBIDDEN 이다.
 *   2) 보물의 좌표·인증코드·쿠폰코드는 주최진 응답에만 담는다. 참가자가
 *      위치를 그대로 받으면 게임이 성립하지 않는다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RoomService {

    private final GameRoomRepository roomRepository;
    private final RoomMemberRepository memberRepository;
    private final TreasureRepository treasureRepository;
    private final QuestMissionRepository missionRepository;
    private final UserRepository userRepository;

    /** 초대코드 문자 집합. 0/O, 1/I 처럼 눈으로 헷갈리는 문자는 뺐다 */
    private static final char[] CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".toCharArray();
    private static final int CODE_LENGTH = 6;
    /** 충돌 시 재생성 횟수. 6자리 32진수라 실제로 두 번 이상 도는 일은 거의 없다 */
    private static final int CODE_MAX_ATTEMPTS = 5;
    private static final SecureRandom RANDOM = new SecureRandom();

    private static final double EARTH_RADIUS_M = 6_371_000d;
    /** 위도 1도당 거리(m). 경도는 위도에 따라 줄어들어 따로 보정한다 */
    private static final double METERS_PER_LAT_DEGREE = 111_320d;
    private static final int NEARBY_DEFAULT_RADIUS_M = 3_000;
    private static final int NEARBY_MAX_RADIUS_M = 50_000;
    private static final int NEARBY_MAX_RESULTS = 50;

    // ══════════════════════════════════════════════════════════════
    // 방
    // ══════════════════════════════════════════════════════════════

    /** 방 만들기. 생성자는 HOST 로, 공동 주최자는 COHOST 로 room_members 에 들어간다. */
    @Transactional
    public RoomResponse create(UUID actorUuid, RoomCreateRequest req) {
        User host = requireUser(actorUuid);

        boolean inviteCodeEnabled = Boolean.TRUE.equals(req.inviteCodeEnabled());
        boolean approvalRequired = Boolean.TRUE.equals(req.approvalRequired());
        if (req.roomType() == RoomType.PUBLIC && (inviteCodeEnabled || approvalRequired)) {
            throw new ApiException(ErrorCode.ROOM_INVALID_SETTING,
                    "공개방에는 초대코드 입장·승인 입장을 설정할 수 없습니다.");
        }
        // 보물찾기에는 팀 개념이 없다. 잘못 들어온 값을 그대로 저장하면
        // 나중에 "팀전 보물찾기"라는 존재하지 않는 상태가 생긴다.
        TeamMode teamMode = req.gameType() == GameType.QUEST
                ? (req.teamMode() != null ? req.teamMode() : TeamMode.SOLO)
                : TeamMode.SOLO;

        GameRoom room = GameRoom.builder()
                .host(host)
                .title(req.title())
                .roomType(req.roomType())
                .gameType(req.gameType())
                .teamMode(teamMode)
                .timeLimitMinutes(req.timeLimitMinutes())
                .radiusM(req.radiusM())
                .maxPlayers(req.maxPlayers())
                .inviteCodeEnabled(inviteCodeEnabled)
                .approvalRequired(approvalRequired)
                .latitude(req.latitude())
                .longitude(req.longitude())
                .build();
        room.assignInviteCode(generateInviteCode());
        roomRepository.save(room);

        memberRepository.save(RoomMember.builder()
                .room(room).user(host)
                .role(RoomRole.HOST)
                .status(RoomMemberStatus.APPROVED)
                .build());

        registerCoHosts(room, host, req.coHosts());

        return toResponse(room, host.getId());
    }

    /** 방 상세. 비공개방은 주최진과 참가자만 볼 수 있다. */
    @Transactional(readOnly = true)
    public RoomResponse get(UUID actorUuid, UUID roomUuid) {
        GameRoom room = requireRoom(roomUuid);
        Long userId = requireUser(actorUuid).getId();
        requireViewable(room, userId);
        return toResponse(room, userId);
    }

    /**
     * 방 설정 수정. 주최진만, DRAFT/WAITING 에서만.
     * 진행 중(LIVE)에 반경이나 인원이 바뀌면 이미 뛰고 있는 참가자의
     * 게임 조건이 달라지므로 상태로 잠근다.
     */
    @Transactional
    public RoomResponse update(UUID actorUuid, UUID roomUuid, RoomUpdateRequest req) {
        GameRoom room = requireRoom(roomUuid);
        User actor = requireUser(actorUuid);
        requireOrganizer(room, actor.getId());

        if (!room.getStatus().isEditable()) {
            throw new ApiException(ErrorCode.ROOM_NOT_EDITABLE);
        }
        if (room.isPublic()
                && (Boolean.TRUE.equals(req.inviteCodeEnabled()) || Boolean.TRUE.equals(req.approvalRequired()))) {
            throw new ApiException(ErrorCode.ROOM_INVALID_SETTING,
                    "공개방에는 초대코드 입장·승인 입장을 설정할 수 없습니다.");
        }
        if (req.teamMode() == TeamMode.TEAM && !room.isQuest()) {
            throw new ApiException(ErrorCode.ROOM_INVALID_SETTING, "팀전은 퀘스트런에서만 설정할 수 있습니다.");
        }
        if (Boolean.TRUE.equals(req.unlimitedTime()) && req.timeLimitMinutes() != null) {
            throw new ApiException(ErrorCode.ROOM_INVALID_SETTING,
                    "제한 시간과 '제한 없음'을 함께 보낼 수 없습니다.");
        }
        // 이미 들어와 있는 사람보다 정원을 작게 만들면 누구를 내보낼지 규칙이 없다.
        if (req.maxPlayers() != null) {
            long players = memberRepository.countByRoomIdAndRoleAndStatus(
                    room.getId(), RoomRole.PLAYER, RoomMemberStatus.APPROVED);
            if (req.maxPlayers() < players) {
                throw new ApiException(ErrorCode.ROOM_INVALID_SETTING,
                        "이미 참가한 인원(" + players + "명)보다 적게 설정할 수 없습니다.");
            }
        }

        room.changeSettings(req.title(), req.teamMode(), req.timeLimitMinutes(),
                req.radiusM(), req.maxPlayers(), req.inviteCodeEnabled(), req.approvalRequired(),
                req.latitude(), req.longitude());
        if (Boolean.TRUE.equals(req.unlimitedTime())) {
            room.clearTimeLimit();
        }
        if (req.status() != null) {
            applyStatusChange(room, req.status());
        }
        return toResponse(room, actor.getId());
    }

    /**
     * 상태 전이. 되돌아오는 전이가 없도록 허용 조합만 통과시킨다.
     * (게임 종료 LIVE→ENDED 는 진행 API 의 몫이라 여기서는 다루지 않는다)
     */
    private void applyStatusChange(GameRoom room, RoomStatus next) {
        RoomStatus current = room.getStatus();
        boolean allowed = switch (current) {
            case DRAFT -> next == RoomStatus.WAITING || next == RoomStatus.CANCELED;
            case WAITING -> next == RoomStatus.LIVE || next == RoomStatus.CANCELED;
            default -> false;
        };
        if (current == next) return;
        if (!allowed) {
            throw new ApiException(ErrorCode.ROOM_INVALID_SETTING,
                    current + " 상태에서 " + next + " 로 바꿀 수 없습니다.");
        }
        room.changeStatus(next, OffsetDateTime.now());
    }

    /**
     * 공동 주최자 등록.
     * handle 이나 전화번호가 실제 계정과 맞지 않으면 조용히 넘기지 않고 400 을 낸다 —
     * 주최자는 "초대했다"고 믿는데 상대는 아무 알림도 못 받는 상황이 제일 나쁘다.
     */
    private void registerCoHosts(GameRoom room, User host, List<String> coHosts) {
        if (coHosts == null || coHosts.isEmpty()) return;

        Set<Long> added = new HashSet<>();
        added.add(host.getId());
        for (String raw : coHosts) {
            if (raw == null || raw.isBlank()) continue;
            User coHost = findByHandleOrPhone(raw);
            if (!added.add(coHost.getId())) continue;   // 중복 지정은 한 번만
            memberRepository.save(RoomMember.builder()
                    .room(room).user(coHost)
                    .role(RoomRole.COHOST)
                    .status(RoomMemberStatus.APPROVED)
                    .build());
        }
    }

    /** 공동 주최자 지정은 @handle 과 휴대폰 번호 두 가지 표기를 모두 받는다. */
    private User findByHandleOrPhone(String raw) {
        String value = raw.trim();
        if (value.startsWith("@")) value = value.substring(1);

        boolean looksLikePhone = value.replaceAll("[^0-9]", "").length() >= 9
                && value.matches("^[0-9+\\-. ()]+$");
        Optional<User> found = looksLikePhone
                ? userRepository.findByPhone(value.replaceAll("[^0-9]", ""))
                : userRepository.findByHandle(value);

        return found.orElseThrow(() -> new ApiException(ErrorCode.COHOST_NOT_FOUND,
                "공동 주최자로 지정한 '" + raw + "' 사용자를 찾을 수 없습니다."));
    }

    // ══════════════════════════════════════════════════════════════
    // 보물
    // ══════════════════════════════════════════════════════════════

    /**
     * 보물 등록. 주최진만.
     * CODE 인증인데 코드가 비어 있으면 4자리를 만들고, QR 인증이면 토큰을 만든다.
     */
    @Transactional
    public HostTreasureResponse addTreasure(UUID actorUuid, UUID roomUuid, TreasureCreateRequest req) {
        GameRoom room = requireRoom(roomUuid);
        User actor = requireUser(actorUuid);
        requireOrganizer(room, actor.getId());
        if (!room.getStatus().isEditable()) {
            throw new ApiException(ErrorCode.ROOM_NOT_EDITABLE, "진행 중이거나 끝난 방에는 보물을 추가할 수 없습니다.");
        }
        if (req.treasureType() == TreasureType.PHYSICAL
                && req.couponCode() != null && !req.couponCode().isBlank()) {
            throw new ApiException(ErrorCode.TREASURE_INVALID_SETTING,
                    "쿠폰 코드는 e티켓 보물에만 넣을 수 있습니다.");
        }

        // 수단을 안 보내면 코드 인증으로 본다. 인증 수단이 하나도 없으면
        // 참가자가 보물을 찾아도 인증할 방법이 없다.
        List<VerifyMethod> methods = (req.verifyMethods() == null || req.verifyMethods().isEmpty())
                ? List.of(VerifyMethod.CODE)
                : req.verifyMethods().stream().filter(Objects::nonNull).distinct().toList();

        String verifyCode = null;
        if (methods.contains(VerifyMethod.CODE)) {
            verifyCode = (req.verifyCode() == null || req.verifyCode().isBlank())
                    ? randomDigits(4)
                    : req.verifyCode();
        }
        // 보물 id 를 QR 에 넣으면 옆 보물의 값을 추측할 수 있어 서버가 UUID 를 만든다.
        String qrToken = methods.contains(VerifyMethod.QR) ? UUID.randomUUID().toString() : null;

        Treasure treasure = Treasure.builder()
                .room(room)
                .name(req.name())
                .treasureType(req.treasureType())
                .couponCode(req.treasureType() == TreasureType.ETICKET ? req.couponCode() : null)
                .latitude(req.latitude())
                .longitude(req.longitude())
                .hint(req.hint())
                .treasurePhotoUrl(req.treasurePhotoUrl())
                .hintPhotoUrl(req.hintPhotoUrl())
                .verifyCode(verifyCode)
                .qrToken(qrToken)
                .build();
        methods.forEach(treasure::addVerifyMethod);

        treasureRepository.save(treasure);
        return HostTreasureResponse.from(treasure);
    }

    /**
     * 보물 목록.
     * 주최진은 좌표·코드까지, 참가자는 이름·힌트·발견 여부만 받는다.
     */
    @Transactional(readOnly = true)
    public TreasureListResponse listTreasures(UUID actorUuid, UUID roomUuid) {
        GameRoom room = requireRoom(roomUuid);
        Long userId = requireUser(actorUuid).getId();
        requireViewable(room, userId);

        List<Treasure> treasures = treasureRepository.findAllWithMethodsByRoomId(room.getId());
        if (isOrganizer(room, userId)) {
            return TreasureListResponse.forHost(treasures.stream().map(HostTreasureResponse::from).toList());
        }
        return TreasureListResponse.forPlayer(treasures.stream().map(PlayerTreasureResponse::from).toList());
    }

    /** 보물 삭제. 주최진만, 아직 발견되지 않은 것만. */
    @Transactional
    public void deleteTreasure(UUID actorUuid, UUID roomUuid, UUID treasureUuid) {
        GameRoom room = requireRoom(roomUuid);
        User actor = requireUser(actorUuid);
        requireOrganizer(room, actor.getId());

        Treasure treasure = treasureRepository.findByUuid(treasureUuid)
                .orElseThrow(() -> new ApiException(ErrorCode.TREASURE_NOT_FOUND));
        // 다른 방의 보물 uuid 로 남의 데이터를 지울 수 없게 방 소속을 확인한다.
        if (!treasure.getRoom().getId().equals(room.getId())) {
            throw new ApiException(ErrorCode.TREASURE_NOT_FOUND);
        }
        // 발견 기록은 게임 결과의 근거다. 지우면 점수를 되짚을 수 없다.
        if (treasure.isFound()) {
            throw new ApiException(ErrorCode.TREASURE_ALREADY_FOUND);
        }
        treasureRepository.delete(treasure);
    }

    // ══════════════════════════════════════════════════════════════
    // 퀘스트 미션
    // ══════════════════════════════════════════════════════════════

    /**
     * 미션 목록 통째 저장. 주최진만, 퀘스트런 방만.
     *
     * orderNo 는 요청 값을 쓰지 않고 목록 순서대로 1부터 다시 매긴다.
     * 앱이 중간 미션을 지우거나 순서를 바꿀 때 번호가 비거나 겹치기 쉬운데,
     * (room_id, order_no) 유일 제약이 그 상태를 받아 주지 않는다.
     */
    @Transactional
    public List<MissionResponse> saveMissions(UUID actorUuid, UUID roomUuid, MissionSaveRequest req) {
        GameRoom room = requireRoom(roomUuid);
        User actor = requireUser(actorUuid);
        requireOrganizer(room, actor.getId());

        if (!room.isQuest()) {
            throw new ApiException(ErrorCode.ROOM_NOT_QUEST);
        }
        if (!room.getStatus().isEditable()) {
            throw new ApiException(ErrorCode.ROOM_NOT_EDITABLE, "진행 중이거나 끝난 방의 미션은 바꿀 수 없습니다.");
        }

        missionRepository.deleteAllByRoomId(room.getId());

        List<QuestMission> saved = new ArrayList<>();
        int orderNo = 1;
        for (MissionItem item : req.missions()) {
            saved.add(missionRepository.save(QuestMission.builder()
                    .room(room)
                    .orderNo(orderNo++)
                    .missionType(item.missionType())
                    .title(item.title())
                    .place(item.place())
                    .build()));
        }
        return saved.stream().map(MissionResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public List<MissionResponse> listMissions(UUID actorUuid, UUID roomUuid) {
        GameRoom room = requireRoom(roomUuid);
        Long userId = requireUser(actorUuid).getId();
        requireViewable(room, userId);
        return missionRepository.findByRoomIdOrderByOrderNoAsc(room.getId()).stream()
                .map(MissionResponse::from)
                .toList();
    }

    // ══════════════════════════════════════════════════════════════
    // 참가
    // ══════════════════════════════════════════════════════════════

    /**
     * 초대코드로 참가 신청.
     * approvalRequired 방이면 PENDING(승인 대기), 아니면 바로 APPROVED 다.
     */
    @Transactional
    public JoinResponse join(UUID actorUuid, String rawInviteCode) {
        User user = requireUser(actorUuid);
        String code = rawInviteCode.trim().toUpperCase(Locale.ROOT);

        GameRoom room = roomRepository.findByInviteCode(code)
                .orElseThrow(() -> new ApiException(ErrorCode.ROOM_NOT_FOUND, "초대코드에 해당하는 방이 없습니다."));

        if (!room.getStatus().isJoinable()) {
            throw new ApiException(ErrorCode.ROOM_NOT_JOINABLE);
        }
        // 공개방은 코드 입장 플래그와 무관하게 누구나 들어올 수 있다.
        // 플래그는 비공개방에서 "코드를 아는 사람만" 규칙을 켜고 끄는 스위치다.
        if (!room.isPublic() && !room.isInviteCodeEnabled()) {
            throw new ApiException(ErrorCode.ROOM_INVITE_DISABLED);
        }

        RoomMemberStatus target = room.isApprovalRequired()
                ? RoomMemberStatus.PENDING
                : RoomMemberStatus.APPROVED;

        RoomMember member = memberRepository.findByRoomIdAndUserId(room.getId(), user.getId()).orElse(null);
        if (member != null) {
            if (member.isOrganizer()) {
                throw new ApiException(ErrorCode.ROOM_HOST_CANNOT_JOIN);
            }
            // 같은 버튼을 두 번 눌러도 결과가 같아야 한다.
            if (member.getStatus() == RoomMemberStatus.APPROVED || member.getStatus() == RoomMemberStatus.PENDING) {
                return toJoinResponse(room, member);
            }
            requireCapacity(room);
            member.rejoin(target, OffsetDateTime.now());
            return toJoinResponse(room, member);
        }

        requireCapacity(room);
        RoomMember created = memberRepository.save(RoomMember.builder()
                .room(room).user(user)
                .role(RoomRole.PLAYER)
                .status(target)
                .build());
        return toJoinResponse(room, created);
    }

    /** 정원은 승인된 참가자만 센다. 주최진과 승인 대기자는 자리를 차지하지 않는다. */
    private void requireCapacity(GameRoom room) {
        long players = memberRepository.countByRoomIdAndRoleAndStatus(
                room.getId(), RoomRole.PLAYER, RoomMemberStatus.APPROVED);
        if (players >= room.getMaxPlayers()) {
            throw new ApiException(ErrorCode.ROOM_FULL);
        }
    }

    private JoinResponse toJoinResponse(GameRoom room, RoomMember member) {
        return new JoinResponse(room.getUuid().toString(), room.getTitle(), room.getGameType(),
                room.getStatus(), member.getRole(), member.getStatus(), room.isApprovalRequired());
    }

    // ══════════════════════════════════════════════════════════════
    // 조회
    // ══════════════════════════════════════════════════════════════

    /**
     * 내 주변 공개방. 로그인 없이도 부를 수 있다.
     *
     * 후보는 위경도 사각형으로 DB 에서 좁히고(인덱스를 타는 유일한 방법),
     * 정확한 거리는 여기서 구면 공식으로 계산해 반경 밖을 걸러낸다.
     */
    @Transactional(readOnly = true)
    public List<NearbyRoomResponse> nearby(double lat, double lng, Integer requestedRadiusM) {
        int radius = clamp(requestedRadiusM == null ? NEARBY_DEFAULT_RADIUS_M : requestedRadiusM,
                50, NEARBY_MAX_RADIUS_M);

        double latDelta = radius / METERS_PER_LAT_DEGREE;
        // 경도 1도의 거리는 극으로 갈수록 짧아진다. 고위도에서 cos 가 0 에 가까워지면
        // 폭이 발산하므로 하한을 둔다.
        double lngDelta = radius / (METERS_PER_LAT_DEGREE * Math.max(Math.cos(Math.toRadians(lat)), 0.01));

        List<GameRoom> candidates = roomRepository.findWithinBox(
                RoomType.PUBLIC,
                List.of(RoomStatus.WAITING, RoomStatus.LIVE),
                BigDecimal.valueOf(lat - latDelta).setScale(7, RoundingMode.DOWN),
                BigDecimal.valueOf(lat + latDelta).setScale(7, RoundingMode.UP),
                BigDecimal.valueOf(lng - lngDelta).setScale(7, RoundingMode.DOWN),
                BigDecimal.valueOf(lng + lngDelta).setScale(7, RoundingMode.UP));
        if (candidates.isEmpty()) return List.of();

        Map<Long, Long> playerCounts = playerCountsOf(candidates.stream().map(GameRoom::getId).toList());

        return candidates.stream()
                .map(room -> {
                    long distance = Math.round(distanceMeters(
                            lat, lng, room.getLatitude().doubleValue(), room.getLongitude().doubleValue()));
                    return new NearbyRoomResponse(
                            room.getUuid().toString(), room.getTitle(), room.getGameType(), room.getTeamMode(),
                            room.getStatus(), room.getTimeLimitMinutes(), room.getRadiusM(), room.getMaxPlayers(),
                            playerCounts.getOrDefault(room.getId(), 0L),
                            room.getLatitude(), room.getLongitude(), distance,
                            "@" + room.getHost().getHandle());
                })
                // 사각형은 반경보다 넓다. 모서리에 걸린 방을 여기서 떨어뜨린다.
                .filter(r -> r.distanceM() <= radius)
                .sorted(Comparator.comparingLong(NearbyRoomResponse::distanceM))
                .limit(NEARBY_MAX_RESULTS)
                .toList();
    }

    /** 내가 참여 중인 LIVE 방. 없으면 room 이 null 인 응답. */
    @Transactional(readOnly = true)
    public ActiveRoomResponse myActiveRoom(UUID actorUuid) {
        User user = requireUser(actorUuid);
        List<GameRoom> rooms = memberRepository.findRoomsOfUser(
                user.getId(), RoomMemberStatus.APPROVED, RoomStatus.LIVE, PageRequest.of(0, 1));
        if (rooms.isEmpty()) return new ActiveRoomResponse(null);
        return new ActiveRoomResponse(toResponse(rooms.get(0), user.getId()));
    }

    // ══════════════════════════════════════════════════════════════
    // 권한 · 조회 도우미
    // ══════════════════════════════════════════════════════════════

    private User requireUser(UUID uuid) {
        return userRepository.findByUuid(uuid)
                .orElseThrow(() -> new ApiException(ErrorCode.UNAUTHORIZED));
    }

    private GameRoom requireRoom(UUID uuid) {
        return roomRepository.findByUuid(uuid)
                .orElseThrow(() -> new ApiException(ErrorCode.ROOM_NOT_FOUND));
    }

    /** 방 설정·보물·미션을 다룰 권한. 위반은 FORBIDDEN 이다. */
    private RoomMember requireOrganizer(GameRoom room, Long userId) {
        RoomMember member = memberRepository.findByRoomIdAndUserId(room.getId(), userId)
                .filter(RoomMember::isOrganizer)
                .filter(RoomMember::isApproved)
                .orElseThrow(() -> new ApiException(ErrorCode.FORBIDDEN, "주최자만 할 수 있는 작업입니다."));
        return member;
    }

    private boolean isOrganizer(GameRoom room, Long userId) {
        return memberRepository.findByRoomIdAndUserId(room.getId(), userId)
                .filter(RoomMember::isOrganizer)
                .isPresent();
    }

    /**
     * 조회 권한.
     * 공개방은 로그인한 누구나, 비공개방은 주최진과 (신청 중 포함) 참가자만 본다.
     * 거절당했거나 나간 사람은 더 이상 방 내용을 볼 이유가 없다.
     */
    private void requireViewable(GameRoom room, Long userId) {
        if (room.isPublic()) return;

        RoomMember member = memberRepository.findByRoomIdAndUserId(room.getId(), userId).orElse(null);
        boolean allowed = member != null
                && (member.getStatus() == RoomMemberStatus.APPROVED
                 || member.getStatus() == RoomMemberStatus.PENDING);
        if (!allowed) {
            throw new ApiException(ErrorCode.FORBIDDEN, "참여 중인 방만 조회할 수 있습니다.");
        }
    }

    private RoomResponse toResponse(GameRoom room, Long viewerUserId) {
        RoomMember me = viewerUserId == null
                ? null
                : memberRepository.findByRoomIdAndUserId(room.getId(), viewerUserId).orElse(null);

        List<UserSummary> coHosts = memberRepository.findByRoomIdAndRole(room.getId(), RoomRole.COHOST).stream()
                .map(m -> UserSummary.from(m.getUser()))
                .toList();

        return new RoomResponse(
                room.getUuid().toString(),
                room.getTitle(),
                room.getRoomType(),
                room.getGameType(),
                room.getTeamMode(),
                room.getTimeLimitMinutes(),
                room.getRadiusM(),
                room.getMaxPlayers(),
                room.isInviteCodeEnabled(),
                room.isApprovalRequired(),
                room.getInviteCode(),
                room.getLatitude(),
                room.getLongitude(),
                room.getStatus(),
                UserSummary.from(room.getHost()),
                coHosts,
                memberRepository.countByRoomIdAndRoleAndStatus(room.getId(), RoomRole.PLAYER, RoomMemberStatus.APPROVED),
                memberRepository.countByRoomIdAndRoleAndStatus(room.getId(), RoomRole.PLAYER, RoomMemberStatus.PENDING),
                treasureRepository.countByRoomId(room.getId()),
                treasureRepository.countByRoomIdAndFoundAtIsNotNull(room.getId()),
                missionRepository.countByRoomId(room.getId()),
                me == null ? null : me.getRole(),
                me == null ? null : me.getStatus(),
                room.getStartedAt(),
                room.getEndedAt(),
                room.getCreatedAt());
    }

    private Map<Long, Long> playerCountsOf(List<Long> roomIds) {
        Map<Long, Long> counts = new HashMap<>();
        for (Object[] row : memberRepository.countByRoomIds(roomIds, RoomRole.PLAYER, RoomMemberStatus.APPROVED)) {
            counts.put((Long) row[0], (Long) row[1]);
        }
        return counts;
    }

    // ══════════════════════════════════════════════════════════════
    // 값 생성
    // ══════════════════════════════════════════════════════════════

    /**
     * 초대코드 생성. 유일 제약에 걸리면 다시 뽑는다(최대 5회).
     *
     * 여기서 exists 로 확인해도 같은 순간 다른 요청이 같은 코드를 넣을 수 있다.
     * 최종 방어선은 uq_game_rooms_invite_code 이고, 이 확인은 그 충돌을
     * 사실상 만나지 않게 하는 예방책이다.
     */
    private String generateInviteCode() {
        for (int attempt = 0; attempt < CODE_MAX_ATTEMPTS; attempt++) {
            StringBuilder sb = new StringBuilder(CODE_LENGTH);
            for (int i = 0; i < CODE_LENGTH; i++) {
                sb.append(CODE_ALPHABET[RANDOM.nextInt(CODE_ALPHABET.length)]);
            }
            String code = sb.toString();
            if (!roomRepository.existsByInviteCode(code)) {
                return code;
            }
            log.warn("초대코드 충돌로 재생성한다. attempt={}", attempt + 1);
        }
        throw new ApiException(ErrorCode.INVITE_CODE_GENERATION_FAILED);
    }

    private static String randomDigits(int length) {
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            sb.append(RANDOM.nextInt(10));
        }
        return sb.toString();
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    /** 하버사인 직선 거리(m). 반경 수 km 규모에서는 오차가 무시할 수준이다. */
    private static double distanceMeters(double lat1, double lng1, double lat2, double lng2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLng = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        return 2 * EARTH_RADIUS_M * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }
}
