-- =============================================================================
-- 颐邻云 —— 社区养老服务管理系统 初始化虚拟测试数据脚本
-- 说明：
--   1. 所有账号、姓名、手机号、证件号、地址均为虚构演示数据，严禁使用真实个人身份信息；
--   2. 所有测试账号统一初始密码：Yilin@2026（使用 Spring Security BCrypt 加密生成）；
--   3. 支持幂等重复导入：导入前按依赖逆序清空全部 21 张业务表数据。
-- =============================================================================

USE `elderly_care_db`;

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

-- -----------------------------------------------------------------------------
-- 清空旧演示数据（保证脚本可重复执行）
-- -----------------------------------------------------------------------------
TRUNCATE TABLE `sys_file_upload`;
TRUNCATE TABLE `sys_user_community`;
TRUNCATE TABLE `sys_operation_log`;
TRUNCATE TABLE `sys_notification`;
TRUNCATE TABLE `emergency_event`;
TRUNCATE TABLE `service_evaluation`;
TRUNCATE TABLE `service_execution_record`;
TRUNCATE TABLE `order_dispatch`;
TRUNCATE TABLE `service_order`;
TRUNCATE TABLE `service_item`;
TRUNCATE TABLE `staff_schedule`;
TRUNCATE TABLE `staff_skill_rel`;
TRUNCATE TABLE `service_staff`;
TRUNCATE TABLE `service_skill`;
TRUNCATE TABLE `need_assessment`;
TRUNCATE TABLE `family_relation`;
TRUNCATE TABLE `elder_profile`;
TRUNCATE TABLE `sys_role_permission`;
TRUNCATE TABLE `sys_user_role`;
TRUNCATE TABLE `sys_permission`;
TRUNCATE TABLE `sys_role`;
TRUNCATE TABLE `sys_user`;
TRUNCATE TABLE `community_info`;

-- -----------------------------------------------------------------------------
-- 1. 社区基础信息表 (community_info)
-- -----------------------------------------------------------------------------
INSERT INTO `community_info`
(`id`, `community_code`, `community_name`, `province`, `city`, `district`, `address`, `contact_name`, `contact_phone`, `status`, `remark`)
VALUES
(1, 'COMM_SUN',  '颐邻·阳光社区', '上海市', '上海市', '浦东新区', '阳光示范路100号社区服务中心', '陈晨', '13800000002', 1, '第一批示范智慧养老社区'),
(2, 'COMM_LAKE', '颐邻·翠湖社区', '上海市', '上海市', '徐汇区',   '翠湖示范路200号社区居家养老驿站', '林琳', '13800000003', 1, '重点适老化改造试点社区');

-- -----------------------------------------------------------------------------
-- 2. 系统角色表 (sys_role)
-- -----------------------------------------------------------------------------
INSERT INTO `sys_role`
(`id`, `role_code`, `role_name`, `data_scope`, `description`, `is_builtin`, `status`)
VALUES
(1, 'AREA_ADMIN', '区域管理员',   'COMMUNITY_SET', '区域管理员，管理绑定的多个社区及其下调度员与业务数据', 1, 1),
(2, 'DISPATCHER', '社区调度员',   'COMMUNITY',    '社区订单审核、排班调度、老人与需求评估管理及应急处置人员（按本社区隔离）', 1, 1),
(3, 'ELDER',      '老年用户',     'SELF',         '社区老年端用户，仅查看与操作本人关联养老服务', 1, 1),
(4, 'FAMILY',     '家属用户',     'FAMILY_ELDER', '老年人家属端用户，绑定审核通过后可代约与监督', 1, 1),
(5, 'WORKER',     '上门服务人员', 'SELF',         '上门护理与服务执行人员，仅查看与执行本人接单任务、本人排班及个人通知', 1, 1);

