-- =====================================================================
-- 인증 스키마 진단 — "왜 Flyway 마이그레이션이 반영되지 않았나"
--
-- 사용법: MySQL 클라이언트에서 zzoop 스키마에 접속해 그대로 실행한다.
--   mysql -h 49.50.137.223 -u zzoop -p zzoop < diagnose_auth_schema_mysql.sql
--
-- 결과 해석은 맨 아래 "판독표" 참고.
-- =====================================================================

SELECT DATABASE() AS connected_schema, VERSION() AS mysql_version;

-- ── 1. Flyway 이력 ────────────────────────────────────────────────────
-- 이 테이블이 아예 없으면 → Flyway 가 단 한 번도 돌지 않았다.
SELECT COUNT(*) AS flyway_history_table_exists
  FROM information_schema.TABLES
 WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'flyway_schema_history';

SELECT installed_rank, version, description, type, success, installed_on
  FROM flyway_schema_history
 ORDER BY installed_rank;

-- ── 2. users 실제 컬럼 ────────────────────────────────────────────────
SELECT COLUMN_NAME, COLUMN_TYPE, IS_NULLABLE, COLUMN_DEFAULT
  FROM information_schema.COLUMNS
 WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'users'
 ORDER BY ORDINAL_POSITION;

-- 엔티티가 요구하는데 없는 컬럼만 뽑는다. 0 행이면 users 는 정상이다.
SELECT need.col AS missing_column_in_users
  FROM (
        SELECT 'phone_verified'   AS col UNION ALL SELECT 'password_hash'
  UNION ALL SELECT 'social_provider'    UNION ALL SELECT 'social_uid'
  UNION ALL SELECT 'social_email'       UNION ALL SELECT 'social_linked_at'
  UNION ALL SELECT 'last_login_at'      UNION ALL SELECT 'deleted_at'
       ) need
  LEFT JOIN information_schema.COLUMNS c
         ON c.TABLE_SCHEMA = DATABASE() AND c.TABLE_NAME = 'users'
        AND c.COLUMN_NAME = need.col
 WHERE c.COLUMN_NAME IS NULL;

-- ── 3. refresh_tokens 누락 컬럼 ───────────────────────────────────────
SELECT need.col AS missing_column_in_refresh_tokens
  FROM (
        SELECT 'revoked' AS col UNION ALL SELECT 'revoked_at'
  UNION ALL SELECT 'user_agent'   UNION ALL SELECT 'client_ip'
       ) need
  LEFT JOIN information_schema.COLUMNS c
         ON c.TABLE_SCHEMA = DATABASE() AND c.TABLE_NAME = 'refresh_tokens'
        AND c.COLUMN_NAME = need.col
 WHERE c.COLUMN_NAME IS NULL;

-- ── 4. 있어야 할 테이블 ───────────────────────────────────────────────
SELECT TABLE_NAME
  FROM information_schema.TABLES
 WHERE TABLE_SCHEMA = DATABASE()
   AND TABLE_NAME IN ('users','refresh_tokens','phone_verifications',
                      'user_social_accounts','user_social_accounts_bak');

-- ── 5. role CHECK 제약 (PARTNER 를 막는지) ────────────────────────────
SELECT CONSTRAINT_NAME, CHECK_CLAUSE
  FROM information_schema.CHECK_CONSTRAINTS
 WHERE CONSTRAINT_SCHEMA = DATABASE() AND CONSTRAINT_NAME LIKE 'ck_users%';

-- =====================================================================
-- 판독표
--
--  A. flyway_schema_history 가 없다
--     → Flyway 가 한 번도 돌지 않았다. 앱 기동 로그에서 아래를 확인:
--         "Flyway Community Edition ... by Redgate"
--         "Migrating schema `zzoop` to version ..."
--       한 줄도 없으면 자동설정이 꺼진 것이다. 흔한 원인:
--         · SPRING_FLYWAY_ENABLED=false 환경변수
--         · 다른 프로파일의 application-*.properties 가 덮어씀
--         · 앱이 이 DB가 아닌 다른 DB_URL 로 떠 있음 (1번 쿼리의 스키마명 확인)
--
--  B. history 에 2, 5 가 success=1 로 있는데 컬럼은 없다
--     → 그 행들은 지금 이 스키마에 대한 것이 아니다(다른 DB에서 돌았거나
--       스키마만 재생성됨). V6 는 새 버전이므로 다음 기동에 실행된다.
--
--  C. history 에 success=0 행이 있다
--     → 실패한 마이그레이션이 남아 있다. `flyway repair` 로 정리한 뒤 재기동.
--
--  어느 경우든 복구 자체는
--    zzoop-api/src/main/resources/db/migration/mysql/V6__auth_schema_repair.sql
--  한 파일로 끝난다(멱등). 손으로 실행해도 되고 Flyway 가 돌려도 된다.
-- =====================================================================
