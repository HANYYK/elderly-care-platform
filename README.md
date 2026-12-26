# 安颐云 —— 基于 SpringBoot + Vue 的社区养老服务管理系统

[家庭协同照护六项功能与验收说明](docs/care-v2.md)涵盖今日安排、照护动态、服务完成报告、异常跟进、评估推荐、周期预约与复约（对应迁移 `V18__care.sql`）。

[V16 社区更名与演示数据说明](database/demo-batch.md)

[V15 实施与验收记录](docs/implementation-status.md)包含迁移顺序、隔离测试、恢复演练说明和派单实验数据。

> **升级必读** 当前数据库版本为 V18。新库先运行 schema.sql、init-data.sql，再依次运行 database/migration 下 V10 至 V18。旧库先备份，按实际版本仅执行尚未应用的脚本，每个脚本执行一次。脚本使用 elderly_care_db，执行前确认实例和库名。不要在有业务数据的库重跑初始化脚本。下文旧版初始化和 V9 基线说明仅供参考。



## 项目简介

**安颐云**（`elderly-care-platform`）是一套面向社区居家养老场景的综合服务管理与协同平台，采用前后端分离与模块化单体架构，服务于区域管理员、社区调度员、上门服务人员、老年用户与家属用户五类核心角色。

> **当前项目进度（2026-12-25 对账 · 数据库 V17）**：已完成全部 **12 个核心业务功能点**（老人档案、家属绑定审核、养老需求辅助评估、服务项目、服务人员与技能、人员排班、服务预约、订单审核、辅助推荐派单、服务执行记录、确认与评价、紧急事件上报处置），以及 **RBAC 多社区数据隔离、区域管理员自助注册与分层建号、账号-档案关联闭环、业务运营看板（ECharts）、预约防呆与四类专项服务表单、紧急求助防重与管理端全局实时告警、六因素推荐派单、低评分回访待办与未来 7 天资源缺口测算、敏感信息按需揭示与访问审计、全链路站内通知与防重、调度代取消与人工改派、操作日志查询、CSV 脱敏导出、服务凭证（拍照签到）与上传限流清理、订单出发留痕与超时兜底任务、移动端跨系统与 iOS PWA 全屏/下拉刷新适配**；后端共包含 **8 个业务模块包、20 个 Controller（99 个 REST 接口）、26 张数据表（`schema.sql` 23 张基线表 + V14–V15 增量 3 张表，迁移脚本至 V17）与 32 个活跃直连 MySQL 8 集成/单元测试类（114 条活跃用例，另有 2 个 `@Disabled` 离线实验/压测类，`Tests run: 115, Failures: 0, Skipped: 1`）**；配套管理端、移动老人/家属端、移动服务人员端三端生产构建与 Playwright Chromium/WebKit 双引擎 E2E 回归全部通过，线上已部署至 `truse.cn`（Nginx HTTPS 安全头 + Certbot + systemd + MySQL）。尚未实现的内容包括 Docker 容器化编排、CI/CD 自动化流水线、独立 `/api/v1/analytics/**` 报表接口及实地可用性测试（SUS 实测）。

## 目录结构

```text
elderly-care-platform/ (d:\project\graduate)
├── backend/
│   └── elderly-care-server/   # Spring Boot 3.3 + MyBatis-Plus + Spring Security + JWT 后端服务（8个业务包，20个Controller，99个接口）
├── frontend/
│   ├── shared/                # 管理端与移动端共享 TS 类型、状态枚举与工具
│   ├── admin-web/             # Vue 3 + TypeScript + Element Plus + ECharts 后台管理端（含工作台/资源缺口/隐私审计/全局紧急提醒）
│   └── mobile-web/            # Vue 3 + TypeScript + Vant 4 移动用户端（适老化、三端分流、iOS PWA 全屏与下拉刷新）
├── database/
│   ├── schema.sql             # MySQL 8 基线建库建表脚本（23张表，含 V3–V9 结构）
│   ├── init-data.sql          # 虚拟初始化测试数据（不含真实身份信息）
│   ├── demo-data.sql          # 看板演示数据脚本（可选，近60天约200条订单）
│   └── migration/             # 数据库版本迁移脚本目录（V1–V17 台账，V14–V15 新增3表，全库共26张表）
├── tools/
│   └── e2e/                   # Playwright 双引擎（Chromium + WebKit）跨角色与移动端兼容回归套件
└── docs/
    ├── requirements.md        # 需求规格说明书
    ├── architecture.md        # 系统架构与权限交互设计
    ├── business-flows.md      # 核心业务流程与服务闭环设计
    ├── database-design.md     # 数据库设计与 ER 图
    ├── api-design.md          # API 接口规范与全量实装接口清单
    ├── analytics-metrics.md   # 业务运营看板指标口径说明
    ├── development-plan.md    # 分阶段开发规划与实现状态
    ├── testing-plan.md        # 测试策略、算法对比实验与性能基线
    ├── usability-test.md      # 移动端适老化检查清单与可用性测试模板
    └── data/                  # 算法仿真与并发压测原始 CSV 数据
```

