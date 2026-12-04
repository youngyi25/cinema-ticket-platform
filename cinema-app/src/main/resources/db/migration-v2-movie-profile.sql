-- Additive migration for complete movie profile and uploaded posters.
-- Run once against an existing cinema database. Back up the database first.

ALTER TABLE movie
  ADD COLUMN genre VARCHAR(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL COMMENT '影片类型' AFTER duration_minutes,
  ADD COLUMN language VARCHAR(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL COMMENT '影片语言' AFTER genre,
  ADD COLUMN country VARCHAR(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL COMMENT '制片国家或地区' AFTER language,
  ADD COLUMN rating DECIMAL(3,1) NULL COMMENT '展示评分 0-10' AFTER country,
  ADD COLUMN synopsis VARCHAR(1000) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL COMMENT '剧情简介' AFTER rating;
