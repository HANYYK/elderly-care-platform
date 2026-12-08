# 颐邻云 —— 分阶段开发规划与实现状态

> 说明：以下各阶段状态严格依据仓库当前代码、测试与文档实物核对，未完成项均明确标注“未实现”。

## 第一阶段：系统调研、数据库设计与基础地基 — **已完成**
- [x] 技术选型落地与模块化单体目录骨架
- [x] 需求、架构、数据库 ER 图、业务流程、API 与测试设计文档
- [x] MySQL 8 全量 21 张业务表 `database/schema.sql` 与虚拟演示数据 `database/init-data.sql`
- [x] Spring Boot 3 后端地基：统一响应、全局异常（含 405）、AOP 操作日志、JWT + RBAC、Knife4j/OpenAPI、用户/角色/权限/系统概览看板接口
- [x] 管理端 (`admin-web`) 与移动用户端 (`mobile-web`) 基础框架、动态权限路由与适老化大字模式
- [x] 认证鉴权直连 MySQL 8 集成测试 (`AuthAndRbacIntegrationTest`) 与前端构建验证

## 第二阶段：老人档案、家属协同、需求评估、服务项目与排班管理 — **已完成**
- [x] 老人档案 CRUD 与四角色社区/本人/家属 Data Scope 隔离（`ElderProfileController` + `ElderListView.vue`）
- [x] 家属绑定申请、社区审核、第一联系人切换与解绑流程（`FamilyRelationController` + `FamilyBindReviewView.vue` + `FamilyBindView.vue`）
- [x] 养老需求辅助评估与独立分级/服务推荐规则（`NeedAssessmentController` + `AssessmentView.vue`，全程标注非医学诊断）
- [x] 服务项目目录维护、技能标签字典、服务人员档案与单条/批量排班管理（`ServiceItemController`、`ServiceSkillController`、`StaffController`、`StaffScheduleController` 及对应管理端页面）

## 第三阶段：服务预约、智能推荐派单、执行记录与评价闭环 — **已完成**
- [x] 老人/家属移动端服务浏览与预约下单、取消待派单订单（`OrderController` + `ServicesView.vue`/`BookingView.vue`/`OrderListView.vue`）
- [x] 社区工作人员订单审核通过/驳回流转（`OrderListView.vue`）
- [x] 两阶段“约束筛选 + 排序”推荐派单算法与人工派单/改派、排班乐观锁扣减与释放（`StaffRecommendService` + `DispatchService`）
- [x] 服务人员接单/拒单、上门签到、执行总结录入与完工提交（`ExecutionRecordController` + `MyTasksView.vue`）
- [x] 用户确认验收、多维服务评价与服务人员 `avg_rating` 重算闭环（`OrderDetailView.vue` + `ServiceOrderFullLoopTest`）

## 第四阶段：应急处置、站内通知、运营看板与实验验收 — **核心已完成（部分运维与扩展项未实现）**
- [x] 紧急事件一键上报（移动端 ≥88px 适老化大按钮 + 二次确认）、批量写本社区 STAFF 预警通知、高危优先排序、社区受理与结案/误报（无删除接口，返回 405）
- [x] 站内通知读取与标记已读闭环（`SysNotificationController` + 管理端顶栏铃铛抽屉 + 移动端消息通知页）
- [x] 管理端 ECharts 多维业务运营看板（`BusinessDashboardService` + `DashboardView.vue` + `docs/analytics-metrics.md` + `database/demo-data.sql`）
- [x] 派单算法五策略 × 六指标离线对比实验（`DispatchAlgorithmComparisonTest` + `docs/data/dispatch-comparison.csv`）
- [x] 关键接口 50/100/200 并发性能基线与关闭 `StdOutImpl` 对照实验（`ApiBenchmark` + `docs/data/api-benchmark.csv` + `docs/data/api-benchmark-nolog.csv`）
- [x] 移动端适老化检查清单与可用性测试脚本模板（`docs/usability-test.md`，未开展真实老年人群体实地测试）
- [ ] **未实现**：独立操作日志分页查询接口（`/api/v1/system/logs/**`）及管理端日志页面
- [ ] **未实现**：独立 `/api/v1/analytics/**` 多维报表导出接口
- [ ] **未实现**：Docker / Docker Compose / Nginx 部署编排文件（仓库中无 `deploy/` 目录）
- [ ] **未实现**：真实老年用户实地可用性测试与 SUS 实测回收（需在答辩前自行组织补测）
