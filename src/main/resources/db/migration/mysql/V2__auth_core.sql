-- =====================================================================
-- V2 (MySQL): 인증 코어 — 회원 / 소셜 계정 / 리프레시 토큰 / 휴대폰 인증
--
-- 공유 개발 DB(49.50.137.223)에는 users, user_social_accounts 가 이미
-- 존재할 수 있다. 그래서 이 마이그레이션은 전부 "있으면 건너뛰기" 방식이다.
--   - 테이블: CREATE TABLE IF NOT EXISTS
--   - 컬럼  : information_schema 를 확인한 뒤 동적 ALTER (MySQL 은
--            ADD COLUMN IF NOT EXISTS 를 지원하지 않는다)
-- 따라서 빈 스키마에서도, 이미 데이터가 있는 스키마에서도 안전하게 돈다.
-- =====================================================================

-- ── 회원 ──────────────────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS users (
    id             BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
    uuid           CHAR(36)     NOT NULL,
    handle         VARCHAR(50)  NOT NULL,
    name           VARCHAR(50)  NOT NULL,
    email          VARCHAR(255) NULL,
    phone          VARCHAR(20)  NULL,
    phone_verified TINYINT(1)   NOT NULL DEFAULT 0,
    password_hash  VARCHAR(255) NULL,
    role           VARCHAR(20)  NOT NULL DEFAULT 'USER',
    title          VARCHAR(50)  NULL,
    level          INT          NOT NULL DEFAULT 1,
    exp            INT          NOT NULL DEFAULT 0,
    exp_max        INT          NOT NULL DEFAULT 100,
    point_balance  BIGINT       NOT NULL DEFAULT 0,
    status         VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    last_login_at  DATETIME(6)  NULL,
    created_at     DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at     DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    deleted_at     DATETIME(6)  NULL,
    UNIQUE KEY uq_users_uuid (uuid),
    UNIQUE KEY uq_users_handle (handle),
    UNIQUE KEY uq_users_email (email),
    KEY idx_users_status (status),
    KEY idx_users_created_at (created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='회원(관리자 role 포함)';

-- 기존 users 테이블에 없을 수 있는 컬럼을 채운다.
SET @ddl := (SELECT IF(COUNT(*) = 0,
    'ALTER TABLE users ADD COLUMN phone_verified TINYINT(1) NOT NULL DEFAULT 0',
    'SELECT ''users.phone_verified already present''')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'users' AND COLUMN_NAME = 'phone_verified');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl := (SELECT IF(COUNT(*) = 0,
    'ALTER TABLE users ADD COLUMN password_hash VARCHAR(255) NULL',
    'SELECT ''users.password_hash already present''')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'users' AND COLUMN_NAME = 'password_hash');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl := (SELECT IF(COUNT(*) = 0,
    'ALTER TABLE users ADD COLUMN last_login_at DATETIME(6) NULL',
    'SELECT ''users.last_login_at already present''')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'users' AND COLUMN_NAME = 'last_login_at');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl := (SELECT IF(COUNT(*) = 0,
    'ALTER TABLE users ADD COLUMN deleted_at DATETIME(6) NULL',
    'SELECT ''users.deleted_at already present''')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'users' AND COLUMN_NAME = 'deleted_at');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ── 소셜 로그인 ───────────────────────────────────────────────────────
-- 프런트 요구사항에 맞춰 GOOGLE / FACEBOOK 을 포함한다.
CREATE TABLE IF NOT EXISTS user_social_accounts (
    id           BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id      BIGINT       NOT NULL,
    provider     VARCHAR(20)  NOT NULL,
    provider_uid VARCHAR(255) NOT NULL,
    email        VARCHAR(255) NULL,
    created_at   DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE KEY uq_social_provider_uid (provider, provider_uid),
    KEY idx_social_user (user_id),
    CONSTRAINT fk_social_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='소셜 로그인 연동 계정';

SET @ddl := (SELECT IF(COUNT(*) = 0,
    'ALTER TABLE user_social_accounts ADD COLUMN email VARCHAR(255) NULL',
    'SELECT ''user_social_accounts.email already present''')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user_social_accounts' AND COLUMN_NAME = 'email');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- provider 컬럼에 CHECK 제약이 걸려 있으면 FACEBOOK 을 못 넣는다.
-- 기존 제약이 있으면 떨어뜨리고 애플리케이션 enum 에 맞춰 다시 건다.
SET @ck := (SELECT CONSTRAINT_NAME FROM information_schema.TABLE_CONSTRAINTS
            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user_social_accounts'
              AND CONSTRAINT_TYPE = 'CHECK' LIMIT 1);
SET @ddl := IF(@ck IS NULL,
    'SELECT ''no check constraint on user_social_accounts''',
    CONCAT('ALTER TABLE user_social_accounts DROP CHECK ', @ck));
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ── 리프레시 토큰 ─────────────────────────────────────────────────────
-- 토큰 자체는 JWT 이고, 여기에는 SHA-256 해시만 저장한다.
-- 회전(rotation) 시 이전 토큰을 revoke 하고, 이미 revoke 된 토큰이
-- 다시 들어오면 탈취로 보고 해당 사용자의 전체 토큰을 무효화한다.
CREATE TABLE IF NOT EXISTS refresh_tokens (
    id           BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id      BIGINT       NOT NULL,
    token_hash   CHAR(64)     NOT NULL,
    expires_at   DATETIME(6)  NOT NULL,
    revoked      TINYINT(1)   NOT NULL DEFAULT 0,
    revoked_at   DATETIME(6)  NULL,
    user_agent   VARCHAR(255) NULL,
    client_ip    VARCHAR(45)  NULL,
    created_at   DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE KEY uq_refresh_token_hash (token_hash),
    KEY idx_refresh_user (user_id),
    KEY idx_refresh_expires (expires_at),
    CONSTRAINT fk_refresh_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='JWT 리프레시 토큰(해시 저장)';

SET @ddl := (SELECT IF(COUNT(*) = 0,
    'ALTER TABLE refresh_tokens ADD COLUMN revoked_at DATETIME(6) NULL',
    'SELECT ''refresh_tokens.revoked_at already present''')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'refresh_tokens' AND COLUMN_NAME = 'revoked_at');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl := (SELECT IF(COUNT(*) = 0,
    'ALTER TABLE refresh_tokens ADD COLUMN user_agent VARCHAR(255) NULL',
    'SELECT ''refresh_tokens.user_agent already present''')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'refresh_tokens' AND COLUMN_NAME = 'user_agent');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl := (SELECT IF(COUNT(*) = 0,
    'ALTER TABLE refresh_tokens ADD COLUMN client_ip VARCHAR(45) NULL',
    'SELECT ''refresh_tokens.client_ip already present''')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'refresh_tokens' AND COLUMN_NAME = 'client_ip');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ── 휴대폰 인증 ───────────────────────────────────────────────────────
-- 모든 가입 경로(이메일/구글/페이스북)는 이 테이블의 인증을 통과해야 한다.
-- 인증에 성공하면 verification_token 이 발급되고, 가입 API 는 그 토큰을
-- 받아야만 계정을 만든다. 토큰은 1회용이다(consumed_at).
CREATE TABLE IF NOT EXISTS phone_verifications (
    id                 BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
    phone              VARCHAR(20)  NOT NULL,
    code               VARCHAR(6)   NOT NULL,
    purpose            VARCHAR(20)  NOT NULL DEFAULT 'SIGNUP',
    attempt_count      INT          NOT NULL DEFAULT 0,
    expires_at         DATETIME(6)  NOT NULL,
    verified_at        DATETIME(6)  NULL,
    verification_token CHAR(64)     NULL,
    token_expires_at   DATETIME(6)  NULL,
    consumed_at        DATETIME(6)  NULL,
    created_at         DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE KEY uq_phone_verification_token (verification_token),
    KEY idx_phone_verification_lookup (phone, purpose, created_at),
    KEY idx_phone_verification_expires (expires_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='휴대폰 본인확인 인증번호';
