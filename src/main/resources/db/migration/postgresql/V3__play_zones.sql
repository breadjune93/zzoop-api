-- =====================================================================
-- V3: 플레이 존 (게임존 / 드롭존 / 이벤트존)
-- =====================================================================

-- ── 게임존 ────────────────────────────────────────────────────────────
CREATE TABLE games (
    id                BIGSERIAL     PRIMARY KEY,
    uuid              UUID          NOT NULL UNIQUE DEFAULT gen_random_uuid(),
    name              VARCHAR(150)  NOT NULL,
    host_user_id      BIGINT        REFERENCES users(id) ON DELETE SET NULL,
    room_type         VARCHAR(20)   NOT NULL DEFAULT 'PUBLIC',
    game_type         VARCHAR(50),
    mode              VARCHAR(20)   NOT NULL DEFAULT 'SOLO',
    status            VARCHAR(20)   NOT NULL DEFAULT 'SCHEDULED',
    location_name     VARCHAR(150),
    center_lat        NUMERIC(10,7),
    center_lng        NUMERIC(10,7),
    participant_count INT           NOT NULL DEFAULT 0,
    treasure_total    INT           NOT NULL DEFAULT 0,
    treasure_claimed  INT           NOT NULL DEFAULT 0,
    start_at          TIMESTAMPTZ,
    end_at            TIMESTAMPTZ,
    created_at        TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT ck_games_room   CHECK (room_type IN ('PUBLIC','PRIVATE')),
    CONSTRAINT ck_games_mode   CHECK (mode      IN ('SOLO','TEAM')),
    CONSTRAINT ck_games_status CHECK (status    IN ('LIVE','SCHEDULED','ENDED'))
);
COMMENT ON TABLE games IS '게임존(보물찾기 게임)';
CREATE INDEX idx_games_host    ON games(host_user_id);
CREATE INDEX idx_games_status  ON games(status);
CREATE INDEX idx_games_created ON games(created_at);
CREATE TRIGGER trg_games_updated BEFORE UPDATE ON games
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- ── 공동 주최자 ───────────────────────────────────────────────────────
CREATE TABLE game_hosts (
    game_id BIGINT NOT NULL REFERENCES games(id) ON DELETE CASCADE,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    PRIMARY KEY (game_id, user_id)
);
COMMENT ON TABLE game_hosts IS '게임 공동 주최자 (N:M)';

-- ── 참여자 ────────────────────────────────────────────────────────────
CREATE TABLE game_participants (
    id            BIGSERIAL   PRIMARY KEY,
    game_id       BIGINT      NOT NULL REFERENCES games(id) ON DELETE CASCADE,
    user_id       BIGINT      NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    team          VARCHAR(50),
    points_earned INT         NOT NULL DEFAULT 0,
    joined_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_game_participant UNIQUE (game_id, user_id)
);
COMMENT ON TABLE game_participants IS '게임 참여자';
CREATE INDEX idx_participants_user ON game_participants(user_id);

-- ── 보물 ──────────────────────────────────────────────────────────────
CREATE TABLE treasures (
    id                 BIGSERIAL     PRIMARY KEY,
    uuid               UUID          NOT NULL UNIQUE DEFAULT gen_random_uuid(),
    game_id            BIGINT        NOT NULL REFERENCES games(id) ON DELETE CASCADE,
    name               VARCHAR(100)  NOT NULL,
    emoji              VARCHAR(10),
    lat                NUMERIC(10,7),
    lng                NUMERIC(10,7),
    value              INT           NOT NULL DEFAULT 0,
    treasure_type      VARCHAR(20)   NOT NULL DEFAULT 'PHYSICAL',
    auth_type          VARCHAR(20)   NOT NULL DEFAULT 'QR',
    hint               TEXT,
    status             VARCHAR(20)   NOT NULL DEFAULT 'UNCLAIMED',
    coupon_id          BIGINT        REFERENCES coupons(id) ON DELETE SET NULL,
    claimed_by_user_id BIGINT        REFERENCES users(id)   ON DELETE SET NULL,
    claimed_at         TIMESTAMPTZ,
    created_at         TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT ck_treasure_type   CHECK (treasure_type IN ('PHYSICAL','GIFTICON','POINT')),
    CONSTRAINT ck_treasure_auth   CHECK (auth_type     IN ('QR','NUMBER')),
    CONSTRAINT ck_treasure_status CHECK (status        IN ('UNCLAIMED','CLAIMED'))
);
COMMENT ON TABLE treasures IS '게임 내 숨겨진 보물(좌표·힌트·인증방식)';
CREATE INDEX idx_treasures_game   ON treasures(game_id);
CREATE INDEX idx_treasures_status ON treasures(status);

