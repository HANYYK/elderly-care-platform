# 数据库迁移目录说明

本目录用于管理第一阶段基线建表（`database/schema.sql`，21 张核心表）之后的增量数据库结构变更（DDL）与种子数据补丁。

## 命名与演进规范
- 采用顺序版本号命名：`V{序号}__{简短英文描述}.sql`。
- 严禁直接修改已发布的迁移文件与 `database/schema.sql` 既有 21 张表结构；所有新增表/字段必须提供明确 `COMMENT` 和默认值。

## 迁移版本台账

| 版本号 | 脚本文件 | 当前状态 | 变更内容与说明 |
| --- | --- | --- | --- |
| `V1` | `V1__init_stage1_baseline.sql` | 已应用（基线占位） | 第一阶段 21 张核心业务表由 `database/schema.sql` 一次性建立，`V1` 仅作基线版本锚点 |
| `V2` | `V2__add_service_order_indexes.sql` | **预留跳号（未执行）** | 原规划用于第二阶段补充订单多维复合索引；实际实施时相关索引（`idx_order_community_status`、`idx_order_elder_status`、`idx_order_appt_date` 等）已直接纳入 `database/schema.sql` 一次性建齐，故保留 `V2` 版本号未生成空脚本，从 `V3` 起继续递增 |
| `V3` | `V3__add_execution_proof_columns.sql` | 已应用 | 为 `service_execution_record` 新增 `check_in_photo_url`、`check_in_lng`、`check_in_lat` 三个上门签到凭证字段（默认 `NULL`） |
| `V4` | `V4__add_sys_file_upload_table.sql` | 已应用 | 新增第 22 张表 `sys_file_upload`，将文件上传元数据、相对存储路径及上传者用户归属持久化落库，替代单机内存映射 |
| `V5` | `V5__add_order_departure_columns.sql` | 已应用 | 为 `service_order` 新增 `depart_time`、`depart_lng`、`depart_lat` 三个出发工作节点留痕字段（位置字段均允许为空，不改动 `service_execution_record`） |
| `V6` | `V6__split_staff_role_and_permissions.sql` | 已应用 | 将 `STAFF` 拆分为 `DISPATCHER`（社区调度员）与 `WORKER`（上门服务人员），迁移测试账号归属并按角色边界矩阵收口 `ADMIN` / `DISPATCHER` / `WORKER` 权限 |
| `V7` | `V7__security_and_performance_hardening.sql` | 已应用 | 安全加固、幂等结构补齐（`token_version`）与 6 组核心复合索引优化 |
| `V8` | `V8__area_admin_and_user_community.sql` | 已应用 | 取消平台超管 `ADMIN`，原地升级为 `AREA_ADMIN`（区域管理员）；新增 `sys_user_community` 用户-社区绑定表；初始化 `admin` 绑定全量现有社区；裁剪 `system:role:create/update/assign/delete` 与 `system:permission:view` 权限 |
| `V9` | `V9__dispatcher_user_manage_permissions.sql` | 已应用 | 为 `DISPATCHER`（社区调度员）授予 `system:user:list/create/update/delete` 权限，支持本社区成员账号管理 |
