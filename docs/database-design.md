# 颐邻云 —— 数据库设计文档

## 1. 设计规范

1. **数据库版本与字符集**：MySQL 8.0，统一使用 `utf8mb4` 字符集与 `utf8mb4_0900_ai_ci` 排序规则，存储引擎统一为 `InnoDB`。
2. **命名规范**：表名与字段名全部采用全小写蛇形命名法（`snake_case`），主键统一命名为 `id`（`BIGINT UNSIGNED AUTO_INCREMENT`）。
3. **通用审计字段**：核心业务表统一包含 `create_time`、`update_time`、`deleted`（逻辑删除标识：`0` 未删除、`1` 已删除）。
4. **并发与状态控制**：服务订单表与排班表引入 `version` 乐观锁字段；订单、派单、执行记录、应急事件均设计清晰的字符串枚举状态码，避免魔法数字难以阅读。
5. **隐私与脱敏要求**：测试数据严禁使用真实个人姓名、真实手机号与真实身份证号；档案中证件号字段预留脱敏存储长度。

## 2. 数据库 ER 图（21 张核心表）

```mermaid
erDiagram
    community_info ||--o{ sys_user : "归属社区"
    community_info ||--o{ elder_profile : "所属社区"
    community_info ||--o{ service_staff : "服务社区"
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

    service_staff ||--o{ staff_skill_rel : "具备技能"
    service_skill ||--o{ staff_skill_rel : "技能关联"
    service_staff ||--o{ staff_schedule : "排班记录"

    elder_profile ||--o{ service_order : "被服务老人"
    service_item ||--o{ service_order : "预约项目"
    service_order ||--o{ order_dispatch : "派单记录"
    service_staff ||--o{ order_dispatch : "接单人员"
    service_order ||--o| service_execution_record : "执行记录"
    service_order ||--o| service_evaluation : "服务评价"
    elder_profile ||--o{ emergency_event : "紧急上报"
```

## 3. 数据表清单（21 张）

| 序号 | 表名 | 所属域 | 说明 |
| --- | --- | --- | --- |
| 1 | `community_info` | 基础与RBAC | 社区基础信息表 |
| 2 | `sys_user` | 基础与RBAC | 系统用户表（四类角色统一登录凭证） |
| 3 | `sys_role` | 基础与RBAC | 角色表 |
| 4 | `sys_permission` | 基础与RBAC | 菜单与接口权限表 |
| 5 | `sys_user_role` | 基础与RBAC | 用户-角色关联表 |
| 6 | `sys_role_permission` | 基础与RBAC | 角色-权限关联表 |
| 7 | `sys_operation_log` | 基础与RBAC | 关键业务操作审计日志表 |
| 8 | `sys_notification` | 通知域 | 站内通知消息表 |
| 9 | `elder_profile` | 老人域 | 老年人基础档案表 |
| 10 | `family_relation` | 老人域 | 老人与家属绑定关系表 |
| 11 | `need_assessment` | 老人域 | 社区养老需求辅助评估表（非医学诊断） |
| 12 | `service_skill` | 服务与人员域 | 服务技能标签字典表 |
| 13 | `service_staff` | 服务与人员域 | 服务人员档案表 |
| 14 | `staff_skill_rel` | 服务与人员域 | 服务人员-技能关联表 |
| 15 | `staff_schedule` | 服务与人员域 | 服务人员排班表 |
| 16 | `service_item` | 服务与人员域 | 社区养老服务项目表 |
| 17 | `service_order` | 订单域 | 养老服务订单主表（含 10 阶段生命周期状态） |
| 18 | `order_dispatch` | 订单域 | 订单派单与接单记录表 |
| 19 | `service_execution_record` | 订单域 | 服务上门执行过程记录表 |
| 20 | `service_evaluation` | 订单域 | 服务评价与满意度打分表 |
| 21 | `emergency_event` | 应急域 | 紧急事件上报与社区人工处置记录表 |

## 4. 关键状态字段枚举说明

- **`service_order.order_status`**：`PENDING_REVIEW`（待审核）、`REVIEW_REJECTED`（审核驳回）、`PENDING_DISPATCH`（待派单）、`DISPATCHED`（已派单待接单）、`ACCEPTED`（已接单待服务）、`IN_SERVICE`（服务执行中）、`PENDING_CONFIRM`（待用户确认）、`COMPLETED`（已完成待评价）、`EVALUATED`（已评价）、`CANCELLED`（已取消）。
- **`order_dispatch.dispatch_status`**：`PENDING_ACCEPT`（待接单）、`ACCEPTED`（已接单）、`REJECTED`（已拒单）、`REASSIGNED`（已改派）、`CANCELLED`（已作废）。
- **`service_execution_record.exec_status`**：`IN_PROGRESS`（执行中）、`SUBMITTED`（已完工提交）、`CONFIRMED`（用户已确认）。
- **`emergency_event.event_status`**：`REPORTED`（已上报待受理）、`DISPATCHED`（已指派现场核查）、`PROCESSING`（处置中）、`RESOLVED`（已处置结案）、`FALSE_ALARM`（误报关闭）。
- **`family_relation.bind_status`**：`PENDING`（待审核）、`APPROVED`（已绑定）、`REJECTED`（已驳回）。

> 完整字段定义、外键约束及索引请直接查阅 [schema.sql](file:///d:/project/graduate/database/schema.sql)。
