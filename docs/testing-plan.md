# 颐邻云 —— 测试与验收方案

## 1. 自动化测试策略与全量集成测试覆盖

### 1.1 后端自动化集成测试（JUnit 5 + MockMvc 直连 MySQL 8）
所有业务集成测试均通过 `@SpringBootTest` + `@AutoConfigureMockMvc` **直连本地真实 MySQL 8（`elderly_care_db`）** 执行，使用 `@Transactional` 在每个测试用例结束后自动回滚，不使用 H2 内存库或对 Mapper 做 Mock 替身。

当前仓库共包含 **14 个集成测试类（45 条活跃用例，全部通过）** 与 **2 个 `@Disabled` 离线实验/压测类**：

| 序号 | 测试类 | 用例数 | 覆盖模块与核心验证点 |
| --- | --- | ---: | --- |
| 1 | `AuthAndRbacIntegrationTest` | 6 | 密码哈希、健康检查、JWT 登录/登出吊销、RBAC 鉴权、用户/角色/权限管理、审计日志 |
| 2 | `ElderProfileIntegrationTest` | 5 | 老人档案 CRUD、脱敏校验、四角色社区/本人/家属 Data Scope 隔离 |
| 3 | `FamilyBindIntegrationTest` | 3 | 家属绑定申请→审核通过→代约下单闭环、重复申请 409、驳回无备注 400、第一联系人切换与解绑 |
| 4 | `AssessmentIntegrationTest` | 3 | 需求辅助评估分级边界（`adl=39` / `100` / 综合分 45）、三种居住情况推荐服务差异、越界 400、非医学免责声明与跨社区 403 |
| 5 | `ServiceItemIntegrationTest` | 4 | 服务项目目录/分类/分页查询、新增/修改/上下架、技能列表与删除保护 |
| 6 | `StaffIntegrationTest` | 3 | 服务人员档案 CRUD、状态切换、技能字典 CRUD 与人员技能覆盖绑定 |
| 7 | `StaffScheduleIntegrationTest` | 3 | 排班查询、单条与批量排班生成、重复冲突 409 与已占单删除保护 |
| 8 | `OrderIntegrationTest` | 3 | 老人/家属服务预约下单、社区审核通过/驳回、待派单取消与非法状态流转 409 |
| 9 | `DispatchIntegrationTest` | 3 | 推荐候选人员打分排序、人工派单占排班（乐观锁）、服务人员接单/拒单释放名额与改派 |
| 10 | `ExecutionIntegrationTest` | 1 | 外勤上门签到（`ACCEPTED`→`IN_SERVICE`）、完工提交（→`PENDING_CONFIRM`）与执行记录查询 |
| 11 | `ServiceOrderFullLoopTest` | 2 | 预约→审核→派单→接单→签到→提交→用户确认→评价→重算服务人员 `avg_rating` 全闭环 |
| 12 | `DashboardBusinessIntegrationTest` | 4 | 业务运营看板 KPI、30 日趋势、服务分布、人员负荷、满意度分布与 ADMIN/STAFF 社区隔离 |
| 13 | `EmergencyIntegrationTest` | 3 | 紧急上报→批量写社区 STAFF 通知→高危优先排序→受理→结案/误报、未填结果 400、跨社区 403、无 DELETE 接口返回 405 |
| 14 | `NotificationIntegrationTest` | 2 | 站内通知未读计数、联动紧急上报未读递增、单条幂等已读、一键全部已读与越权 403 |
| — | `DispatchAlgorithmComparisonTest`（`@Disabled`） | 1（跳过） | 派单算法五策略 × 六指标离线仿真对照（不参与常规 `mvn test`） |
| — | `ApiBenchmark`（`@Disabled`） | 1（跳过） | 关键接口 50/100/200 并发压测工具（不参与常规 `mvn test`） |

### 1.2 前端工程验证
1. `frontend/admin-web` 与 `frontend/mobile-web` 分别执行 `npm run typecheck`（`vue-tsc --noEmit`）确保 TypeScript 类型零报错。
2. 分别执行 `npm run build` 验证 Vite 生产打包成功。

### 1.3 真实 MySQL 8 环境端到端联调验收清单
1. 启动 MySQL 8.0 服务并确认 `3306` 端口监听。
2. 执行 `database/schema.sql` 与 `database/init-data.sql`，确认 21 张表与测试数据无报错导入。
3. 使用默认 `dev` profile 启动 `elderly-care-server`（连接真实 MySQL 8）。
4. 分别在 `admin-web` (`http://localhost:5173`) 使用 `admin / Yilin@2026`、`staff01 / Yilin@2026` 登录，验证业务运营看板、老人档案与家属审核、需求辅助评估、服务与排班、订单审核/推荐派单、应急处置与顶栏站内通知抽屉；使用 `elder01` 验证管理端拦截跳转。
5. 在 `mobile-web` (`http://localhost:5174`) 使用 `elder01 / Yilin@2026`、`family01 / Yilin@2026` 登录，验证大字版切换、服务浏览与预约下单、家属绑定、一键紧急求助上报及消息通知页。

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
