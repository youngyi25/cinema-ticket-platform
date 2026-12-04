-- Additive migration for non-rectangular hall layouts.
-- Historical seats referenced by orders or tickets stay in place but can be
-- disabled without appearing in the current seat map or sellable inventory.
-- Run once against an existing cinema database. Back up the database first.

ALTER TABLE seat
  ADD COLUMN active TINYINT NOT NULL DEFAULT 1
    COMMENT '1当前可售 0历史停用' AFTER area_code;
