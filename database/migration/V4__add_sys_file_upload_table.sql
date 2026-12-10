-- =============================================================================
-- V4：新增服务凭证文件上传元数据与上传者归属持久化表（A6 整改）
-- 说明：仅通过增量迁移新增第 22 张表，不修改 database/schema.sql 既有 21 张基线表
-- =============================================================================

USE `elderly_care_db`;

CREATE TABLE IF NOT EXISTS `sys_file_upload` (
    `id`               BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '上传记录主键ID',
    `file_key`         VARCHAR(64)     NOT NULL COMMENT '服务端生成的32位UUID不可枚举文件标识',
    `uploader_user_id` BIGINT UNSIGNED NOT NULL COMMENT '上传人用户ID（关联 sys_user.id）',
    `relative_path`    VARCHAR(255)    NOT NULL COMMENT '相对上传根目录路径（yyyyMMdd/uuid.ext，严禁存储服务器绝对路径）',
    `content_type`     VARCHAR(64)     NOT NULL COMMENT '实测图片 MIME 类型（image/jpeg、image/png、image/webp）',
    `file_size`        BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '文件字节大小（上限 5MB）',
    `biz_type`         VARCHAR(32)     NULL     DEFAULT 'EXECUTION_CHECKIN' COMMENT '业务归属类型',
    `biz_id`           BIGINT UNSIGNED NULL     DEFAULT NULL COMMENT '关联业务主键ID（签到绑定后回填 service_order.id）',
    `create_time`      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `deleted`          TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除标记：0-未删，1-已删',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_file_upload_key` (`file_key`),
    KEY `idx_file_upload_uploader` (`uploader_user_id`, `deleted`),
    KEY `idx_file_upload_biz` (`biz_type`, `biz_id`, `deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='服务凭证文件上传元数据与上传者归属表（V4 增量表）';
