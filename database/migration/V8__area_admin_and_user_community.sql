-- =============================================================================
-- V8 增量迁移：取消平台超管 ADMIN，引入区域管理员 AREA_ADMIN 及用户-社区多对多绑定表
-- 说明：
--   1. 全脚本幂等，可安全重复执行；
--   2. 原地将内置角色 ADMIN 更新为 AREA_ADMIN（role_id 不变，保留现有用户与基础权限关联）；
--   3. 新建第 23 张表 sys_user_community 记录区域管理员与社区的多对多绑定关系；
--   4. 裁剪 AREA_ADMIN 的角色/权限体系修改权限，仅保留 system:role:list 用于用户管理选角色下拉。
-- =============================================================================

USE `elderly_care_db`;

SET NAMES utf8mb4;

-- 1. sys_role：原地将内置 ADMIN 更新为 AREA_ADMIN（role_id 不变）
UPDATE `sys_role`
SET `role_code`   = 'AREA_ADMIN',
    `role_name`   = '区域管理员',
    `data_scope`  = 'COMMUNITY_SET',
    `description` = '区域管理员，管理绑定的多个社区及其下调度员与业务数据'
WHERE `role_code` = 'ADMIN'
  AND `is_builtin` = 1;

-- 2. 新建 sys_user_community（用户-社区多对多绑定表）
CREATE TABLE IF NOT EXISTS `sys_user_community` (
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

-- 3. sys_user：将历史 ADMIN 账号业务分类同步为 AREA_ADMIN，并同步 admin 默认展示姓名
UPDATE `sys_user`
SET `user_type` = 'AREA_ADMIN'
WHERE `user_type` = 'ADMIN';

UPDATE `sys_user`
SET `real_name` = '区域管理员'
WHERE `username` = 'admin'
  AND `real_name` = '平台管理员';

-- 4. 为既有 admin 账号初始化绑定全部未删除社区
INSERT IGNORE INTO `sys_user_community` (`user_id`, `community_id`)
SELECT u.`id`, c.`id`
FROM `sys_user` u
CROSS JOIN `community_info` c
WHERE u.`username` = 'admin'
  AND u.`deleted` = 0
  AND c.`deleted` = 0;

-- 5. 权限裁剪：移除原平台超管专属的角色/权限体系配置权限，保留 system:role:list
DELETE rp
FROM `sys_role_permission` rp
INNER JOIN `sys_role` r ON rp.`role_id` = r.`id`
INNER JOIN `sys_permission` p ON rp.`permission_id` = p.`id`
WHERE r.`role_code` = 'AREA_ADMIN'
  AND p.`perm_code` IN (
      'system:role:create',
      'system:role:update',
      'system:role:assign',
      'system:role:delete',
      'system:permission:view'
  );
