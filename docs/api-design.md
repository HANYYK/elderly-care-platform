# 安颐云 —— API 接口设计文档

> **核实说明（2026-12-25 对账 · V17）**：本文档接口清单依据 `backend/elderly-care-server/src/main/java/com/yilin/elderlycare/module/**/controller/*Controller.java` 中真实存在的 `@RequestMapping`、`@GetMapping` / `@PostMapping` / `@PutMapping` / `@PatchMapping` / `@DeleteMapping` 与 `@PreAuthorize` 注解逐条核对，共 **20 个 Controller、99 个已实现接口**。

## 1. 通用约定

- **基础前缀**：`/api/v1`
- **认证方式**：除登录与健康检查外，所有请求需在 Header 中携带 `Authorization: Bearer <JWT_TOKEN>`
- **统一响应格式 `Result<T>`**：
  ```json
  {
    "code": 200,
    "message": "操作成功",
    "data": {},
    "timestamp": 1765160000000
  }
  ```
- **状态码约定**：
  - `200`：业务处理成功
  - `400`：参数校验失败 / 请求体格式错误 / 业务入参越界
  - `401`：未登录 / Token 无效 / Token 已过期或已登出
  - `403`：已登录但缺少对应角色、权限码或触发 Data Scope 越权
  - `404`：资源不存在
  - `405`：不支持的 HTTP 方法（如尝试对审计留痕的紧急事件发送 `DELETE`）
  - `409`：业务状态冲突、乐观锁版本冲突或唯一约束冲突
  - `500`：服务端未知异常

---

## 2. 已实现全量接口清单（20 个 Controller，99 个端点）

### 2.1 认证模块（`AuthController`，8 个）

| 方法 | 路径 | 权限码 | 说明 | 状态 |
| --- | --- | --- | --- | --- |
| `GET` | `/api/v1/auth/community-contacts` | 公开 | 获取启用社区服务台公开联系方式（名称、联系人、电话），供移动端登录帮助弹窗拨号使用 | 已实现 |
| `GET` | `/api/v1/auth/captcha` | 公开 | 获取算术图形验证码（返回 `captchaId`、`question`，2 分钟过期且一次性消费） | 已实现 |
| `POST` | `/api/v1/auth/register-area-admin` | 公开 | 区域管理员自助注册（创建新社区与 `AREA_ADMIN` 账号并自动绑定；同 IP 每小时限 5 次） | 已实现 |
| `POST` | `/api/v1/auth/login` | 公开 | 用户名密码登录，校验状态并签发 JWT | 已实现 |
| `POST` | `/api/v1/auth/logout` | 已登录 | 吊销当前 JWT（写入内存黑名单）并记录退出日志 | 已实现 |
| `GET` | `/api/v1/auth/me` | 已登录 | 获取当前用户资料、所属社区、角色与权限编码集合 | 已实现 |
| `POST` | `/api/v1/auth/password` | 已登录 | 修改本人密码：校验旧密码、强度（8–32 位含字母与数字）、不得与旧密码或初始口令相同，成功后吊销当前 JWT | 已实现 |
| `PUT` | `/api/v1/auth/profile` | 已登录 | 修改本人姓名与手机号（用户名、角色、所属社区不可改；入参中出现也忽略） | 已实现 |

### 2.2 系统健康与运营看板（`SystemDashboardController`，3 个）

| 方法 | 路径 | 权限码 | 说明 | 状态 |
| --- | --- | --- | --- | --- |
| `GET` | `/api/v1/health` | 公开 | 检查应用与数据库连通状态 | 已实现 |
| `GET` | `/api/v1/dashboard/overview` | `AREA_ADMIN` 角色 + `dashboard:view` | 区域概览（绑定社区数、绑定社区内用户数/角色分布、最近审计日志） | 已实现 |
| `GET` | `/api/v1/dashboard/business` | `dashboard:view` | 养老业务运营看板（支持可选参数 `communityId`：`AREA_ADMIN` 传则切单社区视图，不传按绑定集合汇总且隐藏人员负荷 Top5；`DISPATCHER` 忽略该参数固定本社区） | 已实现 |