-- -----------------------------------------------------------------------------
-- 3. 系统权限表 (sys_permission)
-- -----------------------------------------------------------------------------
INSERT INTO `sys_permission`
(`id`, `parent_id`, `perm_code`, `perm_name`, `perm_type`, `route_path`, `sort_order`, `status`)
VALUES
-- 看板与系统管理（第一阶段）
(100, 0,   'dashboard:view',          '运营看板查看',       'MENU',   '/dashboard',               10, 1),
(101, 0,   'system:manage',           '系统管理目录',       'MENU',   '/system',                  20, 1),
(102, 101, 'system:user:list',        '用户列表查询',       'MENU',   '/system/users',            21, 1),
(103, 102, 'system:user:create',      '新增系统用户',       'BUTTON', NULL,                       22, 1),
(104, 102, 'system:user:update',      '修改/启停用户',      'BUTTON', NULL,                       23, 1),
(105, 102, 'system:user:delete',      '删除系统用户',       'BUTTON', NULL,                       24, 1),
(106, 101, 'system:role:list',        '角色列表查询',       'MENU',   '/system/roles',            25, 1),
(107, 106, 'system:role:create',      '新增自定义角色',     'BUTTON', NULL,                       26, 1),
(108, 106, 'system:role:update',      '修改角色信息',       'BUTTON', NULL,                       27, 1),
(109, 106, 'system:role:assign',      '分配角色权限',       'BUTTON', NULL,                       28, 1),
(110, 106, 'system:role:delete',      '删除自定义角色',     'BUTTON', NULL,                       29, 1),
(111, 101, 'system:permission:view',  '权限字典查看',       'API',    NULL,                       30, 1),
(112, 101, 'system:log:list',         '操作审计日志查看',   'MENU',   '/system/logs',             31, 1),

-- 老人与家属域（第二阶段）
(200, 0,   'elder:manage',            '老人与家属管理',     'MENU',   '/elders',                  40, 1),
(201, 200, 'elder:profile:list',      '老人档案查询',       'MENU',   '/elders/profiles',         41, 1),
(202, 200, 'elder:profile:write',     '老人档案维护',       'BUTTON', NULL,                       42, 1),
(203, 200, 'elder:family:apply',      '家属绑定申请',       'API',    NULL,                       43, 1),
(204, 200, 'elder:family:review',     '家属绑定审核',       'BUTTON', NULL,                       44, 1),
(205, 200, 'elder:assessment:view',   '需求评估查看',       'MENU',   '/elders/assessments',      45, 1),
(206, 200, 'elder:assessment:create', '开展需求辅助评估',   'BUTTON', NULL,                       46, 1),

-- 服务与人员排班域（第二阶段）
(300, 0,   'service:manage',          '服务与排班管理',     'MENU',   '/services',                50, 1),
(301, 300, 'service:item:list',       '服务项目浏览',       'MENU',   '/services/items',          51, 1),
(302, 300, 'service:item:write',      '服务项目维护',       'BUTTON', NULL,                       52, 1),
(303, 300, 'staff:profile:list',      '服务人员与技能查询', 'MENU',   '/services/staff',          53, 1),
(304, 300, 'staff:profile:write',     '服务人员与技能维护', 'BUTTON', NULL,                       54, 1),
(305, 300, 'staff:schedule:list',     '人员排班查看',       'MENU',   '/services/schedules',      55, 1),
(306, 300, 'staff:schedule:write',    '人员排班编排',       'BUTTON', NULL,                       56, 1),

-- 服务订单与履约评价闭环（第三阶段）
(400, 0,   'order:manage',            '服务订单管理',       'MENU',   '/orders',                  60, 1),
(401, 400, 'order:view',              '订单查看与进度跟踪', 'MENU',   '/orders/list',             61, 1),
(402, 400, 'order:create',            '提交服务预约',       'API',    NULL,                       62, 1),
(403, 400, 'order:cancel',            '取消待派单订单',     'API',    NULL,                       63, 1),
(404, 400, 'order:review',            '社区订单审核',       'BUTTON', NULL,                       64, 1),
(405, 400, 'order:dispatch',          '辅助推荐与派单改派', 'BUTTON', NULL,                       65, 1),
(406, 400, 'order:execute',           '服务人员接单与执行', 'API',    NULL,                       66, 1),
(407, 400, 'order:confirm',           '用户确认服务完工',   'API',    NULL,                       67, 1),
(408, 400, 'order:evaluate',          '提交服务评价',       'API',    NULL,                       68, 1),

