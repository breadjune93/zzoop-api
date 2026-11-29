-- ============================================================
-- ZZOOP 전체 스키마 — MySQL 8.0 버전 (PostgreSQL → MySQL 재구성)
-- 대상 DB: zzoop / 생성 테이블 24개
-- 엔진: InnoDB, 문자셋: utf8mb4 (이모지 저장 지원)
--
-- 변환 규칙:
--   BIGSERIAL PK      → BIGINT AUTO_INCREMENT PRIMARY KEY
--   UUID              → CHAR(36) DEFAULT (UUID())        (MySQL 8.0.13+)
--   TIMESTAMPTZ       → DATETIME
--   now()             → CURRENT_TIMESTAMP
--   BOOLEAN           → TINYINT(1)  (0/1)
--   NUMERIC(10,7)     → DECIMAL(10,7)
--   updated_at 트리거 → ON UPDATE CURRENT_TIMESTAMP
--   CHECK 제약        → 유지 (MySQL 8.0.16+ 에서 강제)
--   COMMENT ON        → 테이블/컬럼 인라인 COMMENT
--
-- 실행: 비어 있는 zzoop DB에서 1회 실행
--   CREATE DATABASE zzoop CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
--   USE zzoop;
-- ============================================================

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

-- =====================================================================
-- 1. 회원 / 인증 / 제휴사
-- =====================================================================

