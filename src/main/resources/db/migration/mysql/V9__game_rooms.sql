-- =====================================================================
-- V9 (MySQL): 게임 방 — 방 / 참가자 / 보물 / 인증수단 / 퀘스트 미션
--
-- 배경
--   앱의 "방 만들기 → 보물 등록 → 대기방 → 진행" 흐름을 그대로 담는다.
--   방은 두 종류의 게임(보물찾기 / 퀘스트런)을 공유하는 하나의 테이블이다.
--   게임 종류마다 테이블을 나누면 참가자·초대코드·상태 전이처럼 완전히
--   동일한 로직이 두 벌로 갈라지기 때문에, 종류는 game_type 컬럼으로 두고
--   종류별로만 쓰는 자식 테이블(treasures / quest_missions)을 따로 뒀다.
--
-- 좌표
--   위경도는 DECIMAL 로 저장한다. DOUBLE 은 값이 미세하게 흔들려
--   "같은 지점"을 비교하거나 재현할 때 근거가 흐려진다.
--   위도는 ±90(정수 2자리), 경도는 ±180(정수 3자리)이라 자릿수가 다르다.
--
-- 멱등: 전부 CREATE TABLE IF NOT EXISTS. 여러 번 실행해도 안전하다.
-- =====================================================================

-- ── 방 ────────────────────────────────────────────────────────────────
-- status 흐름
--   DRAFT    설정 중(보물/미션을 아직 채우는 단계). 목록에 노출하지 않는다.
--   WAITING  대기방. 참가 신청을 받는다.
--   LIVE     진행 중. 설정 변경 금지.
--   ENDED / CANCELED  종료. 이후 상태 전이 없음.
--
-- time_limit_minutes 가 NULL 이면 "제한 없음"이다. 0 을 무제한으로 쓰면
-- "0분짜리 방"과 구분할 수 없어 NULL 로 표현한다.
--
-- invite_code 는 방을 찾는 유일한 열쇠라서 UNIQUE 다. 충돌하면
-- 애플리케이션이 다시 뽑는다(최대 5회).
CREATE TABLE IF NOT EXISTS game_rooms (
    id                  BIGINT        NOT NULL AUTO_INCREMENT PRIMARY KEY,
    uuid                CHAR(36)      NOT NULL,
    host_user_id        BIGINT        NOT NULL COMMENT '방을 만든 주최자. 주최자는 게임에 참여하지 않는다',
    title               VARCHAR(60)   NOT NULL,
    room_type           VARCHAR(20)   NOT NULL DEFAULT 'PRIVATE' COMMENT 'PRIVATE / PUBLIC',
    game_type           VARCHAR(20)   NOT NULL COMMENT 'TREASURE(보물찾기) / QUEST(퀘스트런)',
    team_mode           VARCHAR(20)   NOT NULL DEFAULT 'SOLO' COMMENT 'SOLO / TEAM. 퀘스트런에서만 의미가 있다',
    time_limit_minutes  INT           NULL     COMMENT '제한 시간(분). NULL 이면 무제한',
    radius_m            INT           NOT NULL COMMENT '탐색 반경(m). 50~20000',
    max_players         INT           NOT NULL DEFAULT 10 COMMENT '최대 참가 인원. 2~500',
    invite_code_enabled TINYINT(1)    NOT NULL DEFAULT 1 COMMENT '초대코드/QR 입장 허용. PRIVATE 방에서만 1',
    approval_required   TINYINT(1)    NOT NULL DEFAULT 0 COMMENT '주최자 승인 후 입장. PRIVATE 방에서만 1',
    invite_code         VARCHAR(10)   NULL     COMMENT '6~10자 영숫자. 공개방은 없을 수 있어 NULL 허용',
    latitude            DECIMAL(10,7) NULL     COMMENT '게임 중심 위도. 생성 시점 주최자 위치',
    longitude           DECIMAL(11,7) NULL     COMMENT '게임 중심 경도',
    status              VARCHAR(20)   NOT NULL DEFAULT 'DRAFT'
                        COMMENT 'DRAFT / WAITING / LIVE / ENDED / CANCELED',
    started_at          DATETIME(6)   NULL,
    ended_at            DATETIME(6)   NULL,
    created_at          DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at          DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    UNIQUE KEY uq_game_rooms_uuid (uuid),
    UNIQUE KEY uq_game_rooms_invite_code (invite_code),
    KEY idx_game_rooms_host (host_user_id),
    KEY idx_game_rooms_status (status),
    -- 주변 공개방 검색은 위경도 박스로 후보를 먼저 좁힌다. 상태·공개여부가
    -- 앞에 와야 대부분의 행을 인덱스 단계에서 떨궈낼 수 있다.
    KEY idx_game_rooms_geo (room_type, status, latitude, longitude),
    CONSTRAINT fk_game_rooms_host FOREIGN KEY (host_user_id) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='게임 방(보물찾기 / 퀘스트런)';

-- ── 참가자 ────────────────────────────────────────────────────────────
-- 주최자(HOST)와 공동 주최자(COHOST)도 이 테이블에 들어간다. 권한 판정을
-- 방 컬럼과 별도 목록 두 곳에서 하면 규칙이 갈라지므로, "이 방과 관계된
-- 사람"을 한 테이블에서 읽는다. 다만 role 이 HOST/COHOST 인 행은
-- 게임 참가자로 세지 않는다(주최자는 게임에 참여하지 않는다).
--
-- (room_id, user_id) UNIQUE: 같은 사람이 신청을 두 번 눌러도 행이 하나다.
CREATE TABLE IF NOT EXISTS room_members (
    id         BIGINT      NOT NULL AUTO_INCREMENT PRIMARY KEY,
    room_id    BIGINT      NOT NULL,
    user_id    BIGINT      NOT NULL,
    role       VARCHAR(20) NOT NULL DEFAULT 'PLAYER' COMMENT 'HOST / COHOST / PLAYER',
    status     VARCHAR(20) NOT NULL DEFAULT 'APPROVED'
               COMMENT 'PENDING(승인 대기) / APPROVED / REJECTED / LEFT',
    team_no    INT         NULL COMMENT '팀전에서의 팀 번호. SOLO 면 NULL',
    score      INT         NOT NULL DEFAULT 0,
    joined_at  DATETIME(6) NULL COMMENT '승인이 끝나 실제로 방에 들어온 시각',
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    UNIQUE KEY uq_room_members_room_user (room_id, user_id),
    KEY idx_room_members_user (user_id),
    KEY idx_room_members_room_status (room_id, status),
    CONSTRAINT fk_room_members_room FOREIGN KEY (room_id) REFERENCES game_rooms(id) ON DELETE CASCADE,
    CONSTRAINT fk_room_members_user FOREIGN KEY (user_id) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='방 참가자 및 주최진';

-- ── 보물 ──────────────────────────────────────────────────────────────
-- 좌표·verify_code·coupon_code 는 참가자에게 내려가면 게임이 성립하지
-- 않는 값이다. 컬럼 자체는 여기 두되, 참가자용 응답 DTO 에서는 제외한다.
--
-- qr_token 은 서버가 UUID 로 만든다. 보물 id 를 QR 에 그대로 넣으면
-- 다른 보물의 QR 값을 추측할 수 있기 때문이다.
CREATE TABLE IF NOT EXISTS treasures (
    id                 BIGINT        NOT NULL AUTO_INCREMENT PRIMARY KEY,
    uuid               CHAR(36)      NOT NULL,
    room_id            BIGINT        NOT NULL,
    name               VARCHAR(100)  NOT NULL,
    treasure_type      VARCHAR(20)   NOT NULL DEFAULT 'PHYSICAL' COMMENT 'PHYSICAL(실물) / ETICKET(e티켓·쿠폰)',
    coupon_code        VARCHAR(100)  NULL     COMMENT 'ETICKET 일 때만. 참가자 응답에 넣지 않는다',
    latitude           DECIMAL(10,7) NOT NULL COMMENT '숨긴 위치. 참가자 응답에 넣지 않는다',
    longitude          DECIMAL(11,7) NOT NULL,
    hint               VARCHAR(255)  NULL,
    treasure_photo_url VARCHAR(500)  NULL,
    hint_photo_url     VARCHAR(500)  NULL,
    verify_code        VARCHAR(6)    NULL     COMMENT '4~6자리 숫자. 참가자 응답에 넣지 않는다',
    qr_token           CHAR(36)      NULL     COMMENT 'QR 인증용 서버 생성 토큰',
    found_by_user_id   BIGINT        NULL     COMMENT '발견자. 미발견이면 NULL',
    found_at           DATETIME(6)   NULL,
    created_at         DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at         DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    UNIQUE KEY uq_treasures_uuid (uuid),
    UNIQUE KEY uq_treasures_qr_token (qr_token),
    -- 보물 목록은 언제나 "방 하나 안에서" 읽는다.
    KEY idx_treasures_room (room_id),
    KEY idx_treasures_room_found (room_id, found_at),
    KEY idx_treasures_finder (found_by_user_id),
    CONSTRAINT fk_treasures_room   FOREIGN KEY (room_id)          REFERENCES game_rooms(id) ON DELETE CASCADE,
    CONSTRAINT fk_treasures_finder FOREIGN KEY (found_by_user_id) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='방에 숨긴 보물';

-- ── 보물 인증 수단 ────────────────────────────────────────────────────
-- 한 보물이 코드·QR·사진을 동시에 쓸 수 있어 다중값이다. 컬럼 플래그
-- 세 개로 두면 수단이 늘 때마다 ALTER 가 필요하므로 행으로 정규화했다.
CREATE TABLE IF NOT EXISTS treasure_verify_methods (
    id          BIGINT      NOT NULL AUTO_INCREMENT PRIMARY KEY,
    treasure_id BIGINT      NOT NULL,
    method      VARCHAR(20) NOT NULL COMMENT 'CODE / QR / PHOTO',
    created_at  DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE KEY uq_treasure_verify_methods (treasure_id, method),
    CONSTRAINT fk_treasure_verify_methods_treasure
        FOREIGN KEY (treasure_id) REFERENCES treasures(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='보물 인증 수단(다중 선택)';

-- ── 퀘스트 미션 ───────────────────────────────────────────────────────
-- 순서가 곧 게임 진행이라 order_no 가 방 안에서 유일해야 한다.
-- 미션 목록은 부분 수정 대신 통째로 교체(PUT)한다. 화면이 목록 전체를
-- 편집하는 방식이라 부분 갱신 규칙을 만들면 서버·앱 양쪽이 복잡해진다.
CREATE TABLE IF NOT EXISTS quest_missions (
    id           BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
    room_id      BIGINT       NOT NULL,
    order_no     INT          NOT NULL COMMENT '1부터 시작하는 진행 순서',
    mission_type VARCHAR(20)  NOT NULL COMMENT 'QUIZ / VERIFY / TREASURE',
    title        VARCHAR(100) NOT NULL,
    place        VARCHAR(100) NULL,
    created_at   DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at   DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    UNIQUE KEY uq_quest_missions_order (room_id, order_no),
    CONSTRAINT fk_quest_missions_room FOREIGN KEY (room_id) REFERENCES game_rooms(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='퀘스트런 미션 목록';
