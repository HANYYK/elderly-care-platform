# 安颐云 —— 分阶段开发规划与实现状态

> 说明：以下各阶段状态严格依据仓库当前代码、测试与文档实物核对（2026-12-09 初版，2026-12-17 更新：补充区域管理员多社区体系与线上部署结果），已完成项与未实现项均如实标注，绝不夸大。

## 第一阶段：系统调研、数据库设计与基础地基 — **已完成**
- [x] 技术选型落地与模块化单体目录骨架（8 个业务模块包、19 个 Controller、90 个 REST 接口）
- [x] 需求、架构、数据库 ER 图、业务流程、API 与测试设计文档
- [x] MySQL 8 全量 23 张业务表 `database/schema.sql`（21 张基线 + `sys_file_upload` + `sys_user_community`）与虚拟演示数据 `database/init-data.sql`
- [x] Spring Boot 3 后端地基：统一响应、全局异常（含 405 与 Multipart 400）、AOP 操作日志、JWT + RBAC、Knife4j/OpenAPI、用户/角色/权限/系统概览看板接口
- [x] 管理端 (`admin-web`) 与移动用户端 (`mobile-web`) 基础框架、动态权限路由与适老化大字模式
- [x] 认证鉴权直连 MySQL 8 集成测试 (`AuthAndRbacIntegrationTest`) 与双前端构建验证

## 第二阶段：老人档案、家属协同、需求评估、服务项目与排班管理 — **已完成**
- [x] 老人档案 CRUD 与四角色社区/本人/家属 Data Scope 隔离（`ElderProfileController` + `ElderListView.vue`）
- [x] 家属绑定申请、社区审核、第一联系人切换与解绑流程（`FamilyRelationController` + `FamilyBindReviewView.vue` + `FamilyBindView.vue`）
- [x] 养老需求辅助评估与独立分级/服务推荐规则（`NeedAssessmentController` + `AssessmentView.vue`，全程标注非医学诊断）
- [x] 服务项目目录维护、技能标签字典、服务人员档案与单条/批量排班管理（`ServiceItemController`、`ServiceSkillController`、`StaffController`、`StaffScheduleController` 及对应管理端页面）

## 第三阶段：服务预约、智能推荐派单、执行记录与评价闭环 — **已完成**
- [x] 老人/家属移动端服务浏览与预约下单、取消待派单订单（`OrderController` + `ServicesView.vue`/`BookingView.vue`/`OrderListView.vue`）
- [x] 社区工作人员订单审核通过/驳回流转（`OrderListView.vue`）
- [x] 两阶段“约束筛选 + 排序”推荐派单算法与人工派单/改派、排班条件原子占单与释放（`StaffRecommendService` + `DispatchService`）
- [x] 服务人员接单/拒单、上门签到、执行总结录入与完工提交（`ExecutionRecordController` + 管理端 `MyTasksView.vue`）
- [x] 用户确认验收、多维服务评价与服务人员 `avg_rating` 重算闭环（`OrderDetailView.vue` + `ServiceOrderFullLoopTest`）

## 第四阶段：应急处置、站内通知、运营看板与实验验收 — **已完成**
- [x] 紧急事件一键上报（移动端 ≥88px 适老化大按钮 + 二次确认）、批量写本社区 STAFF 预警通知、高危优先排序、社区受理与结案/误报（无删除接口，返回 405）
- [x] 站内通知读取与标记已读闭环（`SysNotificationController` + 管理端顶栏铃铛抽屉 + 移动端消息通知页）
- [x] 管理端 ECharts 多维业务运营看板（`BusinessDashboardService` + `DashboardView.vue` + `docs/analytics-metrics.md` + `database/demo-data.sql`）
- [x] 派单算法五策略 × 六指标离线对比实验（60% 常规 + 30% 极端缺员双场景：`docs/data/dispatch-comparison.csv`、`docs/data/dispatch-comparison-scarce.csv`）
- [x] 关键接口 50/100/200 并发性能基线与关闭 `StdOutImpl` 对照实验（`docs/data/api-benchmark.csv`、`docs/data/api-benchmark-nolog.csv`）及论文独立图表面板（`docs/data/charts.html`）
- [x] 移动端适老化检查清单与可用性测试脚本模板（`docs/usability-test.md`）

## 第五阶段：安全补强、服务人员第三端、服务凭证与定时任务 — **已完成**
- [x] 操作审计日志只读分页查询接口（`GET /api/v1/system/logs`）及管理端日志页（`OperationLogView.vue`）
- [x] 用户自助修改密码（旧 JWT 吊销）与个人资料更新（`POST /api/v1/auth/password`、`PUT /api/v1/auth/profile` 及双端个人中心）
- [x] 老人档案与订单流式 CSV 导出（`GET /api/v1/elders/export`、`GET /api/v1/orders/export`，UTF-8 BOM + RFC-4180 + 脱敏）
- [x] 10 线程并发派单一致性集成测试（`ConcurrencyDispatchIntegrationTest`）与 JaCoCo 全量覆盖率统计（67 类行覆盖率 `82.52%`）
- [x] 论文素材自动化产出：Playwright 系统截图 v1（`docs/screenshots/v1-20261209/` 共 29 张）与 Mermaid 离线导出高清 PNG（`docs/diagrams/` 共 14 张）
- [x] 服务人员移动端（第三端）：基于 `/auth/me` 的角色分流与双向路由守卫、`assignedToMe=true` 服务端过滤、`StaffTasksView`/`StaffTaskDetailView`/`StaffProfileView` 及 `StaffMobileIntegrationTest`
- [x] 服务凭证（拍照签到 + 定位）：`V3` 签到凭证字段与 `V4` 上传元数据持久化表 `sys_file_upload`、双白名单 + 5MB + UUID 落盘 + 鉴权读取、`mobile-web` 拍照定位签到与鉴权图展示及 `FileUploadSecurityTest`
- [x] 订单超时自动处理（Spring 原生 `@Scheduled`）：审核超时 24h 同日幂等提醒、派单超时 2h 条件回退与排班释放、过期空闲排班按社区关闭及 `ScheduledTaskIntegrationTest`

## 当前明确未实现项（非核心交付或待人工环节）
- [x] **已上线部署（2026-12-17 核对）**：系统已部署至 `truse.cn`（主站 + admin/staff/elder/family/worker 子域），采用 Nginx + Certbot HTTPS + systemd 托管后端 + 本机 MySQL 8；当前服务器配置（systemd unit、SSL 站点配置）尚未纳入仓库，后续需补齐部署脚本与配置版本化
- [ ] **未实现**：Docker / Docker Compose 容器化编排（仓库暂无 `Dockerfile` 与 compose 文件）
- [ ] **未实现**：CI / CD 自动化构建流水线（仓库当前无 `.github/workflows/` 配置）
- [ ] **未实现**：独立 `/api/v1/analytics/**` 多维报表导出接口（当前仅实现 `/elders/export` 与 `/orders/export` 台账 CSV 导出）
- [ ] **未实现（待人工完成）**：真实老年人群体实地可用性测试与 SUS 问卷实测数据回收