-- ── 회원 ──────────────────────────────────────────────────────────────
CREATE TABLE users (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    uuid          CHAR(36)     NOT NULL DEFAULT (UUID()),
    handle        VARCHAR(50)  NOT NULL,
    name          VARCHAR(50)  NOT NULL,
    email          VARCHAR(255) NULL,
    phone          VARCHAR(20)  NULL,
    phone_verified TINYINT(1)   NOT NULL DEFAULT 0,
    password_hash  VARCHAR(255) NULL,
    -- 소셜 로그인 (V5 에서 user_social_accounts 를 여기로 합쳤다)
    social_provider  VARCHAR(20)  NULL COMMENT 'GOOGLE / FACEBOOK / KAKAO / APPLE / NAVER',
    social_uid       VARCHAR(255) NULL COMMENT '제공자 고유 식별자(Google sub, Facebook id)',
    social_email     VARCHAR(255) NULL COMMENT '연동 시점 소셜 이메일(참고용)',
    social_linked_at DATETIME     NULL,
    role          VARCHAR(20)  NOT NULL DEFAULT 'USER',
    title         VARCHAR(50)  NULL,
    level         INT          NOT NULL DEFAULT 1,
    exp           INT          NOT NULL DEFAULT 0,
    exp_max       INT          NOT NULL DEFAULT 100,
    point_balance BIGINT       NOT NULL DEFAULT 0,
    status        VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    last_login_at DATETIME     NULL,
    created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    deleted_at    DATETIME     NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_users_uuid   (uuid),
    UNIQUE KEY uq_users_handle (handle),
    UNIQUE KEY uq_users_email  (email),
    -- 같은 소셜 계정으로 두 개의 zzoop 계정이 생기는 것을 막는다.
    -- MySQL 은 UNIQUE 에서 NULL 중복을 허용하므로 이메일 전용 계정끼리는 충돌하지 않는다.
    UNIQUE KEY uq_users_social (social_provider, social_uid),
    KEY idx_users_status     (status),
    KEY idx_users_created_at (created_at),
    CONSTRAINT ck_users_role   CHECK (role   IN ('USER','PARTNER','ADMIN')),
    CONSTRAINT ck_users_status CHECK (status IN ('ACTIVE','BLOCKED','DORMANT'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='회원(관리자 role 포함)';

-- ── 소셜 로그인 ───────────────────────────────────────────────────────
-- ⚠️ user_social_accounts 테이블은 폐지되었다 (마이그레이션 V5).
--
-- 이메일 로그인과 소셜 로그인을 한 테이블에서 다루도록 users 안으로 합쳤다.
-- 가입 로직이 "휴대폰 번호 1개 = 계정 1개"를 강제하고 있어 한 계정에 소셜을
-- 여러 개 붙이는 경우가 실제로 생기지 않았고, 조인만 늘고 컬럼 불일치로
-- 깨지기 쉬웠기 때문이다.
--
--   이메일 로그인 → users.password_hash 사용, social_* 은 NULL
--   소셜 로그인   → users.social_provider + users.social_uid 사용
--
-- 기존 데이터는 V5 가 users 로 옮긴 뒤 원본을 user_social_accounts_bak 으로
-- 이름만 바꿔 남겨 둔다. 확인이 끝나면 직접 DROP 하면 된다.

-- ── 디바이스(푸시 토큰) ───────────────────────────────────────────────
CREATE TABLE user_devices (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    user_id      BIGINT       NOT NULL,
    platform     VARCHAR(10)  NOT NULL,
    push_token   VARCHAR(512) NOT NULL,
    last_seen_at DATETIME     NULL,
    created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uq_devices_token (push_token),
    KEY idx_devices_user (user_id),
    CONSTRAINT fk_devices_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT ck_device_platform CHECK (platform IN ('IOS','ANDROID'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='푸시 발송용 디바이스 토큰';

-- ── 리프레시 토큰 ─────────────────────────────────────────────────────
CREATE TABLE refresh_tokens (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    user_id    BIGINT       NOT NULL,
    token_hash VARCHAR(255) NOT NULL,
    expires_at DATETIME     NOT NULL,
    revoked    TINYINT(1)   NOT NULL DEFAULT 0,
    created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uq_refresh_token (token_hash),
    KEY idx_refresh_user (user_id),
    CONSTRAINT fk_refresh_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='JWT 리프레시 토큰';

-- ── 제휴사/브랜드 ─────────────────────────────────────────────────────
CREATE TABLE sponsors (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    uuid          CHAR(36)     NOT NULL DEFAULT (UUID()),
    name          VARCHAR(100) NOT NULL,
    brand         VARCHAR(100) NULL,
    contact_name  VARCHAR(50)  NULL,
    contact_email VARCHAR(255) NULL,
    contact_phone VARCHAR(20)  NULL,
    status        VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uq_sponsors_uuid (uuid),
    CONSTRAINT ck_sponsors_status CHECK (status IN ('ACTIVE','INACTIVE'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='제휴사/브랜드';

-- =====================================================================
-- 2. 보상 / 커머스 (쿠폰, 기프티콘, 포인트, 광고)
--    플레이존이 coupons 를 참조하므로 먼저 생성한다.
-- =====================================================================

-- ── 쿠폰 캠페인(리워드) ───────────────────────────────────────────────
CREATE TABLE coupons (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    uuid        CHAR(36)     NOT NULL DEFAULT (UUID()),
    name        VARCHAR(150) NOT NULL,
    source_type VARCHAR(20)  NOT NULL,
    sponsor_id  BIGINT       NULL,
    total_qty   INT          NOT NULL DEFAULT 0,
    used_qty    INT          NOT NULL DEFAULT 0,
    expiry_date DATE         NULL,
    status      VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uq_coupons_uuid (uuid),
    KEY idx_coupons_sponsor (sponsor_id),
    KEY idx_coupons_status  (status),
    CONSTRAINT fk_coupons_sponsor FOREIGN KEY (sponsor_id) REFERENCES sponsors(id) ON DELETE SET NULL,
    CONSTRAINT ck_coupons_source CHECK (source_type IN ('GAME','DROP','EVENT')),
    CONSTRAINT ck_coupons_status CHECK (status IN ('ACTIVE','EXPIRING','INACTIVE')),
    CONSTRAINT ck_coupons_qty    CHECK (used_qty >= 0 AND total_qty >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='쿠폰 캠페인(리워드) 마스터';

-- ── 쿠폰 발급/사용 내역 ───────────────────────────────────────────────
CREATE TABLE coupon_issues (
    id           BIGINT      NOT NULL AUTO_INCREMENT,
    uuid         CHAR(36)    NOT NULL DEFAULT (UUID()),
    coupon_id    BIGINT      NOT NULL,
    user_id      BIGINT      NOT NULL,
    status       VARCHAR(20) NOT NULL DEFAULT 'ISSUED',
    issued_at    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    used_at      DATETIME    NULL,
    cancelled_at DATETIME    NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_coupon_issues_uuid (uuid),
    KEY idx_coupon_issues_coupon (coupon_id),
    KEY idx_coupon_issues_user   (user_id),
    KEY idx_coupon_issues_issued (issued_at),
    CONSTRAINT fk_coupon_issues_coupon FOREIGN KEY (coupon_id) REFERENCES coupons(id) ON DELETE CASCADE,
    CONSTRAINT fk_coupon_issues_user   FOREIGN KEY (user_id)   REFERENCES users(id)   ON DELETE CASCADE,
    CONSTRAINT ck_coupon_issue_status CHECK (status IN ('ISSUED','USED','CANCELLED','EXPIRED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='쿠폰 발급·사용·취소 내역';

-- ── 기프티콘 ──────────────────────────────────────────────────────────
CREATE TABLE gifticons (
    id                BIGINT       NOT NULL AUTO_INCREMENT,
    uuid              CHAR(36)     NOT NULL DEFAULT (UUID()),
    name              VARCHAR(150) NOT NULL,
    brand             VARCHAR(100) NULL,
    sponsor_id        BIGINT       NULL,
    amount            INT          NOT NULL DEFAULT 0,
    recipient_user_id BIGINT       NULL,
    status            VARCHAR(20)  NOT NULL DEFAULT 'AVAILABLE',
    barcode           VARCHAR(100) NULL,
    issued_at         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expiry_date       DATE         NULL,
    used_at           DATETIME     NULL,
    refunded_at       DATETIME     NULL,
    created_at        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uq_gifticons_uuid (uuid),
    KEY idx_gifticons_recipient (recipient_user_id),
    KEY idx_gifticons_status    (status),
    KEY idx_gifticons_issued    (issued_at),
    KEY idx_gifticons_sponsor   (sponsor_id),
    CONSTRAINT fk_gifticons_sponsor   FOREIGN KEY (sponsor_id)        REFERENCES sponsors(id) ON DELETE SET NULL,
    CONSTRAINT fk_gifticons_recipient FOREIGN KEY (recipient_user_id) REFERENCES users(id)    ON DELETE SET NULL,
    CONSTRAINT ck_gifticon_status CHECK (status IN ('AVAILABLE','USED','EXPIRED','REFUNDED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='기프티콘 발급/사용/환불';

-- ── 포인트 원장 ───────────────────────────────────────────────────────
CREATE TABLE points_ledger (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    user_id       BIGINT       NOT NULL,
    direction     VARCHAR(10)  NOT NULL,
    amount        BIGINT       NOT NULL,
    balance_after BIGINT       NOT NULL,
    reason        VARCHAR(100) NULL,
    ref_type      VARCHAR(30)  NULL,
    ref_id        BIGINT       NULL,
    created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_points_user    (user_id),
    KEY idx_points_created (created_at),
    CONSTRAINT fk_points_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT ck_points_direction CHECK (direction IN ('EARN','SPEND')),
    CONSTRAINT ck_points_amount    CHECK (amount > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='포인트 지급/차감 원장';

-- ── 광고 ──────────────────────────────────────────────────────────────
CREATE TABLE ads (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    uuid        CHAR(36)     NOT NULL DEFAULT (UUID()),
    sponsor_id  BIGINT       NULL,
    title       VARCHAR(150) NOT NULL,
    ad_type     VARCHAR(30)  NULL,
    impressions BIGINT       NOT NULL DEFAULT 0,
    clicks      BIGINT       NOT NULL DEFAULT 0,
    revenue     BIGINT       NOT NULL DEFAULT 0,
    status      VARCHAR(20)  NOT NULL DEFAULT 'SCHEDULED',
    start_at    DATETIME     NULL,
    end_at      DATETIME     NULL,
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uq_ads_uuid (uuid),
    KEY idx_ads_sponsor (sponsor_id),
    KEY idx_ads_status  (status),
    CONSTRAINT fk_ads_sponsor FOREIGN KEY (sponsor_id) REFERENCES sponsors(id) ON DELETE SET NULL,
    CONSTRAINT ck_ads_status CHECK (status IN ('ACTIVE','SCHEDULED','ENDED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='광고 집행 및 매출';

-- =====================================================================
-- 3. 플레이 존 (게임존 / 드롭존 / 이벤트존)
-- =====================================================================

-- ── 게임존 ────────────────────────────────────────────────────────────
CREATE TABLE games (
    id                BIGINT        NOT NULL AUTO_INCREMENT,
    uuid              CHAR(36)      NOT NULL DEFAULT (UUID()),
    name              VARCHAR(150)  NOT NULL,
    host_user_id      BIGINT        NULL,
    room_type         VARCHAR(20)   NOT NULL DEFAULT 'PUBLIC',
    game_type         VARCHAR(50)   NULL,
    mode              VARCHAR(20)   NOT NULL DEFAULT 'SOLO',
    status            VARCHAR(20)   NOT NULL DEFAULT 'SCHEDULED',
    location_name     VARCHAR(150)  NULL,
    center_lat        DECIMAL(10,7) NULL,
    center_lng        DECIMAL(10,7) NULL,
    participant_count INT           NOT NULL DEFAULT 0,
    treasure_total    INT           NOT NULL DEFAULT 0,
    treasure_claimed  INT           NOT NULL DEFAULT 0,
    start_at          DATETIME      NULL,
    end_at            DATETIME      NULL,
    created_at        DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at        DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uq_games_uuid (uuid),
    KEY idx_games_host    (host_user_id),
    KEY idx_games_status  (status),
    KEY idx_games_created (created_at),
    CONSTRAINT fk_games_host FOREIGN KEY (host_user_id) REFERENCES users(id) ON DELETE SET NULL,
    CONSTRAINT ck_games_room   CHECK (room_type IN ('PUBLIC','PRIVATE')),
    CONSTRAINT ck_games_mode   CHECK (mode      IN ('SOLO','TEAM')),
    CONSTRAINT ck_games_status CHECK (status    IN ('LIVE','SCHEDULED','ENDED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='게임존(보물찾기 게임)';

-- ── 공동 주최자 (N:M) ─────────────────────────────────────────────────
CREATE TABLE game_hosts (
    game_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    PRIMARY KEY (game_id, user_id),
    KEY idx_game_hosts_user (user_id),
    CONSTRAINT fk_game_hosts_game FOREIGN KEY (game_id) REFERENCES games(id) ON DELETE CASCADE,
    CONSTRAINT fk_game_hosts_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='게임 공동 주최자 (N:M)';

-- ── 참여자 ────────────────────────────────────────────────────────────
CREATE TABLE game_participants (
    id            BIGINT      NOT NULL AUTO_INCREMENT,
    game_id       BIGINT      NOT NULL,
    user_id       BIGINT      NOT NULL,
    team          VARCHAR(50) NULL,
    points_earned INT         NOT NULL DEFAULT 0,
    joined_at     DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uq_game_participant (game_id, user_id),
    KEY idx_participants_user (user_id),
    CONSTRAINT fk_participants_game FOREIGN KEY (game_id) REFERENCES games(id) ON DELETE CASCADE,
    CONSTRAINT fk_participants_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='게임 참여자';

-- ── 보물 ──────────────────────────────────────────────────────────────
CREATE TABLE treasures (
    id                 BIGINT        NOT NULL AUTO_INCREMENT,
    uuid               CHAR(36)      NOT NULL DEFAULT (UUID()),
    game_id            BIGINT        NOT NULL,
    name               VARCHAR(100)  NOT NULL,
    emoji              VARCHAR(10)   NULL,
    lat                DECIMAL(10,7) NULL,
    lng                DECIMAL(10,7) NULL,
    value              INT           NOT NULL DEFAULT 0,
    treasure_type      VARCHAR(20)   NOT NULL DEFAULT 'PHYSICAL',
    auth_type          VARCHAR(20)   NOT NULL DEFAULT 'QR',
    hint               TEXT          NULL,
    status             VARCHAR(20)   NOT NULL DEFAULT 'UNCLAIMED',
    coupon_id          BIGINT        NULL,
    claimed_by_user_id BIGINT        NULL,
    claimed_at         DATETIME      NULL,
    created_at         DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uq_treasures_uuid (uuid),
    KEY idx_treasures_game    (game_id),
    KEY idx_treasures_status  (status),
    KEY idx_treasures_coupon  (coupon_id),
    KEY idx_treasures_claimer (claimed_by_user_id),
    CONSTRAINT fk_treasures_game    FOREIGN KEY (game_id)            REFERENCES games(id)   ON DELETE CASCADE,
    CONSTRAINT fk_treasures_coupon  FOREIGN KEY (coupon_id)          REFERENCES coupons(id) ON DELETE SET NULL,
    CONSTRAINT fk_treasures_claimer FOREIGN KEY (claimed_by_user_id) REFERENCES users(id)   ON DELETE SET NULL,
    CONSTRAINT ck_treasure_type   CHECK (treasure_type IN ('PHYSICAL','GIFTICON','POINT')),
    CONSTRAINT ck_treasure_auth   CHECK (auth_type     IN ('QR','NUMBER')),
    CONSTRAINT ck_treasure_status CHECK (status        IN ('UNCLAIMED','CLAIMED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='게임 내 숨겨진 보물(좌표·힌트·인증방식)';

-- ── 드롭존 ────────────────────────────────────────────────────────────
CREATE TABLE drops (
    id            BIGINT        NOT NULL AUTO_INCREMENT,
    uuid          CHAR(36)      NOT NULL DEFAULT (UUID()),
    name          VARCHAR(150)  NOT NULL,
    host_user_id  BIGINT        NULL,
    type          VARCHAR(20)   NOT NULL DEFAULT 'PUBLIC',
    location_name VARCHAR(150)  NULL,
    center_lat    DECIMAL(10,7) NULL,
    center_lng    DECIMAL(10,7) NULL,
    target_count  INT           NOT NULL DEFAULT 0,
    total         INT           NOT NULL DEFAULT 0,
    claimed       INT           NOT NULL DEFAULT 0,
    status        VARCHAR(20)   NOT NULL DEFAULT 'SCHEDULED',
    start_at      DATETIME      NULL,
    end_at        DATETIME      NULL,
    created_at    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uq_drops_uuid (uuid),
    KEY idx_drops_host   (host_user_id),
    KEY idx_drops_status (status),
    CONSTRAINT fk_drops_host FOREIGN KEY (host_user_id) REFERENCES users(id) ON DELETE SET NULL,
    CONSTRAINT ck_drops_type   CHECK (type   IN ('PUBLIC','PRIVATE')),
    CONSTRAINT ck_drops_status CHECK (status IN ('LIVE','SCHEDULED','ENDED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='드롭존(선물 드롭)';

-- ── 비공개 드롭 대상 ──────────────────────────────────────────────────
CREATE TABLE drop_targets (
    drop_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    PRIMARY KEY (drop_id, user_id),
    KEY idx_drop_targets_user (user_id),
    CONSTRAINT fk_drop_targets_drop FOREIGN KEY (drop_id) REFERENCES drops(id) ON DELETE CASCADE,
    CONSTRAINT fk_drop_targets_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='비공개 드롭 지정 대상';

-- ── 드롭 수령 내역 ────────────────────────────────────────────────────
CREATE TABLE drop_claims (
    id         BIGINT   NOT NULL AUTO_INCREMENT,
    drop_id    BIGINT   NOT NULL,
    user_id    BIGINT   NOT NULL,
    coupon_id  BIGINT   NULL,
    claimed_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_drop_claims_drop   (drop_id),
    KEY idx_drop_claims_user   (user_id),
    KEY idx_drop_claims_coupon (coupon_id),
    CONSTRAINT fk_drop_claims_drop   FOREIGN KEY (drop_id)   REFERENCES drops(id)   ON DELETE CASCADE,
    CONSTRAINT fk_drop_claims_user   FOREIGN KEY (user_id)   REFERENCES users(id)   ON DELETE CASCADE,
    CONSTRAINT fk_drop_claims_coupon FOREIGN KEY (coupon_id) REFERENCES coupons(id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='드롭 수령 내역';

-- ── 이벤트존 ──────────────────────────────────────────────────────────
CREATE TABLE events (
    id            BIGINT        NOT NULL AUTO_INCREMENT,
    uuid          CHAR(36)      NOT NULL DEFAULT (UUID()),
    title         VARCHAR(150)  NOT NULL,
    sponsor_id    BIGINT        NULL,
    location_name VARCHAR(150)  NULL,
    center_lat    DECIMAL(10,7) NULL,
    center_lng    DECIMAL(10,7) NULL,
    total         INT           NOT NULL DEFAULT 0,
    remaining     INT           NOT NULL DEFAULT 0,
    status        VARCHAR(20)   NOT NULL DEFAULT 'SCHEDULED',
    start_at      DATETIME      NULL,
    end_at        DATETIME      NULL,
    created_at    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uq_events_uuid (uuid),
    KEY idx_events_sponsor (sponsor_id),
    KEY idx_events_status  (status),
    CONSTRAINT fk_events_sponsor FOREIGN KEY (sponsor_id) REFERENCES sponsors(id) ON DELETE SET NULL,
    CONSTRAINT ck_events_status CHECK (status IN ('LIVE','SCHEDULED','ENDED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='이벤트존(제휴사 주최 이벤트)';

-- ── 이벤트 참여 ───────────────────────────────────────────────────────
CREATE TABLE event_participations (
    id         BIGINT   NOT NULL AUTO_INCREMENT,
    event_id   BIGINT   NOT NULL,
    user_id    BIGINT   NOT NULL,
    claimed_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uq_event_participation (event_id, user_id),
    KEY idx_event_part_user (user_id),
    CONSTRAINT fk_event_part_event FOREIGN KEY (event_id) REFERENCES events(id) ON DELETE CASCADE,
    CONSTRAINT fk_event_part_user  FOREIGN KEY (user_id)  REFERENCES users(id)  ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='이벤트 참여/수령';

-- =====================================================================
-- 4. 운영 / CS (문의·공지·신고·오류) + 통계 집계
-- =====================================================================

-- ── 1:1 문의 ──────────────────────────────────────────────────────────
CREATE TABLE inquiries (
    id                   BIGINT       NOT NULL AUTO_INCREMENT,
    uuid                 CHAR(36)     NOT NULL DEFAULT (UUID()),
    user_id              BIGINT       NULL,
    category             VARCHAR(30)  NOT NULL DEFAULT 'ETC',
    subject              VARCHAR(200) NOT NULL,
    content              TEXT         NULL,
    status               VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    answer               TEXT         NULL,
    answered_by_admin_id BIGINT       NULL,
    answered_at          DATETIME     NULL,
    created_at           DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at           DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uq_inquiries_uuid (uuid),
    KEY idx_inquiries_status  (status),
    KEY idx_inquiries_created (created_at),
    KEY idx_inquiries_user    (user_id),
    KEY idx_inquiries_admin   (answered_by_admin_id),
    CONSTRAINT fk_inquiries_user  FOREIGN KEY (user_id)              REFERENCES users(id) ON DELETE SET NULL,
    CONSTRAINT fk_inquiries_admin FOREIGN KEY (answered_by_admin_id) REFERENCES users(id) ON DELETE SET NULL,
    CONSTRAINT ck_inquiry_category CHECK (category IN ('PAYMENT','GAME','ACCOUNT','ETC')),
    CONSTRAINT ck_inquiry_status   CHECK (status   IN ('PENDING','IN_PROGRESS','DONE'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='1:1 문의';

-- ── 공지사항 ──────────────────────────────────────────────────────────
CREATE TABLE notices (
    id              BIGINT       NOT NULL AUTO_INCREMENT,
    uuid            CHAR(36)     NOT NULL DEFAULT (UUID()),
    title           VARCHAR(200) NOT NULL,
    content         TEXT         NULL,
    category        VARCHAR(30)  NOT NULL DEFAULT 'GENERAL',
    pinned          TINYINT(1)   NOT NULL DEFAULT 0,
    view_count      BIGINT       NOT NULL DEFAULT 0,
    status          VARCHAR(20)  NOT NULL DEFAULT 'DRAFT',
    author_admin_id BIGINT       NULL,
    published_at    DATETIME     NULL,
    created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uq_notices_uuid (uuid),
    KEY idx_notices_status (status),
    KEY idx_notices_pinned (pinned),
    KEY idx_notices_author (author_admin_id),
    CONSTRAINT fk_notices_author FOREIGN KEY (author_admin_id) REFERENCES users(id) ON DELETE SET NULL,
    CONSTRAINT ck_notice_category CHECK (category IN ('UPDATE','MAINTENANCE','EVENT','GENERAL')),
    CONSTRAINT ck_notice_status   CHECK (status   IN ('PUBLISHED','DRAFT','ENDED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='공지사항';

-- ── 신고 ──────────────────────────────────────────────────────────────
CREATE TABLE complaints (
    id                  BIGINT      NOT NULL AUTO_INCREMENT,
    uuid                CHAR(36)    NOT NULL DEFAULT (UUID()),
    reporter_user_id    BIGINT      NULL,
    target_type         VARCHAR(20) NOT NULL DEFAULT 'USER',
    target_user_id      BIGINT      NULL,
    target_ref_id       BIGINT      NULL,
    type                VARCHAR(30) NOT NULL DEFAULT 'ETC',
    reason              TEXT        NULL,
    status              VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    handled_by_admin_id BIGINT      NULL,
    resolved_at         DATETIME    NULL,
    created_at          DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at          DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uq_complaints_uuid (uuid),
    KEY idx_complaints_status   (status),
    KEY idx_complaints_created  (created_at),
    KEY idx_complaints_reporter (reporter_user_id),
    KEY idx_complaints_target   (target_user_id),
    KEY idx_complaints_handler  (handled_by_admin_id),
    CONSTRAINT fk_complaints_reporter FOREIGN KEY (reporter_user_id)    REFERENCES users(id) ON DELETE SET NULL,
    CONSTRAINT fk_complaints_target   FOREIGN KEY (target_user_id)      REFERENCES users(id) ON DELETE SET NULL,
    CONSTRAINT fk_complaints_handler  FOREIGN KEY (handled_by_admin_id) REFERENCES users(id) ON DELETE SET NULL,
    CONSTRAINT ck_complaint_target CHECK (target_type IN ('USER','GAME','DROP','EVENT')),
    CONSTRAINT ck_complaint_type   CHECK (type        IN ('ABUSE','FRAUD','INAPPROPRIATE','ETC')),
    CONSTRAINT ck_complaint_status CHECK (status      IN ('PENDING','IN_PROGRESS','DONE','REJECTED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='회원 신고';

-- ── 오류 로그 ─────────────────────────────────────────────────────────
CREATE TABLE error_logs (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    code        VARCHAR(30)  NULL,
    title       VARCHAR(200) NOT NULL,
    message     TEXT         NULL,
    severity    VARCHAR(20)  NOT NULL DEFAULT 'INFO',
    area        VARCHAR(30)  NULL,
    status      VARCHAR(20)  NOT NULL DEFAULT 'OPEN',
    occurred_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    resolved_at DATETIME     NULL,
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_errors_status   (status),
    KEY idx_errors_severity (severity),
    KEY idx_errors_occurred (occurred_at),
    CONSTRAINT ck_error_severity CHECK (severity IN ('CRITICAL','WARNING','INFO')),
    CONSTRAINT ck_error_status   CHECK (status   IN ('OPEN','INVESTIGATING','RESOLVED')),
    CONSTRAINT ck_error_area     CHECK (area IS NULL OR area IN ('MAP','PAYMENT','GAME','SERVER','APP'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='오류 신고/로그';

-- ── 일별 지표 집계 ────────────────────────────────────────────────────
CREATE TABLE metric_daily (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    metric_date DATE        NOT NULL,
    metric_key  VARCHAR(40) NOT NULL COMMENT 'dau, signup, coupon_sales, gifticon_issued, ad_revenue, points, map_api, inquiry, report, error 등',
    value       BIGINT      NOT NULL DEFAULT 0,
    created_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uq_metric_daily (metric_date, metric_key),
    KEY idx_metric_daily_key_date (metric_key, metric_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='보고서용 일별 지표 집계 (월별/연별은 집계 쿼리로 산출)';

SET FOREIGN_KEY_CHECKS = 1;

-- ============================================================
-- 끝. 생성 테이블 24개:
--   users, user_social_accounts, user_devices, refresh_tokens, sponsors,
--   coupons, coupon_issues, gifticons, points_ledger, ads,
--   games, game_hosts, game_participants, treasures, drops,
--   drop_targets, drop_claims, events, event_participations,
--   inquiries, notices, complaints, error_logs, metric_daily
-- ============================================================
