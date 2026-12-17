-- =============================================================================
-- V9 增量迁移：为社区调度员 DISPATCHER 授予用户管理权限（system:user:list/create/update/delete）
-- 说明：
--   1. 全脚本幂等，通过 role_code 与 perm_code 关联，禁止硬编码 ID；
--   2. 权限开放后由服务端 SysUserService 严格限定仅可管理本社区 WORKER/ELDER/FAMILY。
-- =============================================================================

USE `elderly_care_db`;

SET NAMES utf8mb4;

INSERT IGNORE INTO `sys_role_permission` (`role_id`, `permission_id`)
SELECT r.`id`, p.`id`
FROM `sys_role` r
INNER JOIN `sys_permission` p
    ON p.`perm_code` IN (
        'system:user:list',
        'system:user:create',
        'system:user:update',
        'system:user:delete'
    )
WHERE r.`role_code` = 'DISPATCHER'
  AND r.`deleted` = 0
  AND p.`deleted` = 0;
