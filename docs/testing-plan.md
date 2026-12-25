# 安颐云 —— 测试与验收方案

## 1. 自动化测试策略与全量集成测试覆盖

### 1.1 后端自动化集成测试（JUnit 5 + MockMvc 直连 MySQL 8）
所有业务集成测试均通过 `@SpringBootTest` + `@AutoConfigureMockMvc` **直连本地真实 MySQL 8（`elderly_care_db`）** 执行，使用 `@Transactional` 在每个测试用例结束后自动回滚，不使用 H2 内存库或对 Mapper 做 Mock 替身。

当前仓库共包含 **32 个活跃测试类（114 条活跃用例）** 与 **2 个 `@Disabled` 离线实验/压测类**（共 34 个测试文件；通过 `python tools/dev/isolated_tests.py` 或常规 `mvn test` 执行 32 个活跃类 114 条用例，跳过 1 条离线仿真，实测 **`Tests run: 115, Failures: 0, Errors: 0, Skipped: 1`**，JaCoCo 分析 88 个生产类）：

| 序号 | 测试类 | 用例数 | 覆盖模块与核心验证点 |
| --- | --- | ---: | --- |
| 1 | `AuthAndRbacIntegrationTest` | 6 | 密码哈希、健康检查、JWT 登录/登出吊销、RBAC 鉴权、用户/角色/权限管理、审计日志 |
| 2 | `ElderProfileIntegrationTest` | 5 | 老人档案 CRUD、脱敏校验、四角色社区/本人/家属 Data Scope 隔离 |
| 3 | `FamilyBindIntegrationTest` | 3 | 家属绑定申请→审核通过→代约下单闭环、重复申请 409、驳回无备注 400、第一联系人切换与解绑 |
| 4 | `AssessmentIntegrationTest` | 3 | 需求辅助评估分级边界（`adl=39` / `100` / 综合分 45）、三种居住情况推荐服务差异、越界 400、非医学免责声明与跨社区 403 |
| 5 | `ServiceItemIntegrationTest` | 4 | 服务项目目录/分类/分页查询、新增/修改/上下架、技能列表与删除保护 |
| 6 | `StaffIntegrationTest` | 3 | 服务人员档案 CRUD、状态切换、技能字典 CRUD 与人员技能覆盖绑定 |
| 7 | `StaffScheduleIntegrationTest` | 3 | 排班查询、单条与批量排班生成、重复冲突 409 与已占单删除保护 |
| 8 | `OrderIntegrationTest` | 5 | 老人/家属服务预约下单（含重复预约防呆与班次剩余时间校验）、社区审核通过/驳回、待派单取消与非法状态流转 409 |
| 9 | `DispatchIntegrationTest` | 3 | 推荐候选人员打分排序、人工派单占排班（乐观锁）、服务人员接单/拒单释放名额与改派 |
| 10 | `ExecutionIntegrationTest` | 1 | 外勤上门签到（`ACCEPTED`→`IN_SERVICE`）、完工提交（→`PENDING_CONFIRM`）与执行记录查询 |
| 11 | `ServiceOrderFullLoopTest` | 2 | 预约→审核→派单→接单→签到→提交→用户确认→评价→重算服务人员 `avg_rating` 全闭环 |
| 12 | `DashboardBusinessIntegrationTest` | 4 | 业务运营看板 KPI、30 日趋势、服务分布、人员负荷、满意度分布与 ADMIN/DISPATCHER 社区隔离 |
| 13 | `EmergencyIntegrationTest` | 4 | 紧急上报（含幂等去重回查）→批量写社区/区域通知→高危优先排序→受理→结案/误报、未填结果 400、跨社区 403、无 DELETE 接口返回 405 |
| 14 | `NotificationIntegrationTest` | 2 | 站内通知未读计数、联动紧急上报未读递增、单条幂等已读、一键全部已读与越权 403 |
| 15 | `OperationLogIntegrationTest` | 3 | 操作审计日志只读分页查询、多条件组合筛选（模块/操作人/动作/日期/结果）、非 ADMIN 403 拦截与写方法 405 |
| 16 | `PasswordChangeIntegrationTest` | 3 | 本人修改密码参数/强度/初始口令校验、修改后旧 JWT 立即吊销、仅更新 `realName`/`phone` 忽略越权字段及 `lastLoginTime` 回显 |
| 17 | `ConcurrencyDispatchIntegrationTest` | 1 | 10 线程并发派单抢占 `max_orders = 1` 排班（无 `@Transactional`），验证 1 笔 200 / 9 笔 409 零超卖及手动清理基线 |
| 18 | `ExportIntegrationTest` | 4 | 老人档案与订单流式 CSV 导出、UTF-8 BOM、RFC-4180 转义还原、社区隔离与空绑定家属防错、手机号后四位脱敏与无证件号 |
| 19 | `StaffMobileIntegrationTest` | 3 | 服务人员移动端 `assignedToMe=true` 服务端过滤（排除拒单/他人订单）、跨社区 `staff02`/非本人 `worker02`/`elder01` 调 `accept` 403、未绑定 `STAFF` 安全返回空集 |
| 20 | `FileUploadSecurityTest` | 3 | 真 `.jpg` 上传返回 UUID `fileKey`、伪造 `.jpg`/`.svg`/超 5MB 400、`../../evil.jpg` 路径穿越拦截、`sys_file_upload` 持久化归属、未登录 401、`elder02`/跨社区 `staff02` 403、无图签到/经纬度越界 400，以及上传限流 Map 过期空闲条目清理验证 |
| 21 | `ScheduledTaskIntegrationTest` | 3 | 审核超时 25h 同日幂等提醒不改状态、派单超时 3h 条件回退 + 排班原子释放 + 重跑幂等 + 已接单跳过、过期空闲排班按社区关闭 |
| 22 | `AreaAdminScopeIntegrationTest` | 4 | 区域管理员绑定社区（1、2）严格隔离未绑定社区 3 的业务/用户/看板；空绑定返回空列表与零值不报 500；调度员传入其他社区参数被忽略；新建社区自动绑定且重名 409 |
| 23 | `OrderDepartureIntegrationTest` | 3 | 出发接口状态与归属校验（未接单 409、非指派人员 403、越界经纬度 400）、出发幂等与路程耗时计算、通知仅分发老人与已审批家属（去重）、无定位空请求体仍可留痕 |
| 24 | `RegisterAndHierarchyIntegrationTest` | 4 | 区域管理员自助注册（验证码 + 社区自动创建绑定 + 可登录）、失败校验（重名 409、弱密码/错验证码 400、同 IP 每小时超 5 次 429）、上下级建号链路与社区范围、用户列表与跨区/越级操作隔离 403 |
| 25 | `RoleBoundaryRegressionTest` | 3 | ADMIN/DISPATCHER 调用居民侧与一线执行接口 403、WORKER 水平/垂直越权看板/他人执行记录/评价/凭证照片拦截、5 类内置角色权限矩阵与内置 admin 防锁死保护 |
| 26 | `SecurityAndLogicHardeningTest` | 8 | `token_version` 全局吊销（改密/重置/禁用立即失效旧 JWT）、登录连续失败 5 次后 429、防提权与跨社区账号绑定拦截、文件上传 RBAC 与 fileKey 单次绑定防劫持、家属解绑即时回收订单访问权、派单超时原子回退等 |
| 27 | `WorkerPermissionSegregationTest` | 5 | WORKER 越权调用审核/派单/建档/排班/应急受理 403 且数据未变；DISPATCHER 管理与一线执行权限边界；ADMIN 管理保留、执行与居民侧禁用；`StaffIdentityGuard` 双角色/绑定档案拦截；回退开关 `segregate-worker-permissions=false` 放行验证 |
| 28 | `BugfixRegressionIntegrationTest` | 6 | 全代码库 P1/P2/P3 缺陷回归验证（含人员调岗保留 `userId`、解绑家属即时屏蔽订单通知、跨社区校验等） |
| 29 | `AccountProfileBindingIntegrationTest` | 2 | 任务 42：调度员建 `ELDER`/`WORKER` 账号并绑定档案→下单/紧急求助/接单签到全闭环、`clearUserId` 显式解绑与局部更新保底 |
| 30 | `FullLifecycleNotificationIntegrationTest` | 2 | 任务 43：订单全节点（预约/审核/派单/拒单/接单/出发/签到/完工/确认/评价）与应急上报/受理/结案全中文通知校验（无 `HIGH` 枚举泄漏）及短窗口防重 |
| 31 | `OrderCancelAndReassignIntegrationTest` | 4 | 任务 45/46/47：调度员代取消与 RBAC 403、人工改派释放满排班与原人员通知、6 线程并发改派严格 1 成功 5 冲突、直调签到自动补记 `depart_time` 与到达通知、公开社区联系接口匿名 200 |
| 32 | `ServiceRulesTest` | 5 | 单元测试：助餐/陪同就医专项表单校验、班次剩余时长边界、六因素推荐评分权重汇总、`StaffRecommendService.resolveLevelIndex` 空值与非法技能等级安全兜底（零 NPE） |
| — | `DispatchAlgorithmComparisonTest`（`@Disabled`） | 1（跳过） | 派单算法五策略 × 六指标离线仿真对照（含 60% 常规与 30% 极端缺员场景，不参与常规 `mvn test`） |
| — | `ApiBenchmark`（`@Disabled`） | 1（跳过） | 关键接口 50/100/200 并发压测工具（不参与常规 `mvn test`） |

