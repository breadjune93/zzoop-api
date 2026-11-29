-- =====================================================================
-- V5 (MySQL): 소셜 계정을 users 한 테이블로 통합
--
-- 배경
--   기존 설계는 users + user_social_accounts 2-테이블이었다. 그런데
--   AuthService 는 이미 "휴대폰 번호 1개 = 계정 1개"를 강제하고 있어
--   (signupWithSocial 의 existsByPhone 검사) 한 사용자가 소셜 계정을
--   여러 개 붙일 수 있는 구조가 실제로 쓰이지 않았다. 조인만 늘고
--   컬럼 불일치로 깨지기 쉬워 users 안으로 합친다.
--
--   이메일 로그인   → password_hash 사용, social_* 은 NULL
--   소셜 로그인     → social_provider + social_uid 사용, password_hash 는 NULL
--   둘 다 가진 계정도 표현 가능하다(나중에 비밀번호를 설정하는 경우).
--
-- 버전 번호를 5로 둔 이유
--   PostgreSQL 시절 마이그레이션이 V1~V4 를 쓰고 있어, 과거 이력이 남은
--   스키마와 번호가 부딪히지 않도록 그 위에서 시작한다.
--
-- 이 스크립트는 전부 멱등(idempotent)이다. V2__auth_core.sql 이 적용된
-- 스키마에서도, 문서 스키마(docs/sql/zzoop_schema_mysql.sql) 상태 그대로인
-- 스키마에서도 안전하게 돈다. MySQL 은 ADD COLUMN IF NOT EXISTS 가 없으므로
-- information_schema 를 확인한 뒤 동적 ALTER 를 실행하는 방식을 쓴다.
-- =====================================================================

-- ── 1. users: 인증에 필요한 컬럼 보강 ─────────────────────────────────
-- V2 가 적용되지 않은 스키마를 대비해 여기서 다시 한 번 보장한다.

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

-- ── 2. users.role CHECK 제약 해제 ─────────────────────────────────────
-- 원본 DDL 은 role IN ('USER','ADMIN') 만 허용해 PARTNER 를 저장할 수 없다.
-- 애플리케이션 Role enum 이 USER/PARTNER/ADMIN 이므로 제약을 떨어뜨린다.
SET @ck := (SELECT CONSTRAINT_NAME FROM information_schema.TABLE_CONSTRAINTS
            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'users'
              AND CONSTRAINT_TYPE = 'CHECK' AND CONSTRAINT_NAME = 'ck_users_role' LIMIT 1);
SET @ddl := IF(@ck IS NULL,
    'SELECT ''no ck_users_role on users''',
    'ALTER TABLE users DROP CHECK ck_users_role');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ── 3. users: 소셜 연동 컬럼 추가 ─────────────────────────────────────
-- social_provider : GOOGLE / FACEBOOK / KAKAO / APPLE / NAVER (enum 문자열)
-- social_uid      : 제공자가 준 고유 식별자 (Google 의 sub, Facebook 의 id)
-- social_email    : 연동 시점의 참고용 이메일. 로그인 키로 쓰지 않는다.
--                   (users.email 은 이미 다른 계정이 쓰고 있으면 NULL 로 두기 때문에
--                    "구글에서는 뭐라고 왔는지"를 따로 남겨 둘 자리가 필요하다)

SET @ddl := (SELECT IF(COUNT(*) = 0,
    'ALTER TABLE users ADD COLUMN social_provider VARCHAR(20) NULL COMMENT ''소셜 제공자''',
    'SELECT ''users.social_provider already present''')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'users' AND COLUMN_NAME = 'social_provider');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl := (SELECT IF(COUNT(*) = 0,
    'ALTER TABLE users ADD COLUMN social_uid VARCHAR(255) NULL COMMENT ''제공자 고유 식별자''',
    'SELECT ''users.social_uid already present''')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'users' AND COLUMN_NAME = 'social_uid');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl := (SELECT IF(COUNT(*) = 0,
    'ALTER TABLE users ADD COLUMN social_email VARCHAR(255) NULL COMMENT ''연동 시점 소셜 이메일(참고용)''',
    'SELECT ''users.social_email already present''')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'users' AND COLUMN_NAME = 'social_email');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl := (SELECT IF(COUNT(*) = 0,
    'ALTER TABLE users ADD COLUMN social_linked_at DATETIME(6) NULL',
    'SELECT ''users.social_linked_at already present''')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'users' AND COLUMN_NAME = 'social_linked_at');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ── 4. 기존 user_social_accounts 데이터 이관 ──────────────────────────
