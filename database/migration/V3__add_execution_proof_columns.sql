-- =============================================================================
-- V3：为服务执行记录表增加上门签到照片与经纬度凭证字段（任务 28）
-- 说明：仅通过增量迁移扩展列，不修改 database/schema.sql 既有基线表定义
-- =============================================================================

USE `elderly_care_db`;

ALTER TABLE `service_execution_record`
    ADD COLUMN `check_in_photo_url` VARCHAR(500) NULL DEFAULT NULL COMMENT '上门签到照片访问路径',
    ADD COLUMN `check_in_lng` DECIMAL(10, 7) NULL DEFAULT NULL COMMENT '签到经度',
    ADD COLUMN `check_in_lat` DECIMAL(10, 7) NULL DEFAULT NULL COMMENT '签到纬度';