## 技术栈

- **后端**：Java 17、Spring Boot 3.3.13、MyBatis-Plus 3.5.9、Spring Security、JWT (`jjwt 0.12.6`)、MySQL 8、Knife4j / Springdoc OpenAPI 3、Maven
- **前端**：Vue 3、TypeScript、Vite、Pinia、Vue Router、Axios、Element Plus + ECharts（管理端）、Vant 4（移动端）

## 本地开发启动指引

### 1. 初始化 MySQL 8 数据库
确保本机或容器已启动 MySQL 8（默认端口 `3306`），依次执行：
```sql
SOURCE d:/project/graduate/database/schema.sql;
SOURCE d:/project/graduate/database/init-data.sql;
```
> **结构说明**：`schema.sql` 已包含全部 **23 张表**（21 张基线表 + `sys_file_upload` + `sys_user_community`）以及 V3–V9 引入的字段与索引，新环境按上面两条依次执行即可；若从旧版本库升级，则按 `database/migration/README.md` 台账顺序执行 `V3` → `V9` 后再导入 `init-data.sql`。
> **看板演示数据（可选）**：如需为管理端业务看板生成覆盖近 60 天、约 200 条订单的演示/截图数据，可额外导入 `SOURCE d:/project/graduate/database/demo-data.sql;`（该文件与 `init-data.sql` 完全分离；运行后端自动化集成测试前请重新导入 `init-data.sql` 以恢复标准测试基线）。

默认连接参数可通过环境变量覆盖：`DB_HOST`、`DB_PORT`、`DB_NAME`、`DB_USERNAME`、`DB_PASSWORD`（默认 `root / 123456`）。

### 2. 启动后端服务
要求 JDK 17+（若使用 IntelliJ IDEA 2025 自带 JBR 21 与内置 Maven，可在终端设置 `JAVA_HOME`）：
```powershell
cd d:\project\graduate\backend\elderly-care-server
mvn spring-boot:run
```
启动后访问接口文档：`http://localhost:8080/doc.html` 或 `http://localhost:8080/swagger-ui.html`。

### 3. 启动前端工程
- **后台管理端（端口 5173）**：
  - 登录页 `/login` 支持区域管理员与社区调度员登录；页面底部提供「注册区域管理员」入口（路由 `/register`），支持填报社区名称与算术验证码后自助开通区域管理员账号并自动绑定首个社区。
  - 区域管理员登录后可在「区域概览」（`/platform`）、「我的社区」（`/communities`）新建并自动绑定更多社区，在「运营看板」（`/dashboard`）切换查看「全部我的社区」汇总或单个绑定社区详细看板，并在「调度员管理」（`/system/users`）维护绑定社区调度员账号；调度员登录后进入本社区工作台，可在「成员管理」维护本社区服务人员、老人与家属账号。
  ```powershell
  cd d:\project\graduate\frontend\admin-web
  npm install
  npm run dev
  ```
- **移动用户端（端口 5174）**：
  ```powershell
  cd d:\project\graduate\frontend\mobile-web
  npm install
  npm run dev
  ```

## 测试账号（统一初始密码：`Yilin@2026`）

| 用户名 | 角色 | 适用端 | 说明 |
| --- | --- | --- | --- |
| `admin` | 区域管理员 (`AREA_ADMIN`) | 后台管理端 | 已绑定社区（阳光、翠湖社区）的区域管理员，拥有绑定社区调度员管理与区域业务监管权限 |
| `staff01` | 社区调度员 | 后台管理端 | 阳光社区调度员，拥有本社区建档、审核、派单、排班与看板权限 |
| `staff02` | 社区调度员 | 后台管理端 | 翠湖社区调度员，用于验证社区数据隔离 |
| `worker01` | 上门服务人员 | 移动用户端 | 阳光社区护理员（赵春梅，工号 STF202601），演示接单、出发、签到与完工 |
| `worker02` | 上门服务人员 | 移动用户端 | 阳光社区护理员（孙建华，工号 STF202602） |
| `elder01` | 老年用户 | 移动用户端 | 演示老年用户账号（禁止登录管理后台） |
| `elder02` | 老年用户 | 移动用户端 | 演示老年用户账号 |
| `family01` | 家属用户 | 移动用户端 | 演示家属用户账号（禁止登录管理后台） |

> **安全提醒**：以上默认口令仅用于本地开发与演示环境。任何公网部署（包含云服务器）上线前必须修改全部内置账号密码或禁用不需要的演示账号，并同步更换数据库密码与 JWT 密钥。
