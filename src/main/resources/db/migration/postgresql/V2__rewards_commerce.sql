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
