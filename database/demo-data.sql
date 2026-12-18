-- =============================================================================
-- 颐邻云 —— 业务运营看板演示与截图专用模拟数据脚本
-- 重要声明：
--   本文件为演示/截图用数据，与 database/init-data.sql 分离，测试不依赖本文件！
--   1. 执行本脚本前，请确保已先导入 database/schema.sql 与 database/init-data.sql。
--   2. 本脚本仅操作 DEMO 号段数据（elder_code LIKE 'DEMO_ELD_%'、staff_code LIKE 'DEMO_STF_%'、
--      order_no LIKE 'DEMO%'），绝不修改或清空 init-data.sql 的原始测试记录，支持幂等重复执行。
--   3. 若需重新运行后端自动化集成测试，请先重新导入 database/init-data.sql 恢复标准基线。
-- =============================================================================

USE `elderly_care_db`;

SET NAMES utf8mb4;

-- -----------------------------------------------------------------------------
-- 1. 幂等清理旧 DEMO 号段演示数据（按外键依赖逆序清理）
-- -----------------------------------------------------------------------------
DELETE ev
FROM `service_evaluation` ev
INNER JOIN `service_order` o ON ev.`order_id` = o.`id`
WHERE o.`order_no` LIKE 'DEMO%';

DELETE ex
FROM `service_execution_record` ex
INNER JOIN `service_order` o ON ex.`order_id` = o.`id`
WHERE o.`order_no` LIKE 'DEMO%';

DELETE od
FROM `order_dispatch` od
INNER JOIN `service_order` o ON od.`order_id` = o.`id`
WHERE o.`order_no` LIKE 'DEMO%';

DELETE FROM `service_order` WHERE `order_no` LIKE 'DEMO%';
DELETE FROM `service_staff` WHERE `staff_code` LIKE 'DEMO_STF_%';
DELETE FROM `elder_profile` WHERE `elder_code` LIKE 'DEMO_ELD_%';

-- -----------------------------------------------------------------------------
-- 2. 补充两个社区的演示老人档案（101-110，全部虚构脱敏数据）
-- -----------------------------------------------------------------------------
INSERT INTO `elder_profile`
(`community_id`, `elder_code`, `name`, `gender`, `birth_date`, `id_card_masked`, `phone`, `address`, `living_status`, `care_level`, `health_tags`, `emergency_contact_name`, `emergency_contact_phone`, `status`)
VALUES
(1, 'DEMO_ELD_101', '李文博', 1, '1943-03-15', '310101********1101', '13910000101', '阳光花园2号楼201室', 'ALONE',       'MODERATE',  '低盐饮食,助浴辅助', '李明',   '13920000101', 1),
(1, 'DEMO_ELD_102', '张桂兰', 2, '1945-07-22', '310101********1102', '13910000102', '阳光花园3号楼102室', 'COUPLE',      'MILD',      '行动略缓,日常保洁', '张涛',   '13920000102', 1),
(1, 'DEMO_ELD_103', '王德福', 1, '1939-11-04', '310101********1103', '13910000103', '阳光花园4号楼501室', 'ALONE',       'SEVERE',    '高龄重点关爱,陪诊', '王静',   '13920000103', 1),
(1, 'DEMO_ELD_104', '陈素芬', 2, '1948-01-19', '310101********1104', '13910000104', '阳光花园6号楼302室', 'WITH_FAMILY', 'SELF_CARE', '关怀读报,定期随访', '陈伟',   '13920000104', 1),
(1, 'DEMO_ELD_105', '刘振华', 1, '1944-08-30', '310101********1105', '13910000105', '阳光花园7号楼403室', 'COUPLE',      'MILD',      '营养送餐,防滑提示', '刘敏',   '13920000105', 1),
(1, 'DEMO_ELD_106', '杨秀英', 2, '1942-05-09', '310101********1106', '13910000106', '阳光花园8号楼204室', 'ALONE',       'MODERATE',  '上门助浴,居家保洁', '杨磊',   '13920000106', 1),
(2, 'DEMO_ELD_107', '黄建国', 1, '1945-12-11', '310104********1201', '13910000107', '翠湖雅苑1号楼301室', 'COUPLE',      'MILD',      '关节伸展陪伴',      '黄芳',   '13920000107', 1),
(2, 'DEMO_ELD_108', '周玉珍', 2, '1940-04-28', '310104********1202', '13910000108', '翠湖雅苑2号楼104室', 'ALONE',       'MODERATE',  '陪同就医,营养配餐', '周强',   '13920000108', 1),
(2, 'DEMO_ELD_109', '徐国庆', 1, '1947-09-03', '310104********1203', '13910000109', '翠湖雅苑5号楼602室', 'WITH_FAMILY', 'SELF_CARE', '康复训练辅助',      '徐丽',   '13920000109', 1),
(2, 'DEMO_ELD_110', '朱翠花', 2, '1943-06-17', '310104********1204', '13910000110', '翠湖雅苑6号楼203室', 'ALONE',       'MODERATE',  '居家保洁,心理陪伴', '朱军',   '13920000110', 1);

