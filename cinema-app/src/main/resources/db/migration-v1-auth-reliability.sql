-- Additive migration for databases created before session login,
-- durable seat release and refund idempotency were introduced.
-- Run once against an existing cinema database. Back up the database first.

ALTER TABLE member
  ADD COLUMN username VARCHAR(64) NULL AFTER id,
  ADD COLUMN password_hash VARCHAR(100) NULL AFTER username,
  ADD COLUMN role VARCHAR(16) NOT NULL DEFAULT 'USER' AFTER password_hash;

UPDATE member
SET username = CONCAT('member', id),
    password_hash = '$2b$10$pmOCnwQQvzujz/A0J2/59.ATou9s6GGV5nk73YpOSrt0fR/kz.Efq'
WHERE username IS NULL OR password_hash IS NULL;

ALTER TABLE member
  MODIFY COLUMN username VARCHAR(64) NOT NULL,
  MODIFY COLUMN password_hash VARCHAR(100) NOT NULL;

CREATE UNIQUE INDEX uk_member_username ON member (username);

ALTER TABLE `order`
  ADD COLUMN request_id VARCHAR(64) NULL,
  ADD COLUMN pay_no VARCHAR(64) NULL,
  ADD COLUMN paid_at DATETIME NULL,
  ADD COLUMN coupon_id BIGINT NULL;

CREATE UNIQUE INDEX uk_order_request ON `order` (member_id, request_id);

ALTER TABLE payment
  ADD COLUMN member_id BIGINT NULL,
  ADD COLUMN channel_pay_no VARCHAR(64) NULL;

CREATE UNIQUE INDEX uk_channel_pay_no ON payment (channel_pay_no);

ALTER TABLE refund
  ADD COLUMN biz_key VARCHAR(64) NULL;

CREATE UNIQUE INDEX uk_refund_biz_key ON refund (biz_key);

ALTER TABLE refund_record
  ADD COLUMN biz_key VARCHAR(64) NULL;

CREATE UNIQUE INDEX uk_refund_record_biz_key ON refund_record (biz_key);

CREATE TABLE IF NOT EXISTS seat_release_task (
  id            BIGINT PRIMARY KEY AUTO_INCREMENT,
  source_type   VARCHAR(32)  NOT NULL,
  source_id     BIGINT       NOT NULL,
  order_no      VARCHAR(32)  NOT NULL,
  session_id    BIGINT       NOT NULL,
  hall_id       BIGINT       NOT NULL,
  seat_ids      VARCHAR(512) NOT NULL,
  status        TINYINT      NOT NULL DEFAULT 0,
  retries       INT          NOT NULL DEFAULT 0,
  next_retry_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  last_error    VARCHAR(500) NULL,
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_release_task_source (source_type, source_id),
  KEY idx_release_task_due (status, next_retry_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_general_ci;
