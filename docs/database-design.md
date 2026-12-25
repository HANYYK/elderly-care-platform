# 安颐云 —— 数据库设计文档

> **数据库名称**：`elderly_care_db`  
> **数据库引擎**：MySQL 8.0（InnoDB）  
> **脚本文件**：建表脚本 [schema.sql](file:///d:/project/graduate/database/schema.sql) ｜ 初始化演示数据 [init-data.sql](file:///d:/project/graduate/database/init-data.sql) ｜ 增量迁移目录 [database/migration/](file:///d:/project/graduate/database/migration/README.md)

---

## 1. 数据库设计规范

1. **字符集与存储引擎**：统一使用 MySQL 8.0 `InnoDB` 引擎（支持行级锁与 ACID 事务），字符集为 `utf8mb4`，排序规则为 `utf8mb4_0900_ai_ci`，完整支持中文及特殊符号存储。
2. **命名规范**：表名与字段名全部采用全小写蛇形命名法（`snake_case`）；主键统一命名为 `id`（`BIGINT UNSIGNED AUTO_INCREMENT`）；唯一索引以 `uk_` 开头，普通索引以 `idx_` 开头，外键约束以 `fk_` 开头。
3. **通用审计与软删字段**：核心业务表统一包含 `create_time`、`update_time`（自动更新）以及 `deleted`（逻辑删除标识：`0` 未删除、`1` 已删除），配合 MyBatis-Plus 逻辑删除插件实现业务数据可追溯与防误删。
4. **并发与状态控制**：核心高并发竞争表 `service_order` 与 `staff_schedule` 均设计 `version` 乐观锁字段；所有业务状态均采用可读性强的英文大写枚举字符串（如 `PENDING_REVIEW`、`DISPATCHED`），避免无语义魔法数字。
5. **隐私保护与合规边界**：
   - 老人档案仅存储并展示脱敏证件号 `id_card_masked`，登录凭证采用 BCrypt 不可逆加盐哈希；
   - 初始化演示数据全部使用虚构人物、测试保留号段（`1380000xxxx`）及虚构社区地址，严禁包含任何真实个人身份信息；
   - `need_assessment` 明确标注“仅作社区服务参考，非医学诊断”，`emergency_event` 明确为社区人工处置工作流。

---

## 2. 完整数据库 ER 图（21 张核心表）

```mermaid
erDiagram
    community_info ||--o{ sys_user : "归属社区"
    community_info ||--o{ elder_profile : "所属社区"
    community_info ||--o{ service_staff : "服务社区"
    community_info ||--o{ staff_schedule : "社区排班"
    community_info ||--o{ service_item : "提供项目"
    community_info ||--o{ service_order : "发生社区"
    community_info ||--o{ emergency_event : "所属社区"

    sys_user ||--o{ sys_user_role : "拥有角色"
    sys_role ||--o{ sys_user_role : "分配用户"
    sys_role ||--o{ sys_role_permission : "拥有权限"
    sys_permission ||--o{ sys_role_permission : "授权角色"
    sys_user ||--o{ sys_operation_log : "操作日志"
    sys_user ||--o{ sys_notification : "接收通知"

    sys_user ||--o| elder_profile : "关联老人账号"
    elder_profile ||--o{ family_relation : "绑定家属"
    sys_user ||--o{ family_relation : "家属账号"
    elder_profile ||--o{ need_assessment : "需求评估"
    sys_user ||--o{ need_assessment : "评估执行人"

    sys_user ||--o| service_staff : "关联执行账号"
    service_staff ||--o{ staff_skill_rel : "具备技能"
    service_skill ||--o{ staff_skill_rel : "技能关联"
    service_staff ||--o{ staff_schedule : "排班记录"

    elder_profile ||--o{ service_order : "被服务老人"
    sys_user ||--o{ service_order : "下单与审核"
    service_item ||--o{ service_order : "预约项目"
    service_order ||--o{ order_dispatch : "派单记录"
    service_staff ||--o{ order_dispatch : "指派人员"
    staff_schedule ||--o{ order_dispatch : "占用排班"
    service_order ||--o| service_execution_record : "执行记录"
    service_staff ||--o{ service_execution_record : "执行人员"
    service_order ||--o| service_evaluation : "服务评价"
    service_staff ||--o{ service_evaluation : "被评价人"
    elder_profile ||--o{ emergency_event : "紧急上报"
    sys_user ||--o{ emergency_event : "上报与处置"
```

---

## 3. 21 张核心数据表详细设计

全库共 **21 张核心表**，按五大业务域组织如下：

### 3.1 基础社区域与 RBAC 权限审计域（8 张）

#### (1) `community_info` —— 社区基础信息表
| 字段名 | 类型 | 约束/默认 | 说明 |
| --- | --- | --- | --- |
| `id` | `BIGINT UNSIGNED` | PK, AI | 社区主键 ID |
| `community_code` | `VARCHAR(32)` | NOT NULL, UK | 社区唯一编码（如 `COMM_SUN`） |
| `community_name` | `VARCHAR(100)` | NOT NULL | 社区名称 |
| `province` / `city` / `district` | `VARCHAR(50)` | DEFAULT `''` | 省 / 市 / 区县 |
| `address` | `VARCHAR(255)` | DEFAULT `''` | 社区服务中心详细地址 |
| `contact_name` / `contact_phone` | `VARCHAR(50)` / `VARCHAR(20)` | DEFAULT `''` | 社区负责人姓名与联系电话 |
| `status` | `TINYINT` | DEFAULT `1` | 状态：`1`-启用，`0`-停用 |
| `remark` | `VARCHAR(255)` | NULL | 备注 |
| `create_time` / `update_time` / `deleted` | `DATETIME` / `TINYINT` | 通用审计 | 创建时间、更新时间、逻辑删除 |
- **索引**：`uk_community_code(community_code)`、`idx_community_status(status, deleted)`。

#### (2) `sys_user` —— 系统用户表
| 字段名 | 类型 | 约束/默认 | 说明 |
| --- | --- | --- | --- |
| `id` | `BIGINT UNSIGNED` | PK, AI | 用户主键 ID |
| `username` | `VARCHAR(50)` | NOT NULL, UK | 登录账号 |
| `password_hash` | `VARCHAR(100)` | NOT NULL | BCrypt 密码哈希 |
| `real_name` | `VARCHAR(50)` | NOT NULL | 姓名/昵称 |
| `phone` | `VARCHAR(20)` | NULL | 联系手机号 |
| `gender` | `TINYINT` | DEFAULT `0` | 性别：`0`-未知，`1`-男，`2`-女 |
| `avatar_url` | `VARCHAR(255)` | NULL | 头像地址 |
| `community_id` | `BIGINT UNSIGNED` | FK, NULL | 所属社区 ID（`AREA_ADMIN` 可为空，改走 `sys_user_community`） |
| `user_type` | `VARCHAR(20)` | DEFAULT `'ELDER'` | 业务分类：`AREA_ADMIN`/`DISPATCHER`/`WORKER`/`ELDER`/`FAMILY` |
| `status` | `TINYINT` | DEFAULT `1` | 账号状态：`1`-启用，`0`-禁用 |
| `last_login_time` | `DATETIME` | NULL | 最后登录时间 |
| `create_time` / `update_time` / `deleted` | `DATETIME` / `TINYINT` | 通用审计 | 创建时间、更新时间、逻辑删除 |
- **外键与索引**：`fk_sys_user_community(community_id -> community_info.id)`；索引 `uk_sys_user_username`、`idx_sys_user_community`、`idx_sys_user_type_status(user_type, status, deleted)`。

#### (3) `sys_role` —— 角色表
| 字段名 | 类型 | 约束/默认 | 说明 |
| --- | --- | --- | --- |
| `id` | `BIGINT UNSIGNED` | PK, AI | 角色 ID |
| `role_code` | `VARCHAR(32)` | NOT NULL, UK | 角色编码：`AREA_ADMIN`/`DISPATCHER`/`WORKER`/`ELDER`/`FAMILY` |
| `role_name` | `VARCHAR(50)` | NOT NULL | 角色名称 |
| `data_scope` | `VARCHAR(32)` | DEFAULT `'SELF'` | 数据范围：`COMMUNITY_SET`/`COMMUNITY`/`SELF`/`FAMILY_ELDER` |
| `description` | `VARCHAR(255)` | NULL | 角色职责描述 |
| `is_builtin` | `TINYINT` | DEFAULT `0` | 是否系统内置：`1`-是（禁止删除），`0`-否 |
| `status` | `TINYINT` | DEFAULT `1` | 状态：`1`-启用，`0`-停用 |
| `create_time` / `update_time` / `deleted` | `DATETIME` / `TINYINT` | 通用审计 | 创建时间、更新时间、逻辑删除 |

#### (4) `sys_permission` —— 菜单与接口权限表
| 字段名 | 类型 | 约束/默认 | 说明 |
| --- | --- | --- | --- |
| `id` | `BIGINT UNSIGNED` | PK, AI | 权限 ID |
| `parent_id` | `BIGINT UNSIGNED` | DEFAULT `0` | 父权限 ID（顶级目录为 `0`） |
| `perm_code` | `VARCHAR(64)` | NOT NULL, UK | 权限标识码（如 `system:user:list`） |
| `perm_name` | `VARCHAR(64)` | NOT NULL | 权限名称 |
| `perm_type` | `VARCHAR(16)` | DEFAULT `'BUTTON'` | 权限类型：`MENU`/`BUTTON`/`API` |
| `route_path` | `VARCHAR(128)` | NULL | 前端动态路由路径 |
| `sort_order` | `INT` | DEFAULT `0` | 展示排序号 |
| `status` | `TINYINT` | DEFAULT `1` | 状态：`1`-启用，`0`-停用 |
| `create_time` / `update_time` / `deleted` | `DATETIME` / `TINYINT` | 通用审计 | 创建时间、更新时间、逻辑删除 |
- **索引**：`uk_sys_perm_code(perm_code)`、`idx_sys_perm_parent(parent_id, sort_order)`。

#### (5) `sys_user_role` & (6) `sys_role_permission` —— RBAC 多对多关联表
- `sys_user_role`：`id` (PK)、`user_id` (FK -> `sys_user.id`)、`role_id` (FK -> `sys_role.id`)、`create_time`；唯一键 `uk_user_role(user_id, role_id)`。
- `sys_role_permission`：`id` (PK)、`role_id` (FK -> `sys_role.id`)、`permission_id` (FK -> `sys_permission.id`)、`create_time`；唯一键 `uk_role_perm(role_id, permission_id)`。

#### (7) `sys_operation_log` —— 操作审计日志表
| 字段名 | 类型 | 说明 |
| --- | --- | --- |
| `id` | `BIGINT UNSIGNED` (PK) | 日志主键 ID |
| `user_id` / `username` | `BIGINT UNSIGNED` / `VARCHAR(50)` | 操作人 ID 与账号 |
| `module` / `action` | `VARCHAR(50)` / `VARCHAR(100)` | 业务模块与操作描述 |
| `request_method` / `request_uri` / `client_ip` | `VARCHAR` | HTTP 方法、请求 URI、客户端 IP |
| `cost_ms` / `success` / `error_message` | `BIGINT` / `TINYINT` / `VARCHAR(500)` | 耗时、成功标识（1/0）、失败摘要 |
| `create_time` | `DATETIME` | 操作时间 |
- **索引**：`idx_oplog_user_time(user_id, create_time)`、`idx_oplog_module_time(module, create_time)`。

#### (8) `sys_notification` —— 站内通知消息表
| 字段名 | 类型 | 说明 |
| --- | --- | --- |
| `id` | `BIGINT UNSIGNED` (PK) | 通知主键 ID |
| `receiver_user_id` | `BIGINT UNSIGNED` (FK) | 接收用户 ID（-> `sys_user.id`） |
| `notify_type` | `VARCHAR(32)` | 类型：`ORDER`/`DISPATCH`/`EMERGENCY`/`SYSTEM` |
| `title` / `content` | `VARCHAR(120)` / `VARCHAR(500)` | 通知标题与正文 |
| `biz_id` | `BIGINT UNSIGNED` | 关联业务主键 ID（如订单 ID 或事件 ID） |
| `is_read` / `read_time` | `TINYINT` / `DATETIME` | 是否已读（0/1）与阅读时间 |
| `create_time` / `update_time` / `deleted` | 通用审计 | 创建、更新与逻辑删除 |
- **索引**：`idx_notify_receiver_read(receiver_user_id, is_read, deleted)`。

---

### 3.2 老人、家属关系与需求评估域（3 张）

#### (9) `elder_profile` —— 老年人基础信息档案表
| 字段名 | 类型 | 约束/默认 | 说明 |
| --- | --- | --- | --- |
| `id` | `BIGINT UNSIGNED` | PK, AI | 老人档案 ID |
| `user_id` | `BIGINT UNSIGNED` | FK, UK, NULL | 关联登录账号 ID（可为空，由社工代建档案） |
| `community_id` | `BIGINT UNSIGNED` | FK, NOT NULL | 所属社区 ID |
| `elder_code` | `VARCHAR(32)` | NOT NULL, UK | 档案唯一编号 |
| `name` / `gender` / `birth_date` | `VARCHAR(50)` / `TINYINT` / `DATE` | `name`/`gender` NOT NULL，`birth_date` DEFAULT `NULL` | 姓名、性别（1男/2女，默认 1）、出生日期 |
| `id_card_masked` / `phone` / `address` | `VARCHAR(32)` / `VARCHAR(20)` / `VARCHAR(255)` | 前两项 NULL，`address` NOT NULL DEFAULT `''` | 脱敏证件号、联系电话、居住详细地址 |
| `living_status` | `VARCHAR(32)` | DEFAULT `'WITH_FAMILY'` | 居住情况：`ALONE`/`COUPLE`/`WITH_FAMILY` |
| `care_level` | `VARCHAR(32)` | DEFAULT `'SELF_CARE'` | 辅助照护等级：`SELF_CARE`/`MILD`/`MODERATE`/`SEVERE` |
| `health_tags` | `VARCHAR(255)` | NULL | 生活照护关注标签（非医疗诊断） |
| `emergency_contact_name` / `phone` | `VARCHAR(50)` / `VARCHAR(20)` | NULL | 紧急联系人姓名与电话 |
| `status` | `TINYINT` | DEFAULT `1` | 档案状态：`1`-在管，`0`-停用 |
| `create_time` / `update_time` / `deleted` | `DATETIME` / `TINYINT` | 通用审计 | 创建时间、更新时间、逻辑删除 |
- **索引**：`uk_elder_code`、`uk_elder_user_id`、`idx_elder_community(community_id, care_level, deleted)`。

#### (10) `family_relation` —— 老人与家属关系绑定表
| 字段名 | 类型 | 约束/默认 | 说明 |
| --- | --- | --- | --- |
| `id` | `BIGINT UNSIGNED` | PK, AI | 绑定关系 ID |
| `elder_id` | `BIGINT UNSIGNED` | FK, NOT NULL | 老人档案 ID（-> `elder_profile.id`） |
| `family_user_id` | `BIGINT UNSIGNED` | FK, NOT NULL | 家属用户 ID（-> `sys_user.id`） |
| `relation_type` | `VARCHAR(32)` | NOT NULL | 亲属关系：`SON`/`DAUGHTER`/`SPOUSE`/`OTHER` |
| `is_primary` | `TINYINT` | DEFAULT `0` | 是否第一联系人：`1`-是，`0`-否 |
| `bind_status` | `VARCHAR(20)` | DEFAULT `'PENDING'` | 审核状态：`PENDING`/`APPROVED`/`REJECTED` |
| `reviewer_id` / `review_remark` | `BIGINT UNSIGNED` / `VARCHAR(255)` | FK, NULL | 审核人员 ID（-> `sys_user.id`）与备注 |
| `create_time` / `update_time` / `deleted` | `DATETIME` / `TINYINT` | 通用审计 | 创建、更新与逻辑删除 |
- **约束与索引**：`uk_elder_family(elder_id, family_user_id)` 防重复申请，`idx_fr_family_status(family_user_id, bind_status, deleted)` 加速家属端查询绑定老人集合。

#### (11) `need_assessment` —— 社区养老需求辅助评估表
| 字段名 | 类型 | 约束/默认 | 说明 |
| --- | --- | --- | --- |
| `id` | `BIGINT UNSIGNED` | PK, AI | 评估 ID |
| `elder_id` | `BIGINT UNSIGNED` | FK, NOT NULL | 老人档案 ID（-> `elder_profile.id`） |
| `assessor_user_id` | `BIGINT UNSIGNED` | FK, NOT NULL | 评估执行人 ID（-> `sys_user.id`） |
| `adl_score` | `INT` | DEFAULT `100` | 日常活动辅助自理分（0–100） |
| `living_risk_score` | `INT` | DEFAULT `0` | 居家环境照护需求分（0–50） |
| `social_support_score` | `INT` | DEFAULT `0` | 陪伴与社交支持需求分（0–50） |
| `suggested_level` | `VARCHAR(32)` | NOT NULL | 建议服务分级：`LEVEL_1_LIGHT`/`LEVEL_2_MEDIUM`/`LEVEL_3_INTENSIVE` |
| `recommended_services` | `VARCHAR(255)` | NULL | 建议服务项目分类标签（逗号分隔） |
| `assessment_note` | `VARCHAR(500)` | NULL | 辅助评估说明（非医学诊断） |
| `assessed_at` | `DATETIME` | DEFAULT NOW | 评估时间 |
| `create_time` / `update_time` / `deleted` | `DATETIME` / `TINYINT` | 通用审计 | 创建、更新与逻辑删除 |
- **索引**：`idx_assess_elder_time(elder_id, assessed_at)`。

---

### 3.3 服务项目、人员技能与排班域（5 张）

#### (12) `service_skill` —— 服务技能标签字典表
- `id` (PK)、`skill_code` (UK)、`skill_name`、`description`、`status` (1启用/0停用)、通用审计字段。

#### (13) `service_staff` —— 社区服务人员档案表
| 字段名 | 类型 | 约束/默认 | 说明 |
| --- | --- | --- | --- |
| `id` | `BIGINT UNSIGNED` | PK, AI | 服务人员 ID |
| `user_id` | `BIGINT UNSIGNED` | FK, UK, NULL | 关联登录账号 ID（外勤接单账号） |
| `community_id` | `BIGINT UNSIGNED` | FK, NOT NULL | 所属服务社区 ID |
| `staff_code` | `VARCHAR(32)` | NOT NULL, UK | 人员工号 |
| `staff_name` / `phone` / `gender` | `VARCHAR` / `TINYINT` | NOT NULL | 姓名、联系电话、性别 |
| `job_title` / `work_years` | `VARCHAR(50)` / `INT` | DEFAULT | 岗位名称、从业年限 |
| `avg_rating` | `DECIMAL(3,2)` | DEFAULT `5.00` | 综合服务评分（1.00–5.00） |
| `service_status` | `VARCHAR(20)` | DEFAULT `'ACTIVE'` | 在岗状态：`ACTIVE`/`LEAVE`/`INACTIVE` |
| `create_time` / `update_time` / `deleted` | `DATETIME` / `TINYINT` | 通用审计 | 创建、更新与逻辑删除 |
- **索引**：`uk_staff_code`、`uk_staff_user_id`（确保账号与人员档案 1:1 唯一关联）、`idx_staff_community(community_id, service_status, deleted)`。

#### (14) `staff_skill_rel` —— 服务人员-技能关联表
- `id` (PK)、`staff_id` (FK -> `service_staff.id`)、`skill_id` (FK -> `service_skill.id`)、`cert_level` (`VARCHAR(32) DEFAULT 'STANDARD'`，技能熟练度/证书级别)、`create_time`；唯一键 `uk_staff_skill(staff_id, skill_id)`，普通索引 `idx_ssr_skill(skill_id)`。

#### (15) `staff_schedule` —— 服务人员排班表
| 字段名 | 类型 | 约束/默认 | 说明 |
| --- | --- | --- | --- |
| `id` | `BIGINT UNSIGNED` | PK, AI | 排班 ID |
| `staff_id` | `BIGINT UNSIGNED` | FK, NOT NULL | 服务人员 ID |
| `community_id` | `BIGINT UNSIGNED` | FK, NOT NULL | 所属社区 ID |
| `work_date` | `DATE` | NOT NULL | 排班日期 |
| `shift_slot` | `VARCHAR(20)` | NOT NULL | 班次时段：`MORNING`/`AFTERNOON`/`EVENING` |
| `max_orders` | `INT` | DEFAULT `2` | 该时段最大可接单数 |
| `booked_orders` | `INT` | DEFAULT `0` | 当前已占单数 |
| `schedule_status` | `VARCHAR(20)` | DEFAULT `'AVAILABLE'` | 排班状态：`AVAILABLE`/`FULL`/`OFF` |
| `version` | `INT` | DEFAULT `0` | 乐观锁版本号 |
| `create_time` / `update_time` / `deleted` | `DATETIME` / `TINYINT` | 通用审计 | 创建、更新与逻辑删除 |
- **约束与索引**：`uk_staff_date_slot(staff_id, work_date, shift_slot)` 防止同一天同一班次重复排班；`idx_schedule_query(community_id, work_date, shift_slot, schedule_status)` 加速推荐派单过滤。

#### (16) `service_item` —— 社区养老服务项目表
| 字段名 | 类型 | 约束/默认 | 说明 |
| --- | --- | --- | --- |
| `id` | `BIGINT UNSIGNED` | PK, AI | 服务项目 ID |
| `community_id` | `BIGINT UNSIGNED` | FK, NULL | 适用社区 ID（`NULL` 表示全平台通用） |
| `item_code` | `VARCHAR(32)` | NOT NULL, UK | 服务项目编码 |
| `item_name` | `VARCHAR(100)` | NOT NULL | 服务项目名称 |
| `category` | `VARCHAR(32)` | NOT NULL | 服务分类：`MEAL`/`CLEANING`/`BATH`/`ESCORT`/`REHAB`/`COMPANION` |
| `required_skill_code` | `VARCHAR(32)` | NULL | 所需核心技能编码（对应 `service_skill.skill_code`） |
| `duration_minutes` | `INT` | DEFAULT `60` | 标准服务时长（分钟） |
| `price` | `DECIMAL(10,2)` | DEFAULT `0.00` | 参考收费标准（元/次） |
| `subsidy_eligible` | `TINYINT` | DEFAULT `1` | 是否支持社区助老补贴：1-支持，0-不支持 |
| `description` | `VARCHAR(500)` | NULL | 服务内容说明 |
| `status` | `TINYINT` | DEFAULT `1` | 上架状态：1-上架，0-下架 |
| `create_time` / `update_time` / `deleted` | `DATETIME` / `TINYINT` | 通用审计 | 创建、更新与逻辑删除 |
- **索引**：`uk_item_code`、`idx_item_cat_status(category, status, deleted)`、`idx_item_skill(required_skill_code)`。

---

### 3.4 订单预约、派单、执行与评价域（4 张）

#### (17) `service_order` —— 养老服务订单主表
| 字段名 | 类型 | 约束/默认 | 说明 |
| --- | --- | --- | --- |
| `id` | `BIGINT UNSIGNED` | PK, AI | 订单 ID |
| `order_no` | `VARCHAR(40)` | NOT NULL, UK | 唯一订单编号（如 `ORD202612080001`） |
| `community_id` | `BIGINT UNSIGNED` | FK, NOT NULL | 服务所属社区 ID（数据范围过滤冗余字段） |
| `elder_id` | `BIGINT UNSIGNED` | FK, NOT NULL | 被服务老人 ID |
| `requester_user_id` | `BIGINT UNSIGNED` | FK, NOT NULL | 下单人用户 ID（老人/家属/代录社工） |
| `service_item_id` | `BIGINT UNSIGNED` | FK, NOT NULL | 预约服务项目 ID |
| `appointment_date` / `appointment_slot` | `DATE` / `VARCHAR(20)` | NOT NULL | 预约日期与班次（`MORNING`/`AFTERNOON`/`EVENING`） |
| `service_address` / `contact_phone` | `VARCHAR(255)` / `VARCHAR(20)` | NOT NULL | 上门地址与联系电话快照 |
| `remark` | `VARCHAR(500)` | NULL | 预约特殊说明 |
| `total_amount` | `DECIMAL(10,2)` | DEFAULT `0.00` | 下单时服务项目参考价格快照 |
| `order_status` | `VARCHAR(32)` | DEFAULT `'PENDING_REVIEW'` | 10 阶段生命周期状态 |
| `reviewer_id` / `reviewed_at` / `review_remark` | `BIGINT` / `DATETIME` / `VARCHAR` | NULL | 审核工作人员 ID、审核时间、审核意见/驳回原因 |
| `cancel_reason` | `VARCHAR(255)` | NULL | 取消原因 |
| `depart_time` | `DATETIME` | NULL | 服务人员出发时间（由 `V5` 增量迁移新增，仅记录订单执行期出发工作节点，不存轨迹点） |
| `depart_lng` | `DECIMAL(10,7)` | NULL | 出发位置经度（范围 `-180` ~ `180`，可选，由 `V5` 增量迁移新增） |
| `depart_lat` | `DECIMAL(10,7)` | NULL | 出发位置纬度（范围 `-90` ~ `90`，可选，由 `V5` 增量迁移新增） |
| `version` | `INT` | DEFAULT `0` | 乐观锁版本号 |
| `create_time` / `update_time` / `deleted` | `DATETIME` / `TINYINT` | 通用审计 | 创建、更新与逻辑删除 |
- **索引**：`uk_order_no`、`idx_order_community_status(community_id, order_status, deleted)`、`idx_order_appt_slot(community_id, appointment_date, appointment_slot)`、`idx_order_create_time(create_time)`、`idx_order_elder(elder_id, appointment_date)`、`idx_order_requester(requester_user_id)`。
- **增量迁移与合规说明**：`depart_time`、`depart_lng`、`depart_lat` 三列通过 [V5__add_order_departure_columns.sql](file:///d:/project/graduate/database/migration/V5__add_order_departure_columns.sql) 增量扩展，不改动基线 `schema.sql` 及 `service_execution_record`（保护 `uk_exec_order` 签到唯一约束）；行踪轨迹属敏感个人信息，系统仅记录出发与到达两个离散工作节点，位置字段均允许为空。

#### (18) `order_dispatch` —— 派单记录表
| 字段名 | 类型 | 约束/默认 | 说明 |
| --- | --- | --- | --- |
| `id` | `BIGINT UNSIGNED` | PK, AI | 派单记录 ID |
| `order_id` | `BIGINT UNSIGNED` | FK, NOT NULL | 关联服务订单 ID（支持改派形成多条历史记录） |
| `staff_id` | `BIGINT UNSIGNED` | FK, NOT NULL | 指派服务人员 ID |
| `schedule_id` | `BIGINT UNSIGNED` | FK, NULL | 占用的排班记录 ID |
| `dispatcher_user_id` | `BIGINT UNSIGNED` | FK, NOT NULL | 派单操作人 ID |
| `recommend_score` | `DECIMAL(5,2)` | NULL | 系统辅助派单推荐匹配分（0–100） |
| `dispatch_status` | `VARCHAR(20)` | DEFAULT `'PENDING_ACCEPT'` | 状态：`PENDING_ACCEPT`/`ACCEPTED`/`REJECTED`/`REASSIGNED`/`CANCELLED` |
| `dispatched_at` / `responded_at` | `DATETIME` | — | 派单时间、接单/拒单响应时间 |
| `reject_reason` | `VARCHAR(255)` | NULL | 拒单原因 |
| `create_time` / `update_time` / `deleted` | `DATETIME` / `TINYINT` | 通用审计 | 创建、更新与逻辑删除 |
- **索引**：`idx_dispatch_order(order_id, dispatch_status)`、`idx_dispatch_staff(staff_id, dispatch_status)`。

#### (19) `service_execution_record` —— 服务执行过程记录表
| 字段名 | 类型 | 约束/默认 | 说明 |
| --- | --- | --- | --- |
| `id` | `BIGINT UNSIGNED` | PK, AI | 执行记录 ID |
| `order_id` | `BIGINT UNSIGNED` | FK, UK, NOT NULL | 关联服务订单 ID（1:1 唯一约束） |
| `staff_id` | `BIGINT UNSIGNED` | FK, NOT NULL | 执行服务人员 ID |
| `check_in_time` / `check_out_time` | `DATETIME` | NULL | 上门签到时间与完工签退时间 |
| `service_summary` / `abnormal_note` | `VARCHAR(1000)` / `VARCHAR(500)` | NULL | 服务过程总结与异常补充说明 |
| `exec_status` | `VARCHAR(20)` | DEFAULT `'IN_PROGRESS'` | 执行状态：`IN_PROGRESS`/`SUBMITTED`/`CONFIRMED` |
| `confirmed_by_user_id` / `confirmed_at` | `BIGINT UNSIGNED` / `DATETIME` | NULL | 用户确认人 ID 与确认时间 |
| `check_in_photo_url` | `VARCHAR(500)` | NULL | 上门签到照片相对访问路径（`/api/v1/files/{fileKey}`，由 `V3` 增量迁移新增） |
| `check_in_lng` | `DECIMAL(10,7)` | NULL | 签到经度（范围 `-180` ~ `180`，可选，由 `V3` 增量迁移新增） |
| `check_in_lat` | `DECIMAL(10,7)` | NULL | 签到纬度（范围 `-90` ~ `90`，可选，由 `V3` 增量迁移新增） |
| `create_time` / `update_time` / `deleted` | `DATETIME` / `TINYINT` | 通用审计 | 创建、更新与逻辑删除 |
- **约束与索引**：`uk_exec_order(order_id)`、`idx_exec_staff(staff_id, exec_status)`。
- **增量迁移说明**：上述 `check_in_photo_url`、`check_in_lng`、`check_in_lat` 三列严禁回改基线 `schema.sql`，统一通过 [V3__add_execution_proof_columns.sql](file:///d:/project/graduate/database/migration/V3__add_execution_proof_columns.sql) 增量扩展。

#### (20) `service_evaluation` —— 服务评价表
| 字段名 | 类型 | 约束/默认 | 说明 |
| --- | --- | --- | --- |
| `id` | `BIGINT UNSIGNED` | PK, AI | 评价 ID |
| `order_id` | `BIGINT UNSIGNED` | FK, UK, NOT NULL | 服务订单 ID（1:1 防重复评价） |
| `elder_id` / `staff_id` / `evaluator_user_id` | `BIGINT UNSIGNED` | FK, NOT NULL | 老人 ID、被评价服务人员 ID、评价提交人 ID |
| `overall_score` / `punctuality_score` / `attitude_score` | `TINYINT` | DEFAULT `5` | 总体满意度、准时到达、服务态度评分（1–5 分） |
| `comment_text` | `VARCHAR(500)` | NULL | 文字评价内容 |
| `create_time` / `update_time` / `deleted` | `DATETIME` / `TINYINT` | 通用审计 | 评价时间、更新时间、逻辑删除 |
- **约束与索引**：`uk_eval_order(order_id)`、`idx_eval_staff(staff_id, overall_score)`。

---

### 3.5 应急事件处置域（1 张）

#### (21) `emergency_event` —— 紧急事件上报与社区人工处置表
| 字段名 | 类型 | 约束/默认 | 说明 |
| --- | --- | --- | --- |
| `id` | `BIGINT UNSIGNED` | PK, AI | 事件 ID |
| `event_no` | `VARCHAR(40)` | NOT NULL, UK | 唯一事件编号 |
| `community_id` / `elder_id` / `reporter_user_id` | `BIGINT UNSIGNED` | FK, NOT NULL | 所属社区、涉事老人、上报人用户 ID |
| `event_type` | `VARCHAR(32)` | NOT NULL | 类型：`FALL`/`DISCOMFORT`/`DEVICE_ALERT`/`OTHER` |
| `severity_level` | `VARCHAR(16)` | DEFAULT `'HIGH'` | 紧急程度：`LOW`/`MEDIUM`/`HIGH` |
| `location_text` / `description` | `VARCHAR(255)` / `VARCHAR(500)` | NOT NULL | 发生地点描述与情况说明 |
| `event_status` | `VARCHAR(20)` | DEFAULT `'REPORTED'` | 状态：`REPORTED`/`DISPATCHED`/`PROCESSING`/`RESOLVED`/`FALSE_ALARM` |
| `handler_user_id` / `handled_at` / `handle_result` / `resolved_at` | `BIGINT` / `DATETIME` / `VARCHAR` | NULL | 受理工作人员、受理时间、处置结果、结案时间 |
| `create_time` / `update_time` / `deleted` | `DATETIME` / `TINYINT` | 通用审计 | 上报时间、更新时间、逻辑删除 |
- **索引**：`uk_emergency_no`、`idx_emergency_comm_status(community_id, event_status, deleted)`、`idx_emergency_elder(elder_id)`。

---

### 3.6 增量迁移演进表（V3–V17，全库共 26 张表）

基线脚本 `database/schema.sql` 现已合并 V3–V9 结构共 **23 张表**（21 张初始业务表 + `sys_file_upload` + `sys_user_community`）；`V2` 版本号预留跳号（详见 [database/migration/README.md](file:///d:/project/graduate/database/migration/README.md)）。后续 `V10`–`V17` 增量脚本进一步扩展了预约防呆、四类专项服务表单 JSON 字段、紧急求助超时期限与去重摘要、派单最低技能等级与评分快照，并在 `V14` / `V15` 新增 3 张治理审计表，使全库达到 **26 张表**：

#### (22) `sys_file_upload` —— 服务凭证文件上传记录表（V4 增量表）
| 字段名 | 类型 | 约束/默认 | 说明 |
| --- | --- | --- | --- |
| `id` | `BIGINT UNSIGNED` | PK, AI | 上传记录主键 ID |
| `file_key` | `VARCHAR(64)` | NOT NULL, UK | 服务端生成的 32 位 UUID 不可枚举文件标识 |
| `uploader_user_id` | `BIGINT UNSIGNED` | NOT NULL | 上传人用户 ID（关联 `sys_user.id`，重启后仍可校验未绑定图片归属） |
| `relative_path` | `VARCHAR(255)` | NOT NULL | 相对上传根目录路径（`yyyyMMdd/uuid.ext`，绝不存储服务器绝对路径） |
| `content_type` | `VARCHAR(64)` | NOT NULL | 实测图片 MIME 类型（`image/jpeg`/`image/png`/`image/webp`） |
| `file_size` | `BIGINT UNSIGNED` | DEFAULT `0` | 文件字节大小（上限 5MB） |
| `biz_type` | `VARCHAR(32)` | DEFAULT `'EXECUTION_CHECKIN'` | 业务归属类型 |
| `biz_id` | `BIGINT UNSIGNED` | NULL | 关联业务主键 ID（签到成功后回填 `service_order.id`） |
| `create_time` / `update_time` / `deleted` | `DATETIME` / `TINYINT` | 通用审计 | 创建、更新与逻辑删除 |
- **约束与索引**：`uk_file_upload_key(file_key)`、`idx_file_upload_uploader(uploader_user_id, deleted)`、`idx_file_upload_biz(biz_type, biz_id, deleted)`。

#### (23) `sys_user_community` —— 用户与社区多对多绑定表（V8 增量表）
| 字段名 | 类型 | 约束/默认 | 说明 |
| --- | --- | --- | --- |
| `id` | `BIGINT UNSIGNED` | PK, AI | 主键 ID |
| `user_id` | `BIGINT UNSIGNED` | NOT NULL, FK | 用户 ID（-> `sys_user.id`） |
| `community_id` | `BIGINT UNSIGNED` | NOT NULL, FK | 社区 ID（-> `community_info.id`） |
| `create_time` / `update_time` / `deleted` | `DATETIME` / `TINYINT` | 通用审计 | 创建、更新与逻辑删除 |
- **约束与索引**：`uk_user_community(user_id, community_id)`、`idx_uc_community(community_id, deleted)`、`fk_uc_user`、`fk_uc_community`。

#### (24) `service_follow_up` —— 低评分服务评价回访待办表（V14 增量表）
| 字段名 | 类型 | 约束/默认 | 说明 |
| --- | --- | --- | --- |
| `id` | `BIGINT UNSIGNED` | PK, AI | 回访任务主键 ID |
| `evaluation_id` | `BIGINT UNSIGNED` | NOT NULL, UK | 关联低评分评价 ID（`overall_score <= 3`） |
| `state` | `VARCHAR(16)` | DEFAULT `'PENDING'` | 回访状态：`PENDING`/`OPEN`/`CLOSED` |
| `created_at` / `closed_at` | `DATETIME` | DEFAULT NOW / NULL | 创建与关闭时间 |
- **索引**：`idx_follow_state(state, created_at)`。

#### (25) `service_follow_up_record` —— 低评分回访处理记录表（V14 增量表）
| 字段名 | 类型 | 约束/默认 | 说明 |
| --- | --- | --- | --- |
| `id` | `BIGINT UNSIGNED` | PK, AI | 记录主键 ID |
| `follow_id` | `BIGINT UNSIGNED` | NOT NULL | 关联 `service_follow_up.id` |
| `actor_id` | `BIGINT UNSIGNED` | NOT NULL | 回访经办人 `sys_user.id` |
| `note` | `VARCHAR(500)` | NOT NULL | 回访沟通结果与改进措施 |
| `created_at` | `DATETIME` | DEFAULT NOW | 登记时间 |
- **索引**：`idx_follow_record(follow_id, created_at)`。

#### (26) `sys_sensitive_access_log` —— 敏感信息访问与导出审计表（V15 增量表）
| 字段名 | 类型 | 约束/默认 | 说明 |
| --- | --- | --- | --- |
| `id` | `BIGINT UNSIGNED` | PK, AI | 审计记录主键 ID |
| `actor_id` | `BIGINT UNSIGNED` | NOT NULL | 操作人 `sys_user.id` |
| `community_id` | `BIGINT UNSIGNED` | NULL | 归属社区 ID（跨社区汇总导出时可为空） |
| `action_code` | `VARCHAR(40)` | NOT NULL | 访问/导出动作码（如揭示联系方式、导出老人/订单 CSV） |
| `object_id` | `BIGINT UNSIGNED` | NULL | 被访问业务对象主键 ID |
| `purpose` | `VARCHAR(48)` | NULL | 登记的查询或导出用途（不记录敏感字段明文） |
| `row_count_exported` | `INT` | NULL | 导出记录行数（导出类动作填写） |
| `created_at` | `DATETIME` | DEFAULT NOW | 访问时间 |
- **索引**：`idx_audit_scope(community_id, created_at)`、`idx_audit_actor(actor_id, created_at)`。

---

## 4. 核心状态枚举与数据范围汇总

| 表名.字段名 | 允许枚举值 | 语义说明 |
| --- | --- | --- |
| `sys_role.data_scope` | `COMMUNITY_SET` / `COMMUNITY` / `SELF` / `FAMILY_ELDER` | 绑定社区集合 / 本社区 / 本人 / 已绑定老人 |
| `family_relation.bind_status` | `PENDING` / `APPROVED` / `REJECTED` | 待审核 / 已绑定 / 已驳回 |
| `need_assessment.suggested_level` | `LEVEL_1_LIGHT` / `LEVEL_2_MEDIUM` / `LEVEL_3_INTENSIVE` | 轻度 / 中度 / 重点照护建议参考 |
| `service_staff.service_status` | `ACTIVE` / `LEAVE` / `INACTIVE` | 在岗 / 休假 / 离岗 |
| `staff_schedule.shift_slot` | `MORNING` / `AFTERNOON` / `EVENING` | 上午 / 下午 / 晚间班次 |
| `staff_schedule.schedule_status` | `AVAILABLE` / `FULL` / `OFF` | 可约 / 已满 / 停排 |
| `service_order.order_status` | `PENDING_REVIEW` / `REVIEW_REJECTED` / `PENDING_DISPATCH` / `DISPATCHED` / `ACCEPTED` / `IN_SERVICE` / `PENDING_CONFIRM` / `COMPLETED` / `EVALUATED` / `CANCELLED` | 订单 10 阶段全生命周期 |
| `order_dispatch.dispatch_status` | `PENDING_ACCEPT` / `ACCEPTED` / `REJECTED` / `REASSIGNED` / `CANCELLED` | 待接单 / 已接单 / 已拒单 / 已改派 / 已作废 |
| `service_execution_record.exec_status` | `IN_PROGRESS` / `SUBMITTED` / `CONFIRMED` | 执行中 / 已完工提交 / 用户已确认 |
| `emergency_event.event_status` | `REPORTED` / `DISPATCHED` / `PROCESSING` / `RESOLVED` / `FALSE_ALARM` | 已上报 / 已指派核查 / 处置中 / 已结案 / 误报关闭 |

---

## 5. 反冗余设计、性能与扩展性说明

1. **三范式解耦与适度快照冗余**：
   - 用户-角色、角色-权限、人员-技能、老人-家属均通过独立中间表关联，消除多值字段冗余；
   - `service_order` 保留 `total_amount`（下单时项目价格快照）、`service_address` 与 `contact_phone`（当时地址电话快照），防止后续服务项目调价或老人搬迁修改历史已完结订单的账目与记录；保留 `community_id` 以直接支撑 `idx_order_community_status` 社区数据范围索引检索，避免高频看板查询每次必须 `JOIN elder_profile`。
2. **可选账号解耦设计**：
   - `elder_profile.user_id` 允许为 `NULL`（高龄失能老人不会操作手机时，可由社区工作人员代建档案、家属代为预约）；
   - `service_staff.user_id` 允许为 `NULL`（既支持关联外勤执行账号，也支持仅登记线下排班信息）。
3. **1:1 与 1:N 精确约束**：
   - `service_order` 与 `order_dispatch` 采用 **1:N** 设计，完整留存拒单/改派轨迹；
   - `service_order` 与 `service_execution_record`、`service_evaluation` 分别通过 `uk_exec_order` 和 `uk_eval_order` 保证 **1:1** 唯一性，杜绝重复完工与刷评价。
4. **后续扩展策略**：
   - 严禁破坏基线 `schema.sql` 既有表结构，所有新增字段与新表均通过 [database/migration/](file:///d:/project/graduate/database/migration/README.md) 按版本台账演进（当前已演进至 **`V17`**，全库共 **26 张表**：基线 23 张 + V14/V15 新增 3 张；`V2` 预留跳号）。

---

## 6. 初始化测试数据与演示账号清单

[init-data.sql](file:///d:/project/graduate/database/init-data.sql) 为全库 **21 张表** 均预置了虚构演示数据，所有账号统一初始密码为 **`Yilin@2026`**（BCrypt 加密存储）：

| 账号 (`username`) | 角色 (`role_code`) | 所属社区 | 适用端 | 说明 |
| --- | --- | --- | --- | --- |
| `admin` | `AREA_ADMIN` | 绑定全部现有社区 (`1, 2`) | 管理后台 | 区域管理员，管理绑定社区及其下调度员与业务数据 |
| `staff01` | `DISPATCHER` | 阳光社区 | 管理后台 | 社区调度工作人员，拥有阳光社区档案/审核/派单/应急处置权限 |
| `staff02` | `DISPATCHER` | 翠湖社区 | 管理后台 | 翠湖社区工作人员，验证社区 Data Scope 隔离 |
| `worker01` | `WORKER` | 阳光社区 | 移动端/外勤 | 关联 `service_staff` 工号 `STF202601`（赵春梅，6年经验，评分 5.00） |
| `worker02` | `WORKER` | 阳光社区 | 移动端/外勤 | 关联 `service_staff` 工号 `STF202602`（孙建华，4年经验，评分 4.85） |
| `elder01` | `ELDER` | 阳光社区 | 移动用户端 | 关联老人档案 `ELD20260001`（周长青） |
| `elder02` | `ELDER` | 翠湖社区 | 移动用户端 | 关联老人档案 `ELD20260002`（吴秀芳） |
| `family01` | `FAMILY` | 阳光社区 | 移动用户端 | 已审核绑定 `ELD20260001`（`APPROVED`），另有一条对 `ELD20260003` 的 `PENDING` 待审绑定 |

- **预置闭环订单覆盖**：5 笔演示订单分别处于 `EVALUATED`、`IN_SERVICE`、`DISPATCHED`、`PENDING_DISPATCH`、`PENDING_REVIEW`，配套 2 条应急事件（`RESOLVED` + `REPORTED`）、3 条站内通知与 3 条审计日志，可直接支持第一至第四阶段接口联调与现场答辩演示。
