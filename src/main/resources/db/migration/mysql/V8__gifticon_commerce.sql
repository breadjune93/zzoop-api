-- =====================================================================
-- V8 (MySQL): 기프티콘 커머스 — 상품 / 주문 / 보관(에스크로) / 포인트 원장
--
-- 배경
--   MVP 수익모델은 "주최자가 기프티콘을 현금으로 구매 → 당사가 공급사
--   API로 발급 → 게임 수령자에게 지급"이다. 구매자와 최종 수령자가
--   다르기 때문에, 발급된 쿠폰을 곧바로 구매자에게 넘기면 안 된다.
--   수령자가 나타날 때까지 **당사가 전산 보관**해야 사용 추적과
--   정상 보상이 성립한다.
--
--   보관 만료(custody_expires_at)까지 아무도 수령하지 않으면 구매자에게
--   귀속(RECLAIMED)되고, 그 순간부터 게임에 다시 연결할 수 없다.
--   구매자가 보물을 회수해 재사용하는 것을 막기 위한 규칙이다.
--
-- 포인트
--   MVP 앱에는 포인트 기능을 노출하지 않는다. 다만 나중에 되살릴 때
--   데이터가 끊기지 않도록 원장 테이블은 지금 만들어 둔다.
--   (users.point_balance 는 V2 에서 이미 생성되어 있다)
--
-- 멱등: 전부 CREATE TABLE IF NOT EXISTS. 여러 번 실행해도 안전하다.
-- =====================================================================

