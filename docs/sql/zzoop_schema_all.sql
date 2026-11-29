-- ============================================================
-- ZZOOP 전체 스키마 (V1~V4 통합) — pgAdmin4 Query Tool 실행용
-- 대상 DB: zzoop  /  실행 전 CREATE DATABASE zzoop; 필요
-- 생성 테이블 24개. 재실행 시 기존 테이블이 있으면 오류가 나므로
-- 새(빈) zzoop DB에서 1회 실행하세요.
-- ============================================================


-- ####################  V1__init_core.sql  ####################

-- =====================================================================
-- V1: 확장 / 공통 함수 / 회원·인증 / 제휴사
-- =====================================================================

-- gen_random_uuid() 는 PostgreSQL 13+ 코어에 내장되어 있다.
-- 12 이하 호환을 위해 pgcrypto 가 있으면 설치하고, 없으면 무시한다.
DO $$
BEGIN
    CREATE EXTENSION IF NOT EXISTS pgcrypto;
EXCEPTION WHEN OTHERS THEN
    RAISE NOTICE 'pgcrypto 사용 불가 - 내장 gen_random_uuid() 사용 (PostgreSQL 13+ 필요)';
END $$;

-- updated_at 자동 갱신 트리거 함수
CREATE OR REPLACE FUNCTION set_updated_at()
RETURNS TRIGGER AS $$
BEGIN
    NEW.updated_at = now();
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

-- ── 회원 ──────────────────────────────────────────────────────────────
CREATE TABLE users (
    id            BIGSERIAL    PRIMARY KEY,
    uuid          UUID         NOT NULL UNIQUE DEFAULT gen_random_uuid(),
    handle        VARCHAR(50)  NOT NULL UNIQUE,
    name          VARCHAR(50)  NOT NULL,
    email         VARCHAR(255) UNIQUE,
    phone         VARCHAR(20),
    password_hash VARCHAR(255),
    role          VARCHAR(20)  NOT NULL DEFAULT 'USER',
    title         VARCHAR(50),
    level         INT          NOT NULL DEFAULT 1,
    exp           INT          NOT NULL DEFAULT 0,
    exp_max       INT          NOT NULL DEFAULT 100,
    point_balance BIGINT       NOT NULL DEFAULT 0,
    status        VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    last_login_at TIMESTAMPTZ,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    deleted_at    TIMESTAMPTZ,
    CONSTRAINT ck_users_role   CHECK (role   IN ('USER','ADMIN')),
    CONSTRAINT ck_users_status CHECK (status IN ('ACTIVE','BLOCKED','DORMANT'))
);
COMMENT ON TABLE users IS '회원(관리자 role 포함)';
CREATE INDEX idx_users_status     ON users(status);
CREATE INDEX idx_users_created_at ON users(created_at);
CREATE TRIGGER trg_users_updated BEFORE UPDATE ON users
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- ── 소셜 로그인 ───────────────────────────────────────────────────────
CREATE TABLE user_social_accounts (
    id           BIGSERIAL   PRIMARY KEY,
    user_id      BIGINT      NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    provider     VARCHAR(20) NOT NULL,
    provider_uid VARCHAR(255) NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_social_provider CHECK (provider IN ('KAKAO','APPLE','GOOGLE','NAVER')),
    CONSTRAINT uq_social_provider_uid UNIQUE (provider, provider_uid)
);
COMMENT ON TABLE user_social_accounts IS '소셜 로그인 연동 계정';
CREATE INDEX idx_social_user ON user_social_accounts(user_id);

-- ── 디바이스(푸시 토큰) ───────────────────────────────────────────────
CREATE TABLE user_devices (
    id           BIGSERIAL    PRIMARY KEY,
    user_id      BIGINT       NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    platform     VARCHAR(10)  NOT NULL,
    push_token   VARCHAR(512) NOT NULL UNIQUE,
    last_seen_at TIMESTAMPTZ,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_device_platform CHECK (platform IN ('IOS','ANDROID'))
);
COMMENT ON TABLE user_devices IS '푸시 발송용 디바이스 토큰';
CREATE INDEX idx_devices_user ON user_devices(user_id);

-- ── 리프레시 토큰 ─────────────────────────────────────────────────────
CREATE TABLE refresh_tokens (
    id         BIGSERIAL    PRIMARY KEY,
    user_id    BIGINT       NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token_hash VARCHAR(255) NOT NULL UNIQUE,
    expires_at TIMESTAMPTZ  NOT NULL,
    revoked    BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);