### 1.2 前端工程与 Playwright 跨端自动化验证
1. `frontend/admin-web` 与 `frontend/mobile-web` 分别执行 `npm run typecheck`（`vue-tsc --noEmit`）确保 TypeScript 类型零报错。
2. 分别执行 `npm run build`（移动端含 `VITE_BASE_PATH='/mobile/'`）验证 Vite 生产打包成功。
3. 执行 `tools/e2e/mobile-navigation.mjs` 与 `tools/e2e/mobile-compat.mjs`（Chromium + WebKit 双引擎）验证入口页、登录帮助弹窗、老人/家属/护理员三端视口导航、iOS PWA `manifest.json` 与高频页下拉刷新布局零溢出；执行 `python tools/dev/browser_suite.py` 可进行完整多角色端到端浏览器验收。

### 1.3 真实 MySQL 8 环境端到端联调验收清单
1. 启动 MySQL 8.0 服务并确认 `3306` 端口监听。
2. 执行 `database/schema.sql`（已含全部 23 张表与最新字段，对应 V3–V9 全部变更），再导入 `database/init-data.sql`，确认 23 张表与测试数据无报错导入；若针对旧库升级，则按 `database/migration/README.md` 顺序执行 `V3` → `V9` 后再导入 `init-data.sql`。
3. 使用默认 `dev` profile 启动 `elderly-care-server`（连接真实 MySQL 8）。
4. 分别在 `admin-web` (`http://localhost:5173`) 使用 `admin / Yilin@2026`、`staff01 / Yilin@2026` 登录，验证业务运营看板、老人档案与家属审核、需求辅助评估、服务与排班、订单审核/推荐派单、应急处置、操作日志查询、CSV 导出与顶栏站内通知抽屉；使用 `elder01` 验证管理端拦截跳转。
5. 在 `mobile-web` (`http://localhost:5174`) 分别验证三类角色分流：使用 `elder01` / `family01` 验证大字版切换、预约下单、家属绑定、紧急求助上报与签到凭证照片查看；使用 `staff01` / `worker01` / `worker02` 验证进入 `/staff/tasks`、接单/拍照定位签到/完工提交与越权访问 `/home` 重定向；使用 `admin` 验证移动端拦截提示“请使用管理后台”。