### 2.3 用户管理（`SysUserController`，6 个，按角色可见与可管理范围隔离）

> **上下级分层规则**：`AREA_ADMIN` 可查看绑定社区内用户，并仅允许新增/修改/启停/删除绑定社区的 `DISPATCHER`；`DISPATCHER` 仅可查看及管理本社区的 `{WORKER, ELDER, FAMILY}`（排除自己及平级/上级账号）；不允许单账号多角色。

| 方法 | 路径 | 权限码 | 说明 | 状态 |
| --- | --- | --- | --- | --- |
| `GET` | `/api/v1/system/users` | `system:user:list` | 分页查询可见范围内用户（支持 `keyword`、`status`、`roleCode`、`communityId`，传入条件仅缩窄范围） | 已实现 |
| `GET` | `/api/v1/system/users/{id}` | `system:user:list` | 查询可见范围内用户详情及关联角色 | 已实现 |
| `POST` | `/api/v1/system/users` | `system:user:create` | 按层级规范新增用户并分配单个角色（密码 8–32 位含字母数字，BCrypt 加密） | 已实现 |
| `PUT` | `/api/v1/system/users/{id}` | `system:user:update` | 按可管理范围更新用户资料、所属社区及单个角色（禁止修改本人） | 已实现 |
| `PATCH` | `/api/v1/system/users/{id}/status` | `system:user:update` | 启用/禁用可管理账号（禁止禁用本人及内置 `admin`） | 已实现 |
| `DELETE` | `/api/v1/system/users/{id}` | `system:user:delete` | 逻辑删除可管理账号（禁止删除 `admin` 与本人） | 已实现 |

### 2.4 角色与权限（`SysRoleController` & `SysPermissionController`，6 个）

| 方法 | 路径 | 权限码 | 说明 | 状态 |
| --- | --- | --- | --- | --- |
| `GET` | `/api/v1/system/roles` | `system:role:list` | 查询所有角色及关联用户数、已绑定权限 ID 列表 | 已实现 |
| `POST` | `/api/v1/system/roles` | `system:role:create` | 新增自定义角色 | 已实现 |
| `PUT` | `/api/v1/system/roles/{id}` | `system:role:update` | 修改角色名称、数据范围与描述 | 已实现 |
| `PUT` | `/api/v1/system/roles/{id}/permissions` | `system:role:assign` | 为角色分配权限集合（事务替换） | 已实现 |
| `DELETE` | `/api/v1/system/roles/{id}` | `system:role:delete` | 逻辑删除自定义角色（内置角色与有关联用户角色禁止删除） | 已实现 |
| `GET` | `/api/v1/system/permissions` | `system:permission:view` 或 `system:role:list` | 获取全部权限字典列表 | 已实现 |

### 2.5 社区基础信息（`CommunityController`，2 个）

| 方法 | 路径 | 权限码 | 说明 | 状态 |
| --- | --- | --- | --- | --- |
| `GET` | `/api/v1/system/communities` | 已登录 | 获取当前用户可见社区列表（`AREA_ADMIN` 仅返回已绑定社区） | 已实现 |
| `POST` | `/api/v1/system/communities` | `AREA_ADMIN` 角色 | 区域管理员新建社区并自动写入 `sys_user_community` 绑定名下（重名校验 409） | 已实现 |

### 2.6 站内通知（`SysNotificationController`，4 个）

| 方法 | 路径 | 权限码 | 说明 | 状态 |
| --- | --- | --- | --- | --- |
| `GET` | `/api/v1/notifications` | `notification:view` | 分页查询当前用户站内通知（支持 `isRead`、`notifyType`，未读优先） | 已实现 |
| `GET` | `/api/v1/notifications/unread-count` | `notification:view` | 查询当前用户未读通知条数 | 已实现 |
| `PUT` | `/api/v1/notifications/{id}/read` | `notification:view` | 标记本人单条通知为已读（幂等，跨用户操作返回 403） | 已实现 |
| `PUT` | `/api/v1/notifications/read-all` | `notification:view` | 一键标记当前用户全部未读通知为已读 | 已实现 |