COMMENT ON TABLE refresh_tokens IS 'JWT 리프레시 토큰';
CREATE INDEX idx_refresh_user ON refresh_tokens(user_id);

-- ── 제휴사/브랜드 ─────────────────────────────────────────────────────
CREATE TABLE sponsors (
    id            BIGSERIAL    PRIMARY KEY,
    uuid          UUID         NOT NULL UNIQUE DEFAULT gen_random_uuid(),
    name          VARCHAR(100) NOT NULL,
    brand         VARCHAR(100),
    contact_name  VARCHAR(50),
    contact_email VARCHAR(255),
    contact_phone VARCHAR(20),
    status        VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_sponsors_status CHECK (status IN ('ACTIVE','INACTIVE'))
);
COMMENT ON TABLE sponsors IS '제휴사/브랜드';
CREATE TRIGGER trg_sponsors_updated BEFORE UPDATE ON sponsors
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- ####################  V2__rewards_commerce.sql  ####################

-- =====================================================================
-- V2: 보상 / 커머스 (쿠폰, 기프티콘, 포인트, 광고)
--     플레이존(V3)이 coupons 를 참조하므로 먼저 생성한다.
-- =====================================================================

-- ── 쿠폰 캠페인(리워드) ───────────────────────────────────────────────
CREATE TABLE coupons (
    id          BIGSERIAL    PRIMARY KEY,
    uuid        UUID         NOT NULL UNIQUE DEFAULT gen_random_uuid(),
    name        VARCHAR(150) NOT NULL,
    source_type VARCHAR(20)  NOT NULL,
    sponsor_id  BIGINT       REFERENCES sponsors(id) ON DELETE SET NULL,
    total_qty   INT          NOT NULL DEFAULT 0,
    used_qty    INT          NOT NULL DEFAULT 0,
    expiry_date DATE,
    status      VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_coupons_source CHECK (source_type IN ('GAME','DROP','EVENT')),
    CONSTRAINT ck_coupons_status CHECK (status IN ('ACTIVE','EXPIRING','INACTIVE')),
    CONSTRAINT ck_coupons_qty    CHECK (used_qty >= 0 AND total_qty >= 0)
);
COMMENT ON TABLE coupons IS '쿠폰 캠페인(리워드) 마스터';
CREATE INDEX idx_coupons_sponsor ON coupons(sponsor_id);
CREATE INDEX idx_coupons_status  ON coupons(status);
CREATE TRIGGER trg_coupons_updated BEFORE UPDATE ON coupons
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- ── 쿠폰 발급/사용 내역 ───────────────────────────────────────────────
CREATE TABLE coupon_issues (
    id           BIGSERIAL   PRIMARY KEY,
    uuid         UUID        NOT NULL UNIQUE DEFAULT gen_random_uuid(),
    coupon_id    BIGINT      NOT NULL REFERENCES coupons(id) ON DELETE CASCADE,
    user_id      BIGINT      NOT NULL REFERENCES users(id)   ON DELETE CASCADE,
    status       VARCHAR(20) NOT NULL DEFAULT 'ISSUED',
    issued_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    used_at      TIMESTAMPTZ,
    cancelled_at TIMESTAMPTZ,
    CONSTRAINT ck_coupon_issue_status CHECK (status IN ('ISSUED','USED','CANCELLED','EXPIRED'))
);
COMMENT ON TABLE coupon_issues IS '쿠폰 발급·사용·취소 내역';
CREATE INDEX idx_coupon_issues_coupon ON coupon_issues(coupon_id);
CREATE INDEX idx_coupon_issues_user   ON coupon_issues(user_id);
CREATE INDEX idx_coupon_issues_issued ON coupon_issues(issued_at);

-- ── 기프티콘 ──────────────────────────────────────────────────────────
CREATE TABLE gifticons (
    id                BIGSERIAL    PRIMARY KEY,
    uuid              UUID         NOT NULL UNIQUE DEFAULT gen_random_uuid(),
    name              VARCHAR(150) NOT NULL,
    brand             VARCHAR(100),
    sponsor_id        BIGINT       REFERENCES sponsors(id) ON DELETE SET NULL,
    amount            INT          NOT NULL DEFAULT 0,
    recipient_user_id BIGINT       REFERENCES users(id) ON DELETE SET NULL,
    status            VARCHAR(20)  NOT NULL DEFAULT 'AVAILABLE',
    barcode           VARCHAR(100),
    issued_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    expiry_date       DATE,
    used_at           TIMESTAMPTZ,
    refunded_at       TIMESTAMPTZ,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_gifticon_status CHECK (status IN ('AVAILABLE','USED','EXPIRED','REFUNDED'))
);
COMMENT ON TABLE gifticons IS '기프티콘 발급/사용/환불';
CREATE INDEX idx_gifticons_recipient ON gifticons(recipient_user_id);
CREATE INDEX idx_gifticons_status    ON gifticons(status);
CREATE INDEX idx_gifticons_issued    ON gifticons(issued_at);

