USE elderly_care_db;
CREATE TABLE IF NOT EXISTS service_follow_up (
 id BIGINT UNSIGNED PRIMARY KEY AUTO_INCREMENT,
 evaluation_id BIGINT UNSIGNED NOT NULL UNIQUE COMMENT '关联评价',
 state VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/OPEN/CLOSED',
 created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
 closed_at DATETIME NULL,
 INDEX idx_follow_state(state,created_at)
) COMMENT='低评分回访';
CREATE TABLE IF NOT EXISTS service_follow_up_record (
 id BIGINT UNSIGNED PRIMARY KEY AUTO_INCREMENT,
 follow_id BIGINT UNSIGNED NOT NULL,
 actor_id BIGINT UNSIGNED NOT NULL,
 note VARCHAR(500) NOT NULL COMMENT '回访结果及措施',
 created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
 INDEX idx_follow_record(follow_id,created_at)
) COMMENT='回访处理历史';
INSERT IGNORE INTO service_follow_up(evaluation_id,created_at)
SELECT id,create_time FROM service_evaluation WHERE deleted=0 AND overall_score<=3 AND create_time>=NOW()-INTERVAL 30 DAY;