-- 应急处置、通知与统计分析（第四阶段）
(500, 0,   'emergency:manage',        '应急事件处理',       'MENU',   '/emergencies',             70, 1),
(501, 500, 'emergency:report',        '上报紧急求助事件',   'API',    NULL,                       71, 1),
(502, 500, 'emergency:handle',        '社区应急受理与结案', 'BUTTON', NULL,                       72, 1),
(503, 0,   'notification:view',       '站内通知查看与已读', 'API',    NULL,                       80, 1),
(504, 0,   'analytics:view',          '多维运营数据统计',   'MENU',   '/analytics',               90, 1);

-- -----------------------------------------------------------------------------
-- 4. 系统用户表 (sys_user) —— 统一初始密码：Yilin@2026
-- -----------------------------------------------------------------------------
INSERT INTO `sys_user`
(`id`, `username`, `password_hash`, `real_name`, `phone`, `gender`, `avatar_url`, `community_id`, `user_type`, `status`, `last_login_time`)
VALUES
(1, 'admin',    '$2a$10$AU3lY/AbaC0d0cnJm3OeJe.RFfW80Lo6yLZzfvyqH5PQf3UdhDH0C', '区域管理员', '13800000001', 1, NULL, NULL, 'AREA_ADMIN', 1, TIMESTAMP(CURDATE(), '09:00:00')),
(2, 'staff01',  '$2a$10$AU3lY/AbaC0d0cnJm3OeJe.RFfW80Lo6yLZzfvyqH5PQf3UdhDH0C', '陈晨',       '13800000002', 2, NULL, 1,    'DISPATCHER', 1, TIMESTAMP(CURDATE(), '08:45:00')),
(3, 'staff02',  '$2a$10$AU3lY/AbaC0d0cnJm3OeJe.RFfW80Lo6yLZzfvyqH5PQf3UdhDH0C', '林琳',       '13800000003', 2, NULL, 2,    'DISPATCHER', 1, TIMESTAMP(CURDATE() - INTERVAL 1 DAY, '17:30:00')),
(4, 'elder01',  '$2a$10$AU3lY/AbaC0d0cnJm3OeJe.RFfW80Lo6yLZzfvyqH5PQf3UdhDH0C', '周长青',     '13800000004', 1, NULL, 1,    'ELDER',      1, TIMESTAMP(CURDATE(), '08:20:00')),
(5, 'elder02',  '$2a$10$AU3lY/AbaC0d0cnJm3OeJe.RFfW80Lo6yLZzfvyqH5PQf3UdhDH0C', '吴秀芳',     '13800000005', 2, NULL, 2,    'ELDER',      1, TIMESTAMP(CURDATE() - INTERVAL 1 DAY, '16:10:00')),
(6, 'family01', '$2a$10$AU3lY/AbaC0d0cnJm3OeJe.RFfW80Lo6yLZzfvyqH5PQf3UdhDH0C', '周子轩',     '13800000006', 1, NULL, 1,    'FAMILY',     1, TIMESTAMP(CURDATE(), '09:15:00')),
(7, 'worker01', '$2a$10$AU3lY/AbaC0d0cnJm3OeJe.RFfW80Lo6yLZzfvyqH5PQf3UdhDH0C', '赵春梅',     '13800000007', 2, NULL, 1,    'WORKER',     1, TIMESTAMP(CURDATE(), '08:50:00')),
(8, 'worker02', '$2a$10$AU3lY/AbaC0d0cnJm3OeJe.RFfW80Lo6yLZzfvyqH5PQf3UdhDH0C', '孙建华',     '13800000008', 1, NULL, 1,    'WORKER',     1, TIMESTAMP(CURDATE(), '08:55:00'));

