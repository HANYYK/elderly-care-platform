# 颐邻云 —— 测试与验收方案

## 1. 第一阶段测试策略

### 1.1 后端自动化集成测试（JUnit 5 + MockMvc）
在 `src/test` 下使用 H2（`MODE=MySQL`）运行完整 Spring Boot 上下文验证：
1. **密码与种子数据一致性**：校验 `database/init-data.sql` 中内置测试密码 `Yilin@2026` 对应的 BCrypt 密文可通过 `PasswordEncoder` 校验。
2. **健康检查与开放文档**：验证 `/api/v1/health` 返回 200，`/v3/api-docs` 返回 200 且暴露第一阶段全部端点。
3. **JWT 认证闭环**：验证正确账密登录返回合法 JWT、错误密码返回 401、未携带 Token 访问受保护接口返回 401。
4. **RBAC 精细化鉴权**：
   - `elder01`（老年用户）访问 `/api/v1/system/users` 与 `/api/v1/dashboard/overview` 必须被拦截返回 403；
   - `staff01`（社区工作人员）可查看看板（200），但无权删除系统用户（403）；
   - `admin`（系统管理员）可完整执行用户分页、新增、修改、状态切换、删除与角色权限分配。
5. **登出吊销机制**：调用 `/api/v1/auth/logout` 后，携带原 Token 再次访问 `/api/v1/auth/me` 必须返回 401。
6. **操作审计日志**：验证登录及管理操作后 `sys_operation_log` 表产生真实记录。

### 1.2 前端工程验证
1. `admin-web` 与 `mobile-web` 分别执行 `npm run type-check`（`vue-tsc --noEmit`）确保 TypeScript 类型零报错。
2. 分别执行 `npm run build` 验证 Vite 生产打包成功。
3. 启动本地 dev server 验证入口 HTML 正常响应。

### 1.3 真实 MySQL 8 环境端到端联调验收清单（待本机 MySQL 8 服务恢复后执行）
1. 启动 MySQL 8.0 服务并确认 `3306` 端口监听。
2. 执行 `database/schema.sql` 与 `database/init-data.sql`，确认 21 张表与测试数据无报错导入。
3. 使用默认 `dev` profile 启动 `elderly-care-server`（连接真实 MySQL 8）。
4. 分别在 `admin-web` (`http://localhost:5173`) 使用 `admin / Yilin@2026`、`staff01 / Yilin@2026` 登录，验证看板、用户管理、角色权限管理功能；使用 `elder01` 验证管理端拦截跳转。
5. 在 `mobile-web` (`http://localhost:5174`) 使用 `elder01 / Yilin@2026`、`family01 / Yilin@2026` 登录，验证移动端首页、个人中心与退出登录。
