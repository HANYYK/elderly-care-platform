USE elderly_care_db;
-- V17 旧库执行一次。旧订单没有周期编号。
ALTER TABLE service_order
    ADD COLUMN plan_id CHAR(32) NULL,
    ADD COLUMN follow_status VARCHAR(16) NULL,
    ADD COLUMN follow_started_at DATETIME NULL,
    ADD COLUMN follow_closed_at DATETIME NULL,
    ADD COLUMN follow_result VARCHAR(500) NULL,
    ADD COLUMN follow_started_by BIGINT UNSIGNED NULL,
    ADD COLUMN follow_closed_by BIGINT UNSIGNED NULL,
    ADD UNIQUE KEY uk_plan_day (plan_id, appointment_date),
    ADD KEY idx_order_follow (community_id, follow_status, deleted);

UPDATE service_order o JOIN service_execution_record r ON r.order_id=o.id
SET o.follow_status='OPEN'
WHERE o.deleted=0 AND r.deleted=0 AND TRIM(r.abnormal_note)<>'' AND r.check_out_time IS NOT NULL;

ALTER TABLE service_execution_record ADD COLUMN care_advice VARCHAR(500) NULL COMMENT '后续照护注意事项';
