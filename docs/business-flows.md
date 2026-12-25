# 安颐云 —— 核心业务流程与服务闭环设计说明书

> **文档定位**：本文档聚焦「安颐云」13 个核心业务模块的流转细节，重点拆解从**服务预约 → 订单审核 → 辅助派单 → 服务执行 → 确认验收 → 服务评价**的完整业务闭环，并梳理老人建档与需求评估、服务供给与排班、紧急事件人工处置及运营数据统计四条核心业务链路。所有表名、字段名与状态码均与 [schema.sql](file:///d:/project/graduate/database/schema.sql) 保持严格一致。

---

## 1. 核心主闭环：服务预约到完成评价全流程

### 1.1 端到端跨角色业务流程图

```mermaid
flowchart TD
    subgraph ClientSide["需求侧: 老年用户 / 家属用户 (mobile-web)"]
        U1["1. 浏览已上架服务项目\n校验老人档案与社区可约情况"]
        U2["2. 选择服务对象/日期/班次提交预约\n生成 service_order(PENDING_REVIEW)"]
        U3{"等待审核或派单期间\n是否主动取消?"}
        U4["查看驳回原因 / 取消确认"]
        U5["查看已派单人员与上门进度"]
        U6["9. 查看执行总结并确认服务完工\norder_status -> COMPLETED"]
        U7["10. 提交多维评分与评语\norder_status -> EVALUATED"]
    end

    subgraph StaffAdmin["管理调度侧: 社区工作人员 / 管理员 (admin-web)"]
        S1["3. 审核待审订单\n校验服务合理性与社区归属"]
        S2["填写驳回原因\norder_status -> REVIEW_REJECTED"]
        S3["4. 审核通过\norder_status -> PENDING_DISPATCH"]
        S4["5. 拉取辅助派单推荐列表\n按技能+排班+同社区+评分计算 recommend_score"]
        S5["6. 确认派单或改派\n写入 order_dispatch(PENDING_ACCEPT)\n锁定排班 booked_orders + 1"]
    end

    subgraph ExecSide["服务执行侧: 服务人员 (STAFF 执行岗)"]
        E1{"7. 响应派单任务\n接单或拒单?"}
        E2["填写拒单原因\ndispatch_status -> REJECTED\n释放排班 booked_orders - 1"]
        E3["确认接单\norder_status -> ACCEPTED"]
        E4["8a. 上门签到开始服务\norder_status -> IN_SERVICE\n写 service_execution_record(IN_PROGRESS)"]
        E5["8b. 填写过程总结与异常备注并签退\norder_status -> PENDING_CONFIRM\nexec_status -> SUBMITTED"]
    end

    subgraph SystemFeedback["系统自动联动与数据反哺"]
        N1["写入 sys_notification 站内通知\n(审核/派单/签到/完工提醒)"]
        F1["重算 service_staff.avg_rating\n并归档至数据统计看板"]
    end

    U1 --> U2 --> U3
    U3 -->|"主动取消"| U4
    U3 -->|"提交审核"| S1
    S1 -->|"驳回"| S2 --> N1 --> U4
    S1 -->|"通过"| S3 --> S4 --> S5 --> N1
    S5 --> E1
    E1 -->|"拒单"| E2 --> S4
    E1 -->|"接单"| E3 --> N1 --> U5
    E3 --> E4 --> N1
    E4 --> E5 --> N1 --> U6 --> U7 --> F1
```

### 1.2 订单全生命周期与四表协同状态机

订单闭环涉及四张核心表的状态同步：`service_order.order_status`、`order_dispatch.dispatch_status`、`service_execution_record.exec_status`、`staff_schedule.schedule_status`。

```mermaid
stateDiagram-v2
    [*] --> PENDING_REVIEW : 下单预约(校验档案与项目上架)
    PENDING_REVIEW --> REVIEW_REJECTED : 工作人员审核驳回(填原因)
    PENDING_REVIEW --> PENDING_DISPATCH : 工作人员审核通过
    PENDING_REVIEW --> CANCELLED : 下单人/工作人员取消

    PENDING_DISPATCH --> DISPATCHED : 确认派单(生成派单记录并锁定排班)
    PENDING_DISPATCH --> CANCELLED : 派单前取消(记录原因)

    DISPATCHED --> ACCEPTED : 服务人员接单
    DISPATCHED --> PENDING_DISPATCH : 服务人员拒单或管理员改派(释放排班)

    ACCEPTED --> IN_SERVICE : 服务人员上门签到(创建执行记录)
    IN_SERVICE --> PENDING_CONFIRM : 填写服务总结并提交完工
    PENDING_CONFIRM --> COMPLETED : 老人/家属确认验收完成
    COMPLETED --> EVALUATED : 老人/家属提交多维评价

    REVIEW_REJECTED --> [*]
    CANCELLED --> [*]
    EVALUATED --> [*]
```

#### 四表协同状态映射明细

| 订单状态 (`service_order.order_status`) | 派单状态 (`order_dispatch.dispatch_status`) | 执行记录 (`service_execution_record.exec_status`) | 排班名额 (`staff_schedule.booked_orders`) | 核心业务约束 |
| --- | --- | --- | --- | --- |
| `PENDING_REVIEW` | 无记录 | 无记录 | 未占用 | 需检验老人档案在管、家属绑定已 `APPROVED`（代约时）、项目已上架 |
| `REVIEW_REJECTED` | 无记录 | 无记录 | 未占用 | 必填 `review_remark`，终态不可恢复 |
| `PENDING_DISPATCH` | 无有效记录（或上一条为 `REJECTED`/`REASSIGNED`） | 无记录 | 未占用（若由拒单/改派回退则已释放） | 允许拉取推荐人员并派单，也允许派单前取消 |
| `DISPATCHED` | `PENDING_ACCEPT` | 无记录 | **已占用 `+1`**（若达上限置 `FULL`） | 使用 `version` 乐观锁锁定排班；此时禁止直接绕过改派再派 |
| `ACCEPTED` | `ACCEPTED` | 无记录 | 已占用 | 服务人员已确认接单，等待到达约定上门时间窗口 |
| `IN_SERVICE` | `ACCEPTED` | `IN_PROGRESS` | 已占用 | 记录 `check_in_time`，移动端实时显示“服务中” |
| `PENDING_CONFIRM` | `ACCEPTED` | `SUBMITTED` | 已占用 | 必填 `service_summary` 与 `check_out_time` 后方可提交 |
| `COMPLETED` | `ACCEPTED` | `CONFIRMED` | 已占用 | 记录 `confirmed_by_user_id` 与 `confirmed_at`，解锁评价 |
| `EVALUATED` | `ACCEPTED` | `CONFIRMED` | 已占用 | 写入 `service_evaluation`，异步/同事务更新 `service_staff.avg_rating` |
| `CANCELLED` | 若有未完成派单置 `CANCELLED` | 无记录 | 未占用 | 仅允许在 `PENDING_REVIEW` 与 `PENDING_DISPATCH` 阶段直接取消 |

### 1.3 闭环关键节点端到端交互时序图

```mermaid
sequenceDiagram
    actor Req as "老人 / 家属"
    actor StaffAdmin as "社区工作人员"
    actor Worker as "服务人员(执行岗)"
    participant OrderSvc as "OrderService (后端事务)"
    participant DB as "MySQL 8.0"
    participant Notify as "NotificationService"

    Req->>OrderSvc: POST /api/v1/orders (提交预约)
    OrderSvc->>DB: 校验 elder_profile + family_relation + service_item\n插入 service_order(PENDING_REVIEW)
    OrderSvc->>Notify: 通知本社区工作人员有新预约待审
    OrderSvc-->>Req: 返回订单号 ORD...

    StaffAdmin->>OrderSvc: POST /api/v1/orders/{id}/review (审核通过)
    OrderSvc->>DB: 乐观锁更新 order_status = PENDING_DISPATCH
    OrderSvc->>Notify: 通知下单人“预约已审核通过，等待派单”

    StaffAdmin->>OrderSvc: GET /api/v1/orders/{id}/recommend-staff
    OrderSvc->>DB: 查询技能匹配 + 当日班次空闲 + 同社区人员并评分
    OrderSvc-->>StaffAdmin: 返回候选人员及 recommend_score 降序列表

    StaffAdmin->>OrderSvc: POST /api/v1/orders/{id}/dispatch (确认派单)
    OrderSvc->>DB: 事务: 校验并占 staff_schedule(booked_orders + 1)\n插入 order_dispatch(PENDING_ACCEPT) + 更新订单 DISPATCHED
    OrderSvc->>Notify: 通知服务人员接单、通知老人/家属已派单

    alt 服务人员拒单
        Worker->>OrderSvc: POST /api/v1/orders/{id}/reject (拒单原因)
        OrderSvc->>DB: 事务: 派单置 REJECTED + 释放排班(booked_orders - 1)\n订单回退 PENDING_DISPATCH
        OrderSvc->>Notify: 提醒社区工作人员重新派单
    else 服务人员接单并完成服务
        Worker->>OrderSvc: POST /api/v1/orders/{id}/accept
        OrderSvc->>DB: 派单置 ACCEPTED + 订单置 ACCEPTED
        Worker->>OrderSvc: POST /api/v1/orders/{id}/check-in
        OrderSvc->>DB: 插入 service_execution_record(IN_PROGRESS) + 订单 IN_SERVICE
        Worker->>OrderSvc: POST /api/v1/orders/{id}/submit-completion
        OrderSvc->>DB: 更新 exec_status = SUBMITTED + 订单 PENDING_CONFIRM
        OrderSvc->>Notify: 提醒老人与家属确认服务完工

        Req->>OrderSvc: POST /api/v1/orders/{id}/confirm
        OrderSvc->>DB: 更新 exec_status = CONFIRMED + 订单 COMPLETED

        Req->>OrderSvc: POST /api/v1/orders/{id}/evaluate
        OrderSvc->>DB: 插入 service_evaluation + 订单 EVALUATED\n重算 service_staff.avg_rating
        OrderSvc-->>Req: 服务闭环圆满完成
    end
```

### 1.4 辅助派单推荐规则设计

「安颐云」的辅助派单采用**“硬性准入过滤 + 透明可解释加权评分 + 人工最终确认”**机制，既辅助社区工作人员快速决策，又避免黑盒自动派单造成现实服务冲突。

1. **第一阶段：硬性准入过滤（必须同时满足）**
   - `service_staff.service_status = 'ACTIVE'` 且未逻辑删除；
   - 若 `service_item.required_skill_code` 非空，服务人员必须在 `staff_skill_rel` 中关联对应的 `service_skill`；
   - 在订单 `appointment_date` 与 `appointment_slot` 下，存在 `staff_schedule` 排班记录，且 `schedule_status = 'AVAILABLE'` 并且 `booked_orders < max_orders`。
2. **第二阶段：综合推荐分 `recommend_score` 计算（满分 100 分，结果持久化至 `order_dispatch.recommend_score`）**
   - **社区同域优先（30 分）**：`service_staff.community_id == service_order.community_id` 得 `30` 分，跨社区支援（若系统允许）得 `10` 分，降低路程通勤耗时；
   - **当日时段余量均衡度（30 分）**：按 `(max_orders - booked_orders) / max_orders * 30` 计算，优先推荐当前时段负荷较轻的服务人员；
   - **历史服务口碑分（25 分）**：按 `service_staff.avg_rating / 5.0 * 25` 计算，鼓励高满意度护理员获得优先推荐；
   - **从业资历与技能等级（15 分）**：结合 `staff_skill_rel.cert_level` 与 `service_staff.work_years` 折算基础资历加分（封顶 `15` 分）。
3. **第三阶段：人工确认派单**：系统按 `recommend_score` 降序展示候选名单及分项依据（如“同社区 / 余 2 单 / 评分 4.92”），由社区工作人员一键选中并确认派单。

### 1.5 异常处理与并发一致性规则

- **审核驳回**：仅 `PENDING_REVIEW` 状态可驳回；必须填写 `review_remark`，订单进入 `REVIEW_REJECTED` 终态，并推送站内通知。
- **用户/工作人员取消**：仅 `PENDING_REVIEW`、`PENDING_DISPATCH` 状态允许直接取消，需填写 `cancel_reason`。
- **服务人员拒单**：仅 `DISPATCHED` 状态可拒单，必填 `reject_reason`，系统在同一事务内将该次 `order_dispatch` 标为 `REJECTED`，原子回退 `staff_schedule.booked_orders - 1`（若原为 `FULL` 则恢复 `AVAILABLE`），并将订单回退为 `PENDING_DISPATCH`。
- **工作人员改派**：当订单处于 `DISPATCHED`（服务人员超时未接单）时，允许管理员/工作人员发起改派，事务内将原 `order_dispatch` 标为 `REASSIGNED` 并释放原排班，再为新人员生成 `PENDING_ACCEPT` 派单并占用新排班。
- **并发防重**：审核、派单、排班名额扣减均基于 MyBatis-Plus `@Version` 乐观锁更新，若并发冲突返回 `HTTP 409`，前端提示刷新订单最新状态后重试。

---

## 2. 需求侧流程：老人档案、家属关系与养老需求评估

```mermaid
flowchart TD
    A["社区工作人员在管理端建立老人档案\nelder_profile (community_id, living_status, care_level)"] --> B{"是否关联老人账号?"}
    B -->|"绑定 sys_user(ELDER)"| C["老人可登录移动端查看档案与自助下单"]
    B -->|"暂不绑定账号"| D["由社区或已绑定家属代为管理预约"]

    E["家属用户登录移动端\n发起关联老人绑定申请\n写 family_relation(bind_status='PENDING')"] --> F["社区工作人员审核\n核验亲属关系与联系方式"]
    F -->|"审核驳回"| G["bind_status -> REJECTED\n站内通知家属核实后重提"]
    F -->|"审核通过"| H["bind_status -> APPROVED\n解锁代约服务 / 监督记录 / 紧急通知接收"]

    A --> I["社区工作人员发起养老需求辅助评估\n录入 adl_score + living_risk_score + social_support_score"]
    I --> J["规则引擎计算建议分级 suggested_level\nLEVEL_1_LIGHT / LEVEL_2_MEDIUM / LEVEL_3_INTENSIVE\n生成 recommended_services"]
    J --> K["保存 need_assessment 记录\n同步更新 elder_profile.care_level 参考等级\n(页面明确标注: 仅作社区服务参考, 非医学诊断)"]
```

---

## 3. 供给侧流程：服务项目、服务人员与排班管理

```mermaid
flowchart LR
    SK["1. 维护服务技能字典\nservice_skill (skill_code, skill_name)"] --> ITEM["2. 维护社区服务项目\nservice_item (category, price, duration_minutes, required_skill_code)"]
    SK --> STAFF["3. 维护服务人员与技能资质\nservice_staff + staff_skill_rel (cert_level)"]
    STAFF --> SCHED["4. 编排服务人员日/班次排班\nstaff_schedule (work_date, shift_slot: MORNING/AFTERNOON/EVENING, max_orders)"]
    ITEM -->|"上架状态 status=1"| MARKET["移动端可预约服务目录"]
    SCHED -->|"status=AVAILABLE & booked < max"| DISPATCH_POOL["辅助派单可用运力池"]
```

- **供给前置约束**：服务项目下架（`status = 0`）后，移动端立即不可新下单，但不影响已下单历史订单的继续履约与评价；服务人员离岗或休假（`service_status` 为 `LEAVE`/`INACTIVE`）时，自动从辅助派单候选池剔除。

---

## 4. 应急处置闭环：紧急事件上报与社区人工处置

> **业务边界声明**：本流程为社区内部应急告警与工作人员人工核查处置工作流，不具备自动对接 120/110 或医疗急救系统的功能；紧急情况页面固定提示法定急救电话。

```mermaid
flowchart TD
    E_SUB["老人或已绑定家属在移动端一键紧急求助\n选择类型 FALL/DISCOMFORT/DEVICE_ALERT/OTHER\n填写位置与说明"] --> E_CREATE["生成 emergency_event\n初始状态 event_status = REPORTED"]
    E_CREATE --> E_PUSH["推送高优站内通知 sys_notification(EMERGENCY)\n触达所属社区值班工作人员 + 该老人已绑定家属"]
    E_PUSH --> E_HANDLE["社区工作人员在管理端受理事件\n指派现场核查人员\nevent_status -> DISPATCHED"]
    E_HANDLE --> E_PROC["登记现场处置情况\nevent_status -> PROCESSING"]
    E_PROC --> E_RES{"现场核查结果"}
    E_RES -->|"确认发生并处理完毕"| E_DONE["填写 handle_result 与 resolved_at\nevent_status -> RESOLVED"]
    E_RES -->|"误触或测试误报"| E_FALSE["填写核实说明并关闭\nevent_status -> FALSE_ALARM"]
    E_DONE & E_FALSE --> E_NOTIFY["发送结案回执通知给上报人及绑定家属\n并纳入社区应急处置统计"]
```

---

## 5. 数据统计与运营分析链路

```mermaid
flowchart LR
    SRC1["elder_profile / need_assessment\n老人规模与照护分级分布"] --> AGG
    SRC2["service_order / service_item\n订单状态分布 / 服务分类占比 / 近30天趋势"] --> AGG
    SRC3["service_staff / staff_schedule\n人员排班饱和度与接单工作负荷"] --> AGG
    SRC4["service_evaluation\n满意度平均分与服务人员口碑排行"] --> AGG
    SRC5["emergency_event\n紧急事件上报量与处置结案率"] --> AGG

    AGG["后端聚合统计引擎\n(按用户 Data Scope: ALL 全平台 / COMMUNITY 本社区过滤)"] --> BI["admin-web ECharts 可视化看板\n核心指标卡 / 趋势折线图 / 占比饼图 / 负荷柱状图"]
```

- **统计口径说明**：所有看板数据均直接聚合自 MySQL 真实业务表（排除 `deleted = 1` 逻辑删除数据）；`ADMIN` 可切换查看全平台及各社区对比数据，`STAFF` 仅自动聚合所在 `community_id` 的本社区运营数据。
