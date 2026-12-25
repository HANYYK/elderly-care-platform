USE elderly_care_db;
ALTER TABLE service_order
 ADD request_id VARCHAR(64) NULL COMMENT '同一用户预约请求标识',
 ADD request_hash CHAR(64) NULL COMMENT '请求内容摘要',
 ADD duration_snapshot INT NULL COMMENT '预约时标准服务分钟数',
 ADD UNIQUE KEY uk_booking_request(requester_user_id,request_id),
 ADD INDEX idx_elder_slot(elder_id,appointment_date,appointment_slot,order_status);
UPDATE service_order o LEFT JOIN service_item i ON o.service_item_id=i.id
SET o.duration_snapshot=COALESCE(i.duration_minutes,60) WHERE o.duration_snapshot IS NULL;