### 2.7 老人档案（`ElderProfileController`，6 个）

| 方法 | 路径 | 权限码 | 说明 | 状态 |
| --- | --- | --- | --- | --- |
| `GET` | `/api/v1/elders` | `elder:profile:list` | 分页查询老人档案（按 AREA_ADMIN/DISPATCHER/WORKER/ELDER/FAMILY 五级 Data Scope 过滤） | 已实现 |
| `GET` | `/api/v1/elders/{id}` | `elder:profile:list` | 查询老人档案详情（含 Data Scope 校验） | 已实现 |
| `POST` | `/api/v1/elders` | `elder:profile:write` | 新增老人档案（自动生成编号与证件号脱敏校验；上门服务人员账号调用返回 403） | 已实现 |
| `PUT` | `/api/v1/elders/{id}` | `elder:profile:write` | 修改老人档案（DISPATCHER 限本社区；上门服务人员账号调用返回 403） | 已实现 |
| `DELETE` | `/api/v1/elders/{id}` | `elder:profile:write` | 逻辑删除老人档案 | 已实现 |
| `GET` | `/api/v1/elders/export` | `elder:profile:list` | 导出老人档案 CSV（UTF-8 BOM 便于 Excel 打开；复用四角色数据范围；手机号仅输出后四位） | 已实现 |

### 2.8 家属关系绑定与审核（`FamilyRelationController`，5 个）

| 方法 | 路径 | 权限码 | 说明 | 状态 |
| --- | --- | --- | --- | --- |
| `POST` | `/api/v1/family-bindings` | `elder:family:apply` | 家属通过 `elderCode` 提交绑定申请（初始 `PENDING`） | 已实现 |
| `GET` | `/api/v1/family-bindings` | `elder:family:review` | 管理端分页查询绑定申请（DISPATCHER 限本社区、AREA_ADMIN 限绑定社区集合） | 已实现 |
| `GET` | `/api/v1/family-bindings/mine` | `elder:family:apply` | 家属查询本人提交的全部绑定记录 | 已实现 |
| `PUT` | `/api/v1/family-bindings/{id}/review` | `elder:family:review` | 社区审核通过/驳回（驳回必填备注；通过时维护第一联系人唯一性） | 已实现 |
| `DELETE` | `/api/v1/family-bindings/{id}` | `elder:family:review` 或 `elder:family:apply` | 解除已通过（`APPROVED`）的家属绑定关系 | 已实现 |

### 2.9 养老需求辅助评估（`NeedAssessmentController`，3 个）

| 方法 | 路径 | 权限码 | 说明 | 状态 |
| --- | --- | --- | --- | --- |
| `POST` | `/api/v1/elders/{elderId}/assessments` | `elder:assessment:create` | 提交需求辅助评估，按独立规则计算综合分/分级/建议服务并固定返回非医学诊断免责声明 | 已实现 |
| `GET` | `/api/v1/elders/{elderId}/assessments` | `elder:assessment:view` | 查询指定老人历史评估记录（按评估时间倒序） | 已实现 |
| `GET` | `/api/v1/elders/{elderId}/assessments/latest` | `elder:assessment:view` | 查询指定老人最近一次需求辅助评估 | 已实现 |

### 2.10 服务项目维护与浏览（`ServiceItemController`，8 个）