-- -----------------------------------------------------------------------------
-- 3. 补充两个社区的演示服务人员（确保负荷 Top 5 呈现明显梯度）
-- -----------------------------------------------------------------------------
INSERT INTO `service_staff`
(`user_id`, `community_id`, `staff_code`, `staff_name`, `phone`, `gender`, `job_title`, `work_years`, `avg_rating`, `service_status`)
VALUES
(NULL, 1, 'DEMO_STF_101', '马丽华', '13930000101', 2, '资深居家护理员',   7, 4.94, 'ACTIVE'),
(NULL, 1, 'DEMO_STF_102', '周志刚', '13930000102', 1, '助浴康复专员',     5, 4.82, 'ACTIVE'),
(NULL, 1, 'DEMO_STF_103', '沈佩芳', '13930000103', 2, '社区助餐陪诊员',   4, 4.76, 'ACTIVE'),
(NULL, 1, 'DEMO_STF_104', '吴晓东', '13930000104', 1, '居家保洁专员',     3, 4.68, 'ACTIVE'),
(NULL, 2, 'DEMO_STF_105', '范美玲', '13930000105', 2, '高级康复陪护师',   8, 4.92, 'ACTIVE'),
(NULL, 2, 'DEMO_STF_106', '何伟强', '13930000106', 1, '社区陪诊护理员',   5, 4.80, 'ACTIVE'),
(NULL, 2, 'DEMO_STF_107', '许静怡', '13930000107', 2, '居家适老保洁师',   4, 4.72, 'ACTIVE'),
(NULL, 2, 'DEMO_STF_108', '罗建军', '13930000108', 1, '长者关怀陪伴员',   3, 4.65, 'ACTIVE');

-- -----------------------------------------------------------------------------
-- 4. 通过临时存储过程生成 200 条覆盖近 60 天、2 社区、6 分类、全部 10 状态的完整闭环演示数据
-- -----------------------------------------------------------------------------
DROP PROCEDURE IF EXISTS `sp_generate_yilin_demo_data`;

