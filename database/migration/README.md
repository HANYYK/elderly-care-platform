# 数据库迁移目录说明

本目录用于管理第一阶段基线建立之后的增量数据库结构变更（DDL）与种子数据补丁。

## 命名规范
- 采用顺序版本号命名：`V{序号}__{简短英文描述}.sql`，例如：
  - `V1__init_stage1_baseline.sql`：第一阶段基线说明占位
  - `V2__add_service_order_indexes.sql`：第二阶段索引补充
  - `V3__add_execution_proof_columns.sql`：为 `service_execution_record` 增加 `check_in_photo_url`、`check_in_lng`、`check_in_lat` 三个上门签到凭证字段（默认 `NULL`）
- 严禁直接修改已发布的迁移文件；所有字段新增必须提供明确 `COMMENT` 和默认值。
