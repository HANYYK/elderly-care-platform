# 颐邻云 —— 系统架构设计文档

## 1. 系统总体架构图

系统采用**前后端分离 + 模块化单体后端**架构，兼顾本科毕业设计项目的工程清晰度、低运维成本与后续功能扩展性，不盲目引入微服务。

```mermaid
flowchart TD
    subgraph Clients["多端接入层"]
        A["后台管理端 admin-web\nVue 3 + TS + Element Plus + ECharts"]
        M["移动用户端 mobile-web\nVue 3 + TS + Vant 4（适老化）"]
    end

    subgraph Gateway["反向代理层"]
        N["Nginx\n静态资源托管 / SPA路由回退 / API反向代理"]
    end

    subgraph Backend["后端模块化单体服务 elderly-care-server (Spring Boot 3 + Java 17)"]
        SEC["安全与公共层\nSpring Security + JWT + RBAC + AOP审计日志 + 全局异常"]
        MOD1["auth 认证模块"]
        MOD2["system 系统与看板模块"]
        MOD3["elder 老人与需求评估模块（二期）"]
        MOD4["serviceitem 服务项目模块（二期）"]
        MOD5["staff 人员技能与排班模块（二期）"]
        MOD6["order 预约派单与评价模块（三期）"]
        MOD7["emergency 应急与通知模块（四期）"]
    end

    subgraph Storage["数据与扩展层"]
        DB[("MySQL 8.0\nelderly_care_db（21张核心表）")]
        CACHE["TokenBlacklistService\n一级内存实现 / 预留 Redis 扩展接口"]
    end

    A --> N
    M --> N
    N -->|"/api/*"| SEC
    SEC --> MOD1 & MOD2 & MOD3 & MOD4 & MOD5 & MOD6 & MOD7
    MOD1 & MOD2 & MOD3 & MOD4 & MOD5 & MOD6 & MOD7 --> DB
    SEC --> CACHE
```

## 2. 前后端交互架构

```mermaid
sequenceDiagram
    actor User as 用户（管理端 / 移动端）
    participant FE as 前端工程 (Axios + Pinia)
    participant Filter as JwtAuthenticationFilter
    participant Auth as AuthController / Spring Security
    participant RBAC as PreAuthorize 权限校验
    participant DB as MySQL 8

    User->>FE: 输入账号密码提交登录
    FE->>Auth: POST /api/v1/auth/login
    Auth->>DB: 查询 sys_user + sys_role + sys_permission
    DB-->>Auth: 返回用户信息与 BCrypt 密文
    Auth-->>FE: 返回 JWT Token + 用户资料/角色/权限集合
    FE->>FE: 存储 Token（Pinia + localStorage 分端隔离）

    User->>FE: 访问受保护页面或发起业务操作
    FE->>Filter: 请求携带 Authorization: Bearer <token>
    Filter->>Filter: 校验签名、有效期与登出黑名单
    Filter->>DB: 加载 LoginUser 权限上下文
    Filter->>RBAC: 放行至 Controller 方法级 @PreAuthorize
    alt 无权限
        RBAC-->>FE: HTTP 403 {"code": 403, "message": "无权限执行该操作"}
    else 校验通过
        RBAC->>DB: 执行业务 SQL 并写入 sys_operation_log
        DB-->>FE: HTTP 200 {"code": 200, "data": ...}
    end
```

## 3. 系统功能模块划分

后端包路径：`com.yilin.elderlycare`

| 模块包名 | 所属阶段 | 核心职责 |
| --- | --- | --- |
| `common` | 第一阶段 | 统一响应体 `Result<T>`、分页 `PageResult<T>`、全局异常处理、基础实体 `BaseEntity`、操作日志注解与 AOP 切面 |
| `config` | 第一阶段 | Security、MyBatis-Plus（分页 + 自动填充）、CORS、Knife4j OpenAPI、密码编码器配置 |
| `security` | 第一阶段 | JWT 生成与解析、Token 黑名单接口（支持后续无缝切 Redis）、`LoginUser`、自定义认证入口与拒绝处理器 |
| `module.auth` | 第一阶段 | 登录、安全退出（Token 吊销）、获取当前登录用户资料与权限 |
| `module.system` | 第一阶段 | 健康检查、系统看板概览统计、用户管理、角色管理、权限字典、社区基础信息 |
| `module.elder` | 第二阶段 | 老人档案管理、家属绑定审核、社区养老需求辅助评估 |
| `module.serviceitem` | 第二阶段 | 服务分类与服务项目上下架、收费及技能要求维护 |
| `module.staff` | 第二阶段 | 服务人员管理、技能标签绑定、日期时段排班 |
| `module.order` | 第三阶段 | 预约提交、社区审核、系统推荐派单、人员接单、过程执行记录、用户确认、多维评价 |
| `module.emergency` | 第四阶段 | 紧急事件上报、社区工作人员受理处置、站内通知推送 |

## 4. 角色权限与数据访问范围（Data Scope）设计