-- -----------------------------------------------------------------------------
-- 5. 用户-角色关联表 (sys_user_role)
-- -----------------------------------------------------------------------------
INSERT INTO `sys_user_role` (`user_id`, `role_id`) VALUES
(1, 1),
(2, 2),
(3, 2),
(4, 3),
(5, 3),
(6, 4),
(7, 5),
(8, 5);

-- -----------------------------------------------------------------------------
-- 5.1 用户-社区多对多绑定表 (sys_user_community)
-- -----------------------------------------------------------------------------
INSERT INTO `sys_user_community` (`user_id`, `community_id`) VALUES
(1, 1),
(1, 2);

-- -----------------------------------------------------------------------------
-- 6. 角色-权限关联表 (sys_role_permission)
-- -----------------------------------------------------------------------------
-- AREA_ADMIN(1)：区域治理与绑定社区监管（不含角色体系写操作、一线接单执行与居民侧操作，共 29 项）
INSERT INTO `sys_role_permission` (`role_id`, `permission_id`)
SELECT 1, `id` FROM `sys_permission`
WHERE `id` NOT IN (107, 108, 109, 110, 111, 203, 402, 403, 406, 407, 408, 501);

-- DISPATCHER(2)：看板 + 本社区成员管理(102-105) + 老人与家属业务 + 服务与排班 + 订单审核/派单/代约/代确认 + 应急处置 + 通知 + 统计（不含 order:execute，共 29 项）
INSERT INTO `sys_role_permission` (`role_id`, `permission_id`) VALUES
(2, 100),
(2, 102), (2, 103), (2, 104), (2, 105),
(2, 200), (2, 201), (2, 202), (2, 204), (2, 205), (2, 206),
(2, 300), (2, 301), (2, 302), (2, 303), (2, 304), (2, 305), (2, 306),
(2, 400), (2, 401), (2, 402), (2, 403), (2, 404), (2, 405), (2, 407),
(2, 500), (2, 502), (2, 503), (2, 504);

-- ELDER(3)：本人档案、需求评估查看、服务项目浏览、预约/取消/确认/评价、紧急上报、通知（共 10 项）
INSERT INTO `sys_role_permission` (`role_id`, `permission_id`) VALUES
(3, 201), (3, 205),
(3, 301),
(3, 401), (3, 402), (3, 403), (3, 407), (3, 408),
(3, 501), (3, 503);

-- FAMILY(4)：绑定申请与老人档案评估查看、服务项目浏览、代约/取消/确认/评价、紧急上报、通知（共 11 项）
INSERT INTO `sys_role_permission` (`role_id`, `permission_id`) VALUES
(4, 201), (4, 203), (4, 205),
(4, 301),
(4, 401), (4, 402), (4, 403), (4, 407), (4, 408),
(4, 501), (4, 503);

-- WORKER(5)：本人排班查看、本人接单任务查看、接单与执行、个人通知（共 4 项）
INSERT INTO `sys_role_permission` (`role_id`, `permission_id`) VALUES
(5, 305),
(5, 401), (5, 406),
(5, 503);

-- -----------------------------------------------------------------------------
-- 7. 老年人基础信息档案表 (elder_profile) —— 全部使用虚构信息与脱敏证件号
-- -----------------------------------------------------------------------------
INSERT INTO `elder_profile`
(`id`, `user_id`, `community_id`, `elder_code`, `name`, `gender`, `birth_date`, `id_card_masked`, `phone`, `address`, `living_status`, `care_level`, `health_tags`, `emergency_contact_name`, `emergency_contact_phone`, `status`)
VALUES
(1, 4,    1, 'ELD20260001', '周长青', 1, '1946-05-12', '310101********0001', '13800000004', '阳光社区示范路阳光花园1号楼101室', 'COUPLE',      'MILD',      '低盐清淡饮食,行动略缓',   '周子轩', '13800000006', 1),
(2, 5,    2, 'ELD20260002', '吴秀芳', 2, '1949-09-20', '310101********0002', '13800000005', '翠湖社区示范路翠湖雅苑3号楼202室', 'WITH_FAMILY', 'SELF_CARE', '日常晨练,定期量血压参考', '陈晨',   '13800000002', 1),
(3, NULL, 1, 'ELD20260003', '郑海川', 1, '1941-11-08', '310101********0003', '13800000009', '阳光社区示范路阳光花园5号楼304室', 'ALONE',       'MODERATE',  '高龄独居重点关爱,助浴防滑', '陈晨',   '13800000002', 1);