| 方法 | 路径 | 权限码 | 说明 | 状态 |
| --- | --- | --- | --- | --- |
| `GET` | `/api/v1/service-items` | `service:item:list` | 按社区范围查询已上架服务项目列表 | 已实现 |
| `GET` | `/api/v1/service-items/categories` | `service:item:list` | 统计当前社区可用服务分类及对应项目数 | 已实现 |
| `GET` | `/api/v1/service-items/page` | `service:item:list` | 管理端分页查询服务项目（含下架项） | 已实现 |
| `GET` | `/api/v1/service-items/skills` | `service:item:list` | 获取启用技能列表（用于项目关联技能下拉） | 已实现 |
| `POST` | `/api/v1/service-items` | `service:item:write` | 新增服务项目 | 已实现 |
| `PUT` | `/api/v1/service-items/{id}` | `service:item:write` | 修改服务项目 | 已实现 |
| `PATCH` | `/api/v1/service-items/{id}/status` | `service:item:write` | 上架/下架服务项目 | 已实现 |
| `DELETE` | `/api/v1/service-items/{id}` | `service:item:write` | 逻辑删除服务项目（有关联未完结订单时保护拒绝） | 已实现 |

### 2.11 服务人员、技能字典与排班（`ServiceSkillController` / `StaffController` / `StaffScheduleController`，15 个）

| 方法 | 路径 | 权限码 | 说明 | 状态 |
| --- | --- | --- | --- | --- |
| `GET` | `/api/v1/staff/skills` | 已登录 | 查询服务技能字典列表 | 已实现 |
| `POST` | `/api/v1/staff/skills` | `staff:profile:write` | 新增服务技能标签 | 已实现 |
| `PUT` | `/api/v1/staff/skills/{id}` | `staff:profile:write` | 修改服务技能标签 | 已实现 |
| `DELETE` | `/api/v1/staff/skills/{id}` | `staff:profile:write` | 逻辑删除服务技能标签 | 已实现 |
| `GET` | `/api/v1/staff` | `staff:profile:list` | 分页查询服务人员档案及技能标签 | 已实现 |
| `GET` | `/api/v1/staff/{id}` | `staff:profile:list` | 查询服务人员详情 | 已实现 |
| `POST` | `/api/v1/staff` | `staff:profile:write` | 新增服务人员档案 | 已实现 |
| `PUT` | `/api/v1/staff/{id}` | `staff:profile:write` | 修改服务人员档案 | 已实现 |
| `PATCH` | `/api/v1/staff/{id}/status` | `staff:profile:write` | 变更人员在岗状态（`ACTIVE`/`LEAVE`/`INACTIVE`） | 已实现 |
| `PUT` | `/api/v1/staff/{id}/skills` | `staff:profile:write` | 覆盖式绑定服务人员技能及证书级别 | 已实现 |
| `GET` | `/api/v1/staff/schedules` | `staff:schedule:list` | 查询人员排班列表（按日期/社区/人员筛选） | 已实现 |
| `POST` | `/api/v1/staff/schedules` | `staff:schedule:write` | 新增单条排班记录 | 已实现 |
| `PUT` | `/api/v1/staff/schedules/{id}` | `staff:schedule:write` | 修改排班最大接单数或停班状态 | 已实现 |
| `DELETE` | `/api/v1/staff/schedules/{id}` | `staff:schedule:write` | 删除无人预约的排班记录 | 已实现 |
| `POST` | `/api/v1/staff/schedules/batch` | `staff:schedule:write` | 批量生成多日多班次排班 | 已实现 |

### 2.12 服务订单、推荐派单、执行与评价闭环（`OrderController` & `ExecutionRecordController`，20 个）

