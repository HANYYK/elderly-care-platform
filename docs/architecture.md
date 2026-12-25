# 安颐云 —— 系统架构设计文档

> **项目名称**：基于 SpringBoot + Vue 的社区养老服务管理系统设计与实现（安颐云）
> **文档定位**：本文档定义「安颐云」的总体技术架构、13 个核心业务模块划分与依赖关系、四角色 RBAC + Data Scope 权限体系、前后端分离交互架构以及非功能设计规范。详细业务流程与订单闭环请配合查阅 [business-flows.md](file:///d:/project/graduate/docs/business-flows.md)。

---

## 1. 架构设计原则与总体分层架构

### 1.1 架构选型与设计原则

1. **前后端分离 + 模块化单体后端**：管理后台（Web）与移动用户端（H5）分别独立构建与部署，统一通过 `/api/v1` RESTful 接口与后端交互；后端采用 Spring Boot 3 模块化单体架构，按业务领域严格划分 `module.*` 子包，避免本科毕业设计阶段引入微服务带来的分布式事务、注册中心与链路追踪运维负担，同时保留未来按模块拆分的演进空间。
2. **契约先行与共享复用**：两套前端共用 `frontend/shared` 下的 TypeScript 类型定义、订单/派单/应急状态枚举与日期工具函数，确保管理端与移动端状态展示、校验语义与后端 `OrderStatus`、`RoleCode` 严格一致。
3. **双层权限与最小暴露原则**：在认证鉴权层统一执行基于 RBAC 的功能权限校验（菜单/按钮/API）与基于角色数据范围（Data Scope）的行级数据隔离，杜绝越权查看老人敏感档案或跨社区操作订单。
4. **安全与合规边界清晰**：
   - 养老需求辅助评估仅输出社区照护分级参考（`need_assessment`），不作为医学诊断或临床处方依据；
   - 紧急事件模块（`emergency_event`）定位为社区内部上报与工作人员人工受理处置闭环，不自动联动 120/110 外部急救系统。

### 1.2 系统总体分层架构图

```mermaid
flowchart TD
    subgraph Clients["多端接入层 (Frontend)"]
        ADMIN_WEB["Web 管理后台 admin-web\nVue 3 + TypeScript + Vite\nElement Plus + ECharts"]
        MOBILE_WEB["移动用户端 mobile-web\nVue 3 + TypeScript + Vite\nVant 4 (适老化大字号 UI)"]
        SHARED["frontend/shared\n共享 TS 类型 / 状态枚举 / 工具函数"]
        ADMIN_WEB -.-> SHARED
        MOBILE_WEB -.-> SHARED
    end

    subgraph Proxy["反向代理与网关层"]
        NGINX["Nginx\n管理端/移动端静态托管 / SPA History 回退\n/api/* 反向代理与跨域统一入口"]
    end

    subgraph SecurityLayer["后端安全与横切层 (elderly-care-server)"]
        SEC_CHAIN["Spring Security + JwtAuthenticationFilter\nToken 验签 / 登出黑名单校验 / @PreAuthorize"]
        DATASCOPE["Data Scope 权限拦截\nCOMMUNITY_SET / COMMUNITY / SELF / FAMILY_ELDER"]
        AOP_EX["@OperationLog AOP 审计日志\nGlobalExceptionHandler 全局统一异常"]
    end

    subgraph BizModules["后端业务模块层 (com.yilin.elderlycare.module.*，共8个已实现包)"]
        M_AUTH["auth\n登录/登出/自助注册/个人资料"]
        M_SYS["system\n用户/角色/权限/社区/看板/工作台/回访/隐私审计/通知"]
        M_ELDER["elder\n老人档案/家属关系/需求辅助评估"]
        M_ITEM["serviceitem\n服务项目目录"]
        M_STAFF["staff\n服务人员/技能字典/排班管理"]
        M_ORDER["order\n预约/专项表单/审核/六因素派单/执行记录/评价"]
        M_EMG["emergency\n紧急事件上报/超时升级与社区人工处置"]
        M_FILE["file\n服务凭证安全上传/限流清理/鉴权下载"]
    end

    subgraph DataLayer["持久层与存储层"]
        MP["MyBatis-Plus 3.5.9 + 注解聚合 SQL\n乐观锁(@Version) / 逻辑删除 / 分页插件"]
        MYSQL[("MySQL 8.0\nelderly_care_db (26张表 · V17)")]
        BLACKLIST["TokenBlacklistService\n一级并发内存实现 / 预留 Redis 扩展口"]
    end

    ADMIN_WEB --> NGINX
    MOBILE_WEB --> NGINX
    NGINX -->|"/api/v1/*"| SEC_CHAIN
    SEC_CHAIN --> DATASCOPE --> AOP_EX
    AOP_EX --> M_AUTH & M_SYS & M_ELDER & M_ITEM & M_STAFF & M_ORDER & M_EMG & M_FILE
    M_AUTH & M_SYS & M_ELDER & M_ITEM & M_STAFF & M_ORDER & M_EMG & M_FILE --> MP
    MP --> MYSQL
    SEC_CHAIN --> BLACKLIST
```

---

## 2. 核心业务模块划分与关系分析

系统围绕“**基础支撑 → 需求建档与供给准备 → 预约派单履约闭环 → 应急处置与统计决策**”组织全部 **13 个核心业务模块**，配合底层的认证授权与站内通知形成完整业务图谱。

### 2.1 模块依赖与数据流向图

```mermaid
flowchart LR
    subgraph Foundation["基础权限与社区域"]
        AUTH_RBAC["认证与 RBAC 权限\nsys_user / sys_role / sys_permission"]
        COMM["社区基础信息\ncommunity_info"]
    end

    subgraph DemandSide["需求侧 (老人与家属域)"]
        ELDER["1. 老人档案\nelder_profile"]
        FAMILY["2. 家属关系\nfamily_relation"]
        ASSESS["3. 养老需求评估\nneed_assessment"]
    end

    subgraph SupplySide["供给侧 (服务与人员域)"]
        ITEM["4. 服务项目\nservice_item"]
        STAFF["5. 服务人员与技能\nservice_staff / service_skill"]
        SCHED["6. 人员排班\nstaff_schedule"]
    end

    subgraph Fulfillment["核心履约闭环 (订单域)"]
        ORDER["7. 服务预约\nservice_order"]
        REVIEW["8. 订单审核\nservice_order"]
        DISPATCH["9. 辅助派单\norder_dispatch"]
        EXEC["10. 服务记录\nservice_execution_record"]
        EVAL["11. 服务评价\nservice_evaluation"]
    end

    subgraph SafetyAndBI["应急处置与分析域"]
        EMG["12. 紧急事件处理\nemergency_event"]
        NOTIFY["站内通知中心\nsys_notification"]
        STATS["13. 数据统计\n运营看板与多维报表"]
    end

    AUTH_RBAC --> COMM
    COMM --> ELDER & STAFF & ITEM & SCHED & ORDER & EMG
    AUTH_RBAC --> ELDER & FAMILY & STAFF

    ELDER --> FAMILY
    ELDER --> ASSESS
    ASSESS -.->|"建议照护等级与服务参考"| ELDER

    ITEM -->|"required_skill_code"| STAFF
    STAFF --> SCHED

    ELDER & FAMILY & ITEM --> ORDER
    ORDER --> REVIEW
    REVIEW -->|"审核通过"| DISPATCH
    STAFF & SCHED -->|"技能+排班+同社区推荐"| DISPATCH
    DISPATCH -->|"占排班 / 接单"| EXEC
    EXEC -->|"确认完工"| EVAL
    EVAL -.->|"重算综合评分 avg_rating"| STAFF

    ELDER & FAMILY --> EMG
    ORDER & DISPATCH & EXEC & EMG --> NOTIFY
    ELDER & ITEM & STAFF & ORDER & EVAL & EMG --> STATS
```

### 2.2 13 个核心业务模块与工程映射矩阵（按仓库真实实现状态）

当前仓库 `com.yilin.elderlycare.module` 下真实存在 **8 个业务包**：`auth`、`system`、`serviceitem`、`elder`、`staff`、`order`、`emergency`、`file`（**不存在独立 `analytics` 包**，运营看板统计已归入 `module.system`；服务凭证的文件上传与鉴权读取归入 `module.file`）。

| 序号 | 核心业务模块 | 已实现（对应包与核心表） | 规划中 / 尚未实现 |
| --- | --- | --- | --- |
| 1 | **老人档案** | `module.elder`（`ElderProfileController`，表 `elder_profile`） | 无（CRUD 与四角色 Data Scope 已闭环） |
| 2 | **家属关系** | `module.elder`（`FamilyRelationController`，表 `family_relation`） | 老人端查看已绑定家属列表页（当前以家属端申请与管理端审核解绑为主） |
| 3 | **养老需求评估** | `module.elder`（`NeedAssessmentController`，表 `need_assessment`，非医学诊断） | 评估结果自动回写 `elder_profile.care_level`（当前保留为人工参考） |
| 4 | **服务项目** | `module.serviceitem`（`ServiceItemController`，表 `service_item`） | 无（目录查询、分页维护、上下架、逻辑删除已闭环） |
| 5 | **服务人员与技能** | `module.staff`（`StaffController`、`ServiceSkillController`，表 `service_staff`/`service_skill`/`staff_skill_rel`） | 无（档案、技能字典与多对多绑定已闭环） |
| 6 | **人员排班** | `module.staff`（`StaffScheduleController`，表 `staff_schedule`） | 无（单条/批量排班、乐观锁防超卖已闭环） |
| 7 | **服务预约** | `module.order`（`OrderController`，表 `service_order`） | 无（本人/已绑定家属预约、取消已闭环） |
| 8 | **订单审核** | `module.order`（`OrderController`，表 `service_order`） | 无（通过/驳回流转已闭环） |
| 9 | **辅助派单** | `module.order`（`OrderController`，表 `order_dispatch`/`staff_schedule`） | 无（两阶段约束筛选+排序推荐、派单/接单/拒单/改派已闭环） |
| 10 | **服务记录** | `module.order`（`ExecutionRecordController`、`OrderController`，表 `service_execution_record`、`service_order` 出发/到达节点留痕）+ `module.file`（`FileController`，签到照片存取） | 电子签名（当前为出发/到达节点留痕 + 现场拍照与经纬度签到 + 文字执行总结 + 签到/完工/确认闭环） |
| 11 | **服务评价** | `module.order`（`OrderController`，表 `service_evaluation`） | 无（多维评分、终态 `EVALUATED` 及重算人员 `avg_rating` 已闭环） |
| 12 | **紧急事件处理** | `module.emergency`（`EmergencyEventController`，表 `emergency_event`）+ `module.system`（`SysNotificationController`，表 `sys_notification`） | 同步通知老人已绑定家属（当前上报后批量通知本社区全部 DISPATCHER） |
| 13 | **数据统计与系统支撑** | `module.auth`（登录/登出/me/改密/资料）+ `module.system`（用户/角色/权限/社区、`/dashboard/overview`、`/dashboard/business` ECharts 运营看板、站内通知中心、`/system/logs` 审计日志查询）+ `module.order`（订单超时兜底任务） | 独立 `/api/v1/analytics/**` 报表导出接口 |

---

## 3. 四角色用户权限体系（RBAC + Data Scope）

### 3.1 角色定位与端隔离原则

系统严格围绕 **五种业务角色** 构建权限模型（对应 [RoleCode.java](file:///d:/project/graduate/backend/elderly-care-server/src/main/java/com/yilin/elderlycare/common/constant/RoleCode.java) 与 `sys_role` 表）：

1. **`AREA_ADMIN`（区域管理员）**
   - **适用端**：Web 管理后台（同时允许访问移动端便于巡检）。
   - **职责定位**：多社区区域管理者，管理通过 `sys_user_community` 绑定的 N 个社区及其下调度员与业务数据，负责区域内账号/审计日志/业务监管与社区看板聚合分析。已通过 V8 迁移裁剪角色体系修改权限（`system:role:create/update/assign/delete` 与 `system:permission:view`），防止越权变更系统角色模型。
2. **`DISPATCHER`（社区调度员）**
   - **适用端**：Web 管理后台。
   - **职责定位**：本社区的业务管理岗，负责老人建档与改档、家属绑定审核、需求辅助评估、服务项目维护、服务人员与技能管理、排班编排、订单审核、辅助派单与改派、紧急事件受理与结案、本社区运营看板查看。
   - **限制**：数据范围锁定本社区（`data_scope = COMMUNITY`）；不参与上门服务执行，不持有 `order:execute` 权限。
3. **`WORKER`（上门服务人员）**
   - **适用端**：移动用户端（服务人员工作台）。
   - **职责定位**：接收并响应指派给本人的派单任务，执行接单/拒单、出发登记、上门签到、填写执行记录与完工提交。
   - **数据范围**：强制锁定为 `order_dispatch` 中指派给本人的有效订单，由服务端按登录身份过滤，**不接受前端传入的筛选参数**。
   - **限制**：不持有审核、派单、建档等调度类权限，调用相关接口直接返回 403。
4. **`ELDER`（老年用户）**
   - **适用端**：仅限移动用户端（`mobile-web` 适老化界面）；前端路由守卫与后端管理端接口双重拦截其进入管理后台。
   - **职责定位**：查看个人健康生活档案与需求评估结果、浏览服务项目、自主提交或取消预约、查看上门进度、确认服务完工、提交服务评价、一键发起紧急事件上报。
5. **`FAMILY`（家属用户）**
   - **适用端**：仅限移动用户端（`mobile-web`）；严禁登录管理后台。
   - **职责定位**：申请绑定关联老人（需经社区调度员审核通过）、查看绑定老人档案与评估报告、代老人预约或取消服务、全流程监督服务执行记录、代为确认完工并评价、接收老人紧急事件与进度通知、代老人上报紧急事件。

> **设计演进说明**：早期版本将「调度管理」与「上门执行」合并为单一 `STAFF` 角色，依靠运行时读取 `service_staff` 档案来区分权限，并通过 `StaffIdentityGuard` 在接口入口拦截。自 V6 迁移起拆分为 `DISPATCHER` 与 `WORKER` 两个独立角色，改由 RBAC 在鉴权层直接区分。随后自 V8 迁移起取消具有全局全量视野的平台超管 `ADMIN`，原地升级为 `AREA_ADMIN`（区域管理员，`data_scope = COMMUNITY_SET`），通过 `sys_user_community` 绑定 N 个社区，统一通过 `SecurityScopeUtils.visibleCommunityIds` 收口数据隔离边界并裁剪角色体系修改权限；并自 V9 起明确「自主注册 -> 区域管理员 -> 社区调度员 -> 社区一线与居民账号」的上下级建号链路。

### 3.1.1 上下级分层建号与账号管理链路

| 操作者 | 可自主创建 / 管理的目标角色 | 所属社区边界 | 注册与限制说明 |
| --- | --- | --- | --- |
| **公开访问（未登录）** | 注册成为 `AREA_ADMIN` | 注册时**新建 1 个社区**并自动写入 `sys_user_community` | 需通过一次性算术验证码；同 IP 每小时最多 5 次 |
| **`AREA_ADMIN`（区域管理员）** | `DISPATCHER`（社区调度员） | 仅限自身绑定的社区集合 (`visibleCommunityIds`) | 仅允许单角色分配，不可越级直接建立终端账号 |
| **`DISPATCHER`（社区调度员）** | `WORKER` / `ELDER` / `FAMILY` | 强制锁定为本人所属社区（不可跨社区） | 用户列表自动排除本人及其他调度员/管理员 |
| **`WORKER` / `ELDER` / `FAMILY`** | 无建号权限（调 `/system/users*` 返回 `403`） | —— | 仅可维护本人资料与密码 |

### 3.2 RBAC + Data Scope 双层权限控制模型

```mermaid
flowchart LR
    USER["sys_user\n(id, community_id, user_type, status)"] --> UR["sys_user_role"] --> ROLE["sys_role\n(role_code, data_scope)"]
    ROLE --> RP["sys_role_permission"] --> PERM["sys_permission\n(perm_code, perm_type: MENU/BUTTON/API, route_path)"]

    PERM --> FUNC_CHECK["第一层：功能权限校验\n前端路由/按钮控制 + 后端 @PreAuthorize"]
    ROLE --> SCOPE_CHECK["第二层：数据范围隔离 Data Scope"]

    SCOPE_CHECK -->|"AREA_ADMIN -> COMMUNITY_SET"| S_SET["仅限 sys_user_community 绑定的 N 个社区数据"]
    SCOPE_CHECK -->|"DISPATCHER -> COMMUNITY"| S_COMM["仅限 community_id 等于当前用户社区的数据"]
    SCOPE_CHECK -->|"WORKER -> OWN_DISPATCH"| S_WORK["仅限 order_dispatch 中指派给本人的有效订单"]
    SCOPE_CHECK -->|"ELDER -> SELF"| S_SELF["仅限 elder_profile.user_id = 当前用户的数据"]
    SCOPE_CHECK -->|"FAMILY -> FAMILY_ELDER"| S_FAM["仅限 family_relation 中 bind_status='APPROVED' 的老人数据"]
```

### 3.3 五角色 × 13 核心模块权限矩阵

| 业务模块 | `AREA_ADMIN` (区域管理员) | `DISPATCHER` (社区调度员) | `WORKER` (上门服务人员) | `ELDER` (老年用户) | `FAMILY` (家属用户) |
| --- | --- | --- | --- | --- | --- |
| **认证与系统管理** | 绑定社区内账号与审计日志管理（角色体系不可改） | 查看社区基础信息、维护本人资料 | 维护本人资料、修改密码 | 修改本人基础资料、修改密码 | 修改本人基础资料、修改密码 |
| **1. 老人档案** | 绑定社区内增删改查 | 本社区老人档案增改查 | 只读查看被服务老人的必要联系信息 | 仅查看本人档案 | 查看已审核绑定老人的档案 |
| **2. 家属关系** | 绑定社区内绑定记录查询与审核 | 本社区家属绑定申请审核 (`APPROVED`/`REJECTED`) | 不可访问 | 查看已绑定的家属列表 | 发起绑定申请、查看绑定审核进度 |
| **3. 养老需求评估** | 绑定社区内评估记录查询与创建 | 为本社区老人创建/查看评估报告 | 不可访问 | 查看本人评估结果与建议等级 | 查看绑定老人评估结果与建议等级 |
| **4. 服务项目** | 通用与绑定社区服务项目上架/下架/维护 | 本社区专属服务项目维护与查看 | 只读查看（移动端浏览） | 浏览本社区及通用已上架服务项目 | 浏览绑定老人所在社区已上架项目 |
| **5. 服务人员与技能** | 技能字典与绑定社区人员档案管理 | 本社区服务人员维护与技能绑定 | 查看本人档案与技能标签 | 不可访问管理列表（仅订单内查看承接人姓名/评分） | 不可访问管理列表（仅订单内查看承接人姓名/评分） |
| **6. 人员排班** | 绑定社区内排班管理与监控 | 本社区服务人员日/班次排班编排 | 只读查看本人排班 | 不可管理（预约时查看社区可约状态） | 不可管理（预约时查看社区可约状态） |
| **7. 服务预约** | 绑定社区内订单查询 | 本社区订单查询与电话代录 | 不可创建（仅接收派单） | 移动端为本人预约、取消未派单订单 | 移动端为已绑定老人代约、取消未派单订单 |
| **8. 订单审核** | 绑定社区内订单审核 | 本社区待审订单审核通过/驳回 | 不可访问（403） | 只读查看审核结果与驳回原因 | 只读查看审核结果与驳回原因 |
| **9. 辅助派单** | 绑定社区内查看推荐并派单/改派 | 本社区查看 `recommend_score` 候选人并派单/改派 | 对本人被指派任务接单/拒单 | 只读查看已指派的服务人员 | 只读查看已指派的服务人员 |
| **10. 服务记录** | 绑定社区内查看执行详情 | 核验本社区执行记录与异常跟进 | 出发登记、上门签到、填写执行总结、完工提交 | 查看执行进度、确认服务完工 | 监督执行记录、代老人确认服务完工 |
| **11. 服务评价** | 绑定社区内评价查询与统计 | 本社区评价查看与服务质量跟踪 | 查看本人被评价结果 | 对本人已确认订单提交多维评分评价 | 对绑定老人已确认订单代提交多维评价 |
| **12. 紧急事件处理** | 绑定社区内事件监督与干预 | 接收本社区高优告警、指派核查、现场处置与结案/误报关闭 | 不可受理（可查看指派给本人的现场协助任务） | 一键紧急求助、查看本人事件处置进度 | 代老人一键紧急求助、接收通知、查看进度 |
| **13. 数据统计** | 绑定社区多社区汇总对比或单社区运营总览（汇总视图隐藏人员负荷 Top5，选定单社区展示 Top5 并支持本地持久化记忆） | 本社区运营趋势、人员负荷与满意度看板 | 不开放管理看板 | 不开放管理看板 | 不开放管理看板 |

### 3.3.1 区域运营看板双视图机制（全部汇总 vs 单社区下钻）

- **`AREA_ADMIN` 区域概览与看板切换**：登录默认进入 `/platform`（**区域概览**），直观展示绑定社区卡片并支持一键进入单社区看板；在 `/dashboard`（**区域运营看板**）顶部提供作用域选择器（「全部我的社区（N）」+ 各绑定社区）。
  - 选择「全部我的社区」时调用 `GET /api/v1/dashboard/business`（不传 `communityId`），展示全部绑定社区汇总指标与社区运营对比表，并自动隐藏「人员负荷 Top 5」。
  - 选中某单个社区时调用 `GET /api/v1/dashboard/business?communityId={id}`，加载单社区指标及「人员负荷 Top 5」；所选社区 ID 按登录用户 `userId` 持久化于 `localStorage` 并在 URL `?communityId=` 同步。
  - 若当前区域管理员尚未绑定任何社区，区域概览与看板均展示空态引导前往 `/communities`（「我的社区」）新建社区，新社区创建成功后即刻自动绑定并在 `/auth/me` 实时生效。
- **`DISPATCHER` 本社区锁定**：不渲染社区选择器，后端强制忽略外部传入的 `communityId` 参数，始终锁定本人所属社区视角。

---

## 4. 前后端分离交互架构

### 4.1 接口协议与统一数据契约

1. **接口规范**：统一使用 `/api/v1` 前缀的 RESTful JSON 接口（详见 [api-design.md](file:///d:/project/graduate/docs/api-design.md)）。
2. **统一响应结构**：
   - 普通接口返回 `Result<T>`：`{ code, message, data, timestamp }`；
   - 分页接口返回 `Result<PageResult<T>>`：`data` 包含 `records`、`total`、`pageNum`、`pageSize`、`pages`。
3. **语义化状态码约定**：
   - `200` 成功；`400` 参数校验失败；`401` 未登录或 Token 过期/已被登出吊销；`403` 已登录但缺少角色或 `perm_code` 或触发 Data Scope 越权；`404` 资源不存在；`409` 乐观锁版本冲突/唯一索引冲突/非法状态跃迁；`500` 服务端未预期异常。

### 4.2 认证鉴权与请求交互时序图

```mermaid
sequenceDiagram
    actor User as 用户 (管理端 / 移动端)
    participant FE as 前端工程 (Vue 3 + Axios + Pinia)
    participant Filter as JwtAuthenticationFilter
    participant Auth as AuthController / Security
    participant Guard as "@PreAuthorize + DataScope"
    participant AOP as "@OperationLog 切面"
    participant DB as MySQL 8.0

    User->>FE: 提交用户名密码登录
    FE->>Auth: POST /api/v1/auth/login
    Auth->>DB: 查询 sys_user + 校验 BCrypt 密码 + 查询角色权限
    DB-->>Auth: 返回用户信息、角色编码与 perm_code 集合
    Auth-->>FE: 200 返回 JWT(含 jti) + UserProfileResponse
    FE->>FE: 分端存储 Token (admin-web / mobile-web 独立 Key)\n校验端准入规则并加载动态路由

    User->>FE: 触发业务请求 (如审核/派单/预约)
    FE->>Filter: HTTP Header 携带 Authorization: Bearer <token>
    Filter->>Filter: 校验 JWT 签名/过期时间 + 查询 TokenBlacklistService
    alt Token 无效或已登出
        Filter-->>FE: HTTP 401 {"code": 401, "message": "登录状态已失效"}
        FE->>FE: 清理本地会话并跳转对应端登录页
    else Token 有效
        Filter->>Guard: 注入 LoginUser 上下文并进入 Controller
        Guard->>Guard: 校验 @PreAuthorize 权限码与 Data Scope 归属
        alt 越权访问
            Guard-->>FE: HTTP 403 {"code": 403, "message": "无权限执行该操作"}
        else 鉴权通过
            Guard->>AOP: 执行 Service 事务 (含 @Version 乐观锁校验)
            AOP->>DB: 执行业务 SQL 并异步/同库写入 sys_operation_log
            DB-->>FE: 200 Result<T> 或 409 状态/并发冲突提示
        end
    end
```

### 4.3 双端前端工程架构与路由权限守卫图

```mermaid
flowchart TD
    subgraph SharedPkg["frontend/shared 共享层"]
        TYPES["API DTO/VO 类型定义"]
        ENUMS["OrderStatus / EventStatus / RoleCode 枚举与中文标签"]
        UTILS["时间格式化 / 脱敏显示工具"]
    end

    subgraph AdminWeb["Web 管理后台 admin-web (端口 5173)"]
        A_LOGIN["登录页"] --> A_GUARD{"Router BeforeEach 守卫\n校验 Token 与角色"}
        A_GUARD -->|"ELDER / FAMILY"| A_DENY["拦截并提示: 请使用移动用户端登录"]
        A_GUARD -->|"AREA_ADMIN / DISPATCHER"| A_MENU["拉取 /auth/me 权限码\n动态注册管理路由与侧边栏菜单"]
        A_MENU --> A_VIEWS["区域概览与我的社区 / 运营看板(全部/单社区) / 调度员与成员管理\n老人与评估 / 服务与排班 / 订单审核与派单 / 应急处置 / 操作日志"]
        A_VIEWS --> A_BTN["v-permission 指令控制按钮显隐"]
    end

    subgraph MobileWeb["移动用户端 mobile-web (端口 5174)"]
        M_LOGIN["适老化登录页"] --> M_GUARD{"Router BeforeEach 守卫\n校验 Token 与角色"}
        M_GUARD -->|"ELDER"| M_ELDER["老人首页: 一键紧急求助 / 快捷预约 / 我的订单 / 我的档案"]
        M_GUARD -->|"FAMILY"| M_FAMILY["家属首页: 绑定老人管理 / 代约服务 / 监督进度 / 应急通知"]
        M_GUARD -->|"STAFF (执行岗)"| M_STAFF["外勤执行视图: 待接单任务 / 上门签到签退 / 执行记录提交"]
    end

    AdminWeb -.-> SharedPkg
    MobileWeb -.-> SharedPkg
```

- **开发环境跨域与代理**：本地开发由 Vite DevServer 通过 `/api` 代理转发至 `http://127.0.0.1:8080`；后端同时在 `CorsConfig` 放行 `5173`（管理端）与 `5174`（移动端）来源；生产环境统一由 Nginx 同域反代 `/api/`，彻底消除跨域开销。

---

## 5. 核心业务闭环架构总览

「安颐云」最核心的价值在于构建从**需求发起 → 审核筛选 → 智能辅助派单 → 现场履约 → 双方确认 → 质量评价**的透明可追溯服务闭环，其核心订单状态机如下（10 个状态与 [OrderStatus.java](file:///d:/project/graduate/backend/elderly-care-server/src/main/java/com/yilin/elderlycare/common/constant/OrderStatus.java) 严格一致）：

```mermaid
stateDiagram-v2
    [*] --> PENDING_REVIEW : 老人/家属提交服务预约
    PENDING_REVIEW --> REVIEW_REJECTED : 社区工作人员审核驳回
    PENDING_REVIEW --> PENDING_DISPATCH : 社区工作人员审核通过
    PENDING_REVIEW --> CANCELLED : 下单人或工作人员取消

    PENDING_DISPATCH --> DISPATCHED : 结合推荐分确认派单(锁定排班)
    PENDING_DISPATCH --> CANCELLED : 派单前取消

    DISPATCHED --> ACCEPTED : 服务人员确认接单
    DISPATCHED --> PENDING_DISPATCH : 服务人员拒单或管理员改派(释放排班)

    ACCEPTED --> IN_SERVICE : 服务人员上门签到开始服务
    IN_SERVICE --> PENDING_CONFIRM : 填写服务过程记录并提交完工
    PENDING_CONFIRM --> COMPLETED : 老人或家属确认验收完成
    COMPLETED --> EVALUATED : 提交多维满意度评价(更新人员评分)

    REVIEW_REJECTED --> [*]
    CANCELLED --> [*]
    EVALUATED --> [*]
```

> 跨角色端到端泳道流程图、四表（订单/派单/执行记录/排班）协同状态映射、辅助派单推荐评分算法、异常回退规则以及老人/供给/应急/统计子流程详见专项设计文档：[business-flows.md](file:///d:/project/graduate/docs/business-flows.md)。

---

## 6. 关键技术与非功能设计

### 6.1 并发控制与事务一致性
1. **乐观锁防并发冲突**：`service_order` 与 `staff_schedule` 均设计了 `version` 字段并启用 MyBatis-Plus `@Version` 插件。高并发或多人同时操作同一订单审核、派单或争抢同一服务人员剩余排班名额时，更新 SQL 自动附加 `WHERE version = #{version}`，影响行数为 0 时抛出业务冲突异常返回 `HTTP 409`，防止重复派单与排班 `booked_orders` 超卖。
2. **派单与排班原子事务**：派单、拒单、改派、取消均封装在 `@Transactional(rollbackFor = Exception.class)` 事务内：
   - 派单成功：插入 `order_dispatch(PENDING_ACCEPT)`，更新 `staff_schedule.booked_orders + 1`（满员自动置 `FULL`），更新 `service_order` 至 `DISPATCHED`；
   - 拒单/改派：将原派单置 `REJECTED` 或 `REASSIGNED`，回退 `staff_schedule.booked_orders - 1`（有余量恢复 `AVAILABLE`），保障排班名额账实一致。

### 6.2 数据安全与审计追溯
1. **凭证与传输安全**：`sys_user.password_hash` 采用 BCrypt 加盐单向哈希存储；JWT 使用 `HS256` 签名并通过环境变量 `JWT_SECRET` 注入生产密钥；用户登出后将其 Token `jti` 写入 `TokenBlacklistService` 立即失效。
2. **隐私脱敏**：`elder_profile` 仅存储并展示脱敏证件号 `id_card_masked`（如保留首尾隐藏中间位），接口响应中对手机号按需脱敏，演示数据严禁使用真实个人隐私信息。
3. **全链路操作审计**：关键写操作（登录登出、权限变更、订单审核、派单改派、应急受理结案）通过自定义 `@OperationLog` AOP 切面统一记录操作人、模块、URI、客户端 IP、耗时与执行结果至 `sys_operation_log`。

### 6.3 可扩展性与工程演进
1. **鉴权缓存可插拔**：当前 `TokenBlacklistService` 提供 `InMemoryTokenBlacklistService` 零外部依赖实现；未来如需多实例横向扩展，仅需新增 `RedisTokenBlacklistService` 即可无缝切换。
2. **混合持久层策略**：常规单表 CRUD 与分页采用 MyBatis-Plus `BaseMapper` / `LambdaQueryWrapper`；多表关联权限查询、辅助派单候选人推荐打分、ECharts 看板多维统计采用手写 XML SQL，确保索引命中与 SQL 可控性。
3. **数据库版本可追溯**：所有表结构变更沉淀在 [database/migration/](file:///d:/project/graduate/database/migration/README.md) 下，按阶段增量演进。
