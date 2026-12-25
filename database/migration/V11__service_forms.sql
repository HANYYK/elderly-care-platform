USE elderly_care_db;
ALTER TABLE service_order ADD category_snapshot VARCHAR(32) NULL COMMENT '订单类别快照',
 ADD service_details JSON NULL COMMENT '专项预约表单 v1';
ALTER TABLE service_execution_record
 ADD task_results JSON NULL COMMENT '专项服务完成清单',
 ADD arrival_confirmed TINYINT(1) NULL COMMENT '免拍照服务本人到场确认';
-- 迁移前已预约的助浴及陪诊同样使用免拍照签到。
UPDATE service_order o JOIN service_item i ON i.id=o.service_item_id
SET o.category_snapshot=i.category WHERE o.category_snapshot IS NULL;