-- -----------------------------------------------------------------------------
-- 8. 老人与家属关系绑定表 (family_relation)
-- -----------------------------------------------------------------------------
INSERT INTO `family_relation`
(`id`, `elder_id`, `family_user_id`, `relation_type`, `is_primary`, `bind_status`, `reviewer_id`, `review_remark`)
VALUES
(1, 1, 6, 'SON',   1, 'APPROVED', 2,    '已核对户籍与紧急联系人一致，审核通过'),
(2, 3, 6, 'OTHER', 0, 'PENDING',  NULL, NULL);

-- -----------------------------------------------------------------------------
-- 9. 社区养老需求辅助评估表 (need_assessment) —— 仅作社区服务参考，非医学诊断
-- -----------------------------------------------------------------------------
INSERT INTO `need_assessment`
(`id`, `elder_id`, `assessor_user_id`, `adl_score`, `living_risk_score`, `social_support_score`, `suggested_level`, `recommended_services`, `assessment_note`, `assessed_at`)
VALUES
(1, 1, 2, 80, 18, 12, 'LEVEL_1_LIGHT',  'MEAL,CLEANING',       '自理能力良好，建议定期助餐配送及周期性居家保洁（仅作社区服务参考，非医学诊断）', TIMESTAMP(CURDATE() - INTERVAL 7 DAY, '10:00:00')),
(2, 3, 2, 58, 34, 36, 'LEVEL_2_MEDIUM', 'CLEANING,BATH,ESCORT', '高龄独居，建议优先安排安全助浴、陪诊及每周居家照护探访（仅作社区服务参考，非医学诊断）', TIMESTAMP(CURDATE() - INTERVAL 6 DAY, '14:30:00'));

-- -----------------------------------------------------------------------------
-- 10. 服务技能标签字典表 (service_skill)
-- -----------------------------------------------------------------------------
INSERT INTO `service_skill`
(`id`, `skill_code`, `skill_name`, `description`, `status`)
VALUES
(1, 'SKILL_MEAL',   '老年营养配餐与送餐', '熟悉老年饮食禁忌与食品安全卫生规范', 1),
(2, 'SKILL_CLEAN',  '居家适老保洁',       '掌握居家深度清洁及防滑安全整理规范', 1),
(3, 'SKILL_BATH',   '上门助浴照护',       '持初级以上养老护理员证，熟练使用助浴防滑辅具', 1),
(4, 'SKILL_ESCORT', '就医陪诊服务',       '熟悉三甲/社区医院就诊流程与应急沟通陪护', 1),
(5, 'SKILL_REHAB',  '生活康复陪伴协助',   '能够指导基础关节活动训练及安全辅助练习', 1);

-- -----------------------------------------------------------------------------
-- 11. 社区服务人员档案表 (service_staff)
-- -----------------------------------------------------------------------------
INSERT INTO `service_staff`
(`id`, `user_id`, `community_id`, `staff_code`, `staff_name`, `phone`, `gender`, `job_title`, `work_years`, `avg_rating`, `service_status`)
VALUES
(1, 7,    1, 'STF202601', '赵春梅', '13800000007', 2, '高级养老护理员',   6, 5.00, 'ACTIVE'),
(2, 8,    1, 'STF202602', '孙建华', '13800000008', 1, '助浴与陪诊专员',   4, 4.85, 'ACTIVE'),
(3, NULL, 2, 'STF202603', '钱晓敏', '13800000010', 2, '社区康复协助专员', 5, 4.90, 'ACTIVE');