### 1.4 并发一致性测试
- **测试目的**：验证同一服务人员同一排班时段在高并发派单竞争下的容量一致性，确保在多事务同时抢占单容量排班时不会发生“超卖”（`booked_orders > max_orders`）或同一班次被多笔订单重复占用的数据异常。
- **测试类与隔离方式**：[ConcurrencyDispatchIntegrationTest.java](file:///d:/project/graduate/backend/elderly-care-server/src/test/java/com/yilin/elderlycare/ConcurrencyDispatchIntegrationTest.java)（`@SpringBootTest` + `@AutoConfigureMockMvc`，直连真实 MySQL 8）。为模拟真实并发事务竞争，测试类与方法**不标注 `@Transactional`**，而是在 `finally` 中通过 `JdbcTemplate` 按外键依赖逆序手动清理创建的 `order_dispatch`、`service_order`、`staff_schedule`、`staff_skill_rel`、`service_staff` 及测试期 `sys_operation_log` 记录，恢复 `init-data.sql` 基线。
- **并发场景设计**：
  1. 前置准备：通过业务 API 在社区 1 新增 1 名服务人员并关联 `SKILL_ESCORT` 技能，创建 1 条 `max_orders = 1` 的排班记录；批量创建 10 笔同社区、同服务项目、同时段订单并审核通过至 `PENDING_DISPATCH`。
  2. 并发规模：使用 `ExecutorService`（10 个固定工作线程）配合双 `CountDownLatch`（全员就位后同时放行），向同一 `(staffId, scheduleId)` 并发发起 10 次 `POST /api/v1/orders/{orderId}/dispatch` 请求，每线程独立收集 `MvcResult`。
- **严格断言口径**：
  1. HTTP 响应分布：恰好 `1` 个请求返回 HTTP `200`（`code = 200`，`dispatchStatus = PENDING_ACCEPT`），其余 `9` 个请求均返回 HTTP `409`（`code = 409`，`message` 包含 `"已满"` 或 `"冲突"`）。
  2. 排班容量落库：`staff_schedule.booked_orders == 1`、`max_orders == 1`、`schedule_status == 'FULL'`。
  3. 派单与订单状态：`order_dispatch` 中该排班对应的 `PENDING_ACCEPT` 记录恰好 `1` 条；10 笔测试订单中恰好 `1` 笔进入 `DISPATCHED`、其余 `9` 笔保持 `PENDING_DISPATCH`。
- **机制结论与实测结果（条件原子更新 + 乐观锁版本号）**：`DispatchService.dispatchOrder` 通过 `StaffScheduleMapper.incrementBookedOrdersAtomically` 执行带容量前置条件的单条原子 `UPDATE`（`WHERE id = #{scheduleId} AND deleted = 0 AND schedule_status = 'AVAILABLE' AND booked_orders < max_orders`，并在 `SET` 子句中按 MySQL 从左到右求值顺序先判定 `FULL` 状态再递增 `booked_orders` 与 `version` 乐观锁版本号）。依托 InnoDB 行级排他锁与条件更新语义，仅首个提交事务影响行数为 `1` 并完成占单，其余 9 个并发事务影响行数为 `0` 并立即抛出 `409 CONFLICT`（`"该班次已满，请重选"`），从数据库事务层彻底阻断排班超卖风险。
- **实测执行记录**：`ConcurrencyDispatchIntegrationTest` 在单测运行与全量 `mvn test` 集成测试中均**一次通过（`1/1` 通过，`0` 失败）**——实测仅 `thread [7]`（`orderId=69`）返回 HTTP `200`（`"派单成功"`，`dispatchStatus = PENDING_ACCEPT`），其余 `9` 个线程（`[0..6, 8..9]`）均返回 HTTP `409`（`"该班次已满，请重选"`）；直接查库确认 `booked_orders = 1`、`max_orders = 1`、`schedule_status = 'FULL'`、`order_dispatch` 仅 `1` 条 `PENDING_ACCEPT` 记录、测试订单 `DISPATCHED = 1` 且 `PENDING_DISPATCH = 9`，实现零超卖，且 `finally` 逆序清理已完整恢复 `init-data.sql` 数据基线。

### 1.5 服务人员移动端契约与越权测试
- **测试目的**：验证第三端（服务人员移动端）复用的订单查询与派单响应接口在服务端严格执行本人归属隔离与角色权限校验，防止仅靠前端筛选造成同社区/跨社区订单泄露或越权接单。
- **测试类与隔离方式**：[StaffMobileIntegrationTest.java](file:///d:/project/graduate/backend/elderly-care-server/src/test/java/com/yilin/elderlycare/StaffMobileIntegrationTest.java)（`@SpringBootTest` + `@AutoConfigureMockMvc` + `@Transactional` 直连真实 MySQL 8，事务自动回滚）。
- **核心验证场景与实测结果（`3/3` 通过）**：
  1. **本人有效派单过滤（`assignedToMe=true`）**：事务内为 `staff01` 绑定临时服务人员档案并构造 1 条 `PENDING_ACCEPT` 订单与 1 条 `REJECTED` 历史拒单；断言 `GET /api/v1/orders?assignedToMe=true` 仅返回派给 `staff01` 的有效订单，不包含历史拒单与同社区 `worker02` 的订单；同步验证 `worker01` 仅看到自己的 `ORD202612070001` 与 `ORD202612080001`。
  2. **跨社区与跨人员越权接单拦截**：跨社区账号 `staff02` 及同社区非本人服务人员 `worker02` 调用 `POST /api/v1/orders/{id}/dispatch/accept` 均返回 HTTP `403`，且数据库中订单状态维持 `DISPATCHED` 未被篡改。
  3. **非执行角色拦截与未绑定 `STAFF` 空集兜底**：`elder01` 调用 `accept` 返回 HTTP `403`；未绑定 `service_staff` 档案的 `staff02` 查询 `assignedToMe=true` 返回 HTTP `200` 且 `total == 0`、`records` 为空。
  4. **移动端浏览器四角色端到端补充验证**：通过 Playwright 真实浏览器验证 `admin` 登录拦截提示“请使用管理后台”、`staff01` 登录进 `/staff/tasks` 且 `localStorage` 不存角色、越权访问 `/home`/`/booking` 重定向回 `/staff/tasks`、`worker01` 详情页 `tel:` 拨号与执行时间线、以及 `elder01` 保留原 4 项底部导航且无法进入 `/staff/**`（16/16 项断言全通过）。

### 1.6 文件上传安全与签到凭证测试
- **测试目的**：验证服务签到凭证照片上传的双白名单校验、文件大小上限、路径穿越防护、上传者归属持久化（`sys_file_upload`）、鉴权下载权限边界以及签到接口必填凭证与经纬度范围约束。
- **测试类与隔离方式**：[FileUploadSecurityTest.java](file:///d:/project/graduate/backend/elderly-care-server/src/test/java/com/yilin/elderlycare/FileUploadSecurityTest.java)（`@SpringBootTest` + `@AutoConfigureMockMvc` + `@Transactional`，并在 `@AfterEach` 中自动清理测试落盘文件）。
- **安全与权限矩阵实测结果（`2/2` 综合用例通过，完整覆盖全部 10 项断言）**：
  1. **真实图片上传与持久化归属**：上传真 `.jpg` 图片返回 HTTP `200` 与 32 位不可枚举 UUID `fileKey`；查库确认 `sys_file_upload` 已落库 `uploader_user_id` 与相对路径（不含绝对路径与 `..`），未绑定订单前上传者本人访问 `200`、非上传者 `elder02` 访问 `403`。
  2. **恶意/非法文件拦截**：伪造 `.txt` 改名 `.jpg` → `400`；上传含脚本 `.svg` → `400`；上传超 5MB 文件 → `400`（`MaxUploadSizeExceededException` 与业务大小上限双兜底）。
  3. **路径穿越防护**：客户端文件名传入 `../../evil.jpg` 时完全忽略原文件名，服务端按 UUID 生成文件名并断言规范路径严格位于 `uploadDir` 目录之内。
  4. **签到凭证与经纬度校验**：`POST /api/v1/orders/{id}/execution/check-in` 缺失 `checkInPhotoKey` → `400`（`"请上传签到照片"`）；经度 `200.123` 越界 → `400`；传入合法 `checkInPhotoKey` 与经纬度后签到成功，落库 `check_in_photo_url`/`check_in_lng`/`check_in_lat` 并同步回填 `sys_file_upload.biz_id = orderId`。
  5. **鉴权读取权限隔离**：未登录访问 `/api/v1/files/{key}` → `401`；非所属老人 `elder02` 与跨社区 `staff02` 访问 → `403`；订单所属 `elder01`、绑定家属 `family01`、本社区 `staff01` 均返回 `200` 与真实 `image/jpeg` 字节流。
  6. **真实浏览器拍照签到闭环**：Playwright 实测验证损坏 PNG 被后端 `ImageIO` 拦截，真实 PNG 上传后解锁签到按钮，完成后在详情页 `<van-image>` 通过 Bearer Blob 成功渲染图片（`naturalWidth = 1584`）。

### 1.7 订单超时自动处理定时任务幂等测试
- **测试目的**：验证基于 Spring 原生 `@Scheduled` 实现的 3 项定时扫描任务（审核超时提醒、派单超时回退、过期排班关闭）的业务状态流转正确性、重跑幂等性及并发保护，确保不依赖 `Thread.sleep` 且自动回滚不污染种子数据。
- **测试类与隔离方式**：[ScheduledTaskIntegrationTest.java](file:///d:/project/graduate/backend/elderly-care-server/src/test/java/com/yilin/elderlycare/ScheduledTaskIntegrationTest.java)（`@SpringBootTest` + `@Transactional`，直接调用 `OrderTimeoutScheduledTask` 的 `public` 业务扫描方法）。
- **三项扫描实测结果（`3/3` 通过）**：
  1. **审核超时提醒（`reviewTimeoutScan()`）**：在社区 2 构造 `create_time = now - 25h` 的 `PENDING_REVIEW` 订单；首次调用后社区 2 在用 `STAFF`（`staff02`）收到恰好 `1` 条标题为 `"预约待审核超时提醒"` 的 `ORDER` 通知，且订单状态保持 `PENDING_REVIEW` 未被自动驳回；二次调用后通知数仍为 `1`（同单同日幂等）。
  2. **派单超时回退与防误回退（`dispatchTimeoutScan()`）**：
     - 构造 `dispatched_at = now - 3h` 的 `PENDING_ACCEPT` 派单（关联 `booked_orders=1, schedule_status=FULL` 排班与 `DISPATCHED` 订单）→ 首次扫描后断言派单变为 `REASSIGNED`（`reject_reason = "派单超时未响应"`）、排班释放为 `booked_orders = 0` 且 `AVAILABLE`、订单回退为 `PENDING_DISPATCH`；二次调用返回 `0` 且状态无变化（条件更新幂等）。
     - 同步构造已接单（`ACCEPTED`）订单上的超时残留派单 → 断言扫描跳过且订单维持 `ACCEPTED`，绝不强行回退。
  3. **过期空闲排班关闭（`expiredScheduleCloseScan()`）**：构造 5 天前 `AVAILABLE` 且 `booked_orders = 0` 与 `booked_orders = 1` 的两条历史排班；调用后仅无占单排班置为 `OFF`，已占单排班维持 `AVAILABLE`。

---

## 2. 算法对比实验

### 2.1 实验设计说明
- **实验类**：[DispatchAlgorithmComparisonTest.java](file:///d:/project/graduate/backend/elderly-care-server/src/test/java/com/yilin/elderlycare/algorithm/DispatchAlgorithmComparisonTest.java)（纯内存仿真，固定随机种子 `20261208`，加 `@Disabled` 与常规构建隔离）。
- **仿真规模与口径**：3 个社区、每社区 12 名服务人员（共 36 人，评分区间 `[3.50, 5.00]`）、6 类服务技能（复用 [AnalyticsMetricsConstants.java](file:///d:/project/graduate/backend/elderly-care-server/src/main/java/com/yilin/elderlycare/common/constant/AnalyticsMetricsConstants.java) 分类定义，单项技能覆盖率 60%）、7 天 × 每日 3 班次 × `max_orders = 2`（共 1512 个班次槽位）、1000 笔随机订单；5 种策略在完全相同的订单集与零占用排班初始状态上独立回放。
- **原始结果文件**：[dispatch-comparison.csv](file:///d:/project/graduate/docs/data/dispatch-comparison.csv)（已验证两次独立运行输出 SHA-256 完全一致）。

### 2.2 五策略 × 六指标对比结果

| 策略代码 | 策略说明 | `skillMatchRate` | `avgRating` | `loadStdDev` | `unassignedRate` | `avgIdleUtilization` | `sameCommunityRate` |
|---|---|---|---|---|---|---|---|
| `A_RANDOM` | 随机分配（有空档即随机选） | `0.6270` | `4.1378` | `3.8014` | `0.0000` | `0.6614` | `0.3250` |
| `B_RATING_FIRST` | 评分优先（有空档按 `avg_rating` 降序） | `0.6400` | `4.3809` | `17.7061` | `0.0000` | `0.6614` | `0.3610` |
| `C_IDLE_FIRST` | 空闲优先（有空档按当日单量升序） | `0.6260` | `4.1535` | `1.3563` | `0.0000` | `0.6614` | `0.3410` |
| `D_CURRENT_IMPL` | 现网实现（技能+同社区+排班硬过滤，按现网公式排序） | `1.0000` | `4.1855` | `2.9328` | `0.0030` | `0.6594` | `1.0000` |
| `E_ABLATION_SOFT_COMM` | 消融版（仅技能+排班硬过滤，同社区改为 +20 软加分） | `1.0000` | `4.1866` | `3.0922` | `0.0000` | `0.6614` | `0.9980` |

对照基线策略可见：
- **A / B / C 三类无约束贪心基线**虽然在总排班充裕时实现了 `0.0000` 的未派单率，但技能匹配率仅维持在 `0.6260`–`0.6400`（约 36%–37.4% 订单错配不具备资质人员），同社区率仅 `0.3250`–`0.3610`；其中 `B_RATING_FIRST` 的人员累计单量标准差高达 `17.7061`，出现明显“高分人员过载、低分人员闲置”马太效应，而 `C_IDLE_FIRST` 虽将 `loadStdDev` 压低至 `1.3563`，仍无法保障专业技能合规。
- **D（现网实现）**同时保障了 `1.0000` 的技能匹配率与 `1.0000` 的同社区就近服务率，且将负荷标准差稳定控制在 `2.9328`（显著低于 `B_RATING_FIRST` 的 `17.7061` 和 `A_RANDOM` 的 `3.8014`），代价是在局部社区特定技能时段满载时出现 `0.0030`（3/1000）的无人可派率。

### 2.3 D（现网实现）与 E（消融版）差异分析
将“同社区”由硬过滤改为 `+20` 分软加分（`D → E`）后，实测指标发生如下变化：
1. **候选池扩容与兜底效果**：单次派单平均候选人数由 `D` 的 `6.42` 人扩大到 `E` 的 `19.11` 人；当本社区具备特定技能的排班名额耗尽时，`E` 允许跨社区人员补位，使 `unassignedRate` 从 `0.0030` 降至 `0.0000`（差值 `-0.0030`），整体排班利用率 `avgIdleUtilization` 从 `0.6594` 提升至 `0.6614`。
2. **跨社区代价与响应风险**：由于本社区人员天然享有 `+20` 软加分，绝大多数订单仍优先落在本社区，但 `sameCommunityRate` 由 `1.0000` 下降至 `0.9980`（差值 `-0.0020`），且 `loadStdDev` 从 `2.9328` 略升至 `3.0922`。在真实社区居家养老场景下，跨社区派单意味着上门通勤时间拉长、服务准点率与应急协同成本上升，因此现网保留“同社区硬过滤”（`D`）更贴合社区养老网格化服务边界，并将极端缺员场景交由人工跨区调配或改期处理。

### 2.3.1 极端缺员场景对照
在常规 `60%` 技能覆盖率场景下，每社区特定技能平均有 `7.2` 人覆盖，候选池相对充裕（`D` 的 `unassignedRate` 仅为 `0.0030`），因此“同社区硬约束”尚未形成明显瓶颈。为验证在人员与技能极度稀缺场景下消融策略的真实表现，保持固定随机种子 `20261208` 与其余全部参数不变，将单项技能覆盖概率从 `60%`（`SKILL_COVERAGE_PROB = 0.60`）下调至 `30%`（`SKILL_COVERAGE_SCARCE = 0.30`）重跑五策略仿真，结果输出至 [dispatch-comparison-scarce.csv](file:///d:/project/graduate/docs/data/dispatch-comparison-scarce.csv)（两次独立运行输出 SHA-256 完全一致，且原 60% 基线文件保持字节级不变）。

| 技能覆盖场景 | 策略代码 | `skillMatchRate` | `avgRating` | `loadStdDev` | `unassignedRate` | `avgIdleUtilization` | `sameCommunityRate` | 平均候选人数 |
|---|---|---:|---:|---:|---:|---:|---:|---:|
| `60%` 常规覆盖 | `D_CURRENT_IMPL` | `1.0000` | `4.1855` | `2.9328` | `0.0030` | `0.6594` | `1.0000` | `6.42` |
| `60%` 常规覆盖 | `E_ABLATION_SOFT_COMM` | `1.0000` | `4.1866` | `3.0922` | `0.0000` | `0.6614` | `0.9980` | `19.11` |
| `30%` 极端缺员 | `D_CURRENT_IMPL` | `1.0000` | `4.2066` | `12.1613` | `0.0950` | `0.5985` | `1.0000` | `3.09` |
| `30%` 极端缺员 | `E_ABLATION_SOFT_COMM` | `1.0000` | `4.1939` | `12.3029` | `0.0110` | `0.6541` | `0.9029` | `8.31` |

基于上述真实仿真数据可得以下结论：
1. **极端缺员下现网硬约束瓶颈显现**：当技能覆盖率降至 `30%` 时，虽然无约束基线 `A/B/C` 仍维持 `0.0000` 未派单率，但其技能匹配率跌至 `0.2770`–`0.3110`（约七成订单错配无资质人员）；严格遵守技能与同社区双硬过滤的 `D_CURRENT_IMPL` 平均候选人数从 `6.42` 人腰斩至 `3.09` 人，`unassignedRate` 从 `0.0030` 急剧攀升至 **`0.0950`**（即 `9.50%`、共 `95/1000` 笔订单在本社区无人可派），`avgIdleUtilization` 同步滑落至 `0.5985`。同时，由于稀缺技能集中在少数人员身上，`D` 与 `E` 的人员负荷标准差 `loadStdDev` 均上升至 `12.1613` 与 `12.3029`。
2. **跨社区软加分在缺员场景具有实质兜底价值**：消融版 `E_ABLATION_SOFT_COMM` 将单次平均候选池从 `3.09` 人扩充至 `8.31` 人，使 `unassignedRate` 从 `0.0950` 显著下降至 **`0.0110`**（差值 `-0.0840`，相对降幅 `88.42%`，成功兜底挽回 `84` 笔稀缺订单），整体排班利用率回升至 `0.6541`。
3. **兜底收益与跨区代价权衡**：上述兜底效果以 `sameCommunityRate` 从 `1.0000` 降至 **`0.9029`**（差值 `-0.0971`，约 `9.71%` 的已派单订单需跨社区调度）为代价。综上，**跨社区补位在缺员场景下具有实质兜底价值，现网同社区硬约束的代价是 `9.50%` 的极端缺员订单需人工跨区调配或改期**；在工程演进上，日常运力充足时维持现网硬过滤可保障网格化服务准点率，而在节假日或局部缺员高峰期可由调度员手动开启跨区兜底或切换为“本社区优先、缺员时降级跨区”的两级回退策略。

### 2.4 区分度分析结论（论文“算法设计”章定性依据）
1. **85% 常数分值事实**：在现网实现（`D_CURRENT_IMPL`）中，技能匹配（`40` 分）、同社区（`20` 分）与排班空闲（`25` 分）均为前置硬过滤准入条件，所有进入打分排序阶段的候选人必同时满足这三项，因此三项合计 **`85.00` 分对所有候选人完全相等**——固定常数分占理论满分 `100` 分的 **`85.00%`**（占本实验实测中选均分 `98.15` 分的 **`86.60%`**）。
2. **有效动态区分空间**：实际参与候选人优劣排序的动态分值仅来自服务质量（`10` 分制）与当日负荷均衡（`5 / 3 / 1` 档），**有效动态区间满分为 `15.00` 分**。本实验中，`D` 策略在候选人 $\ge 2$ 人的场景下，单次派单候选池最高分与最低分极差均值仅为 **`1.86` 分**（而消融版 `E` 因纳入跨社区 `0/+20` 分差，候选分极差均值升至 `22.22` 分）。
3. **模型准确表述**：综合上述实验证据，现网推荐派单算法在学术与工程表述上应严谨定性为**“约束筛选 + 排序”两阶段模型**（第一阶段以技能合规、社区网格、时段可用为硬约束筛选出可行候选集；第二阶段在可行域内依据历史服务评分与当日负荷均衡度进行排序），而**不应将其笼统表述为“五维均衡加权 100 分制”**。

---

## 3. 性能基线

### 3.1 测试环境与约束说明
- **压测工具**：[ApiBenchmark.java](file:///d:/project/graduate/backend/elderly-care-server/src/test/java/com/yilin/elderlycare/benchmark/ApiBenchmark.java)（基于 JDK 17 内置 `java.net.http.HttpClient` + `CompletableFuture` 实现，标注 `@Disabled` 与常规 `mvn test` 隔离）。
- **测试机器配置**：
  - **CPU**：`13th Gen Intel(R) Core(TM) i7-13700H`（14 核 / 20 线程）
  - **内存**：`15.8 GB`
  - **JDK 版本**：`OpenJDK 17.0.21.1`
  - **数据库**：`MySQL 8.0.40`（**与后端同机部署**于 `127.0.0.1:3306`）
  - **连接池与运行配置**：沿用默认 `dev` profile 与 HikariCP 默认 `maximum-pool-size = 15`（未做任何调大或代码改动），基于 `init-data.sql` 数据基线；压测前使用 `admin` 登录获取 JWT Token 并在读接口中全程复用。
- **原始结果文件**：[api-benchmark.csv](file:///d:/project/graduate/docs/data/api-benchmark.csv)。

### 3.2 关键接口并发压测实测数据

| 目标接口 | 并发线程数 | 总请求数 | 成功数 | 错误数 | 错误率 | P50 (ms) | P95 (ms) | P99 (ms) | 吞吐量 (req/s) | 错误类型 |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---|
| `GET /api/v1/orders` | 50 | 2000 | 2000 | 0 | `0.00%` | `413.80` | `547.09` | `661.54` | `117.28` | `NONE` |
| `GET /api/v1/orders` | 100 | 2000 | 2000 | 0 | `0.00%` | `802.40` | `885.59` | `908.37` | `123.59` | `NONE` |
| `GET /api/v1/orders` | 200 | 2000 | 2000 | 0 | `0.00%` | `1593.69` | `1675.07` | `1765.22` | `124.50` | `NONE` |
| `GET /api/v1/orders/{id}/recommend-staff` | 50 | 2000 | 2000 | 0 | `0.00%` | `443.23` | `498.46` | `566.47` | `111.36` | `NONE` |
| `GET /api/v1/orders/{id}/recommend-staff` | 100 | 2000 | 2000 | 0 | `0.00%` | `877.16` | `949.64` | `982.22` | `113.29` | `NONE` |
| `GET /api/v1/orders/{id}/recommend-staff` | 200 | 2000 | 2000 | 0 | `0.00%` | `1735.73` | `1807.30` | `1852.25` | `114.70` | `NONE` |
| `POST /api/v1/auth/login` | 50 | 500 | 500 | 0 | `0.00%` | `377.74` | `435.94` | `491.78` | `128.66` | `NONE` |
| `POST /api/v1/auth/login` | 100 | 500 | 500 | 0 | `0.00%` | `721.52` | `869.99` | `964.07` | `130.98` | `NONE` |
| `POST /api/v1/auth/login` | 200 | 500 | 500 | 0 | `0.00%` | `1375.44` | `1470.49` | `1578.62` | `137.00` | `NONE` |

### 3.3 性能特征与瓶颈分析
1. **稳定性表现**：3 个接口 × 3 个并发档位合计 `13,500` 次真实请求全部成功，错误率均为 `0.00%`（无超 1% 异常档位，未发生超时、连接拒绝或 HTTP 500）。
2. **连接池饱和与利特尔法则验证**：在保持 HikariCP `maximum-pool-size = 15` 且 `dev` 环境开启 MyBatis `StdOutImpl` SQL 输出的条件下，系统吞吐量在 50 并发时即进入平台期（`111–137 req/s`）；并发量从 `50 → 100 → 200` 翻倍递增时，P50 响应时间呈接近线性翻倍（如 `GET /api/v1/orders` 为 `413.80ms → 802.40ms → 1593.69ms`，`recommend-staff` 为 `443.23ms → 877.16ms → 1735.73ms`），符合排队论中的利特尔法则。
3. **接口差异与后续优化方向**：在默认 `dev` 开启 `StdOutImpl` 条件下，`recommend-staff` 因需分步查询订单、服务项目、同社区人员、技能关联及排班表，多次触发同步控制台 SQL 输出，吞吐略低于分页查询（`114.70 req/s` vs `124.50 req/s`）；`POST /api/v1/auth/login` 吞吐为 `137.00 req/s`。为验证 `StdOutImpl` 控制台日志是否为默认基线下的首要瓶颈，下文补充了关闭 `StdOutImpl` 的单一变量对照实验。

### 3.4 对照实验：关闭 `StdOutImpl` 性能对比（单一变量控制）
- **控制变量方法**：**不修改任何 `application*.yml` 或业务代码**，保持同机部署、同 `init-data.sql` 数据基线、同 HikariCP `maximum-pool-size = 15`、同并发档位与请求次数，仅通过启动命令行参数覆盖单一变量：`--mybatis-plus.configuration.log-impl=org.apache.ibatis.logging.nologging.NoLoggingImpl`（经服务端日志核验，压测期间 MyBatis SQL 控制台输出为 `0` 行）。
- **原始结果文件**：对照组原始数据保存于 [api-benchmark-nolog.csv](file:///d:/project/graduate/docs/data/api-benchmark-nolog.csv)，与基线组 [api-benchmark.csv](file:///d:/project/graduate/docs/data/api-benchmark.csv) 保持列结构一致。

| 目标接口 | 并发 | 基线 P50 (ms) | 对照 P50 (ms) | P50 降幅 | 对照 P95 (ms) | 对照 P99 (ms) | 基线吞吐 (req/s) | 对照吞吐 (req/s) | 吞吐倍率 | 错误率 |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| `GET /api/v1/orders` | 50 | `413.80` | `37.24` | `-91.0%` | `115.61` | `171.28` | `117.28` | `1086.49` | `9.26×` | `0.00%` |
| `GET /api/v1/orders` | 100 | `802.40` | `53.23` | `-93.4%` | `118.85` | `223.96` | `123.59` | `1440.20` | `11.65×` | `0.00%` |
| `GET /api/v1/orders` | 200 | `1593.69` | `66.14` | `-95.8%` | `230.95` | `379.43` | `124.50` | `1846.62` | `14.83×` | `0.00%` |
| `GET /api/v1/orders/{id}/recommend-staff` | 50 | `443.23` | `26.20` | `-94.1%` | `71.59` | `127.91` | `111.36` | `1574.69` | `14.14×` | `0.00%` |
| `GET /api/v1/orders/{id}/recommend-staff` | 100 | `877.16` | `23.71` | `-97.3%` | `125.66` | `234.16` | `113.29` | `2294.81` | `20.26×` | `0.00%` |
| `GET /api/v1/orders/{id}/recommend-staff` | 200 | `1735.73` | `40.05` | `-97.7%` | `93.97` | `175.38` | `114.70` | `3812.79` | `33.24×` | `0.00%` |
| `POST /api/v1/auth/login` | 50 | `377.74` | `165.07` | `-56.3%` | `414.92` | `482.82` | `128.66` | `255.17` | `1.98×` | `0.00%` |
| `POST /api/v1/auth/login` | 100 | `721.52` | `210.44` | `-70.8%` | `575.09` | `786.87` | `130.98` | `279.97` | `2.14×` | `0.00%` |
| `POST /api/v1/auth/login` | 200 | `1375.44` | `391.62` | `-71.5%` | `994.55` | `1088.62` | `137.00` | `279.10` | `2.04×` | `0.00%` |

**对照实验结论**：
1. **证实开发态 SQL 控制台同步锁是默认基线首要瓶颈**：`StdOutImpl` 底层依赖 `PrintStream.println` 的 `synchronized` 全局锁；关闭后，两类读接口的 P50 延迟下降 **`91.0%–97.7%`**，吞吐量提升 **`9.26×–33.24×`**，且 `13,500` 次请求错误率保持 **`0.00%`**。
2. **多表推荐查询反超分页查询的根因**：开启 `StdOutImpl` 时，`recommend-staff` 因单请求执行多条 SQL 放大了控制台锁竞争，吞吐低于 `orders`；关闭后消除该串行瓶颈，而 `recommend-staff` 仅返回少量候选人，省去了 `orders` 分页的 `COUNT(*)` 统计与较大列表序列化开销，因此 200 并发吞吐达到 **`3812.79 req/s`**（高于分页查询的 `1846.62 req/s`）。
3. **剩余真实硬件瓶颈分化清晰**：登录接口关闭 SQL 日志后，吞吐在 `100` 并发即稳定在 **`279–280 req/s`** 平台期（`200` 并发未再增长且 P50 由 `210.44ms` 线性升至 `391.62ms`），证实其真实瓶颈已切换为 **BCrypt 密码哈希的 CPU 计算上限**；这也说明生产环境只需确保禁用 `StdOutImpl`（默认 `prod` 应采用 `NoLoggingImpl` 或异步 SLF4J），即可在保持 HikariCP `15` 连接的前提下轻松支撑千级 QPS 的社区养老业务读请求。

### 3.5 测试覆盖率（JaCoCo 全量统计）

- **采集口径与工具配置**：在 `backend/elderly-care-server/pom.xml` 中配置 `jacoco-maven-plugin` `0.8.12`（绑定 `prepare-agent` 与 `test` 阶段的 `report` 目标），**未设置任何 `<excludes>` 包排除规则**，对全部生产代码执行完最新全量 `mvn test`（`21` 个集成测试类、`64` 条活跃用例全部通过、`1` 条 `@Disabled` 跳过，Surefire `Tests run: 65`）后，直接读取 `backend/elderly-care-server/target/site/jacoco/jacoco.csv` 与 `index.html` 统计结果。
- **统计边界说明**：JaCoCo 共分析 `67` 个含可执行字节码的类（`module.*.dto` / `module.*.entity` / `common.entity.BaseEntity` 中的纯数据类因 Lombok `1.18.34` 为合成方法自动生成 `@lombok.Generated` 注解而被 JaCoCo `0.8.12` 原生过滤，无手写方法时不产生统计行；`module.*.mapper` 全部为继承 MyBatis-Plus `BaseMapper<T>` 且以 `@Select`/`@Update` 注解声明 SQL 的接口，无字节码指令实体，故不计入类/行分母）。

#### 1. 总体覆盖率指标（全量 67 个类）

| 指标维度 | 已覆盖数 | 总数 | 未覆盖数 | 精确覆盖率 |
| --- | ---: | ---: | ---: | ---: |
| **行覆盖率（Line）** | `3,088` | `3,742` | `654` | **`82.52%`** |
| **分支覆盖率（Branch）** | `1,034` | `1,791` | `757` | **`57.73%`** |
| **指令覆盖率（Instruction）** | `14,348` | `17,678` | `3,330` | **`81.16%`** |

> 注：`jacoco/index.html` 页面默认按整数向下取整显示总体指令覆盖率 `81%`、分支覆盖率 `57%`；上表精确百分比由 `jacoco.csv` 原始字段按 `COVERED / (COVERED + MISSED)` 计算得出。任务 22 阶段（18 测试类 / 62 类）基线行覆盖率为 `83.06%`，引入文件上传安全模块与定时任务后全量 67 类行覆盖率稳定维持在 `82.52%`。

#### 2. 按包分组覆盖率统计（完整对账至全量总计）

| 包分组 | 涵盖子包说明 | 分析类数 | 已覆盖行 / 总行 | 行覆盖率 | 已覆盖分支 / 总分支 | 分支覆盖率 |
| --- | --- | ---: | --- | ---: | --- | ---: |
| **`controller`** | `module.*.controller`（8 个业务模块、19 个控制器） | `19` | `165 / 175` | **`94.29%`** | `13 / 16` | `81.25%` |
| **`service`** | `module.*.service`（含 `FileStorageService`、`EvaluationResult` 等） | `24` | `2,518 / 3,101` | **`81.20%`** | `953 / 1,676` | `56.86%` |
| **`task`** | `module.order.task`（`OrderTimeoutScheduledTask`） | `1` | `80 / 98` | **`81.63%`** | `17 / 22` | `77.27%` |
| **`mapper`** | `module.*.mapper`（MyBatis-Plus 纯接口） | `0` | `0 / 0` | `N/A（无字节码方法）` | `0 / 0` | `N/A` |
| **`common`** | `common.{api, aspect, constant, exception, util}` | `9` | `157 / 184` | **`85.33%`** | `24 / 37` | `64.86%` |
| **`security`** | `com.yilin.elderlycare.security`（JWT 与鉴权过滤链） | `7` | `108 / 122` | `88.52%` | `26 / 38` | `68.42%` |
| **`config`** | `com.yilin.elderlycare.config`（Security/MP/CORS/OpenAPI/Scheduling） | `6` | `59 / 59` | `100.00%` | `1 / 2` | `50.00%` |
| **启动类** | `com.yilin.elderlycare.ElderlyCareApplication` | `1` | `1 / 3` | `33.33%` | `0 / 0` | `N/A` |
| **合计** | 全部 `67` 个被分析类（100% 对账） | **`67`** | **`3,088 / 3,742`** | **`82.52%`** | **`1,034 / 1,791`** | **`57.73%`** |

#### 3. 行覆盖率最低的 5 个类及客观原因

| 排名 | 类全限定名 | 行覆盖率 | 已覆盖行 / 总行 | 未覆盖行 | 分支覆盖 | 事实原因分析 |
| ---: | --- | ---: | ---: | ---: | --- | --- |
| 1 | `com.yilin.elderlycare.security.RestAccessDeniedHandler` | **`0.00%`** | `0 / 5` | `5` | `0 / 0` | 用于 Spring Security 过滤器链层拦截 `AccessDeniedException`；集成测试中控制器 `@PreAuthorize` 抛出的鉴权异常均先被 `@RestControllerAdvice`（`GlobalExceptionHandler`）捕获并返回 403，未触发过滤链兜底处理器 |
| 2 | `com.yilin.elderlycare.common.api.PageResult` | **`0.00%`** | `0 / 1` | `1` | `0 / 0` | Lombok `@Data`/`@NoArgsConstructor`/`@AllArgsConstructor` 生成方法被 `@lombok.Generated` 过滤，类内唯一手写代码为 1 行静态工厂 `PageResult.of(IPage<T>)`，而现有业务 Service 均直接调用四参构造器 `new PageResult<>(...)`，该方法未被调用 |
| 3 | `com.yilin.elderlycare.ElderlyCareApplication` | **`33.33%`** | `1 / 3` | `2` | `0 / 0` | `@SpringBootTest` 直接引导 Spring 应用上下文，未通过 `main(String[] args)` 入口执行 `SpringApplication.run(...)`（仅默认构造器被执行） |
| 4 | `com.yilin.elderlycare.common.exception.BusinessException` | **`50.00%`** | `6 / 12` | `6` | `0 / 0` | 类内定义 4 个重载构造器，业务代码仅使用 `(ResultCode)` 与 `(ResultCode, String)` 两个重载，其余 `(String)` 与 `(int, String)` 两个通用重载构造器未被业务调用 |
| 5 | `com.yilin.elderlycare.module.staff.service.ServiceSkillService` | **`57.97%`** | `40 / 69` | `29` | `18 / 42` | 现有 `StaffIntegrationTest` 覆盖了技能列表、新增、引用删除保护与成功删除主路径，但未调用 `updateSkill`（`PUT /api/v1/staff/skills/{id}`），且 `listSkills` 关键字筛选、`DuplicateKeyException` 兜底与 `NOT_FOUND` 防御分支尚未触发 |