| 方法 | 路径 | 权限码 | 说明 | 状态 |
| --- | --- | --- | --- | --- |
| `POST` | `/api/v1/orders/{id}/reveal` | `privacy:sensitive:view` | 按权限揭示订单敏感联系方式，并写入 `sys_sensitive_access_log` 敏感访问审计日志 | 已实现 |
| `GET` | `/api/v1/orders/family-summary` | `order:view` | 家属端按已绑定老人聚合进行中/待确认/已完成订单统计与最近动态时间 | 已实现 |
| `POST` | `/api/v1/orders` | `order:create` | 老人/已绑定家属/社工提交服务预约（含重复预约防呆、班次剩余时长校验及四类专项服务表单快照） | 已实现 |
| `GET` | `/api/v1/orders` | `order:view` | 分页查询服务订单（按四角色数据范围隔离） | 已实现 |
| `GET` | `/api/v1/orders/{id}` | `order:view` | 查询订单详情（含派单与执行信息） | 已实现 |
| `POST` | `/api/v1/orders/{id}/cancel` | `order:cancel` | 取消待审核或待派单订单 | 已实现 |
| `PUT` | `/api/v1/orders/{id}/review` | `order:review` | 社区工作人员审核通过（`PENDING_DISPATCH`）或驳回（`REVIEW_REJECTED`；上门服务人员账号调用返回 403） | 已实现 |
| `GET` | `/api/v1/orders/{id}/recommend-staff` | `order:dispatch` | 两阶段“约束筛选 + 排序”推荐候选服务人员及明细打分 | 已实现 |
| `POST` | `/api/v1/orders/{id}/dispatch` | `order:dispatch` | 人工确认派单（乐观锁占用排班名额；上门服务人员账号调用返回 403） | 已实现 |
| `POST` | `/api/v1/orders/{id}/dispatch/reassign` | `order:dispatch` | 人工改派退回待派单（原派单置 `REASSIGNED`、原子释放排班名额、通知原服务人员；防并发双成功） | 已实现 |
| `POST` | `/api/v1/orders/{id}/dispatch/accept` | `order:execute` | 服务人员接单（`DISPATCHED` → `ACCEPTED`） | 已实现 |
| `POST` | `/api/v1/orders/{id}/dispatch/reject` | `order:execute` | 服务人员拒单（释放排班名额并回退 `PENDING_DISPATCH`） | 已实现 |
| `POST` | `/api/v1/orders/{id}/depart` | `order:execute` | 服务人员出发留痕（`ACCEPTED` 幂等记录 `depart_time` 与可选经纬度，向老人及已审批家属推送出发通知） | 已实现 |
| `POST` | `/api/v1/orders/{orderId}/execution/check-in` | `order:execute` | 服务人员上门签到（`ACCEPTED` → `IN_SERVICE`；缺失 `depart_time` 时自动补记并统一推送到达通知） | 已实现 |
| `POST` | `/api/v1/orders/{orderId}/execution/submit` | `order:execute` | 提交服务总结并完工（`IN_SERVICE` → `PENDING_CONFIRM`） | 已实现 |
| `GET` | `/api/v1/orders/{orderId}/execution` | `order:view` | 查询订单执行过程记录 | 已实现 |
| `POST` | `/api/v1/orders/{id}/confirm` | `order:confirm` 或 `DISPATCHER` | 老人/家属/社区确认服务完工（`PENDING_CONFIRM` → `COMPLETED`） | 已实现 |
| `POST` | `/api/v1/orders/{id}/evaluation` | `order:evaluate` | 提交多维服务评价（`COMPLETED` → `EVALUATED` 并重算人员 `avg_rating`） | 已实现 |
| `GET` | `/api/v1/orders/{id}/evaluation` | `order:view` | 查询订单服务评价详情 | 已实现 |
| `GET` | `/api/v1/orders/export` | `order:view` | 导出订单 CSV（复用四角色数据范围过滤，文件名带日期） | 已实现 |

### 2.13 紧急事件上报与处置（`EmergencyEventController`，6 个）

