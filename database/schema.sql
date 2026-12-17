-- =============================================================================
-- 颐邻云 —— 社区养老服务管理系统 MySQL 8.0 数据库建表脚本
-- 说明：共包含 23 张核心业务表，采用模块化单体设计，支持逻辑删除与审计时间字段
-- =============================================================================

CREATE DATABASE IF NOT EXISTS `elderly_care_db`
    DEFAULT CHARACTER SET utf8mb4
    DEFAULT COLLATE utf8mb4_0900_ai_ci;

USE `elderly_care_db`;

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

-- -----------------------------------------------------------------------------
-- 1. 社区信息表
-- -----------------------------------------------------------------------------
DROP TABLE IF EXISTS `community_info`;
CREATE TABLE `community_info` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `community_code` VARCHAR(32) NOT NULL COMMENT '社区唯一编码',
    `community_name` VARCHAR(100) NOT NULL COMMENT '社区名称',
    `province` VARCHAR(50) NOT NULL DEFAULT '' COMMENT '省份',
    `city` VARCHAR(50) NOT NULL DEFAULT '' COMMENT '城市',
    `district` VARCHAR(50) NOT NULL DEFAULT '' COMMENT '区县',
    `address` VARCHAR(255) NOT NULL DEFAULT '' COMMENT '详细地址',
    `contact_name` VARCHAR(50) NOT NULL DEFAULT '' COMMENT '社区负责人姓名',
    `contact_phone` VARCHAR(20) NOT NULL DEFAULT '' COMMENT '社区联系电话',
    `status` TINYINT NOT NULL DEFAULT 1 COMMENT '状态：1-启用，0-停用',
    `remark` VARCHAR(255) DEFAULT NULL COMMENT '备注',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `deleted` TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除：0-未删除，1-已删除',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_community_code` (`community_code`),
    KEY `idx_community_status` (`status`, `deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='社区基础信息表';

-- -----------------------------------------------------------------------------
-- 2. 系统用户表
-- -----------------------------------------------------------------------------
DROP TABLE IF EXISTS `sys_user`;
CREATE TABLE `sys_user` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '用户ID',
    `username` VARCHAR(50) NOT NULL COMMENT '登录账号',
    `password_hash` VARCHAR(100) NOT NULL COMMENT 'BCrypt 密码哈希',
    `real_name` VARCHAR(50) NOT NULL COMMENT '真实姓名/昵称',
    `phone` VARCHAR(20) DEFAULT NULL COMMENT '联系手机号',
    `gender` TINYINT NOT NULL DEFAULT 0 COMMENT '性别：0-未知，1-男，2-女',
    `avatar_url` VARCHAR(255) DEFAULT NULL COMMENT '头像地址',
    `community_id` BIGINT UNSIGNED DEFAULT NULL COMMENT '所属社区ID（系统管理员可为空）',
    `user_type` VARCHAR(20) NOT NULL DEFAULT 'ELDER' COMMENT '账号业务分类：ADMIN/DISPATCHER/WORKER/ELDER/FAMILY',
    `status` TINYINT NOT NULL DEFAULT 1 COMMENT '账号状态：1-启用，0-禁用',
    `token_version` INT NOT NULL DEFAULT 0 COMMENT '令牌版本号，改密/重置/禁用递增以全局失效旧JWT',
    `last_login_time` DATETIME DEFAULT NULL COMMENT '最后登录时间',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `deleted` TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除：0-未删除，1-已删除',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_sys_user_username` (`username`),
    KEY `idx_sys_user_community` (`community_id`),
    KEY `idx_sys_user_type_status` (`user_type`, `status`, `deleted`),
    CONSTRAINT `fk_sys_user_community` FOREIGN KEY (`community_id`) REFERENCES `community_info` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='系统用户表';

-- -----------------------------------------------------------------------------
-- 3. 角色表
-- -----------------------------------------------------------------------------
DROP TABLE IF EXISTS `sys_role`;
CREATE TABLE `sys_role` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '角色ID',
    `role_code` VARCHAR(32) NOT NULL COMMENT '角色编码（如 ADMIN/DISPATCHER/WORKER/ELDER/FAMILY）',
    `role_name` VARCHAR(50) NOT NULL COMMENT '角色名称',
    `data_scope` VARCHAR(32) NOT NULL DEFAULT 'SELF' COMMENT '数据范围：ALL/COMMUNITY/SELF/FAMILY_ELDER',
    `description` VARCHAR(255) DEFAULT NULL COMMENT '角色描述',
    `is_builtin` TINYINT NOT NULL DEFAULT 0 COMMENT '是否系统内置：1-是，0-否',
    `status` TINYINT NOT NULL DEFAULT 1 COMMENT '状态：1-启用，0-停用',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `deleted` TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除：0-未删除，1-已删除',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_sys_role_code` (`role_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='系统角色表';

-- -----------------------------------------------------------------------------
-- 4. 权限表
-- -----------------------------------------------------------------------------
DROP TABLE IF EXISTS `sys_permission`;
CREATE TABLE `sys_permission` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '权限ID',
    `parent_id` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '父权限ID（顶级为0）',
    `perm_code` VARCHAR(64) NOT NULL COMMENT '权限标识码（如 system:user:list）',
    `perm_name` VARCHAR(64) NOT NULL COMMENT '权限名称',
    `perm_type` VARCHAR(16) NOT NULL DEFAULT 'BUTTON' COMMENT '权限类型：MENU/BUTTON/API',
    `route_path` VARCHAR(128) DEFAULT NULL COMMENT '前端路由路径',
    `sort_order` INT NOT NULL DEFAULT 0 COMMENT '排序号',
    `status` TINYINT NOT NULL DEFAULT 1 COMMENT '状态：1-启用，0-停用',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `deleted` TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除：0-未删除，1-已删除',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_sys_perm_code` (`perm_code`),
    KEY `idx_sys_perm_parent` (`parent_id`, `sort_order`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='系统权限表';

-- -----------------------------------------------------------------------------
-- 5. 用户-角色关联表
-- -----------------------------------------------------------------------------
DROP TABLE IF EXISTS `sys_user_role`;
CREATE TABLE `sys_user_role` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `user_id` BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
    `role_id` BIGINT UNSIGNED NOT NULL COMMENT '角色ID',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_role` (`user_id`, `role_id`),
    KEY `idx_ur_role_id` (`role_id`),
    CONSTRAINT `fk_ur_user` FOREIGN KEY (`user_id`) REFERENCES `sys_user` (`id`),
    CONSTRAINT `fk_ur_role` FOREIGN KEY (`role_id`) REFERENCES `sys_role` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户角色关联表';

-- -----------------------------------------------------------------------------
-- 6. 角色-权限关联表
-- -----------------------------------------------------------------------------
DROP TABLE IF EXISTS `sys_role_permission`;
CREATE TABLE `sys_role_permission` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `role_id` BIGINT UNSIGNED NOT NULL COMMENT '角色ID',
    `permission_id` BIGINT UNSIGNED NOT NULL COMMENT '权限ID',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_role_perm` (`role_id`, `permission_id`),
    KEY `idx_rp_perm_id` (`permission_id`),
    CONSTRAINT `fk_rp_role` FOREIGN KEY (`role_id`) REFERENCES `sys_role` (`id`),
    CONSTRAINT `fk_rp_perm` FOREIGN KEY (`permission_id`) REFERENCES `sys_permission` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='角色权限关联表';

-- -----------------------------------------------------------------------------
-- 7. 操作日志表
-- -----------------------------------------------------------------------------
DROP TABLE IF EXISTS `sys_operation_log`;
CREATE TABLE `sys_operation_log` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '日志ID',
    `user_id` BIGINT UNSIGNED DEFAULT NULL COMMENT '操作人用户ID',
    `username` VARCHAR(50) DEFAULT NULL COMMENT '操作人账号',
    `module` VARCHAR(50) NOT NULL COMMENT '所属模块',
    `action` VARCHAR(100) NOT NULL COMMENT '操作描述',
    `request_method` VARCHAR(16) NOT NULL COMMENT 'HTTP方法',
    `request_uri` VARCHAR(255) NOT NULL COMMENT '请求URI',
    `client_ip` VARCHAR(64) DEFAULT NULL COMMENT '客户端IP',
    `cost_ms` BIGINT NOT NULL DEFAULT 0 COMMENT '耗时(毫秒)',
    `success` TINYINT NOT NULL DEFAULT 1 COMMENT '是否成功：1-成功，0-失败',
    `error_message` VARCHAR(500) DEFAULT NULL COMMENT '失败摘要',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '操作时间',
    PRIMARY KEY (`id`),
    KEY `idx_oplog_user_time` (`user_id`, `create_time`),
    KEY `idx_oplog_module_time` (`module`, `create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='系统操作审计日志表';

-- -----------------------------------------------------------------------------
-- 8. 通知消息表
-- -----------------------------------------------------------------------------
DROP TABLE IF EXISTS `sys_notification`;
CREATE TABLE `sys_notification` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '通知ID',
    `receiver_user_id` BIGINT UNSIGNED NOT NULL COMMENT '接收用户ID',
    `notify_type` VARCHAR(32) NOT NULL COMMENT '通知类型：ORDER/DISPATCH/EMERGENCY/SYSTEM',
    `title` VARCHAR(120) NOT NULL COMMENT '通知标题',
    `content` VARCHAR(500) NOT NULL COMMENT '通知正文',
    `biz_id` BIGINT UNSIGNED DEFAULT NULL COMMENT '关联业务主键ID',
    `is_read` TINYINT NOT NULL DEFAULT 0 COMMENT '是否已读：0-未读，1-已读',
    `read_time` DATETIME DEFAULT NULL COMMENT '阅读时间',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `deleted` TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除：0-未删除，1-已删除',
    PRIMARY KEY (`id`),
    KEY `idx_notify_receiver_read` (`receiver_user_id`, `is_read`, `deleted`),
    KEY `idx_notify_user_read_time` (`receiver_user_id`, `deleted`, `is_read`, `create_time`),
    KEY `idx_notify_user_biz_time` (`receiver_user_id`, `biz_id`, `create_time`),
    CONSTRAINT `fk_notify_user` FOREIGN KEY (`receiver_user_id`) REFERENCES `sys_user` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='站内通知消息表';

-- -----------------------------------------------------------------------------
-- 9. 老人档案表
-- -----------------------------------------------------------------------------
DROP TABLE IF EXISTS `elder_profile`;
CREATE TABLE `elder_profile` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '老人档案ID',
    `user_id` BIGINT UNSIGNED DEFAULT NULL COMMENT '关联登录账号ID（可为空，由社工代建档案）',
    `community_id` BIGINT UNSIGNED NOT NULL COMMENT '所属社区ID',
    `elder_code` VARCHAR(32) NOT NULL COMMENT '档案编号',
    `name` VARCHAR(50) NOT NULL COMMENT '老人姓名',
    `gender` TINYINT NOT NULL DEFAULT 1 COMMENT '性别：1-男，2-女',
    `birth_date` DATE DEFAULT NULL COMMENT '出生日期',
    `id_card_masked` VARCHAR(32) DEFAULT NULL COMMENT '脱敏证件号（仅展示首尾）',
    `phone` VARCHAR(20) DEFAULT NULL COMMENT '联系电话',
    `address` VARCHAR(255) NOT NULL DEFAULT '' COMMENT '居住详细地址',
    `living_status` VARCHAR(32) NOT NULL DEFAULT 'WITH_FAMILY' COMMENT '居住情况：ALONE-独居/COUPLE-老两口/WITH_FAMILY-与子女同住',
    `care_level` VARCHAR(32) NOT NULL DEFAULT 'SELF_CARE' COMMENT '辅助照护等级：SELF_CARE/MILD/MODERATE/SEVERE',
    `health_tags` VARCHAR(255) DEFAULT NULL COMMENT '生活照护关注标签（非医疗诊断）',
    `emergency_contact_name` VARCHAR(50) DEFAULT NULL COMMENT '紧急联系人姓名',
    `emergency_contact_phone` VARCHAR(20) DEFAULT NULL COMMENT '紧急联系人电话',
    `status` TINYINT NOT NULL DEFAULT 1 COMMENT '档案状态：1-在管，0-停用',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `deleted` TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除：0-未删除，1-已删除',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_elder_code` (`elder_code`),
    UNIQUE KEY `uk_elder_user_id` (`user_id`),
    KEY `idx_elder_community` (`community_id`, `care_level`, `deleted`),
    CONSTRAINT `fk_elder_user` FOREIGN KEY (`user_id`) REFERENCES `sys_user` (`id`),
    CONSTRAINT `fk_elder_community` FOREIGN KEY (`community_id`) REFERENCES `community_info` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='老年人基础信息档案表';

-- -----------------------------------------------------------------------------
-- 10. 家属关系表
-- -----------------------------------------------------------------------------
DROP TABLE IF EXISTS `family_relation`;
CREATE TABLE `family_relation` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `elder_id` BIGINT UNSIGNED NOT NULL COMMENT '老人档案ID',
    `family_user_id` BIGINT UNSIGNED NOT NULL COMMENT '家属用户ID',
    `relation_type` VARCHAR(32) NOT NULL COMMENT '关系类型：SON/DAUGHTER/SPOUSE/OTHER',
    `is_primary` TINYINT NOT NULL DEFAULT 0 COMMENT '是否第一联系人：1-是，0-否',
    `bind_status` VARCHAR(20) NOT NULL DEFAULT 'PENDING' COMMENT '绑定审核状态：PENDING/APPROVED/REJECTED',
    `reviewer_id` BIGINT UNSIGNED DEFAULT NULL COMMENT '审核人员用户ID',
    `review_remark` VARCHAR(255) DEFAULT NULL COMMENT '审核备注',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `deleted` TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除：0-未删除，1-已删除',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_elder_family` (`elder_id`, `family_user_id`),
    KEY `idx_fr_family_status` (`family_user_id`, `bind_status`, `deleted`),
    CONSTRAINT `fk_fr_elder` FOREIGN KEY (`elder_id`) REFERENCES `elder_profile` (`id`),
    CONSTRAINT `fk_fr_family_user` FOREIGN KEY (`family_user_id`) REFERENCES `sys_user` (`id`),
    CONSTRAINT `fk_fr_reviewer` FOREIGN KEY (`reviewer_id`) REFERENCES `sys_user` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='老人与家属关系绑定表';

-- -----------------------------------------------------------------------------
-- 11. 养老服务需求辅助评估表（非医学诊断）
-- -----------------------------------------------------------------------------
DROP TABLE IF EXISTS `need_assessment`;
CREATE TABLE `need_assessment` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '评估ID',
    `elder_id` BIGINT UNSIGNED NOT NULL COMMENT '老人档案ID',
    `assessor_user_id` BIGINT UNSIGNED NOT NULL COMMENT '评估执行人用户ID',
    `adl_score` INT NOT NULL DEFAULT 100 COMMENT '日常活动辅助自理分(0-100)',
    `living_risk_score` INT NOT NULL DEFAULT 0 COMMENT '居家环境照护需求分(0-50)',
    `social_support_score` INT NOT NULL DEFAULT 0 COMMENT '陪伴与社交支持需求分(0-50)',
    `suggested_level` VARCHAR(32) NOT NULL COMMENT '建议服务分级：LEVEL_1_LIGHT/LEVEL_2_MEDIUM/LEVEL_3_INTENSIVE',
    `recommended_services` VARCHAR(255) DEFAULT NULL COMMENT '建议服务项目标签（逗号分隔）',
    `assessment_note` VARCHAR(500) DEFAULT NULL COMMENT '辅助评估说明（仅作社区服务参考，非医学诊断）',
    `assessed_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '评估时间',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `deleted` TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除：0-未删除，1-已删除',
    PRIMARY KEY (`id`),
    KEY `idx_assess_elder_time` (`elder_id`, `assessed_at`),
    CONSTRAINT `fk_assess_elder` FOREIGN KEY (`elder_id`) REFERENCES `elder_profile` (`id`),
    CONSTRAINT `fk_assess_user` FOREIGN KEY (`assessor_user_id`) REFERENCES `sys_user` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='社区养老需求辅助评估表';

-- -----------------------------------------------------------------------------
-- 12. 服务技能表
-- -----------------------------------------------------------------------------
DROP TABLE IF EXISTS `service_skill`;
CREATE TABLE `service_skill` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '技能ID',
    `skill_code` VARCHAR(32) NOT NULL COMMENT '技能唯一编码',
    `skill_name` VARCHAR(64) NOT NULL COMMENT '技能名称',
    `description` VARCHAR(255) DEFAULT NULL COMMENT '技能描述与资质要求',
    `status` TINYINT NOT NULL DEFAULT 1 COMMENT '状态：1-启用，0-停用',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `deleted` TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除：0-未删除，1-已删除',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_skill_code` (`skill_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='服务人员技能标签字典表';

-- -----------------------------------------------------------------------------
-- 13. 服务人员表
-- -----------------------------------------------------------------------------
DROP TABLE IF EXISTS `service_staff`;
CREATE TABLE `service_staff` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '服务人员ID',
    `user_id` BIGINT UNSIGNED DEFAULT NULL COMMENT '关联登录账号ID',
    `community_id` BIGINT UNSIGNED NOT NULL COMMENT '所属服务社区ID',
    `staff_code` VARCHAR(32) NOT NULL COMMENT '工号',
    `staff_name` VARCHAR(50) NOT NULL COMMENT '姓名',
    `phone` VARCHAR(20) NOT NULL COMMENT '联系电话',
    `gender` TINYINT NOT NULL DEFAULT 2 COMMENT '性别：1-男，2-女',
    `job_title` VARCHAR(50) NOT NULL DEFAULT '社区养老护理员' COMMENT '岗位名称',
    `work_years` INT NOT NULL DEFAULT 1 COMMENT '从业年限',
    `avg_rating` DECIMAL(3,2) NOT NULL DEFAULT 5.00 COMMENT '综合服务评分(1.00-5.00)',
    `service_status` VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' COMMENT '在岗状态：ACTIVE-在岗/LEAVE-休假/INACTIVE-离岗',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `deleted` TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除：0-未删除，1-已删除',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_staff_code` (`staff_code`),
    UNIQUE KEY `uk_staff_user_id` (`user_id`),
    KEY `idx_staff_community` (`community_id`, `service_status`, `deleted`),
    CONSTRAINT `fk_staff_user` FOREIGN KEY (`user_id`) REFERENCES `sys_user` (`id`),
    CONSTRAINT `fk_staff_community` FOREIGN KEY (`community_id`) REFERENCES `community_info` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='社区服务人员档案表';

-- -----------------------------------------------------------------------------
-- 14. 服务人员-技能关联表
-- -----------------------------------------------------------------------------
DROP TABLE IF EXISTS `staff_skill_rel`;
CREATE TABLE `staff_skill_rel` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `staff_id` BIGINT UNSIGNED NOT NULL COMMENT '服务人员ID',
    `skill_id` BIGINT UNSIGNED NOT NULL COMMENT '技能ID',
    `cert_level` VARCHAR(32) DEFAULT 'STANDARD' COMMENT '技能熟练度/证书级别',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_staff_skill` (`staff_id`, `skill_id`),
    KEY `idx_ssr_skill` (`skill_id`),
    CONSTRAINT `fk_ssr_staff` FOREIGN KEY (`staff_id`) REFERENCES `service_staff` (`id`),
    CONSTRAINT `fk_ssr_skill` FOREIGN KEY (`skill_id`) REFERENCES `service_skill` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='服务人员技能关联表';

-- -----------------------------------------------------------------------------
-- 15. 服务排班表
-- -----------------------------------------------------------------------------
DROP TABLE IF EXISTS `staff_schedule`;
CREATE TABLE `staff_schedule` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '排班ID',
    `staff_id` BIGINT UNSIGNED NOT NULL COMMENT '服务人员ID',
    `community_id` BIGINT UNSIGNED NOT NULL COMMENT '所属社区ID',
    `work_date` DATE NOT NULL COMMENT '排班日期',
    `shift_slot` VARCHAR(20) NOT NULL COMMENT '班次时段：MORNING/AFTERNOON/EVENING',
    `max_orders` INT NOT NULL DEFAULT 2 COMMENT '该时段最大可接单数',
    `booked_orders` INT NOT NULL DEFAULT 0 COMMENT '当前已占单数',
    `schedule_status` VARCHAR(20) NOT NULL DEFAULT 'AVAILABLE' COMMENT '排班状态：AVAILABLE/FULL/OFF',
    `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `deleted` TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除：0-未删除，1-已删除',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_staff_date_slot` (`staff_id`, `work_date`, `shift_slot`),
    KEY `idx_schedule_query` (`community_id`, `work_date`, `shift_slot`, `schedule_status`),
    CONSTRAINT `fk_sched_staff` FOREIGN KEY (`staff_id`) REFERENCES `service_staff` (`id`),
    CONSTRAINT `fk_sched_community` FOREIGN KEY (`community_id`) REFERENCES `community_info` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='服务人员排班表';

-- -----------------------------------------------------------------------------
-- 16. 服务项目表
-- -----------------------------------------------------------------------------
DROP TABLE IF EXISTS `service_item`;
CREATE TABLE `service_item` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '服务项目ID',
    `community_id` BIGINT UNSIGNED DEFAULT NULL COMMENT '适用社区ID（NULL表示全平台通用）',
    `item_code` VARCHAR(32) NOT NULL COMMENT '服务项目编码',
    `item_name` VARCHAR(100) NOT NULL COMMENT '服务项目名称',
    `category` VARCHAR(32) NOT NULL COMMENT '服务分类：MEAL/CLEANING/BATH/ESCORT/REHAB/COMPANION',
    `required_skill_code` VARCHAR(32) DEFAULT NULL COMMENT '所需核心技能编码',
    `duration_minutes` INT NOT NULL DEFAULT 60 COMMENT '标准服务时长（分钟）',
    `price` DECIMAL(10,2) NOT NULL DEFAULT 0.00 COMMENT '参考收费标准（元/次）',
    `subsidy_eligible` TINYINT NOT NULL DEFAULT 1 COMMENT '是否支持社区助老补贴：1-支持，0-不支持',
    `description` VARCHAR(500) DEFAULT NULL COMMENT '服务内容说明',
    `status` TINYINT NOT NULL DEFAULT 1 COMMENT '上架状态：1-上架，0-下架',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `deleted` TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除：0-未删除，1-已删除',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_item_code` (`item_code`),
    KEY `idx_item_cat_status` (`category`, `status`, `deleted`),
    KEY `idx_item_skill` (`required_skill_code`),
    CONSTRAINT `fk_item_community` FOREIGN KEY (`community_id`) REFERENCES `community_info` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='社区养老服务项目表';

-- -----------------------------------------------------------------------------
-- 17. 服务订单表（核心生命周期表）
-- -----------------------------------------------------------------------------
DROP TABLE IF EXISTS `service_order`;
CREATE TABLE `service_order` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '订单ID',
    `order_no` VARCHAR(40) NOT NULL COMMENT '唯一订单编号',
    `community_id` BIGINT UNSIGNED NOT NULL COMMENT '服务所属社区ID',
    `elder_id` BIGINT UNSIGNED NOT NULL COMMENT '被服务老人ID',
    `requester_user_id` BIGINT UNSIGNED NOT NULL COMMENT '预约下单人ID（老人或家属）',
    `service_item_id` BIGINT UNSIGNED NOT NULL COMMENT '服务项目ID',
    `appointment_date` DATE NOT NULL COMMENT '预约日期',
    `appointment_slot` VARCHAR(20) NOT NULL COMMENT '预约时段：MORNING/AFTERNOON/EVENING',
    `service_address` VARCHAR(255) NOT NULL COMMENT '上门服务地址',
    `contact_phone` VARCHAR(20) NOT NULL COMMENT '联系人电话',
    `remark` VARCHAR(500) DEFAULT NULL COMMENT '预约特殊说明',
    `total_amount` DECIMAL(10,2) NOT NULL DEFAULT 0.00 COMMENT '订单参考金额（元）',
    `order_status` VARCHAR(32) NOT NULL DEFAULT 'PENDING_REVIEW' COMMENT '订单生命周期状态：PENDING_REVIEW/REVIEW_REJECTED/PENDING_DISPATCH/DISPATCHED/ACCEPTED/IN_SERVICE/PENDING_CONFIRM/COMPLETED/EVALUATED/CANCELLED',
    `reviewer_id` BIGINT UNSIGNED DEFAULT NULL COMMENT '审核工作人员ID',
    `reviewed_at` DATETIME DEFAULT NULL COMMENT '审核时间',
    `review_remark` VARCHAR(255) DEFAULT NULL COMMENT '审核意见/驳回原因',
    `cancel_reason` VARCHAR(255) DEFAULT NULL COMMENT '取消原因',
    `depart_time` DATETIME DEFAULT NULL COMMENT '服务人员出发时间',
    `depart_lng` DECIMAL(10,7) DEFAULT NULL COMMENT '出发位置经度（可选）',
    `depart_lat` DECIMAL(10,7) DEFAULT NULL COMMENT '出发位置纬度（可选）',
    `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `deleted` TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除：0-未删除，1-已删除',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_order_no` (`order_no`),
    KEY `idx_order_community_status` (`community_id`, `order_status`, `deleted`),
    KEY `idx_order_status_create` (`order_status`, `deleted`, `create_time`),
    KEY `idx_order_community_create` (`community_id`, `deleted`, `create_time`),
    KEY `idx_order_appt_slot` (`community_id`, `appointment_date`, `appointment_slot`),
    KEY `idx_order_create_time` (`create_time`),
    KEY `idx_order_elder` (`elder_id`, `appointment_date`),
    KEY `idx_order_requester` (`requester_user_id`),
    CONSTRAINT `fk_order_community` FOREIGN KEY (`community_id`) REFERENCES `community_info` (`id`),
    CONSTRAINT `fk_order_elder` FOREIGN KEY (`elder_id`) REFERENCES `elder_profile` (`id`),
    CONSTRAINT `fk_order_requester` FOREIGN KEY (`requester_user_id`) REFERENCES `sys_user` (`id`),
    CONSTRAINT `fk_order_item` FOREIGN KEY (`service_item_id`) REFERENCES `service_item` (`id`),
    CONSTRAINT `fk_order_reviewer` FOREIGN KEY (`reviewer_id`) REFERENCES `sys_user` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='养老服务订单主表';

-- -----------------------------------------------------------------------------
-- 18. 派单记录表
-- -----------------------------------------------------------------------------
DROP TABLE IF EXISTS `order_dispatch`;
CREATE TABLE `order_dispatch` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '派单记录ID',
    `order_id` BIGINT UNSIGNED NOT NULL COMMENT '关联服务订单ID',
    `staff_id` BIGINT UNSIGNED NOT NULL COMMENT '指派服务人员ID',
    `schedule_id` BIGINT UNSIGNED DEFAULT NULL COMMENT '占用排班ID',
    `dispatcher_user_id` BIGINT UNSIGNED NOT NULL COMMENT '派单操作人ID',
    `recommend_score` DECIMAL(5,2) DEFAULT NULL COMMENT '系统推荐匹配分（预留推荐派单算法分值）',
    `dispatch_status` VARCHAR(20) NOT NULL DEFAULT 'PENDING_ACCEPT' COMMENT '派单状态：PENDING_ACCEPT/ACCEPTED/REJECTED/REASSIGNED/CANCELLED',
    `dispatched_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '派单时间',
    `responded_at` DATETIME DEFAULT NULL COMMENT '接单/拒单响应时间',
    `reject_reason` VARCHAR(255) DEFAULT NULL COMMENT '拒单原因',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `deleted` TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除：0-未删除，1-已删除',
    PRIMARY KEY (`id`),
    KEY `idx_dispatch_order` (`order_id`, `dispatch_status`),
    KEY `idx_dispatch_staff` (`staff_id`, `dispatch_status`),
    KEY `idx_dispatch_status_time` (`dispatch_status`, `deleted`, `dispatched_at`),
    CONSTRAINT `fk_disp_order` FOREIGN KEY (`order_id`) REFERENCES `service_order` (`id`),
    CONSTRAINT `fk_disp_staff` FOREIGN KEY (`staff_id`) REFERENCES `service_staff` (`id`),
    CONSTRAINT `fk_disp_schedule` FOREIGN KEY (`schedule_id`) REFERENCES `staff_schedule` (`id`),
    CONSTRAINT `fk_disp_user` FOREIGN KEY (`dispatcher_user_id`) REFERENCES `sys_user` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='服务订单派单记录表';

-- -----------------------------------------------------------------------------
-- 19. 服务执行记录表
-- -----------------------------------------------------------------------------
DROP TABLE IF EXISTS `service_execution_record`;
CREATE TABLE `service_execution_record` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '执行记录ID',
    `order_id` BIGINT UNSIGNED NOT NULL COMMENT '服务订单ID',
    `staff_id` BIGINT UNSIGNED NOT NULL COMMENT '执行服务人员ID',
    `check_in_time` DATETIME DEFAULT NULL COMMENT '上门签到时间',
    `check_in_photo_url` VARCHAR(500) DEFAULT NULL COMMENT '上门签到照片访问路径',
    `check_in_lng` DECIMAL(10,7) DEFAULT NULL COMMENT '签到经度',
    `check_in_lat` DECIMAL(10,7) DEFAULT NULL COMMENT '签到纬度',
    `check_out_time` DATETIME DEFAULT NULL COMMENT '服务完成签退时间',
    `service_summary` VARCHAR(1000) DEFAULT NULL COMMENT '服务过程与执行总结',
    `abnormal_note` VARCHAR(500) DEFAULT NULL COMMENT '异常情况补充说明',
    `exec_status` VARCHAR(20) NOT NULL DEFAULT 'IN_PROGRESS' COMMENT '执行状态：IN_PROGRESS/SUBMITTED/CONFIRMED',
    `confirmed_by_user_id` BIGINT UNSIGNED DEFAULT NULL COMMENT '确认人用户ID',
    `confirmed_at` DATETIME DEFAULT NULL COMMENT '用户确认完成时间',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `deleted` TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除：0-未删除，1-已删除',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_exec_order` (`order_id`),
    KEY `idx_exec_staff` (`staff_id`, `exec_status`),
    KEY `idx_exec_checkin_photo` (`check_in_photo_url`(64)),
    CONSTRAINT `fk_exec_order` FOREIGN KEY (`order_id`) REFERENCES `service_order` (`id`),
    CONSTRAINT `fk_exec_staff` FOREIGN KEY (`staff_id`) REFERENCES `service_staff` (`id`),
    CONSTRAINT `fk_exec_confirm_user` FOREIGN KEY (`confirmed_by_user_id`) REFERENCES `sys_user` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='服务执行过程记录表';

-- -----------------------------------------------------------------------------
-- 20. 服务评价表
-- -----------------------------------------------------------------------------
DROP TABLE IF EXISTS `service_evaluation`;
CREATE TABLE `service_evaluation` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '评价ID',
    `order_id` BIGINT UNSIGNED NOT NULL COMMENT '服务订单ID',
    `elder_id` BIGINT UNSIGNED NOT NULL COMMENT '老人档案ID',
    `staff_id` BIGINT UNSIGNED NOT NULL COMMENT '被评价服务人员ID',
    `evaluator_user_id` BIGINT UNSIGNED NOT NULL COMMENT '评价提交人用户ID',
    `overall_score` TINYINT NOT NULL DEFAULT 5 COMMENT '总体满意度(1-5)',
    `punctuality_score` TINYINT NOT NULL DEFAULT 5 COMMENT '准时到达评分(1-5)',
    `attitude_score` TINYINT NOT NULL DEFAULT 5 COMMENT '服务态度评分(1-5)',
    `comment_text` VARCHAR(500) DEFAULT NULL COMMENT '文字评价内容',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '评价时间',
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `deleted` TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除：0-未删除，1-已删除',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_eval_order` (`order_id`),
    KEY `idx_eval_staff` (`staff_id`, `overall_score`),
    KEY `idx_eval_deleted_create` (`deleted`, `create_time`),
    CONSTRAINT `fk_eval_order` FOREIGN KEY (`order_id`) REFERENCES `service_order` (`id`),
    CONSTRAINT `fk_eval_elder` FOREIGN KEY (`elder_id`) REFERENCES `elder_profile` (`id`),
    CONSTRAINT `fk_eval_staff` FOREIGN KEY (`staff_id`) REFERENCES `service_staff` (`id`),
    CONSTRAINT `fk_eval_user` FOREIGN KEY (`evaluator_user_id`) REFERENCES `sys_user` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='服务评价表';

-- -----------------------------------------------------------------------------
-- 21. 紧急事件表（社区人工上报与受理处置）
-- -----------------------------------------------------------------------------
DROP TABLE IF EXISTS `emergency_event`;
CREATE TABLE `emergency_event` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '事件ID',
    `event_no` VARCHAR(40) NOT NULL COMMENT '事件编号',
    `community_id` BIGINT UNSIGNED NOT NULL COMMENT '所属社区ID',
    `elder_id` BIGINT UNSIGNED NOT NULL COMMENT '涉事老人档案ID',
    `reporter_user_id` BIGINT UNSIGNED NOT NULL COMMENT '上报人用户ID',
    `event_type` VARCHAR(32) NOT NULL COMMENT '事件类型：FALL/DISCOMFORT/DEVICE_ALERT/OTHER',
    `severity_level` VARCHAR(16) NOT NULL DEFAULT 'HIGH' COMMENT '紧急程度：LOW/MEDIUM/HIGH',
    `location_text` VARCHAR(255) NOT NULL COMMENT '发生地点描述',
    `description` VARCHAR(500) NOT NULL COMMENT '事件情况说明',
    `event_status` VARCHAR(20) NOT NULL DEFAULT 'REPORTED' COMMENT '处理状态：REPORTED/DISPATCHED/PROCESSING/RESOLVED/FALSE_ALARM',
    `handler_user_id` BIGINT UNSIGNED DEFAULT NULL COMMENT '受理处置工作人员ID',
    `handled_at` DATETIME DEFAULT NULL COMMENT '受理时间',
    `handle_result` VARCHAR(500) DEFAULT NULL COMMENT '社区人工处置过程与结果',
    `resolved_at` DATETIME DEFAULT NULL COMMENT '结案时间',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '上报时间',
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `deleted` TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除：0-未删除，1-已删除',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_emergency_no` (`event_no`),
    KEY `idx_emergency_comm_status` (`community_id`, `event_status`, `deleted`),
    KEY `idx_emergency_elder` (`elder_id`),
    CONSTRAINT `fk_emg_community` FOREIGN KEY (`community_id`) REFERENCES `community_info` (`id`),
    CONSTRAINT `fk_emg_elder` FOREIGN KEY (`elder_id`) REFERENCES `elder_profile` (`id`),
    CONSTRAINT `fk_emg_reporter` FOREIGN KEY (`reporter_user_id`) REFERENCES `sys_user` (`id`),
    CONSTRAINT `fk_emg_handler` FOREIGN KEY (`handler_user_id`) REFERENCES `sys_user` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='紧急事件上报与社区人工处置表';

-- -----------------------------------------------------------------------------
-- 22. 服务凭证文件上传元数据与上传者归属表
-- -----------------------------------------------------------------------------
DROP TABLE IF EXISTS `sys_file_upload`;
CREATE TABLE `sys_file_upload` (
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
    KEY `idx_file_upload_biz` (`biz_type`, `biz_id`, `deleted`),
    CONSTRAINT `fk_file_uploader` FOREIGN KEY (`uploader_user_id`) REFERENCES `sys_user` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='服务凭证文件上传元数据与上传者归属表';

-- -----------------------------------------------------------------------------
-- 23. 用户与社区多对多绑定表（与迁移 V8 保持一致，区域管理员适用）
-- -----------------------------------------------------------------------------
DROP TABLE IF EXISTS `sys_user_community`;
CREATE TABLE `sys_user_community` (
    `id`           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `user_id`      BIGINT UNSIGNED NOT NULL COMMENT '用户ID（关联 sys_user.id）',
    `community_id` BIGINT UNSIGNED NOT NULL COMMENT '社区ID（关联 community_info.id）',
    `create_time`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `deleted`      TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0-未删除，1-已删除',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_community` (`user_id`, `community_id`),
    KEY `idx_uc_community` (`community_id`, `deleted`),
    CONSTRAINT `fk_uc_user` FOREIGN KEY (`user_id`) REFERENCES `sys_user` (`id`),
    CONSTRAINT `fk_uc_community` FOREIGN KEY (`community_id`) REFERENCES `community_info` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户与社区多对多绑定关系表（区域管理员适用）';

SET FOREIGN_KEY_CHECKS = 1;