-- ── 드롭존 ────────────────────────────────────────────────────────────
CREATE TABLE drops (
    id            BIGSERIAL     PRIMARY KEY,
    uuid          UUID          NOT NULL UNIQUE DEFAULT gen_random_uuid(),
    name          VARCHAR(150)  NOT NULL,
    host_user_id  BIGINT        REFERENCES users(id) ON DELETE SET NULL,
    type          VARCHAR(20)   NOT NULL DEFAULT 'PUBLIC',
    location_name VARCHAR(150),
    center_lat    NUMERIC(10,7),
    center_lng    NUMERIC(10,7),
    target_count  INT           NOT NULL DEFAULT 0,
    total         INT           NOT NULL DEFAULT 0,
    claimed       INT           NOT NULL DEFAULT 0,
    status        VARCHAR(20)   NOT NULL DEFAULT 'SCHEDULED',
    start_at      TIMESTAMPTZ,
    end_at        TIMESTAMPTZ,
    created_at    TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT ck_drops_type   CHECK (type   IN ('PUBLIC','PRIVATE')),
    CONSTRAINT ck_drops_status CHECK (status IN ('LIVE','SCHEDULED','ENDED'))
);
COMMENT ON TABLE drops IS '드롭존(선물 드롭)';
CREATE INDEX idx_drops_host   ON drops(host_user_id);
CREATE INDEX idx_drops_status ON drops(status);
CREATE TRIGGER trg_drops_updated BEFORE UPDATE ON drops
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- ── 비공개 드롭 대상 ──────────────────────────────────────────────────
CREATE TABLE drop_targets (
    drop_id BIGINT NOT NULL REFERENCES drops(id) ON DELETE CASCADE,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    PRIMARY KEY (drop_id, user_id)
);
COMMENT ON TABLE drop_targets IS '비공개 드롭 지정 대상';

-- ── 드롭 수령 내역 ────────────────────────────────────────────────────
CREATE TABLE drop_claims (
    id         BIGSERIAL   PRIMARY KEY,
    drop_id    BIGINT      NOT NULL REFERENCES drops(id)   ON DELETE CASCADE,
    user_id    BIGINT      NOT NULL REFERENCES users(id)   ON DELETE CASCADE,
    coupon_id  BIGINT      REFERENCES coupons(id) ON DELETE SET NULL,
    claimed_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
COMMENT ON TABLE drop_claims IS '드롭 수령 내역';
CREATE INDEX idx_drop_claims_drop ON drop_claims(drop_id);
CREATE INDEX idx_drop_claims_user ON drop_claims(user_id);

-- ── 이벤트존 ──────────────────────────────────────────────────────────
CREATE TABLE events (
    id            BIGSERIAL     PRIMARY KEY,
    uuid          UUID          NOT NULL UNIQUE DEFAULT gen_random_uuid(),
    title         VARCHAR(150)  NOT NULL,
    sponsor_id    BIGINT        REFERENCES sponsors(id) ON DELETE SET NULL,
    location_name VARCHAR(150),
    center_lat    NUMERIC(10,7),
    center_lng    NUMERIC(10,7),
    total         INT           NOT NULL DEFAULT 0,
    remaining     INT           NOT NULL DEFAULT 0,
    status        VARCHAR(20)   NOT NULL DEFAULT 'SCHEDULED',
    start_at      TIMESTAMPTZ,
    end_at        TIMESTAMPTZ,
    created_at    TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT ck_events_status CHECK (status IN ('LIVE','SCHEDULED','ENDED'))
);
COMMENT ON TABLE events IS '이벤트존(제휴사 주최 이벤트)';
CREATE INDEX idx_events_sponsor ON events(sponsor_id);
CREATE INDEX idx_events_status  ON events(status);
CREATE TRIGGER trg_events_updated BEFORE UPDATE ON events
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- ── 이벤트 참여 ───────────────────────────────────────────────────────
CREATE TABLE event_participations (
    id         BIGSERIAL   PRIMARY KEY,
    event_id   BIGINT      NOT NULL REFERENCES events(id) ON DELETE CASCADE,
    user_id    BIGINT      NOT NULL REFERENCES users(id)  ON DELETE CASCADE,
    claimed_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_event_participation UNIQUE (event_id, user_id)
);
COMMENT ON TABLE event_participations IS '이벤트 참여/수령';
CREATE INDEX idx_event_part_user ON event_participations(user_id);