-- ── 포인트 원장 ───────────────────────────────────────────────────────
CREATE TABLE points_ledger (
    id            BIGSERIAL   PRIMARY KEY,
    user_id       BIGINT      NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    direction     VARCHAR(10) NOT NULL,
    amount        BIGINT      NOT NULL,
    balance_after BIGINT      NOT NULL,
    reason        VARCHAR(100),
    ref_type      VARCHAR(30),
    ref_id        BIGINT,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_points_direction CHECK (direction IN ('EARN','SPEND')),
    CONSTRAINT ck_points_amount    CHECK (amount > 0)
);
COMMENT ON TABLE points_ledger IS '포인트 지급/차감 원장';
CREATE INDEX idx_points_user    ON points_ledger(user_id);
CREATE INDEX idx_points_created ON points_ledger(created_at);

-- ── 광고 ──────────────────────────────────────────────────────────────
CREATE TABLE ads (
    id          BIGSERIAL    PRIMARY KEY,
    uuid        UUID         NOT NULL UNIQUE DEFAULT gen_random_uuid(),
    sponsor_id  BIGINT       REFERENCES sponsors(id) ON DELETE SET NULL,
    title       VARCHAR(150) NOT NULL,
    ad_type     VARCHAR(30),
    impressions BIGINT       NOT NULL DEFAULT 0,
    clicks      BIGINT       NOT NULL DEFAULT 0,
    revenue     BIGINT       NOT NULL DEFAULT 0,
    status      VARCHAR(20)  NOT NULL DEFAULT 'SCHEDULED',
    start_at    TIMESTAMPTZ,
    end_at      TIMESTAMPTZ,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_ads_status CHECK (status IN ('ACTIVE','SCHEDULED','ENDED'))
);
COMMENT ON TABLE ads IS '광고 집행 및 매출';
CREATE INDEX idx_ads_sponsor ON ads(sponsor_id);
CREATE INDEX idx_ads_status  ON ads(status);

-- ####################  V3__play_zones.sql  ####################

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

-- ####################  V4__ops_metrics.sql  ####################

-- =====================================================================
-- V4: 운영/CS (문의·공지·신고·오류) + 통계 집계
-- =====================================================================

