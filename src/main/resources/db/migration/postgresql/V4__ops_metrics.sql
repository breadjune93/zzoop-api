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
