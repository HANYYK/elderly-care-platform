USE elderly_care_db;
ALTER TABLE emergency_event
 ADD request_id VARCHAR(64) NULL COMMENT '求助请求标识',
 ADD request_hash CHAR(64) NULL COMMENT '求助内容摘要',
 ADD response_due_at DATETIME NULL COMMENT '最晚受理时间',
 ADD escalated_at DATETIME NULL COMMENT '首次区域升级',
 ADD reminded_at DATETIME NULL COMMENT '超时提醒处理时间',
 ADD community_notified INT NULL COMMENT '社区通知写入数',
 ADD area_notified INT NULL COMMENT '区域通知写入数',
 ADD UNIQUE KEY uk_report_request(reporter_user_id,request_id),
 ADD INDEX idx_pending_response(event_status,reminded_at,response_due_at);
UPDATE emergency_event SET response_due_at=TIMESTAMPADD(MINUTE,CASE severity_level WHEN 'HIGH' THEN 1 WHEN 'MEDIUM' THEN 3 ELSE 10 END,NOW()) WHERE event_status='REPORTED' AND deleted=0;
