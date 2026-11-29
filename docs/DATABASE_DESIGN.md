# ZZOOP 데이터베이스 설계

- **DBMS**: PostgreSQL (DB명: `zzoop`)
- **스키마 관리**: Flyway 마이그레이션 (`src/main/resources/db/migration`), Spring Data JPA 엔티티 병행
- **PK 전략**: 내부 `id BIGSERIAL` + 외부 노출용 `uuid UUID`(unique, `gen_random_uuid()`) 병행
- **공통 컬럼**: `created_at`, `updated_at`(timestamptz), 소프트 삭제가 필요한 테이블은 `deleted_at`
- **ENUM**: `VARCHAR` + 값 주석(JPA `@Enumerated(STRING)`) — 확장/마이그레이션 용이
- **좌표**: `NUMERIC(10,7)` (위도/경도)

도메인은 6개 그룹으로 나눕니다: 회원/인증, 플레이존, 보상/커머스, 운영/CS, 통계, (공통).

---

## 1. 회원 / 인증

### users — 회원(관리자 role 포함)
| 컬럼 | 타입 | 비고 |
|---|---|---|
| id | BIGSERIAL PK | |
| uuid | UUID unique | 외부 노출 ID |
| handle | VARCHAR(50) unique | 예: @seoyeon_lee |
| name | VARCHAR(50) | |
| email | VARCHAR(255) unique NULL | 소셜 전용 계정은 NULL 가능 |
| phone | VARCHAR(20) NULL | |
| password_hash | VARCHAR(255) NULL | 소셜 전용은 NULL |
| role | VARCHAR(20) | USER / ADMIN |
| title | VARCHAR(50) | 칭호(보물 사냥꾼 등) |
| level | INT | 기본 1 |
| exp / exp_max | INT | 경험치 |
| point_balance | BIGINT | 포인트 잔액(원장 집계 캐시) |
| status | VARCHAR(20) | ACTIVE / BLOCKED / DORMANT |
| last_login_at | timestamptz NULL | |
| created_at / updated_at / deleted_at | timestamptz | |

### user_social_accounts — 소셜 로그인
`id, user_id→users, provider(KAKAO/APPLE/GOOGLE), provider_uid, created_at` · unique(provider, provider_uid)

### user_devices — 푸시 토큰
`id, user_id→users, platform(IOS/ANDROID), push_token unique, last_seen_at, created_at`

### refresh_tokens — 리프레시 토큰
`id, user_id→users, token_hash, expires_at, revoked BOOLEAN, created_at`

---

## 2. 플레이 존 (게임/드롭/이벤트)

### games — 게임존
`id, uuid, name, host_user_id→users, room_type(PUBLIC/PRIVATE), game_type, mode(TEAM/SOLO), status(LIVE/SCHEDULED/ENDED), location_name, center_lat, center_lng, participant_count, treasure_total, treasure_claimed, created_at, start_at, end_at, updated_at`

### game_hosts — 공동 주최자 (N:M)
`game_id→games, user_id→users` · PK(game_id, user_id)

### game_participants — 참여자
`id, game_id→games, user_id→users, team NULL, points_earned, joined_at` · unique(game_id, user_id)

### treasures — 게임 내 보물
`id, uuid, game_id→games, name, emoji, lat, lng, value, treasure_type(PHYSICAL/GIFTICON/POINT), auth_type(QR/NUMBER), hint, status(UNCLAIMED/CLAIMED), claimed_by_user_id→users NULL, coupon_id→coupons NULL, claimed_at NULL, created_at`

### drops — 드롭존
`id, uuid, name, host_user_id→users, type(PUBLIC/PRIVATE), location_name, center_lat, center_lng, target_count, total, claimed, status(LIVE/SCHEDULED/ENDED), created_at, start_at, end_at`

### drop_targets — 비공개 드롭 대상
`drop_id→drops, user_id→users` · PK(drop_id, user_id)

### drop_claims — 드롭 수령 내역
`id, drop_id→drops, user_id→users, coupon_id→coupons NULL, claimed_at`

### events — 이벤트존
`id, uuid, title, sponsor_id→sponsors, location_name, total, remaining, status(LIVE/SCHEDULED/ENDED), start_at, end_at, created_at`

### event_participations — 이벤트 참여
`id, event_id→events, user_id→users, claimed_at` · unique(event_id, user_id)

---

## 3. 보상 / 커머스

