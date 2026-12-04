-- Additive migration for editable physical screen dimensions.
ALTER TABLE hall
    ADD COLUMN screen_width_meters DECIMAL(5,2) NOT NULL DEFAULT 16.00 COMMENT '银幕宽度，单位米',
    ADD COLUMN screen_height_meters DECIMAL(5,2) NOT NULL DEFAULT 7.00 COMMENT '银幕高度，单位米';