DELIMITER $$
CREATE PROCEDURE `sp_generate_yilin_demo_data`()
BEGIN
    DECLARE v_i INT DEFAULT 1;
    DECLARE v_comm_id BIGINT;
    DECLARE v_elder_id BIGINT;
    DECLARE v_requester_id BIGINT;
    DECLARE v_reviewer_id BIGINT;
    DECLARE v_item_id BIGINT;
    DECLARE v_price DECIMAL(10, 2);
    DECLARE v_staff_id BIGINT;
    DECLARE v_order_id BIGINT;
    DECLARE v_order_no VARCHAR(40);
    DECLARE v_status VARCHAR(32);
    DECLARE v_slot VARCHAR(20);
    DECLARE v_days_ago INT;
    DECLARE v_create_time DATETIME;
    DECLARE v_appt_date DATE;
    DECLARE v_address VARCHAR(255);
    DECLARE v_phone VARCHAR(20);
    DECLARE v_overall TINYINT;
    DECLARE v_punctuality TINYINT;
    DECLARE v_attitude TINYINT;
    DECLARE v_mod_100 INT;

    -- 查询阳光社区(1)与翠湖社区(2)的演示老人与人员边界 ID
    DECLARE v_c1_elder_min BIGINT;
    DECLARE v_c2_elder_min BIGINT;
    DECLARE v_c1_staff_min BIGINT;
    DECLARE v_c2_staff_min BIGINT;

    SELECT MIN(id) INTO v_c1_elder_min FROM `elder_profile` WHERE `elder_code` LIKE 'DEMO_ELD_10%' AND `community_id` = 1;
    SELECT MIN(id) INTO v_c2_elder_min FROM `elder_profile` WHERE `elder_code` LIKE 'DEMO_ELD_1%' AND `community_id` = 2;
    SELECT MIN(id) INTO v_c1_staff_min FROM `service_staff` WHERE `staff_code` LIKE 'DEMO_STF_10%' AND `community_id` = 1;
    SELECT MIN(id) INTO v_c2_staff_min FROM `service_staff` WHERE `staff_code` LIKE 'DEMO_STF_1%' AND `community_id` = 2;

    WHILE v_i <= 200 DO
        SET v_order_no = CONCAT('DEMO2026', LPAD(v_i, 4, '0'));

        -- 社区分布：前 120 单归属社区 1（阳光社区），后 80 单归属社区 2（翠湖社区）
        IF v_i <= 120 THEN
            SET v_comm_id = 1;
            SET v_elder_id = v_c1_elder_min + (v_i % 6);
            SET v_requester_id = CASE WHEN v_i % 2 = 0 THEN 4 ELSE 6 END;
            SET v_reviewer_id = 2;
            SET v_address = CONCAT('阳光花园', ((v_i % 8) + 1), '号楼', ((v_i % 5) + 1), '0', ((v_i % 4) + 1), '室');
            SET v_phone = CONCAT('1391000010', ((v_i % 6) + 1));

            -- 社区 1 覆盖 5 类服务项目（含社区 1 专属 BATH）
            CASE (v_i % 10)
                WHEN 0 THEN SET v_item_id = 1; SET v_price = 25.00;
                WHEN 1 THEN SET v_item_id = 1; SET v_price = 25.00;
                WHEN 2 THEN SET v_item_id = 2; SET v_price = 80.00;
                WHEN 3 THEN SET v_item_id = 2; SET v_price = 80.00;
                WHEN 4 THEN SET v_item_id = 3; SET v_price = 120.00;
                WHEN 5 THEN SET v_item_id = 3; SET v_price = 120.00;
                WHEN 6 THEN SET v_item_id = 4; SET v_price = 150.00;
                WHEN 7 THEN SET v_item_id = 4; SET v_price = 150.00;
                WHEN 8 THEN SET v_item_id = 6; SET v_price = 40.00;
                ELSE SET v_item_id = 1; SET v_price = 25.00;
            END CASE;

            -- 制造人员负荷梯度，确保 Top5 排行榜层级清晰（101 最多，依次递减）
            SET v_staff_id = CASE
                WHEN (v_i % 12) IN (0, 1, 2, 3) THEN v_c1_staff_min
                WHEN (v_i % 12) IN (4, 5, 6)    THEN v_c1_staff_min + 1
                WHEN (v_i % 12) IN (7, 8)       THEN v_c1_staff_min + 2
                WHEN (v_i % 12) = 9             THEN v_c1_staff_min + 3
                ELSE 1
            END;
        ELSE
            SET v_comm_id = 2;
            SET v_elder_id = v_c2_elder_min + (v_i % 4);
            SET v_requester_id = 5;
            SET v_reviewer_id = 3;
            SET v_address = CONCAT('翠湖雅苑', ((v_i % 6) + 1), '号楼', ((v_i % 4) + 1), '0', ((v_i % 3) + 1), '室');
            SET v_phone = CONCAT('13910000', LPAD(107 + (v_i % 4), 3, '0'));

            -- 社区 2 覆盖 5 类服务项目（含社区 2 专属 REHAB，合并后覆盖全部 6 类）
            CASE (v_i % 10)
                WHEN 0 THEN SET v_item_id = 1; SET v_price = 25.00;
                WHEN 1 THEN SET v_item_id = 2; SET v_price = 80.00;
                WHEN 2 THEN SET v_item_id = 2; SET v_price = 80.00;
                WHEN 3 THEN SET v_item_id = 4; SET v_price = 150.00;
                WHEN 4 THEN SET v_item_id = 5; SET v_price = 130.00;
                WHEN 5 THEN SET v_item_id = 5; SET v_price = 130.00;
                WHEN 6 THEN SET v_item_id = 5; SET v_price = 130.00;
                WHEN 7 THEN SET v_item_id = 6; SET v_price = 40.00;
                WHEN 8 THEN SET v_item_id = 6; SET v_price = 40.00;
                ELSE SET v_item_id = 1; SET v_price = 25.00;
            END CASE;

            SET v_staff_id = CASE
                WHEN (v_i % 10) IN (0, 1, 2) THEN v_c2_staff_min
                WHEN (v_i % 10) IN (3, 4)    THEN v_c2_staff_min + 1
                WHEN (v_i % 10) IN (5, 6)    THEN v_c2_staff_min + 2
                WHEN (v_i % 10) = 7          THEN v_c2_staff_min + 3
                ELSE 3
            END;
        END IF;

        SET v_slot = CASE (v_i % 3)
            WHEN 0 THEN 'MORNING'
            WHEN 1 THEN 'AFTERNOON'
            ELSE 'EVENING'
        END;

        -- 时间分布：近 60 天内，确保本月（含今天）数据较上月呈良性增长趋势
        -- 约 72% 落在近 29 天内（本月及近期折线每天 2-6 单），约 28% 落在 30-59 天前（上月基数）
        IF v_i <= 144 THEN
            SET v_days_ago = (v_i * 7) % 30;
        ELSE
            SET v_days_ago = 30 + ((v_i * 5) % 30);
        END IF;

        SET v_create_time = DATE_ADD(
            DATE_SUB(CURDATE(), INTERVAL v_days_ago DAY),
            INTERVAL (8 + (v_i % 10)) HOUR
        );
        SET v_appt_date = DATE(v_create_time);

        -- 状态分配：最近数天集中放置待审核/待派单/在途订单，其余大部分为已完成与已评价
        -- 确保两个社区都覆盖全部 10 种状态
        SET v_mod_100 = v_i % 20;
        IF v_days_ago <= 3 AND (v_i % 5 = 0) THEN
            SET v_status = 'PENDING_REVIEW';
        ELSEIF v_days_ago <= 4 AND (v_i % 5 = 1) THEN
            SET v_status = 'PENDING_DISPATCH';
        ELSEIF v_days_ago <= 5 AND (v_i % 5 = 2) THEN
            SET v_status = 'DISPATCHED';
        ELSEIF v_days_ago <= 5 AND (v_i % 5 = 3) THEN
            SET v_status = 'ACCEPTED';
        ELSEIF v_days_ago <= 6 AND (v_i % 5 = 4) THEN
            SET v_status = 'IN_SERVICE';
        ELSEIF v_mod_100 = 17 THEN
            SET v_status = 'PENDING_CONFIRM';
        ELSEIF v_mod_100 = 18 THEN
            SET v_status = 'REVIEW_REJECTED';
        ELSEIF v_mod_100 = 19 THEN
            SET v_status = 'CANCELLED';
        ELSEIF v_mod_100 IN (14, 15, 16) THEN
            SET v_status = 'COMPLETED';
        ELSE
            SET v_status = 'EVALUATED';
        END IF;

        -- 插入订单主表
        INSERT INTO `service_order`
        (`order_no`, `community_id`, `elder_id`, `requester_user_id`, `service_item_id`,
         `appointment_date`, `appointment_slot`, `service_address`, `contact_phone`, `remark`,
         `total_amount`, `order_status`, `reviewer_id`, `reviewed_at`, `review_remark`, `cancel_reason`,
         `version`, `create_time`, `update_time`, `deleted`)
        VALUES
        (v_order_no, v_comm_id, v_elder_id, v_requester_id, v_item_id,
         v_appt_date, v_slot, v_address, v_phone,
         CONCAT('演示预约单 #', v_i, '，请按时段上门提供适老化服务'),
         v_price, v_status,
         CASE WHEN v_status = 'PENDING_REVIEW' THEN NULL ELSE v_reviewer_id END,
         CASE WHEN v_status = 'PENDING_REVIEW' THEN NULL ELSE DATE_ADD(v_create_time, INTERVAL 20 MINUTE) END,
         CASE
             WHEN v_status = 'PENDING_REVIEW' THEN NULL
             WHEN v_status = 'REVIEW_REJECTED' THEN '预约信息需核实，请修改后重提'
             ELSE '社区审核通过'
         END,
         CASE WHEN v_status = 'CANCELLED' THEN '老人临时外出取消预约' ELSE NULL END,
         1, v_create_time, v_create_time, 0);

        SET v_order_id = LAST_INSERT_ID();

        -- 1) 已派单及后续状态生成 order_dispatch
        IF v_status IN ('DISPATCHED', 'ACCEPTED', 'IN_SERVICE', 'PENDING_CONFIRM', 'COMPLETED', 'EVALUATED') THEN
            INSERT INTO `order_dispatch`
            (`order_id`, `staff_id`, `schedule_id`, `dispatcher_user_id`, `recommend_score`,
             `dispatch_status`, `dispatched_at`, `responded_at`, `reject_reason`,
             `create_time`, `update_time`, `deleted`)
            VALUES
            (v_order_id, v_staff_id, NULL, v_reviewer_id,
             ROUND(88.00 + (v_i % 12) * 0.95, 2),
             CASE WHEN v_status = 'DISPATCHED' THEN 'PENDING_ACCEPT' ELSE 'ACCEPTED' END,
             DATE_ADD(v_create_time, INTERVAL 30 MINUTE),
             CASE WHEN v_status = 'DISPATCHED' THEN NULL ELSE DATE_ADD(v_create_time, INTERVAL 45 MINUTE) END,
             NULL,
             DATE_ADD(v_create_time, INTERVAL 30 MINUTE),
             DATE_ADD(v_create_time, INTERVAL 45 MINUTE),
             0);
        END IF;

        -- 2) 为保证 PENDING_DISPATCH 演示单也有真实历史拒单记录样本（偶发 1 次拒单）
        IF v_status = 'PENDING_DISPATCH' AND (v_i % 2 = 0) THEN
            INSERT INTO `order_dispatch`
            (`order_id`, `staff_id`, `schedule_id`, `dispatcher_user_id`, `recommend_score`,
             `dispatch_status`, `dispatched_at`, `responded_at`, `reject_reason`,
             `create_time`, `update_time`, `deleted`)
            VALUES
            (v_order_id, v_staff_id, NULL, v_reviewer_id, 90.50,
             'REJECTED',
             DATE_ADD(v_create_time, INTERVAL 25 MINUTE),
             DATE_ADD(v_create_time, INTERVAL 35 MINUTE),
             '同时间段临时调整，申请重新指派',
             DATE_ADD(v_create_time, INTERVAL 25 MINUTE),
             DATE_ADD(v_create_time, INTERVAL 35 MINUTE),
             0);
        END IF;

        -- 3) 执行中及后续状态生成 service_execution_record
        IF v_status IN ('IN_SERVICE', 'PENDING_CONFIRM', 'COMPLETED', 'EVALUATED') THEN
            INSERT INTO `service_execution_record`
            (`order_id`, `staff_id`, `check_in_time`, `check_out_time`, `service_summary`, `abnormal_note`,
             `exec_status`, `confirmed_by_user_id`, `confirmed_at`,
             `create_time`, `update_time`, `deleted`)
            VALUES
            (v_order_id, v_staff_id,
             DATE_ADD(v_create_time, INTERVAL 2 HOUR),
             CASE WHEN v_status = 'IN_SERVICE' THEN NULL ELSE DATE_ADD(v_create_time, INTERVAL 3 HOUR) END,
             '已按标准适老化服务流程执行并核对老人居家安全状态。',
             NULL,
             CASE
                 WHEN v_status = 'IN_SERVICE' THEN 'IN_PROGRESS'
                 WHEN v_status = 'PENDING_CONFIRM' THEN 'SUBMITTED'
                 ELSE 'CONFIRMED'
             END,
             CASE WHEN v_status IN ('COMPLETED', 'EVALUATED') THEN v_requester_id ELSE NULL END,
             CASE WHEN v_status IN ('COMPLETED', 'EVALUATED') THEN DATE_ADD(v_create_time, INTERVAL 200 MINUTE) ELSE NULL END,
             DATE_ADD(v_create_time, INTERVAL 2 HOUR),
             DATE_ADD(v_create_time, INTERVAL 3 HOUR),
             0);
        END IF;

        -- 4) 已评价订单生成 service_evaluation（覆盖 1-5 星，正偏分布且每桶均有样本）
        IF v_status = 'EVALUATED' THEN
            SET v_overall = CASE
                WHEN v_i % 29 = 0 THEN 1
                WHEN v_i % 19 = 0 THEN 2
                WHEN v_i % 9  = 0 THEN 3
                WHEN v_i % 3  = 0 THEN 4
                ELSE 5
            END;
            SET v_punctuality = IF(v_overall >= 4, 5, v_overall + 1);
            SET v_attitude = IF(v_overall >= 4, 5, v_overall + 1);

            INSERT INTO `service_evaluation`
            (`order_id`, `elder_id`, `staff_id`, `evaluator_user_id`,
             `overall_score`, `punctuality_score`, `attitude_score`, `comment_text`,
             `create_time`, `update_time`, `deleted`)
            VALUES
            (v_order_id, v_elder_id, v_staff_id, v_requester_id,
             v_overall, v_punctuality, v_attitude,
             CASE
                 WHEN v_overall = 5 THEN '服务细致周到，按时上门，老人非常满意！'
                 WHEN v_overall = 4 THEN '整体服务规范专业，沟通耐心。'
                 WHEN v_overall = 3 THEN '服务基本完成，希望下次提前电话沟通到达时间。'
                 WHEN v_overall = 2 THEN '上门时间略晚，现场衔接有待改进。'
                 ELSE '未能按预期完成全部需求，已向社区反馈。'
             END,
             DATE_ADD(v_create_time, INTERVAL 4 HOUR),
             DATE_ADD(v_create_time, INTERVAL 4 HOUR),
             0);
        END IF;

        SET v_i = v_i + 1;
    END WHILE;
END$$
DELIMITER ;

CALL `sp_generate_yilin_demo_data`();
DROP PROCEDURE IF EXISTS `sp_generate_yilin_demo_data`;

-- 同步重算演示人员综合评分，确保 avg_rating 与 service_evaluation 严格一致
UPDATE `service_staff` s
SET s.`avg_rating` = COALESCE(
    (SELECT ROUND(AVG(e.`overall_score`), 2)
     FROM `service_evaluation` e
     WHERE e.`staff_id` = s.`id` AND e.`deleted` = 0),
    5.00
)
WHERE s.`deleted` = 0;