-- -----------------------------------------------------------------------------
-- 12. 服务人员技能关联表 (staff_skill_rel)
-- -----------------------------------------------------------------------------
INSERT INTO `staff_skill_rel` (`staff_id`, `skill_id`, `cert_level`) VALUES
(1, 1, 'SENIOR'),
(1, 2, 'SENIOR'),
(1, 4, 'STANDARD'),
(2, 3, 'SENIOR'),
(2, 4, 'STANDARD'),
(3, 2, 'STANDARD'),
(3, 5, 'SENIOR');

-- -----------------------------------------------------------------------------
-- 13. 服务人员排班表 (staff_schedule)
-- -----------------------------------------------------------------------------
INSERT INTO `staff_schedule`
(`id`, `staff_id`, `community_id`, `work_date`, `shift_slot`, `max_orders`, `booked_orders`, `schedule_status`, `version`)
VALUES
(1, 1, 1, CURDATE() - INTERVAL 1 DAY, 'MORNING',   2, 1, 'AVAILABLE', 1),
(2, 1, 1, CURDATE(),                  'MORNING',   2, 1, 'AVAILABLE', 1),
(3, 2, 1, CURDATE(),                  'AFTERNOON', 1, 1, 'FULL',      1),
(4, 1, 1, CURDATE() + INTERVAL 1 DAY, 'MORNING',   2, 0, 'AVAILABLE', 0),
(5, 2, 1, CURDATE() + INTERVAL 1 DAY, 'AFTERNOON', 2, 0, 'AVAILABLE', 0),
(6, 3, 2, CURDATE() + INTERVAL 1 DAY, 'MORNING',   2, 0, 'AVAILABLE', 0);

-- -----------------------------------------------------------------------------
-- 14. 社区养老服务项目表 (service_item)
-- -----------------------------------------------------------------------------
INSERT INTO `service_item`
(`id`, `community_id`, `item_code`, `item_name`, `category`, `required_skill_code`, `duration_minutes`, `price`, `subsidy_eligible`, `description`, `status`)
VALUES
(1, NULL, 'SRV_MEAL_01',   '长者营养午餐配送', 'MEAL',      'SKILL_MEAL',   30,  25.00,  1, '少油低盐现做套餐，热链送餐上门并确认饮食情况', 1),
(2, NULL, 'SRV_CLEAN_01',  '居家适老保洁护理', 'CLEANING',  'SKILL_CLEAN',  90,  80.00,  1, '居室地面防滑清理、厨房卫生间清洁及物品安全归位', 1),
(3, 1,    'SRV_BATH_01',   '上门安全助浴服务', 'BATH',      'SKILL_BATH',   60,  120.00, 1, '配备便携防滑扶手与测温辅具，协助半失能长者安全洗浴', 1),
(4, NULL, 'SRV_ESCORT_01', '社区医院陪诊协助', 'ESCORT',    'SKILL_ESCORT', 120, 150.00, 0, '全程协助挂号取药、陪同检查及就诊记录反馈家属', 1),
(5, 2,    'SRV_REHAB_01',  '关节活动康复陪伴', 'REHAB',     'SKILL_REHAB',  60,  130.00, 1, '社区非医疗性日常关节伸展指导与安全步态辅助', 1),
(6, NULL, 'SRV_COMP_01',   '居家关怀陪伴读报', 'COMPANION', NULL,           60,  40.00,  1, '心理陪伴聊天、代读报刊与防诈骗知识温馨提醒', 1);