-- ── 공급사 ────────────────────────────────────────────────────────────
-- 재판매 가능 여부가 공급사마다 다르므로(계약 사항) 플래그로 들고 간다.
-- resale_allowed = 0 인 공급사의 상품은 유상 판매 대상에서 제외한다.
CREATE TABLE IF NOT EXISTS gifticon_suppliers (
    id             BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
    code           VARCHAR(30)  NOT NULL COMMENT '내부 식별 코드',
    name           VARCHAR(100) NOT NULL,
    resale_allowed TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '유상 재판매 계약 여부. 0이면 무상 지급 용도만',
    status         VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE / SUSPENDED',
    memo           VARCHAR(255) NULL COMMENT '계약 조건 요약(할인율 등은 여기 적지 않는다)',
    created_at     DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at     DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    UNIQUE KEY uq_gifticon_suppliers_code (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='기프티콘 공급사';

-- ── 판매 상품 ─────────────────────────────────────────────────────────
-- face_value : 액면가(사용자 판매가와 동일. 앱에서는 할인 없이 정가로 판다)
-- cost_price : 공급사 매입가. 액면가 - 매입가 = 당사 마진.
--              민감한 계약 단가이므로 관리자 화면에서만 노출한다.
CREATE TABLE IF NOT EXISTS gifticon_products (
    id            BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
    uuid          CHAR(36)     NOT NULL,
    supplier_id   BIGINT       NOT NULL,
    supplier_sku  VARCHAR(100) NOT NULL COMMENT '공급사 상품코드',
    brand         VARCHAR(100) NOT NULL,
    name          VARCHAR(150) NOT NULL,
    image_url     VARCHAR(500) NULL,
    face_value    INT          NOT NULL COMMENT '액면가(원). 사용자 결제 금액',
    cost_price    INT          NOT NULL COMMENT '공급사 매입가(원)',
    valid_days    INT          NULL     COMMENT '발급일 기준 기프티콘 유효기간(일)',
    status        VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE / HIDDEN / SOLDOUT',
    sort_order    INT          NOT NULL DEFAULT 0,
    created_at    DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at    DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    deleted_at    DATETIME(6)  NULL,
    UNIQUE KEY uq_gifticon_products_uuid (uuid),
    UNIQUE KEY uq_gifticon_products_sku (supplier_id, supplier_sku),
    KEY idx_gifticon_products_status (status),
    CONSTRAINT fk_gifticon_products_supplier FOREIGN KEY (supplier_id) REFERENCES gifticon_suppliers(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='기프티콘 판매 상품';

-- ── 주문(PG 결제) ─────────────────────────────────────────────────────
-- 결제 성공과 공급사 발급은 분리된 트랜잭션이다. 결제는 됐는데 발급이
-- 실패하는 구간이 반드시 생기므로 주문 상태를 따로 둔다.
CREATE TABLE IF NOT EXISTS gifticon_orders (
    id              BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
    uuid            CHAR(36)     NOT NULL,
    buyer_user_id   BIGINT       NOT NULL COMMENT '구매자(대개 게임 주최자)',
    product_id      BIGINT       NOT NULL,
    quantity        INT          NOT NULL DEFAULT 1,
    unit_price      INT          NOT NULL COMMENT '주문 시점 액면가 스냅샷',
    total_amount    INT          NOT NULL COMMENT '결제 총액(원)',
    unit_cost       INT          NOT NULL COMMENT '주문 시점 매입가 스냅샷. 마진 정산용',
    status          VARCHAR(20)  NOT NULL DEFAULT 'PENDING'
                    COMMENT 'PENDING / PAID / ISSUED / PARTIALLY_ISSUED / FAILED / REFUNDED',
    pg_provider     VARCHAR(30)  NULL,
    pg_tid          VARCHAR(100) NULL COMMENT 'PG 거래 고유번호',
    idempotency_key VARCHAR(80)  NOT NULL COMMENT '중복 결제 차단 키',
    paid_at         DATETIME(6)  NULL,
    failed_reason   VARCHAR(255) NULL,
    refunded_at     DATETIME(6)  NULL,
    created_at      DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at      DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    UNIQUE KEY uq_gifticon_orders_uuid (uuid),
    UNIQUE KEY uq_gifticon_orders_idem (idempotency_key),
    UNIQUE KEY uq_gifticon_orders_pg_tid (pg_tid),
    KEY idx_gifticon_orders_buyer (buyer_user_id),
    KEY idx_gifticon_orders_status (status),
    KEY idx_gifticon_orders_created (created_at),
    CONSTRAINT fk_gifticon_orders_buyer   FOREIGN KEY (buyer_user_id) REFERENCES users(id),
    CONSTRAINT fk_gifticon_orders_product FOREIGN KEY (product_id)    REFERENCES gifticon_products(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='기프티콘 구매 주문';

-- ── 보관 중인 기프티콘(에스크로) ──────────────────────────────────────
-- 상태 흐름
--   PURCHASED  결제 완료, 공급사 발급 전
--   ISSUED     공급사 발급 완료 · 당사 보관 중 (구매자에게도 코드 미노출)
--   LINKED     보물/드롭에 연결됨
--   DELIVERED  수령자에게 지급 완료 (보관 종료)
--   RECLAIMED  보관 만료로 구매자에게 귀속 → 게임 재사용 불가
--   CANCELLED  주문 취소·환불
--
-- 재사용 금지 규칙: reclaimed_at IS NOT NULL 이면 linked_ref_* 설정을
-- 금지한다. DB 레벨로도 막기 위해 트리거 대신 애플리케이션에서 검증하고,
-- 아래 KEY 로 조회를 싸게 만든다.
CREATE TABLE IF NOT EXISTS gifticon_vouchers (
    id                 BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
    uuid               CHAR(36)     NOT NULL,
    order_id           BIGINT       NOT NULL,
    product_id         BIGINT       NOT NULL,
    buyer_user_id      BIGINT       NOT NULL,
    recipient_user_id  BIGINT       NULL COMMENT '실제 수령자. 지급 전에는 NULL',
    status             VARCHAR(20)  NOT NULL DEFAULT 'PURCHASED',
    supplier_issue_id  VARCHAR(100) NULL COMMENT '공급사 발급 거래번호. 재발급 멱등 키',
    coupon_code_enc    VARBINARY(512) NULL COMMENT '쿠폰번호 암호화 저장. 평문 저장 금지',
    coupon_image_url   VARCHAR(500) NULL,
    linked_ref_type    VARCHAR(20)  NULL COMMENT 'TREASURE / DROP',
    linked_ref_id      BIGINT       NULL,
    custody_expires_at DATETIME(6)  NULL COMMENT '이 시각까지 미수령이면 구매자 귀속',
    voucher_expires_at DATETIME(6)  NULL COMMENT '기프티콘 자체 유효기간',
    issued_at          DATETIME(6)  NULL,
    linked_at          DATETIME(6)  NULL,
    delivered_at       DATETIME(6)  NULL,
    reclaimed_at       DATETIME(6)  NULL COMMENT '구매자 귀속 시각. 설정되면 게임 재사용 불가',
    cancelled_at       DATETIME(6)  NULL,
    created_at         DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at         DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    UNIQUE KEY uq_gifticon_vouchers_uuid (uuid),
    UNIQUE KEY uq_gifticon_vouchers_issue (supplier_issue_id),
    KEY idx_gifticon_vouchers_order (order_id),
    KEY idx_gifticon_vouchers_buyer (buyer_user_id),
    KEY idx_gifticon_vouchers_recipient (recipient_user_id),
    KEY idx_gifticon_vouchers_status (status),
    KEY idx_gifticon_vouchers_link (linked_ref_type, linked_ref_id),
    KEY idx_gifticon_vouchers_custody (status, custody_expires_at),
    CONSTRAINT fk_gifticon_vouchers_order     FOREIGN KEY (order_id)          REFERENCES gifticon_orders(id),
    CONSTRAINT fk_gifticon_vouchers_product   FOREIGN KEY (product_id)        REFERENCES gifticon_products(id),
    CONSTRAINT fk_gifticon_vouchers_buyer     FOREIGN KEY (buyer_user_id)     REFERENCES users(id),
    CONSTRAINT fk_gifticon_vouchers_recipient FOREIGN KEY (recipient_user_id) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='기프티콘 보관/지급 내역(에스크로)';

-- ── 보관 상태 변경 이력 ───────────────────────────────────────────────
-- "사용 추적"이 이 구조의 목적이므로 상태 전이를 전부 남긴다.
-- 분쟁(수령 못 했다 / 이미 썼다)이 생기면 이 테이블이 근거가 된다.
CREATE TABLE IF NOT EXISTS gifticon_voucher_events (
    id          BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
    voucher_id  BIGINT       NOT NULL,
    from_status VARCHAR(20)  NULL,
    to_status   VARCHAR(20)  NOT NULL,
    actor_type  VARCHAR(20)  NOT NULL DEFAULT 'SYSTEM' COMMENT 'USER / ADMIN / SYSTEM / SUPPLIER',
    actor_id    BIGINT       NULL,
    reason      VARCHAR(255) NULL,
    created_at  DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    KEY idx_voucher_events_voucher (voucher_id, created_at),
    CONSTRAINT fk_voucher_events_voucher FOREIGN KEY (voucher_id) REFERENCES gifticon_vouchers(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='기프티콘 상태 전이 이력';

-- ── 포인트 원장 (MVP 미노출, 스키마만 유지) ───────────────────────────
-- users.point_balance 의 근거 원장. 앱에는 노출하지 않지만
-- 나중에 기능을 켤 때 이력이 끊기지 않도록 지금 만들어 둔다.
CREATE TABLE IF NOT EXISTS points_ledger (
    id            BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id       BIGINT       NOT NULL,
    direction     VARCHAR(10)  NOT NULL COMMENT 'EARN / SPEND / EXPIRE',
    amount        BIGINT       NOT NULL,
    balance_after BIGINT       NOT NULL,
    reason        VARCHAR(100) NULL,
    ref_type      VARCHAR(30)  NULL,
    ref_id        BIGINT       NULL,
    expires_at    DATETIME(6)  NULL COMMENT '적립분 소멸 예정 시각',
    created_at    DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    KEY idx_points_ledger_user (user_id, created_at),
    KEY idx_points_ledger_expires (expires_at),
    CONSTRAINT fk_points_ledger_user FOREIGN KEY (user_id) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='포인트 지급/차감 원장(MVP 미사용)';