### sponsors — 제휴사/브랜드
`id, uuid, name, brand, contact_name, contact_email, contact_phone, status(ACTIVE/INACTIVE), created_at, updated_at`

### coupons — 쿠폰 캠페인(리워드)
`id, uuid, name, source_type(GAME/DROP/EVENT), sponsor_id→sponsors, total_qty, used_qty, expiry_date, status(ACTIVE/EXPIRING/INACTIVE), created_at, updated_at`

### coupon_issues — 쿠폰 발급/사용/취소 내역
`id, uuid, coupon_id→coupons, user_id→users, status(ISSUED/USED/CANCELLED/EXPIRED), issued_at, used_at, cancelled_at`

### gifticons — 기프티콘
`id, uuid, name, brand, sponsor_id→sponsors NULL, amount, recipient_user_id→users, status(AVAILABLE/USED/EXPIRED/REFUNDED), barcode, issued_at, expiry_date, used_at, refunded_at, created_at`

### points_ledger — 포인트 원장(지급/차감)
`id, user_id→users, direction(EARN/SPEND), amount, balance_after, reason, ref_type NULL, ref_id NULL, created_at`

### ads — 광고/매출
`id, uuid, sponsor_id→sponsors, title, ad_type, impressions, clicks, revenue, status(ACTIVE/ENDED/SCHEDULED), start_at, end_at, created_at`

---

## 4. 운영 / CS

### inquiries — 1:1 문의
`id, uuid, user_id→users, category(PAYMENT/GAME/ACCOUNT/ETC), subject, content, status(PENDING/IN_PROGRESS/DONE), answer NULL, answered_by_admin_id→users NULL, created_at, answered_at`

### notices — 공지사항
`id, uuid, title, content, category(UPDATE/MAINTENANCE/EVENT/GENERAL), pinned BOOLEAN, view_count, status(PUBLISHED/DRAFT/ENDED), author_admin_id→users, published_at, created_at, updated_at`

### complaints — 신고
`id, uuid, reporter_user_id→users, target_type(USER/GAME/DROP/EVENT), target_user_id→users NULL, target_ref_id NULL, type(ABUSE/FRAUD/INAPPROPRIATE/ETC), reason, status(PENDING/IN_PROGRESS/DONE/REJECTED), handled_by_admin_id→users NULL, created_at, resolved_at`

### error_logs — 오류 로그
`id, code, title, message, severity(CRITICAL/WARNING/INFO), area(MAP/PAYMENT/GAME/SERVER), status(OPEN/INVESTIGATING/RESOLVED), occurred_at, resolved_at, created_at`

---

## 5. 통계

### metric_daily — 일별 지표 집계
`id, metric_date DATE, metric_key VARCHAR(40), value BIGINT` · unique(metric_date, metric_key)

- `metric_key` 예: `dau, signup, coupon_sales, gifticon_issued, ad_revenue, points, map_api, inquiry, report, error ...`
- 보고서의 7일/30일은 직접 조회, **월별/연별**은 `date_trunc` 집계 쿼리로 산출.

---

## 핵심 관계 요약

- `users (1) — (N) games` (host), `games (1) — (N) treasures`, `games (N) — (N) users` via `game_participants` / `game_hosts`
- `treasures (N) — (1) coupons` (보상 연결), `coupons (N) — (1) sponsors`
- `gifticons (N) — (1) users` (수령자), `points_ledger (N) — (1) users`
- `events (N) — (1) sponsors`, `ads (N) — (1) sponsors`
- 운영 테이블(inquiries/complaints/notices)의 처리자·작성자는 `users`(role=ADMIN) 참조

## 마이그레이션 계획 (Flyway)

- `V1__init_core.sql` — 공통 트리거 함수, users/인증(social·device·refresh), sponsors
- `V2__rewards_commerce.sql` — coupons/coupon_issues/gifticons/points_ledger/ads
  (플레이존이 `coupons`를 참조하므로 먼저 생성)
- `V3__play_zones.sql` — games/treasures/drops/events 및 참여·수령 테이블
- `V4__ops_metrics.sql` — inquiries/notices/complaints/error_logs/metric_daily

> 검증 완료: PostgreSQL 16 환경에서 V1~V4 순차 실행 시 **24개 테이블** 생성 확인.
- 필요 인덱스: FK 컬럼, `status`, `metric_daily(metric_date, metric_key)`, `users(handle,email)` 등
- 초기 시드(`R__seed_dev.sql` 또는 별도)로 관리자 계정·샘플 데이터 삽입(개발용)