| 方法 | 路径 | 权限码 | 说明 | 状态 |
| --- | --- | --- | --- | --- |
| `GET` | `/api/v1/emergencies/mine` | `emergency:report` | 老人/家属查询本人近期（最多 30 条）紧急求助记录与受理回执状态 | 已实现 |
| `POST` | `/api/v1/emergencies` | `emergency:report` | 上报紧急事件（支持请求摘要幂等回查，社区无可通知人员时自动转区域管理员） | 已实现 |
| `GET` | `/api/v1/emergencies` | `emergency:manage` | 管理端分页查询（未结案按 `HIGH` 优先 + 上报时间升序） | 已实现 |
| `GET` | `/api/v1/emergencies/{id}` | `emergency:manage` | 查询紧急事件详情（限本社区/管理员） | 已实现 |
| `PUT` | `/api/v1/emergencies/{id}/handle` | `emergency:handle` | 社区受理（`REPORTED`/`DISPATCHED` → `PROCESSING`） | 已实现 |
| `PUT` | `/api/v1/emergencies/{id}/resolve` | `emergency:handle` | 社区结案（`PROCESSING` → `RESOLVED`/`FALSE_ALARM`，处置结果 ≥ 10 字） | 已实现 |

> 审计要求：紧急事件不提供 `DELETE` 接口，发送 `DELETE /api/v1/emergencies/{id}` 返回 `405 Method Not Allowed`。

### 2.14 服务凭证文件存取（`FileController`，2 个）

| 方法 | 路径 | 权限码 | 说明 | 状态 |
| --- | --- | --- | --- | --- |
| `POST` | `/api/v1/files/upload` | `order:execute` | 上传签到照片：扩展名与 `ImageIO` 真实解码格式双白名单（jpg/jpeg/png/webp，禁止 svg）、5MB 上限、单用户 30 次/分钟限流（含过期窗口自动清理）、服务端 UUID 重命名与落盘路径归一化校验；仅返回不可枚举的 `fileKey` | 已实现 |
| `GET` | `/api/v1/files/{fileKey}` | 已登录 | 读取服务凭证照片：按 `fileKey` 反查执行记录与订单，AREA_ADMIN（绑定社区） / 同社区 DISPATCHER / 老人本人 / 已绑定家属方可访问；尚未绑定订单的照片仅原上传者可见 | 已实现 |

### 2.15 操作审计日志（`SysOperationLogController`，1 个）

| 方法 | 路径 | 权限码 | 说明 | 状态 |
| --- | --- | --- | --- | --- |
| `GET` | `/api/v1/system/logs` | `system:log:list` | 分页查询操作审计日志（支持模块、操作、操作人、日期区间筛选，仅 AREA_ADMIN 绑定社区关联用户）；日志只读，不提供任何增删改接口 | 已实现 |

### 2.16 社区运营工作台、低评分回访、资源缺口与隐私审计（`OperationsController`，4 个）

| 方法 | 路径 | 权限码 | 说明 | 状态 |
| --- | --- | --- | --- | --- |
| `GET` | `/api/v1/dashboard/workbench` | `dashboard:view` | 社区工作台实时汇总（今日订单/已完结/待派单/紧急待受理/已超时求助及未关闭低评分回访清单） | 已实现 |
| `GET` | `/api/v1/privacy/audit` | `privacy:audit:view` | 按社区查询最近 100 条敏感信息访问与导出审计记录（调度员仅见本人，区域管理员可见绑定社区） | 已实现 |
| `POST` | `/api/v1/follow-ups/{id}/records` | `dashboard:view` 且 `order:view` | 登记低评分（≤3 分）服务评价回访处理记录，支持标记继续跟进（`OPEN`）或关闭回访（`CLOSED`） | 已实现 |
| `GET` | `/api/v1/dashboard/resource-gap` | `dashboard:view` | 测算未来 7 天待派单订单按可选护工数与时长模拟后的班次/技能资源缺口清单 | 已实现 |

---

## 3. 尚未实现的规划预留接口

| 规划路径 | 对应权限码 | 状态 | 说明 |
| --- | --- | --- | --- |
| `/api/v1/analytics/**` | `analytics:view` | 未实现 | 当前多维统计已通过 `/api/v1/dashboard/business` 实现，独立报表导出与自定义时间区间接口未实现 |

> 说明：原规划中的 `/api/v1/system/logs/**` 已于任务 17 落地实现，见 2.15 节，故从预留清单移除。