-- -----------------------------------------------------------------------------
-- 15. 养老服务订单主表 (service_order) —— 覆盖完整闭环各关键状态
-- -----------------------------------------------------------------------------
INSERT INTO `service_order`
(`id`, `order_no`, `community_id`, `elder_id`, `requester_user_id`, `service_item_id`, `appointment_date`, `appointment_slot`, `service_address`, `contact_phone`, `remark`, `total_amount`, `order_status`, `reviewer_id`, `reviewed_at`, `review_remark`, `cancel_reason`, `depart_time`, `version`)
VALUES
(1, 'ORD202612070001', 1, 1, 6, 1, CURDATE() - INTERVAL 1 DAY, 'MORNING',   '阳光社区示范路阳光花园1号楼101室', '13800000006', '午餐请少盐、米饭稍软', 25.00,  'EVALUATED',        2,    TIMESTAMP(CURDATE() - INTERVAL 1 DAY, '08:10:00'), '审核通过，安排送餐', NULL, TIMESTAMP(CURDATE() - INTERVAL 1 DAY, '11:00:00'), 4),
(2, 'ORD202612080001', 1, 1, 4, 2, CURDATE(),                  'MORNING',   '阳光社区示范路阳光花园1号楼101室', '13800000004', '重点清洁厨房与阳台防滑垫', 80.00, 'IN_SERVICE',      2,    TIMESTAMP(CURDATE(), '08:15:00'),                  '审核通过', NULL, TIMESTAMP(CURDATE(), '08:45:00'), 3),
(3, 'ORD202612080002', 1, 3, 2, 3, CURDATE(),                  'AFTERNOON', '阳光社区示范路阳光花园5号楼304室', '13800000009', '独居老人电话代约助浴', 120.00, 'DISPATCHED',       2,    TIMESTAMP(CURDATE(), '08:30:00'),                  '审核通过并匹配助浴专员', NULL, NULL, 2),
(4, 'ORD202612090001', 1, 1, 6, 4, CURDATE() + INTERVAL 1 DAY, 'MORNING',   '阳光社区示范路阳光花园1号楼101室', '13800000006', '明日上午社区医院复查取药陪诊', 150.00, 'PENDING_DISPATCH', 2, TIMESTAMP(CURDATE(), '09:00:00'),              '审核通过，待派陪诊人员', NULL, NULL, 1),
(5, 'ORD202612090002', 2, 2, 5, 5, CURDATE() + INTERVAL 1 DAY, 'MORNING',   '翠湖社区示范路翠湖雅苑3号楼202室', '13800000005', '希望安排上午时段康复陪伴', 130.00, 'PENDING_REVIEW',   NULL, NULL,                                              NULL, NULL, NULL, 0);

-- -----------------------------------------------------------------------------
-- 16. 派单记录表 (order_dispatch)
-- -----------------------------------------------------------------------------
INSERT INTO `order_dispatch`
(`id`, `order_id`, `staff_id`, `schedule_id`, `dispatcher_user_id`, `recommend_score`, `dispatch_status`, `dispatched_at`, `responded_at`, `reject_reason`)
VALUES
(1, 1, 1, 1, 2, 96.50, 'ACCEPTED',       TIMESTAMP(CURDATE() - INTERVAL 1 DAY, '08:15:00'), TIMESTAMP(CURDATE() - INTERVAL 1 DAY, '08:20:00'), NULL),
(2, 2, 1, 2, 2, 95.00, 'ACCEPTED',       TIMESTAMP(CURDATE(), '08:20:00'),                  TIMESTAMP(CURDATE(), '08:25:00'),                  NULL),
(3, 3, 2, 3, 2, 91.80, 'PENDING_ACCEPT', TIMESTAMP(CURDATE(), '08:40:00'),                  NULL,                                              NULL);

-- -----------------------------------------------------------------------------
-- 17. 服务执行过程记录表 (service_execution_record)
-- -----------------------------------------------------------------------------
INSERT INTO `service_execution_record`
(`id`, `order_id`, `staff_id`, `check_in_time`, `check_out_time`, `service_summary`, `abnormal_note`, `exec_status`, `confirmed_by_user_id`, `confirmed_at`)
VALUES
(1, 1, 1, TIMESTAMP(CURDATE() - INTERVAL 1 DAY, '11:20:00'), TIMESTAMP(CURDATE() - INTERVAL 1 DAY, '11:48:00'), '已按低盐要求准时送达营养午餐，老人精神状态良好、正常用餐。', NULL, 'CONFIRMED',   6,    TIMESTAMP(CURDATE() - INTERVAL 1 DAY, '12:15:00')),
(2, 2, 1, TIMESTAMP(CURDATE(), '09:05:00'),                  NULL,                                              '已上门签到，正在进行厨房台面清理与卫生间防滑整理。',       NULL, 'IN_PROGRESS', NULL, NULL);