| 角色 | 端访问限制 | 功能权限范围 | 数据访问范围（Data Scope） |
| --- | --- | --- | --- |
| `ADMIN` | 允许登录管理端与移动端 | 全部系统配置、账号角色权限分配、业务全流程介入 | **全平台**：全部社区数据 |
| `STAFF` | 允许登录管理端与移动端 | 看板查看、老人与服务管理、审核派单、应急处置（禁止修改系统级角色权限） | **本社区**：仅限 `community_id` 相同社区的数据 |
| `ELDER` | 仅限移动端（前端路由拦截管理端） | 个人档案查看、预约下单、取消待审订单、确认完工、评价、紧急求助 | **本人**：仅限本人关联的订单、评估与通知 |
| `FAMILY` | 仅限移动端（前端路由拦截管理端） | 绑定老人、代为预约、监督查看老人服务记录、代确认评价、接收紧急通知 | **已审核绑定的老人集合**：通过 `family_relation` 绑定且 `bind_status = APPROVED` 的老人数据 |

## 5. 核心业务流程：养老服务订单全生命周期

```mermaid
stateDiagram-v2
    [*] --> PENDING_REVIEW : 老人/家属提交预约
    PENDING_REVIEW --> REVIEW_REJECTED : 社区工作人员审核驳回
    PENDING_REVIEW --> PENDING_DISPATCH : 社区工作人员审核通过
    PENDING_REVIEW --> CANCELLED : 老人/家属/工作人员取消

    PENDING_DISPATCH --> DISPATCHED : 系统按技能+排班推荐，管理员/社工确认派单
    PENDING_DISPATCH --> CANCELLED : 派单前取消

    DISPATCHED --> ACCEPTED : 服务人员接单
    DISPATCHED --> PENDING_DISPATCH : 服务人员拒单（回退重新派单）

    ACCEPTED --> IN_SERVICE : 服务人员上门签到开始服务
    IN_SERVICE --> PENDING_CONFIRM : 服务人员填写执行记录并提交完工
    PENDING_CONFIRM --> COMPLETED : 老人/家属确认服务完成
    COMPLETED --> EVALUATED : 老人/家属提交评分与评价

    REVIEW_REJECTED --> [*]
    CANCELLED --> [*]
    EVALUATED --> [*]
```

### 生命周期状态与权限控制明细

| 状态编码 | 状态名称 | 允许操作角色 | 关键业务校验与流转动作 |
| --- | --- | --- | --- |
| `PENDING_REVIEW` | 待审核 | `ELDER` / `FAMILY` / `STAFF` | 下单生成唯一订单号 `ORD...`；前置校验老人档案与服务项目上架状态 |
| `REVIEW_REJECTED` | 审核驳回 | `STAFF` / `ADMIN` | 必须填写驳回原因，生成站内通知告知下单人 |
| `PENDING_DISPATCH` | 待派单 | `STAFF` / `ADMIN` | 系统根据 `service_item.required_skill_code` + `staff_schedule` 空闲排班 + 同社区优先级计算推荐候选人员列表 |
| `DISPATCHED` | 已派单待接单 | `STAFF` / `ADMIN`（派单） | 写入 `order_dispatch` 派单记录，锁定服务人员对应排班名额，通知服务人员 |
| `ACCEPTED` | 已接单待服务 | 服务人员账号 | 接单确认或拒单；若拒单则填写原因，订单回退至 `PENDING_DISPATCH` 并释放原排班名额 |
| `IN_SERVICE` | 服务执行中 | 服务人员账号 | 校验当前时间为合理服务窗口，创建/更新 `service_execution_record` 开始时间与现场备注 |
| `PENDING_CONFIRM` | 待用户确认 | 服务人员账号（提交完工） | 要求填写服务过程总结或现场记录后方可提交 |
| `COMPLETED` | 已完成待评价 | `ELDER` / `FAMILY` / `STAFF` | 老人或家属确认验收（支持超时规则人工核验），解锁评价入口 |
| `EVALUATED` | 已评价 | `ELDER` / `FAMILY` | 写入 `service_evaluation`（满意度、准时度、态度评分），触发服务人员综合评分更新 |
| `CANCELLED` | 已取消 | 下单人 / `STAFF` / `ADMIN` | 仅允许在 `PENDING_REVIEW` 或 `PENDING_DISPATCH` 阶段直接取消，记录取消原因 |

## 6. 技术选型说明

1. **模块化单体架构**：本科毕设与中小规模社区平台无需承担分布式事务与注册中心运维开销；通过严格的 `module.*` 包边界保持高内聚低耦合，未来若某个模块并发独立增长可直接拆分。
2. **MyBatis-Plus + 手写 XML 混合**：单表 CRUD 与分页使用 MyBatis-Plus 提升开发效率；多表关联权限查询、智能派单推荐与看板聚合统计采用显式 SQL，确保索引可控、逻辑直观。
3. **JWT 无状态认证 + 可插拔黑名单**：管理端与移动端天然无状态跨域调用；登出通过 `TokenBlacklistService` 立即吊销当前 `jti`，第一阶段提供并发安全内存实现，已抽象接口以便后续必要时零改动接入 Redis。
