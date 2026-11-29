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