-- -----------------------------------------------------------------------------
-- 18. 服务评价表 (service_evaluation)
-- -----------------------------------------------------------------------------
INSERT INTO `service_evaluation`
(`id`, `order_id`, `elder_id`, `staff_id`, `evaluator_user_id`, `overall_score`, `punctuality_score`, `attitude_score`, `comment_text`)
VALUES
(1, 1, 1, 1, 6, 5, 5, 5, '赵护理员送餐非常准时，态度亲切，还帮忙整理了餐桌，老人非常满意！');

-- -----------------------------------------------------------------------------
-- 19. 紧急事件上报与社区人工处置表 (emergency_event)
-- -----------------------------------------------------------------------------
INSERT INTO `emergency_event`
(`id`, `event_no`, `community_id`, `elder_id`, `reporter_user_id`, `event_type`, `severity_level`, `location_text`, `description`, `event_status`, `handler_user_id`, `handled_at`, `handle_result`, `resolved_at`)
VALUES
(1, 'EMG202612070001', 1, 3, 4, 'FALL',       'HIGH',   '阳光花园5号楼304室客厅', '老人起身时轻微滑倒求助（已社区值班排查）', 'RESOLVED', 2,    TIMESTAMP(CURDATE() - INTERVAL 1 DAY, '15:10:00'), '社区工作人员5分钟内上门核查，老人无外伤，已联系家属并加装防滑垫后结案', TIMESTAMP(CURDATE() - INTERVAL 1 DAY, '15:40:00')),
(2, 'EMG202612080001', 1, 1, 4, 'DISCOMFORT', 'MEDIUM', '阳光花园1号楼101室卧室', '老人自述清晨轻微头晕，请求社区人员上门探访协助联系家属', 'REPORTED', NULL, NULL, NULL, NULL);

-- -----------------------------------------------------------------------------
-- 20. 站内通知消息表 (sys_notification)
-- -----------------------------------------------------------------------------
INSERT INTO `sys_notification`
(`id`, `receiver_user_id`, `notify_type`, `title`, `content`, `biz_id`, `is_read`, `read_time`)
VALUES
(1, 7, 'DISPATCH',  '新服务派单待接单提醒', '订单 ORD202612080001 已由社区派单给您，请及时查看。', 2, 1, TIMESTAMP(CURDATE(), '08:24:00')),
(2, 6, 'ORDER',     '服务完工确认通知',   '您为周长青预约的订单 ORD202612070001 已确认并完成评价。', 1, 1, TIMESTAMP(CURDATE() - INTERVAL 1 DAY, '12:16:00')),
(3, 2, 'EMERGENCY', '社区紧急求助预警',   '阳光社区老人周长青发起紧急求助（EMG202612080001），请立即受理核查！', 2, 0, NULL);

-- -----------------------------------------------------------------------------
-- 21. 系统操作审计日志表 (sys_operation_log)
-- -----------------------------------------------------------------------------
INSERT INTO `sys_operation_log`
(`id`, `user_id`, `username`, `module`, `action`, `request_method`, `request_uri`, `client_ip`, `cost_ms`, `success`, `error_message`)
VALUES
(1, 1, 'admin',   'auth',  '管理员登录系统',           'POST', '/api/v1/auth/login',            '127.0.0.1', 38, 1, NULL),
(2, 2, 'staff01', 'order', '审核通过订单 ORD202612080002', 'PUT',  '/api/v1/orders/3/review',       '127.0.0.1', 26, 1, NULL),
(3, 2, 'staff01', 'order', '辅助派单订单 ORD202612080002', 'POST', '/api/v1/orders/3/dispatch',     '127.0.0.1', 42, 1, NULL);

SET FOREIGN_KEY_CHECKS = 1;
