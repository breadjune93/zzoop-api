-- =====================================================================
-- V7 (MySQL): 관리자 계정을 users 에서 분리 — admins 테이블 신설
--
-- 배경
--   지금까지 관리자는 `users.role = 'ADMIN'` 이었다. 그런데 관리자는
--   일반 회원과 성격이 다르다.
--     · 휴대폰 인증·소셜 연동·레벨/포인트가 전부 무의미하다
--     · 사용자 관리 목록에 자기 자신이 섞여 나온다
--     · 로그인 경로가 달라야 한다(관리자 전용 화면)
--   그래서 자격증명 저장소를 아예 분리한다.
--
--   users.role  : USER / PARTNER 만 남는다
--   admins.role : SUPER_ADMIN / OPERATOR
--                 SUPER_ADMIN 만 관리자를 생성·수정·삭제할 수 있다.
--
-- 로그인 키
--   회원은 email, 관리자는 **username** 이다. 이관 시 users.handle 이
--   admins.username 이 된다(handle 은 users 에서 UNIQUE 였으므로 충돌 없음).
--
-- 멱등: 여러 번 실행해도 안전하다.
-- =====================================================================

-- ── 1. admins ────────────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS admins (
    id            BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
    uuid          CHAR(36)     NOT NULL,
    username      VARCHAR(50)  NOT NULL COMMENT '관리자 로그인 ID',
    name          VARCHAR(50)  NOT NULL,
    email         VARCHAR(255) NULL COMMENT '연락용. 로그인 키가 아니다',
    password_hash VARCHAR(255) NOT NULL,
    role          VARCHAR(20)  NOT NULL DEFAULT 'OPERATOR' COMMENT 'SUPER_ADMIN / OPERATOR',
    status        VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE'   COMMENT 'ACTIVE / BLOCKED',
    last_login_at DATETIME(6)  NULL,
    created_at    DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at    DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    deleted_at    DATETIME(6)  NULL,
    UNIQUE KEY uq_admins_uuid (uuid),
    UNIQUE KEY uq_admins_username (username),
    UNIQUE KEY uq_admins_email (email),
    KEY idx_admins_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='운영자 계정(회원과 분리)';

-- ── 2. 기존 role='ADMIN' 회원을 admins 로 이관 ────────────────────────
-- 비밀번호가 없는(소셜 전용) 관리자는 옮길 수단이 없으므로 제외한다.
-- 그런 계정이 있었다면 아래 3번 DELETE 에서도 남으니 눈에 띈다.
-- 이관되는 계정은 전부 SUPER_ADMIN 으로 둔다 — 분리 이전에는 등급 개념이
-- 없었고, 등급을 낮추면 아무도 관리자를 만들 수 없게 되기 때문이다.
INSERT IGNORE INTO admins
    (uuid, username, name, email, password_hash, role, status, last_login_at, created_at)
SELECT u.uuid,
       u.handle,
       u.name,
       u.email,
       u.password_hash,
       'SUPER_ADMIN',
       IF(u.status = 'BLOCKED', 'BLOCKED', 'ACTIVE'),
       u.last_login_at,
       u.created_at
  FROM users u
 WHERE u.role = 'ADMIN'
   AND u.deleted_at IS NULL
   AND u.password_hash IS NOT NULL;

-- ── 3. 이관이 끝난 회원 행 제거 ───────────────────────────────────────
-- admins 에 같은 uuid 가 들어간 것만 지운다. 데이터는 admins 에 남아 있다.
-- refresh_tokens 는 FK ON DELETE CASCADE 라 함께 정리된다(관리자는 이제
-- 별도 쿠키 세션을 쓰므로 남길 이유가 없다).
DELETE FROM users
 WHERE role = 'ADMIN'
   AND uuid IN (SELECT a.uuid FROM admins a);

-- ── 4. 관리자가 하나도 없으면 개발용 계정을 만든다 ────────────────────
-- V7 을 돌린 뒤 관리자 콘솔에 아무도 못 들어가는 상황을 막는다.
-- 이관할 대상이 있었다면 이 블록은 아무 것도 하지 않는다.
--   username: june / password: june1234  (BCrypt $2a$, cost 10)
-- ⚠️ 개발용이다. 외부 노출 환경에 올리기 전에 반드시 비밀번호를 교체할 것.
INSERT INTO admins (uuid, username, name, email, password_hash, role, status)
SELECT UUID(), 'june', 'june', 'admin@zzoop.io',
       '$2a$10$hSzRkhl9yAqumH3/PMK64u.HJ1iJ0gqd.7IN0u7oaLpx9TQiDRgGi',
       'SUPER_ADMIN', 'ACTIVE'
  FROM DUAL
 WHERE NOT EXISTS (SELECT 1 FROM admins);

-- ── 5. users.role 을 USER / PARTNER 로 제한 ───────────────────────────
-- 남은 행이 전부 USER/PARTNER 일 때만 제약을 건다. 위반 행이 있으면
-- 제약 추가가 실패해 마이그레이션 전체가 멈추므로, 확인 후 건너뛴다.
SET @bad := (SELECT COUNT(*) FROM users WHERE role NOT IN ('USER', 'PARTNER'));
SET @has := (SELECT COUNT(*) FROM information_schema.TABLE_CONSTRAINTS
              WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'users'
                AND CONSTRAINT_TYPE = 'CHECK' AND CONSTRAINT_NAME = 'ck_users_role');
SET @ddl := IF(@bad > 0,
    'SELECT ''skip ck_users_role — users 에 USER/PARTNER 가 아닌 role 이 남아 있다''',
    IF(@has > 0,
       'SELECT ''ck_users_role already present''',
       'ALTER TABLE users ADD CONSTRAINT ck_users_role CHECK (role IN (''USER'',''PARTNER''))'));
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ── 6. 확인 ──────────────────────────────────────────────────────────
SELECT id, uuid, username, name, email, role, status, created_at FROM admins;
