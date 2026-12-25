USE elderly_care_db;
ALTER TABLE service_item ADD minimum_level VARCHAR(16) NOT NULL DEFAULT 'JUNIOR' COMMENT '最低技能等级';
ALTER TABLE order_dispatch ADD score_snapshot JSON NULL COMMENT '两阶段派单算法分项快照';
