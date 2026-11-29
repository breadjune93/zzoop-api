-- =====================================================================
-- V6 (MySQL): 인증 스키마 복구 — "Unknown column 'users.phone_verified'" 대응
--
-- 왜 또 만드는가
--   V2__auth_core.sql / V5__unify_social_into_users.sql 이 이미 같은 컬럼을
--   보강하도록 쓰여 있는데도 2026-08-24 운영 로그에 아래 오류가 났다.
--
--     Unknown column 'u1_0.phone_verified' in 'field list'
--     ... from users u1_0 where u1_0.social_provider=? and u1_0.social_uid=?
--
--   즉 **V2 도 V5 도 이 DB에 반영되지 않았다.** 원인은 둘 중 하나다.
--     (a) Flyway 가 아예 돌지 않았다 (설정/프로파일/기동 방식 문제)
--     (b) flyway_schema_history 에 2, 5 가 이미 "적용됨"으로 남아 있어 건너뛴다
--         (예: 과거에 다른 스키마를 상대로 돌았거나, 스키마만 재생성됨)
--
--   (b) 라면 **새 버전인 V6 는 반드시 실행된다.** (a) 라면 이 파일을 MySQL
--   클라이언트에서 그대로 실행하면 된다 — 어느 쪽이든 이 한 파일로 복구된다.
--   판별은 docs/sql/diagnose_auth_schema_mysql.sql 참고.
--
-- 성질
--   전부 멱등(idempotent)이다. 여러 번 돌려도 안전하고, V2/V5 가 적용된
--   스키마에서도 "already present" 만 출력하고 지나간다.
--   MySQL 은 ADD COLUMN IF NOT EXISTS 가 없으므로 information_schema 를
--   확인한 뒤 동적 ALTER(PREPARE/EXECUTE)를 쓴다.
--
--   ⚠️ 이 파일을 손으로 실행한 뒤 나중에 Flyway 가 살아나면 V6 를 다시 돌리는데,
--      멱등이라 문제 없다. 굳이 막고 싶으면 flyway_schema_history 에 수동으로
--      성공 행을 넣는 대신 `flyway repair` 를 쓰는 편이 안전하다.
-- =====================================================================

-- ── 1. users: 인증 필수 컬럼 ──────────────────────────────────────────
-- 원본 DDL(docs/sql 기준)에 phone_verified 가 없다. User 엔티티는
-- @Column(name="phone_verified", nullable=false) 로 항상 조회한다.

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

-- ── 2. users: 소셜 연동 컬럼 ──────────────────────────────────────────
-- MySQL 은 field list 의 "첫 번째" 미지의 컬럼만 알려 준다. phone_verified 를
-- 고치면 다음은 social_* 에서 같은 오류가 나므로 여기서 함께 채운다.

SET @ddl := (SELECT IF(COUNT(*) = 0,
    'ALTER TABLE users ADD COLUMN social_provider VARCHAR(20) NULL COMMENT ''GOOGLE / FACEBOOK / KAKAO / APPLE / NAVER''',
    'SELECT ''users.social_provider already present''')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'users' AND COLUMN_NAME = 'social_provider');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl := (SELECT IF(COUNT(*) = 0,
    'ALTER TABLE users ADD COLUMN social_uid VARCHAR(255) NULL COMMENT ''제공자 고유 식별자(Google sub, Facebook id)''',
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

-- ── 3. users.role CHECK 제약 해제 ─────────────────────────────────────
-- 원본 DDL 의 ck_users_role 이 role IN ('USER','ADMIN') 만 허용하면
-- Role enum 의 PARTNER 를 저장할 수 없다.
SET @ck := (SELECT CONSTRAINT_NAME FROM information_schema.TABLE_CONSTRAINTS
            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'users'
              AND CONSTRAINT_TYPE = 'CHECK' AND CONSTRAINT_NAME = 'ck_users_role' LIMIT 1);
SET @ddl := IF(@ck IS NULL,
    'SELECT ''no ck_users_role on users''',
    'ALTER TABLE users DROP CHECK ck_users_role');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ── 4. user_social_accounts → users 이관 ──────────────────────────────
-- 한 사용자에게 여러 소셜이 붙어 있으면 가장 먼저 연동된 것(MIN(id))만 옮긴다.
-- 원본의 email 컬럼은 없을 수 있으므로 참조하지 않는다.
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
-- MySQL 은 UNIQUE 에서 NULL 중복을 허용하므로 이메일 전용 계정끼리는 충돌하지 않는다.
-- 여기서 실패하면 이관 결과에 중복 provider_uid 가 있다는 신호다.
SET @ddl := (SELECT IF(COUNT(*) = 0,
    'ALTER TABLE users ADD UNIQUE KEY uq_users_social (social_provider, social_uid)',
    'SELECT ''uq_users_social already present''')
    FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'users' AND INDEX_NAME = 'uq_users_social');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ── 6. 원본 테이블 백업 이름으로 퇴역 ─────────────────────────────────
-- DROP 하지 않는다. 이관 결과를 눈으로 확인한 뒤 직접 지우면 된다.
--   DROP TABLE user_social_accounts_bak;
SET @ddl := IF(@has_social = 0
               OR (SELECT COUNT(*) FROM information_schema.TABLES
                   WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user_social_accounts_bak') > 0,
    'SELECT ''skip rename (source missing or backup already exists)''',
    'RENAME TABLE user_social_accounts TO user_social_accounts_bak');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ── 7. refresh_tokens ─────────────────────────────────────────────────
-- 로그인이 성공한 "직후" 터지는 자리다. RefreshToken 엔티티가 요구하는
-- revoked_at / user_agent / client_ip 가 원본 DDL 에는 없다.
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
    'ALTER TABLE refresh_tokens ADD COLUMN revoked TINYINT(1) NOT NULL DEFAULT 0',
    'SELECT ''refresh_tokens.revoked already present''')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'refresh_tokens' AND COLUMN_NAME = 'revoked');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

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

-- ── 8. phone_verifications ────────────────────────────────────────────
-- 모든 가입 경로(이메일/구글/페이스북)가 이 테이블을 거친다.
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

-- ── 9. (선택) 기존 계정 phone_verified 백필 ───────────────────────────
-- phone_verified 는 DEFAULT 0 으로 추가되므로, 컬럼이 없던 시절에 만들어진
-- 계정은 전부 "미인증"이 되어 로그인 시 PHONE_VERIFICATION_REQUIRED 를 받는다.
-- 개발 DB 의 시드 계정을 살리려면 아래 한 줄을 **의도적으로** 실행하라.
-- 가입 경로의 인증 강제(verificationToken 요구)는 그대로 유지된다.
--
--   UPDATE users SET phone_verified = 1 WHERE phone IS NOT NULL AND phone <> '';
