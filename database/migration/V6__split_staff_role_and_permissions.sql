-- =============================================================================
-- V6 增量迁移：将内置 STAFF 角色拆分为 DISPATCHER（社区调度员）与 WORKER（上门服务人员），
-- 并收口 ADMIN 的一线执行与居民侧操作权限（全脚本幂等可重复执行）
-- =============================================================================

USE `elderly_care_db`;

SET NAMES utf8mb4;

-- 1. 将原内置 STAFF（id=2）演进为 DISPATCHER（社区调度员）
UPDATE `sys_role`
SET `role_code`   = 'DISPATCHER',
    `role_name`   = '社区调度员',
    `data_scope`  = 'COMMUNITY',
    `description` = '社区订单审核、排班调度、老人与需求评估管理及应急处置人员（按本社区隔离）',
    `is_builtin`  = 1,
    `status`      = 1,
    `deleted`     = 0
WHERE `role_code` = 'STAFF' OR `id` = 2;

-- 2. 按 uk_sys_role_code 幂等插入内置 WORKER（上门服务人员），严禁硬编码 id=5 以防覆盖已有自定义角色
INSERT INTO `sys_role` (`role_code`, `role_name`, `data_scope`, `description`, `is_builtin`, `status`, `deleted`)
VALUES ('WORKER', '上门服务人员', 'SELF', '上门护理与服务执行人员，仅查看与执行本人接单任务、本人排班及个人通知', 1, 1, 0)
ON DUPLICATE KEY UPDATE
    `role_name`   = VALUES(`role_name`),
    `data_scope`  = VALUES(`data_scope`),
    `description` = VALUES(`description`),
    `is_builtin`  = 1,
    `status`      = 1,
    `deleted`     = 0;

-- 3. 动态解析角色 ID
SET @admin_role_id      := (SELECT `id` FROM `sys_role` WHERE `role_code` = 'ADMIN' AND `deleted` = 0 LIMIT 1);
SET @dispatcher_role_id := (SELECT `id` FROM `sys_role` WHERE `role_code` = 'DISPATCHER' AND `deleted` = 0 LIMIT 1);
SET @worker_role_id     := (SELECT `id` FROM `sys_role` WHERE `role_code` = 'WORKER' AND `deleted` = 0 LIMIT 1);

-- 4. 迁移一线服务人员账号（关联有效 service_staff 或 username 以 worker 开头，如 worker01/worker02）
UPDATE `sys_user` u
SET u.`user_type` = 'WORKER'
WHERE u.`deleted` = 0
  AND (
      EXISTS (SELECT 1 FROM `service_staff` ss WHERE ss.`user_id` = u.`id` AND ss.`deleted` = 0)
      OR u.`username` LIKE 'worker%'
  );

DELETE ur
FROM `sys_user_role` ur
INNER JOIN `sys_user` u ON ur.`user_id` = u.`id`
WHERE ur.`role_id` = @dispatcher_role_id
  AND u.`deleted` = 0
  AND (
      EXISTS (SELECT 1 FROM `service_staff` ss WHERE ss.`user_id` = u.`id` AND ss.`deleted` = 0)
      OR u.`username` LIKE 'worker%'
  );

INSERT IGNORE INTO `sys_user_role` (`user_id`, `role_id`)
SELECT u.`id`, @worker_role_id
FROM `sys_user` u
WHERE u.`deleted` = 0
  AND @worker_role_id IS NOT NULL
  AND (
      EXISTS (SELECT 1 FROM `service_staff` ss WHERE ss.`user_id` = u.`id` AND ss.`deleted` = 0)
      OR u.`username` LIKE 'worker%'
  );

-- 将剩余原 STAFF 调度账号（如 staff01/staff02）统一更新为 DISPATCHER
UPDATE `sys_user`
SET `user_type` = 'DISPATCHER'
WHERE `deleted` = 0
  AND `user_type` = 'STAFF';

-- 5. 重置 ADMIN 角色权限：收回一线执行与居民侧操作权限，确保其余 34 项管理与监督权限完整
DELETE rp
FROM `sys_role_permission` rp
INNER JOIN `sys_permission` p ON rp.`permission_id` = p.`id`
WHERE rp.`role_id` = @admin_role_id
  AND p.`perm_code` IN (
      'elder:family:apply',
      'order:create',
      'order:cancel',
      'order:execute',
      'order:confirm',
      'order:evaluate',
      'emergency:report'
  );

INSERT IGNORE INTO `sys_role_permission` (`role_id`, `permission_id`)
SELECT @admin_role_id, p.`id`
FROM `sys_permission` p
WHERE @admin_role_id IS NOT NULL
  AND p.`deleted` = 0
  AND p.`perm_code` NOT IN (
      'elder:family:apply',
      'order:create',
      'order:cancel',
      'order:execute',
      'order:confirm',
      'order:evaluate',
      'emergency:report'
  );

-- 6. 重置 DISPATCHER 角色权限：收回 order:execute，补齐社区调度与代确认完工权限（共 25 项）
DELETE rp
FROM `sys_role_permission` rp
INNER JOIN `sys_permission` p ON rp.`permission_id` = p.`id`
WHERE rp.`role_id` = @dispatcher_role_id
  AND p.`perm_code` = 'order:execute';

INSERT IGNORE INTO `sys_role_permission` (`role_id`, `permission_id`)
SELECT @dispatcher_role_id, p.`id`
FROM `sys_permission` p
WHERE @dispatcher_role_id IS NOT NULL
  AND p.`deleted` = 0
  AND p.`perm_code` IN (
      'dashboard:view',
      'elder:manage', 'elder:profile:list', 'elder:profile:write', 'elder:family:review',
      'elder:assessment:view', 'elder:assessment:create',
      'service:manage', 'service:item:list', 'service:item:write',
      'staff:profile:list', 'staff:profile:write', 'staff:schedule:list', 'staff:schedule:write',
      'order:manage', 'order:view', 'order:create', 'order:cancel',
      'order:review', 'order:dispatch', 'order:confirm',
      'emergency:manage', 'emergency:handle', 'notification:view', 'analytics:view'
  );

-- 7. 重置 WORKER 角色权限：仅保留本人排班查看、本人接单订单查看、接单与执行、个人通知（共 4 项）
DELETE FROM `sys_role_permission`
WHERE `role_id` = @worker_role_id;

INSERT IGNORE INTO `sys_role_permission` (`role_id`, `permission_id`)
SELECT @worker_role_id, p.`id`
FROM `sys_permission` p
WHERE @worker_role_id IS NOT NULL
  AND p.`deleted` = 0
  AND p.`perm_code` IN (
      'staff:schedule:list',
      'order:view',
      'order:execute',
      'notification:view'
  );
