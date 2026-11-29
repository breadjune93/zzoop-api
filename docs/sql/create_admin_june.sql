-- =====================================================================
-- 관리자 계정 생성 — june (2026-08-24)
--
--   로그인 이메일 : admin@zzoop.io
--   비밀번호      : june1234
--   handle / name : june
--   role          : ADMIN
--
-- 이 프로젝트의 로그인은 **이메일 + 비밀번호**다(AuthService.loginWithEmail 은
-- findByEmail 로 계정을 찾는다). handle 로는 로그인할 수 없으니 로그인 화면에는
-- 반드시 admin@zzoop.io 를 입력해야 한다.
--
-- password_hash 는 BCrypt($2a$, cost 10) 다. WebConfig 의
-- `new BCryptPasswordEncoder()` 기본값과 같은 형식이라 그대로 검증된다.
--
-- 멱등: 여러 번 실행해도 계정이 중복 생성되지 않는다. 두 번째부터는 아래
-- UPDATE 가 비밀번호·권한·상태를 다시 원래대로 맞춰 준다(비밀번호 초기화 용도).
--
-- ⚠️ 공유 개발 DB의 ADMIN 계정이고 비밀번호가 약하다. 외부에 노출되는 환경으로
--    올리기 전에 반드시 교체할 것.
-- =====================================================================

-- ── 1. 없으면 만든다 ──────────────────────────────────────────────────
-- phone 은 NULL 이다. 관리자는 휴대폰 인증 플로우를 타지 않으므로
-- phone_verified 를 1 로 직접 세운다(0 이면 로그인 시
-- PHONE_VERIFICATION_REQUIRED 로 막힌다).
INSERT IGNORE INTO users (
    uuid, handle, name, email, phone, phone_verified,
    password_hash,
    role, title, level, exp, exp_max, point_balance, status
) VALUES (
    UUID(), 'june', 'june', 'admin@zzoop.io', NULL, 1,
    '$2a$10$hSzRkhl9yAqumH3/PMK64u.HJ1iJ0gqd.7IN0u7oaLpx9TQiDRgGi',
    'ADMIN', '운영자', 1, 0, 100, 0, 'ACTIVE'
);

-- ── 2. 이미 있으면 관리자 상태로 되돌린다 ─────────────────────────────
-- 비밀번호를 june1234 로 초기화하는 용도로도 쓴다.
UPDATE users
   SET password_hash  = '$2a$10$hSzRkhl9yAqumH3/PMK64u.HJ1iJ0gqd.7IN0u7oaLpx9TQiDRgGi',
       role           = 'ADMIN',
       phone_verified = 1,
       status         = 'ACTIVE',
       deleted_at     = NULL
 WHERE email = 'admin@zzoop.io';

-- ── 3. 확인 ───────────────────────────────────────────────────────────
-- 1행이 나오고 role=ADMIN, phone_verified=1, status=ACTIVE, deleted_at=NULL 이면 성공.
SELECT id, uuid, handle, name, email, role, phone_verified, status, deleted_at, created_at
  FROM users
 WHERE email = 'admin@zzoop.io';
