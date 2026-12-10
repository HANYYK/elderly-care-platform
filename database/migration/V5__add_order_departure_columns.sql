-- =============================================================================
-- V5 增量迁移：为 service_order 增加服务人员出发留痕字段（任务 33 · 方案 A）
-- 合规说明：行踪轨迹属于敏感个人信息，本功能仅记录订单执行期间的“出发”与“到达签到”
--           两个工作节点，不采集服务中与下班后位置，不存储轨迹点序列；位置字段均允许为空。
-- 约束说明：严禁改动 service_execution_record 表结构（保留 uk_exec_order 签到唯一约束）。
-- =============================================================================

USE `elderly_care_db`;

ALTER TABLE `service_order`
  ADD COLUMN `depart_time` DATETIME NULL COMMENT '服务人员出发时间',
  ADD COLUMN `depart_lng` DECIMAL(10,7) NULL COMMENT '出发位置经度（可选）',
  ADD COLUMN `depart_lat` DECIMAL(10,7) NULL COMMENT '出发位置纬度（可选）';
