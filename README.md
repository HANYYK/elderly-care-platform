# 颐邻云 —— 基于 SpringBoot + Vue 的社区养老服务管理系统

## 项目简介

**颐邻云**（`elderly-care-platform`）是一套面向社区居家养老场景的综合服务管理与协同平台，采用前后端分离与模块化单体架构，服务于系统管理员、社区工作人员、老年用户与家属用户四类核心角色。

> 当前处于 **第一阶段（地基建设期）**：已完成项目调研、架构设计、21 张核心业务表 MySQL 8 设计、Spring Boot 3 基础后端工程（认证授权 + RBAC + 审计日志 + 看板统计）以及管理端/移动端前端地基工程。

## 目录结构

```text
elderly-care-platform/ (d:\project\graduate)
├── backend/
│   └── elderly-care-server/   # Spring Boot 3 + MyBatis-Plus + Spring Security + JWT 后端服务
├── frontend/
│   ├── shared/                # 管理端与移动端共享 TS 类型、状态枚举与工具
│   ├── admin-web/             # Vue 3 + TypeScript + Element Plus + ECharts 后台管理端
│   └── mobile-web/            # Vue 3 + TypeScript + Vant 移动用户端（适老化设计）
├── database/
│   ├── schema.sql             # MySQL 8 完整建库建表脚本（21张表）
│   ├── init-data.sql          # 虚拟初始化测试数据（不含真实身份信息）
│   └── migration/             # 数据库版本迁移脚本目录
├── deploy/
│   ├── docker-compose.yml     # MySQL 8 + 后端 + Nginx 编排配置
│   ├── .env.example           # 环境变量示例
│   └── nginx/                 # Nginx 反向代理与多端路由配置
└── docs/
    ├── requirements.md        # 需求规格说明书
    ├── architecture.md        # 系统架构与权限交互设计
    ├── business-flows.md      # 核心业务流程与服务闭环设计
    ├── database-design.md     # 数据库设计与 ER 图
    ├── api-design.md          # API 接口规范与第一阶段清单
    ├── development-plan.md    # 分阶段开发规划
    └── testing-plan.md        # 测试与验收方案
```

## 技术栈

- **后端**：Java 17、Spring Boot 3.3.5、MyBatis-Plus 3.5.9、Spring Security、JWT (`jjwt 0.12.6`)、MySQL 8、Knife4j / Springdoc OpenAPI 3、Maven
- **前端**：Vue 3、TypeScript、Vite、Pinia、Vue Router、Axios、Element Plus + ECharts（管理端）、Vant 4（移动端）
- **部署**：Docker、Docker Compose、Nginx

## 本地开发启动指引

### 1. 初始化 MySQL 8 数据库
确保本机或容器已启动 MySQL 8（默认端口 `3306`），依次执行：
```sql
SOURCE d:/project/graduate/database/schema.sql;
SOURCE d:/project/graduate/database/init-data.sql;
```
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
| `admin` | 系统管理员 | 后台管理端 | 拥有系统管理、用户/角色/权限配置及全部社区数据权限 |
| `staff01` | 社区工作人员 | 后台管理端 | 颐邻·阳光社区工作人员，拥有看板查看及后续业务运营权限 |
| `staff02` | 社区工作人员 | 后台管理端 | 颐邻·翠湖社区工作人员 |
| `elder01` | 老年用户 | 移动用户端 | 演示老年用户账号（禁止登录管理后台） |
| `elder02` | 老年用户 | 移动用户端 | 演示老年用户账号 |
| `family01` | 家属用户 | 移动用户端 | 演示家属用户账号（禁止登录管理后台） |
