-- =============================================================================
-- V7：安全加固、幂等结构补齐与核心复合索引优化迁移脚本
-- 说明：
--   1. 完全幂等，可安全在任意既有环境重复执行；
--   2. 兜底补齐 V3/V4/V5 增量列与表；
--   3. 为 sys_user 增加 token_version 实现全局会话失效；
--   4. 统一 sys_file_upload 排序规则为 utf8mb4_0900_ai_ci 并补充外键；
--   5. 补充定时任务、文件鉴权、看板统计与站内通知所需复合索引。
-- =============================================================================

USE `elderly_care_db`;

DROP PROCEDURE IF EXISTS `sp_apply_v7_hardening`;

DELIMITER $$
CREATE PROCEDURE `sp_apply_v7_hardening`()
BEGIN
    DECLARE v_cnt INT DEFAULT 0;

    -- -------------------------------------------------------------------------
    -- 1. 兜底补齐 V3：service_execution_record 签到凭证字段
    -- -------------------------------------------------------------------------
    SELECT COUNT(*) INTO v_cnt
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'service_execution_record'
      AND COLUMN_NAME = 'check_in_photo_url';
    IF v_cnt = 0 THEN
        ALTER TABLE `service_execution_record`
            ADD COLUMN `check_in_photo_url` VARCHAR(500) NULL DEFAULT NULL COMMENT '上门签到照片访问路径';
    END IF;

    SELECT COUNT(*) INTO v_cnt
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'service_execution_record'
      AND COLUMN_NAME = 'check_in_lng';
    IF v_cnt = 0 THEN
        ALTER TABLE `service_execution_record`
            ADD COLUMN `check_in_lng` DECIMAL(10, 7) NULL DEFAULT NULL COMMENT '签到经度';
    END IF;

    SELECT COUNT(*) INTO v_cnt
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'service_execution_record'
      AND COLUMN_NAME = 'check_in_lat';
    IF v_cnt = 0 THEN
        ALTER TABLE `service_execution_record`
            ADD COLUMN `check_in_lat` DECIMAL(10, 7) NULL DEFAULT NULL COMMENT '签到纬度';
    END IF;

    -- -------------------------------------------------------------------------
    -- 2. 兜底补齐 V5：service_order 出发留痕字段
    -- -------------------------------------------------------------------------
    SELECT COUNT(*) INTO v_cnt
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'service_order'
      AND COLUMN_NAME = 'depart_time';
    IF v_cnt = 0 THEN
        ALTER TABLE `service_order`
            ADD COLUMN `depart_time` DATETIME NULL COMMENT '服务人员出发时间';
    END IF;

    SELECT COUNT(*) INTO v_cnt
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'service_order'
      AND COLUMN_NAME = 'depart_lng';
    IF v_cnt = 0 THEN
        ALTER TABLE `service_order`
            ADD COLUMN `depart_lng` DECIMAL(10, 7) NULL COMMENT '出发位置经度（可选）';
    END IF;

    SELECT COUNT(*) INTO v_cnt
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'service_order'
      AND COLUMN_NAME = 'depart_lat';
    IF v_cnt = 0 THEN
        ALTER TABLE `service_order`
            ADD COLUMN `depart_lat` DECIMAL(10, 7) NULL COMMENT '出发位置纬度（可选）';
    END IF;

    -- -------------------------------------------------------------------------
    -- 3. 兜底补齐 V4：sys_file_upload 表并统一排序规则与外键
    -- -------------------------------------------------------------------------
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
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='服务凭证文件上传元数据与上传者归属表';

    SELECT COUNT(*) INTO v_cnt
    FROM information_schema.TABLES
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'sys_file_upload'
      AND TABLE_COLLATION <> 'utf8mb4_0900_ai_ci';
    IF v_cnt > 0 THEN
        ALTER TABLE `sys_file_upload`
            CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
    END IF;

    SELECT COUNT(*) INTO v_cnt
    FROM information_schema.TABLE_CONSTRAINTS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'sys_file_upload'
      AND CONSTRAINT_NAME = 'fk_file_uploader';
    IF v_cnt = 0 THEN
        DELETE FROM `sys_file_upload`
        WHERE `uploader_user_id` NOT IN (SELECT `id` FROM `sys_user`);

        ALTER TABLE `sys_file_upload`
            ADD CONSTRAINT `fk_file_uploader` FOREIGN KEY (`uploader_user_id`) REFERENCES `sys_user` (`id`);
    END IF;

    -- -------------------------------------------------------------------------
    -- 4. 为 sys_user 新增 token_version（全局会话失效版本号）
    -- -------------------------------------------------------------------------
    SELECT COUNT(*) INTO v_cnt
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'sys_user'
      AND COLUMN_NAME = 'token_version';
    IF v_cnt = 0 THEN
        ALTER TABLE `sys_user`
            ADD COLUMN `token_version` INT NOT NULL DEFAULT 0 COMMENT '令牌版本号，改密/重置/禁用递增以全局失效旧JWT' AFTER `status`;
    END IF;

    -- -------------------------------------------------------------------------
    -- 5. 新增 6 组核心复合索引
    -- -------------------------------------------------------------------------
    SELECT COUNT(*) INTO v_cnt
    FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'order_dispatch'
      AND INDEX_NAME = 'idx_dispatch_status_time';
    IF v_cnt = 0 THEN
        ALTER TABLE `order_dispatch`
            ADD KEY `idx_dispatch_status_time` (`dispatch_status`, `deleted`, `dispatched_at`);
    END IF;

    SELECT COUNT(*) INTO v_cnt
    FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'service_order'
      AND INDEX_NAME = 'idx_order_status_create';
    IF v_cnt = 0 THEN
        ALTER TABLE `service_order`
            ADD KEY `idx_order_status_create` (`order_status`, `deleted`, `create_time`);
    END IF;

    SELECT COUNT(*) INTO v_cnt
    FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'service_order'
      AND INDEX_NAME = 'idx_order_community_create';
    IF v_cnt = 0 THEN
        ALTER TABLE `service_order`
            ADD KEY `idx_order_community_create` (`community_id`, `deleted`, `create_time`);
    END IF;

    SELECT COUNT(*) INTO v_cnt
    FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'service_execution_record'
      AND INDEX_NAME = 'idx_exec_checkin_photo';
    IF v_cnt = 0 THEN
        ALTER TABLE `service_execution_record`
            ADD KEY `idx_exec_checkin_photo` (`check_in_photo_url`(64));
    END IF;

    SELECT COUNT(*) INTO v_cnt
    FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'service_evaluation'
      AND INDEX_NAME = 'idx_eval_deleted_create';
    IF v_cnt = 0 THEN
        ALTER TABLE `service_evaluation`
            ADD KEY `idx_eval_deleted_create` (`deleted`, `create_time`);
    END IF;

    SELECT COUNT(*) INTO v_cnt
    FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'sys_notification'
      AND INDEX_NAME = 'idx_notify_user_read_time';
    IF v_cnt = 0 THEN
        ALTER TABLE `sys_notification`
            ADD KEY `idx_notify_user_read_time` (`receiver_user_id`, `deleted`, `is_read`, `create_time`);
    END IF;

    SELECT COUNT(*) INTO v_cnt
    FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'sys_notification'
      AND INDEX_NAME = 'idx_notify_user_biz_time';
    IF v_cnt = 0 THEN
        ALTER TABLE `sys_notification`
            ADD KEY `idx_notify_user_biz_time` (`receiver_user_id`, `biz_id`, `create_time`);
    END IF;
END$$
DELIMITER ;

CALL `sp_apply_v7_hardening`();
DROP PROCEDURE IF EXISTS `sp_apply_v7_hardening`;