-- ── 1:1 문의 ──────────────────────────────────────────────────────────
CREATE TABLE inquiries (
    id                   BIGSERIAL    PRIMARY KEY,
    uuid                 UUID         NOT NULL UNIQUE DEFAULT gen_random_uuid(),
    user_id              BIGINT       REFERENCES users(id) ON DELETE SET NULL,
    category             VARCHAR(30)  NOT NULL DEFAULT 'ETC',
    subject              VARCHAR(200) NOT NULL,
    content              TEXT,
    status               VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    answer               TEXT,
    answered_by_admin_id BIGINT       REFERENCES users(id) ON DELETE SET NULL,
    answered_at          TIMESTAMPTZ,
    created_at           TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at           TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_inquiry_category CHECK (category IN ('PAYMENT','GAME','ACCOUNT','ETC')),
    CONSTRAINT ck_inquiry_status   CHECK (status   IN ('PENDING','IN_PROGRESS','DONE'))
);
COMMENT ON TABLE inquiries IS '1:1 문의';
CREATE INDEX idx_inquiries_status  ON inquiries(status);
CREATE INDEX idx_inquiries_created ON inquiries(created_at);
CREATE TRIGGER trg_inquiries_updated BEFORE UPDATE ON inquiries
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- ── 공지사항 ──────────────────────────────────────────────────────────
CREATE TABLE notices (
    id              BIGSERIAL    PRIMARY KEY,
    uuid            UUID         NOT NULL UNIQUE DEFAULT gen_random_uuid(),
    title           VARCHAR(200) NOT NULL,
    content         TEXT,
    category        VARCHAR(30)  NOT NULL DEFAULT 'GENERAL',
    pinned          BOOLEAN      NOT NULL DEFAULT FALSE,
    view_count      BIGINT       NOT NULL DEFAULT 0,
    status          VARCHAR(20)  NOT NULL DEFAULT 'DRAFT',
    author_admin_id BIGINT       REFERENCES users(id) ON DELETE SET NULL,
    published_at    TIMESTAMPTZ,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_notice_category CHECK (category IN ('UPDATE','MAINTENANCE','EVENT','GENERAL')),
    CONSTRAINT ck_notice_status   CHECK (status   IN ('PUBLISHED','DRAFT','ENDED'))
);
COMMENT ON TABLE notices IS '공지사항';
CREATE INDEX idx_notices_status ON notices(status);
CREATE INDEX idx_notices_pinned ON notices(pinned);
CREATE TRIGGER trg_notices_updated BEFORE UPDATE ON notices
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- ── 신고 ──────────────────────────────────────────────────────────────
CREATE TABLE complaints (
    id                  BIGSERIAL   PRIMARY KEY,
    uuid                UUID        NOT NULL UNIQUE DEFAULT gen_random_uuid(),
    reporter_user_id    BIGINT      REFERENCES users(id) ON DELETE SET NULL,
    target_type         VARCHAR(20) NOT NULL DEFAULT 'USER',
    target_user_id      BIGINT      REFERENCES users(id) ON DELETE SET NULL,
    target_ref_id       BIGINT,
    type                VARCHAR(30) NOT NULL DEFAULT 'ETC',
    reason              TEXT,
    status              VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    handled_by_admin_id BIGINT      REFERENCES users(id) ON DELETE SET NULL,
    resolved_at         TIMESTAMPTZ,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_complaint_target CHECK (target_type IN ('USER','GAME','DROP','EVENT')),
    CONSTRAINT ck_complaint_type   CHECK (type        IN ('ABUSE','FRAUD','INAPPROPRIATE','ETC')),
    CONSTRAINT ck_complaint_status CHECK (status      IN ('PENDING','IN_PROGRESS','DONE','REJECTED'))
);
COMMENT ON TABLE complaints IS '회원 신고';
CREATE INDEX idx_complaints_status  ON complaints(status);
CREATE INDEX idx_complaints_created ON complaints(created_at);
CREATE TRIGGER trg_complaints_updated BEFORE UPDATE ON complaints
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- ── 오류 로그 ─────────────────────────────────────────────────────────
CREATE TABLE error_logs (
    id          BIGSERIAL    PRIMARY KEY,
    code        VARCHAR(30),
    title       VARCHAR(200) NOT NULL,
    message     TEXT,
    severity    VARCHAR(20)  NOT NULL DEFAULT 'INFO',
    area        VARCHAR(30),
    status      VARCHAR(20)  NOT NULL DEFAULT 'OPEN',
    occurred_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    resolved_at TIMESTAMPTZ,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_error_severity CHECK (severity IN ('CRITICAL','WARNING','INFO')),
    CONSTRAINT ck_error_status   CHECK (status   IN ('OPEN','INVESTIGATING','RESOLVED')),
    CONSTRAINT ck_error_area     CHECK (area IS NULL OR area IN ('MAP','PAYMENT','GAME','SERVER','APP'))
);
COMMENT ON TABLE error_logs IS '오류 신고/로그';
CREATE INDEX idx_errors_status   ON error_logs(status);
CREATE INDEX idx_errors_severity ON error_logs(severity);
CREATE INDEX idx_errors_occurred ON error_logs(occurred_at);

-- ── 일별 지표 집계 ────────────────────────────────────────────────────
CREATE TABLE metric_daily (
    id          BIGSERIAL   PRIMARY KEY,
    metric_date DATE        NOT NULL,
    metric_key  VARCHAR(40) NOT NULL,
    value       BIGINT      NOT NULL DEFAULT 0,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_metric_daily UNIQUE (metric_date, metric_key)
);
COMMENT ON TABLE metric_daily IS '보고서용 일별 지표 집계 (월별/연별은 date_trunc 집계)';
COMMENT ON COLUMN metric_daily.metric_key IS 'dau, signup, coupon_sales, gifticon_issued, ad_revenue, points, map_api, inquiry, report, error 등';
CREATE INDEX idx_metric_daily_key_date ON metric_daily(metric_key, metric_date);
CREATE TRIGGER trg_metric_daily_updated BEFORE UPDATE ON metric_daily
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();
