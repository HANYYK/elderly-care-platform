USE elderly_care_db;
CREATE TABLE IF NOT EXISTS sys_sensitive_access_log (
 id BIGINT UNSIGNED PRIMARY KEY AUTO_INCREMENT,
 actor_id BIGINT UNSIGNED NOT NULL, community_id BIGINT UNSIGNED NULL,
 action_code VARCHAR(40) NOT NULL, object_id BIGINT UNSIGNED NULL,
 purpose VARCHAR(48) NULL, row_count_exported INT NULL,
 created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
 INDEX idx_audit_scope(community_id,created_at), INDEX idx_audit_actor(actor_id,created_at)
) COMMENT='敏感信息访问及导出审计，不含字段明文';
INSERT IGNORE INTO sys_permission(parent_id,perm_code,perm_name,perm_type,sort_order,status) VALUES
(0,'elder:profile:export','导出脱敏档案','API',901,1),
(0,'order:export','导出脱敏订单','API',902,1),
(0,'privacy:sensitive:view','按需查看联系方式','API',903,1),
(0,'privacy:audit:view','查看敏感访问记录','API',904,1);
INSERT IGNORE INTO sys_role_permission(role_id,permission_id)
SELECT r.id,p.id FROM sys_role r JOIN sys_permission p
WHERE r.role_code IN ('AREA_ADMIN','DISPATCHER') AND p.perm_code IN ('elder:profile:export','order:export','privacy:sensitive:view','privacy:audit:view');