-- 한 사용자에게 여러 소셜 계정이 붙어 있으면 가장 먼저 연동된 것(MIN(id)) 하나만
-- 옮긴다. 원본 테이블은 지우지 않고 아래에서 백업 이름으로 남기므로,
-- 다중 연동 이력이 있었다면 그쪽에서 확인할 수 있다.
--
-- 주의: 원본의 email 컬럼은 참조하지 않는다. 이 스키마에는 없을 수 있고,
-- 없는 컬럼을 참조하면 이관 자체가 실패한다.
SET @has_social := (SELECT COUNT(*) FROM information_schema.TABLES
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user_social_accounts');
SET @ddl := IF(@has_social = 0,
    'SELECT ''user_social_accounts not present — nothing to migrate''',
    'UPDATE users u
       JOIN (SELECT s.user_id, s.provider, s.provider_uid, s.created_at
               FROM user_social_accounts s
               JOIN (SELECT user_id, MIN(id) AS keep_id
                       FROM user_social_accounts GROUP BY user_id) pick
                 ON pick.keep_id = s.id) x
         ON x.user_id = u.id
        SET u.social_provider  = x.provider,
            u.social_uid       = x.provider_uid,
            u.social_linked_at = x.created_at
      WHERE u.social_uid IS NULL');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ── 5. (provider, uid) 유일 인덱스 ────────────────────────────────────
-- 같은 소셜 계정으로 두 개의 zzoop 계정이 생기는 것을 DB 차원에서 막는다.
-- MySQL 은 UNIQUE 인덱스에서 NULL 중복을 허용하므로, 소셜을 안 쓰는
-- 이메일 전용 계정(둘 다 NULL)은 몇 개가 있어도 충돌하지 않는다.
-- 이관 결과에 중복이 있으면 여기서 실패한다 — 그 경우 중복된 provider_uid 를
-- 먼저 정리해야 한다는 신호다.
SET @ddl := (SELECT IF(COUNT(*) = 0,
    'ALTER TABLE users ADD UNIQUE KEY uq_users_social (social_provider, social_uid)',
    'SELECT ''uq_users_social already present''')
    FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'users' AND INDEX_NAME = 'uq_users_social');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ── 6. 원본 테이블 백업 이름으로 퇴역 ─────────────────────────────────
-- DROP 하지 않는 이유: 이관이 의도대로 됐는지 눈으로 확인하기 전에 지우면
-- 되돌릴 방법이 없다. 확인이 끝나면 아래 한 줄을 직접 실행하면 된다.
--   DROP TABLE user_social_accounts_bak;
SET @ddl := IF(@has_social = 0
               OR (SELECT COUNT(*) FROM information_schema.TABLES
                   WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user_social_accounts_bak') > 0,
    'SELECT ''skip rename (source missing or backup already exists)''',
    'RENAME TABLE user_social_accounts TO user_social_accounts_bak');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ── 7. refresh_tokens 보강 ────────────────────────────────────────────
-- 문서 스키마의 refresh_tokens 에는 아래 3개가 없다. RefreshToken 엔티티가
-- 요구하므로 로그인 직후 같은 "Unknown column" 오류가 나지 않도록 채운다.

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

-- ── 8. phone_verifications 보장 ───────────────────────────────────────
-- 모든 가입 경로가 이 테이블을 거친다. 문서 스키마에는 아예 없으므로
-- V2 가 적용되지 않았다면 여기서 만들어져야 한다.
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
