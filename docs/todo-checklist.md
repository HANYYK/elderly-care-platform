# 安颐云 —— 统一待办清单

> 更新时间：2026-12-26
> [家庭协同照护六项开发任务](./care-v2.md) · [用户端与调度端修复任务](./user-bug-backlog.md)
> **优先级说明**：P0 = 不处理会在答辩现场被当场发现；P1 = 影响评分；P2 = 加分项，可不做
> **负责说明**：`AI` = 可发 Antigravity 执行；`人工` = 必须你本人完成，不能外包
> **勾选方式**：做完把 `[ ]` 改成 `[x]`

---

## 进度快照（2026-12-25）

| 已完成 | 说明 |
|---|---|
| A1 提交任务 27–29 | commit `b4579d4`，41 个文件 |
| A2 补 `.gitignore` | 已加 `output/`、`.workbuddy/`、`template.*`、`*.tmp`、`uploads/` |
| A4 打 tag | `stage1`、`stage3` 两个节点已标记 |
| A5 V2 迁移说明 | `database/migration/README.md` 已补充 V1–V4 版本台账并明确说明 V2 预留跳号原因 |
| A6 上传者绑定落库 | 新增 `V4__add_sys_file_upload_table.sql`（`sys_file_upload` 表），移除内存 `uploaderMap` 并通过 `FileUploadSecurityTest` 持久校验 |
| B1 README 数字重写 | 改为 8 包 / 19 Controller / 86 接口 / 21 测试类 / 65 用例，三端 |
| B2 `api-design.md` 补齐 | 新增 7 个接口，总数核对为 86；`/system/logs` 从"未实现"移入已实现 |
| B3 `architecture.md` 修正 | 7 包→8 包；拍照上传、审计日志页状态改为已实现 |
| B4 `testing-plan.md` 补齐 | 1.1 更新至 21 测试类 / 64 活跃用例（`Tests run: 65`），新增 1.5/1.6/1.7 三节并同步 67 类 JaCoCo 覆盖率（行 `82.52%`） |
| B5 `database-design.md` 补 V3/V4 | `(19) service_execution_record` 补充 V3 三字段，新增 `3.6` 记录 V4 `sys_file_upload` 表 |
| B6 `development-plan.md` 标状态 | 全面对齐第一至第五阶段已完成项，明确标注 Docker、CI、独立 `/analytics/**` 与实地 SUS 测试未实现 |
| 任务 30 权限收口 | 新增 `StaffIdentityGuard`（含 `app.security.segregate-worker-permissions` 回退开关），在订单审核、派单及老人建档/改档入口拦截上门服务人员账号；新增 `WorkerPermissionSegregationTest` |
| 任务 31 布局缺陷修复 | 修复 `MainLayout.vue` 整页横向滚动与侧栏跟随横移；18 个管理端页面在 1024px 与侧栏 64px 折叠下零溢出、零双滚动条、零浮层裁切 |
| 任务 32 视觉统一与看板升级 | 抽离 `PageContainer` / `FilterCard` / `DataTableCard`（共 205 行），`theme.css` 补充 14 个间距/字号/圆角刻度并替换 18 页硬编码，`DashboardView` 升级 KPI 层级、青绿图表配色与待办色标 |
| E5 截图更新 | 重跑 `capture.mjs` 产出 29/29 张新图，将发生变化的 20 张（管理端 01–18 + 移动端 19、25）替换入 `docs/screenshots/v1-20261209/` 并更新 `INDEX.md` |
| 任务 33 出发与到达留痕 | 新增 `V5__add_order_departure_columns.sql` 与 `POST /api/v1/orders/{id}/depart`（幂等 + 出发/到达通知），`OrderDetailVO` 动态计算 `travelMinutes`，三端展示改造并通过 `OrderDepartureIntegrationTest` |
| 任务 34–38 视觉规范、双视角导航与移动端重构 | `admin-web` 双视角主题/概览/状态点重构；`mobile-web` 适老化重构及服务分类导航对齐 |
| 任务 39 `AREA_ADMIN` 与多社区 Data Scope 收口 | 新增 `V8__area_admin_and_user_community.sql`、`sys_user_community` 与 `SecurityScopeUtils` 全链隔离，裁剪角色修改权限，`mvn test` + 双端构建通过 |
| 任务 40 区域管理员自助注册与分层建号链路 | 新增 `V9__dispatcher_user_manage_permissions.sql`、`/auth/captcha`、`/auth/register-area-admin`（限流）、上下级建号校验、注册页及用户管理页改造，新增 `RegisterAndHierarchyIntegrationTest` |
| 任务 41 区域管理员前端闭环与 v3 截图归档 | 新增 `POST /api/v1/system/communities`、`MyCommunitiesView.vue`、看板多社区选择器/汇总隐藏 Top5/零社区引导、区域概览、调度员/成员展示命名及 v3 截图归档 |
| 任务 42–50 玩家体验缺陷修复与全链路回归 | 老人/人员表单补齐账号关联与显式解绑、全链路站内通知补齐与防重、无排班跳排班预填自动回跳、出发-签到-时间线一致、调度端代取消与人工改派（原子防并发）、表单校验与空态收口、移动端登录帮助社区电话、文案与看板口径修正、种子数据动态日期与 favicon、清理 `/system/roles` 死路由，新增 3 个集成测试类（`Tests run: 106, Failures: 0`） |
| V10–V17 业务深化与运营治理 | 新增预约防呆与四类专项服务表单（V10–V11）、紧急求助幂等回查与超时升级（V12）、六因素推荐派单（V13）、低评分回访与 7 日资源缺口测算（V14）、敏感信息按需揭示与访问审计（V15）、社区更名与演示数据收口（V16–V17）；新增 `OperationsController`（全库达 **20 Controller / 99 接口 / 26 张表**）与加密备份恢复演练脚本 |
| 移动端跨系统 & iOS PWA 专项修复 | 重构入口页与三端移动端视口/安全区/点击热区，迁移至 `manifest.json` + 不透明 PNG 图标并配置 Nginx 正确 MIME 消除 iOS 26 PWA 越界工具栏，新增 Chromium + WebKit 双引擎 `mobile-navigation.mjs` 与 `mobile-compat.mjs` E2E 套件 |
| 2026-12-25 稳定性收口与 `stage4` 归档 | 修复 `StaffRecommendService` 空指针隐患、补齐 `FileController` 上传限流 Map 过期清理、统一 `worker.truse.cn` 入口至 `/staff/workbench` 并加全站 HTTPS 安全响应头、上线管理端全局 15 秒紧急求助实时提醒、补齐移动端 5 个高频页下拉刷新（保留 sticky 吸顶）、对齐 V17 文档口径，后端全量隔离测试 `115` 项通过 `114` 项（1 项离线仿真跳过、`0` 失败），按模块分批提交并打 `stage4` 标签 |

| 无需修改 / 已知范围限制 | 原因 |
|---|---|
| A3 测试环境关定时任务 | 已核实不会干扰：扫描条件为 `create_time < now-24h`，测试构造数据均为当前时间；且定时任务在独立事务中执行，读不到测试未提交的数据。强行加 `application.yml` 到 `test/resources` 会遮蔽主配置导致 `app.jwt.secret` 为空，风险大于收益 |
| 任务 30 未覆盖排班/服务项目/应急受理 | 本次仅在订单审核、派单、老人建档/改档三处接入 `StaffIdentityGuard`，未覆盖排班、服务项目、应急受理（及老人档案删除）的同类校验，属于已知范围限制 |

| 待做 | 负责 |
|---|---|
| C 组流程材料、D 组论文、E 组答辩 | 人工（C2 外文翻译优先级最高） |

---

## 一、仓库与代码（今天做完，半小时）

| 编号 | 事项 | 优先级 | 负责 | 依据 / 验收 |
|---|---|---|---|---|
| A1 | [x] 提交任务 27–29 全部代码 | **P0** | 人工 | 当前 **47 个文件未提交**，含 file 模块、3 个定时任务、3 个新测试类、V3 迁移脚本 |
| A2 | [x] `.gitignore` 补临时文件 | **P0** | 人工 | 追加 `output/`、`template.doc`、`template.txt`、`.workbuddy/`；注意 `*.docx` 会连任务书一起忽略，任务书要 `git add -f` |
| A3 | [x] 测试环境关闭定时任务（已核实无需修改） | P1 | 人工 | 新建 `src/test/resources/application.yml`，写 `app.schedule.enabled: false`。现在默认开启，测试期间每 10 分钟后台扫一次，是偶发失败的隐患 |
| A4 | [x] 打 tag `stage3` | P1 | 人工 | 现在只有 `stage1`（地基），业务完成节点无标记 |
| A5 | [x] 补 `migration/V2` 或说明跳号原因 | P2 | AI | 现有 V1、V3，缺 V2。可在 `migration/README.md` 注明"V2 预留给索引优化，未执行" |
| A6 | [x] 上传者绑定内存态的处理 | P2 | AI | `FileStorageService.uploaderMap` 是 `ConcurrentHashMap`，重启即丢。建议落一张 `sys_file_upload` 表，或在论文里如实说明"单机内存态，生产应持久化" |

---

## 二、文档与代码对齐（1 天，AI 可做）

> 这是当前**最大的 P0**：README 说 79 个接口、14 个测试类、45 用例、7 个模块包，实际是 86 / 21 / 65 / 8。答辩时老师翻文档对代码，必查这里。

| 编号 | 事项 | 优先级 | 负责 | 依据 |
|---|---|---|---|---|
| B1 | [x] README 数字重写 | **P0** | AI | 改为 86 个 REST 接口、21 个测试类、65 条用例、8 个业务模块包；删除"操作日志前端页尚未实现"（`OperationLogView.vue` 已存在） |
| B2 | [x] `api-design.md` 补齐接口 | **P0** | AI | 现 79 条，缺 file 模块 2 个 + 任务 17–29 新增的若干 |
| B3 | [x] `architecture.md` 包数修正 | **P0** | AI | 文中"共 7 个已实现包" → 8 个（加 `file`） |
| B4 | [x] `testing-plan.md` 补三节 | P1 | AI | 补「并发派单一致性」「文件上传安全」「定时任务幂等」三节，对应 3 个新测试类 |
| B5 | [x] `database-design.md` 补 V3 字段 | P1 | AI | `service_execution_record` 新增 `check_in_photo_url`、`check_in_lng`、`check_in_lat` |
| B6 | [x] `development-plan.md` 标状态 | P1 | AI | 四阶段改为已完成 / 未实现，明确 Docker、CI 未做 |

---

## 三、流程材料（按学校节点，别错过截止）

| 编号 | 事项 | 优先级 | 负责 | 依据 / 提醒 |
|---|---|---|---|---|
| C1 | [ ] 任务书定稿并提交 | **P0** | 人工 | 已有 3 份 docx 在填模板。提交前核对三处：题目 ≤20 字、技术栈只写实际用到的、指标写承诺值 |
| C2 | [ ] **外文翻译 4000 词** | **P0** | 人工 | **中期检查前必须交**，文献由导师指定。这是唯一有硬时间成本、又完全没开始的材料 |
| C3 | [ ] 开题报告 | P0 | 人工 | 研究内容、技术路线、进度安排直接复用任务书，主要补"国内外研究现状" |
| C4 | [ ] 中期检查表 | P1 | 人工 | 含进度报告 + 系统演示。你的进度远超中期要求，是拿分环节 |
| C5 | [ ] 参考文献检索 | P1 | 人工 | 20 篇，**外文 ≥4 篇、近五年 ≥7 篇**。必须自己去知网 / IEEE / ScienceDirect 查，逐条核验题名/作者/年份/刊名/DOI |
| C6 | [ ] 查重 | P1 | 人工 | 比例以学院通知为准 |

---

## 四、论文写作（工科 ≥15000 字，含图表）

> 素材已备齐：6 份设计文档、14 张 mermaid 图、29 张截图、2 组实验 CSV、65 个测试用例、11 条看板口径。

| 编号 | 章节 | 建议字数 | 优先级 | 现成素材 |
|---|---|---|---|---|
| D1 | [ ] 第 1 章 绪论 | 1500 | P0 | 开题报告的研究背景与现状 |
| D2 | [ ] 第 2 章 相关技术 | 1500 | P0 | 需自己写；技术选型理由见 `architecture.md` |
| D3 | [ ] 第 3 章 需求分析 | 2000 | P0 | `requirements.md`、`business-flows.md` |
| D4 | [ ] 第 4 章 系统设计 | 3500 | P0 | `architecture.md`（6 图）、`database-design.md`（ER 图）、`api-design.md` |
| D5 | [ ] 第 5 章 系统实现 | **4000** | P0 | 29 张截图 + 代码，每张图配 150–250 字说明 |
| D6 | [ ] 第 6 章 系统测试 | 2500 | P0 | `testing-plan.md`、2 组消融 CSV、性能对照 CSV、覆盖率 82.6% |
| D7 | [ ] 第 7 章 结论 | 500 | P0 | 自己写 |
| D8 | [ ] 中英文摘要 | 150–350 字 | P0 | 内容必须一致，关键词 3–5 个 |
| D9 | [ ] 致谢 | — | P1 | 楷体小四，首行缩进 2 字符 |
| D10 | [ ] 格式套模板 | — | **P0** | 页面边距、页眉、罗马/阿拉伯页码分节、三线表、图题在下表题在上 |

> 格式细节见 `docs/thesis-format-spec.md`，提交前对照里面的自查清单逐条勾。

---

## 五、答辩准备

| 编号 | 事项 | 优先级 | 负责 | 要点 |
|---|---|---|---|---|
| E1 | [ ] 演示脚本彩排 | **P0** | 人工 | 主线：下单 → 审核 → 推荐派单 → 接单 → 拍照签到 → 完工 → 确认 → 评价。**这一步不能出错，练三遍** |
| E2 | [ ] 演示前重置数据 | P0 | 人工 | 重新导入 `init-data.sql`；要展示看板再导 `demo-data.sql` |
| E3 | [ ] 答辩 PPT | P0 | 人工 | 建议放一张 `git log --oneline` 截图，证明开发过程 |
| E4 | [ ] 预设追问准备 | P1 | 人工 | 至少准备：创新点、为什么不用微服务、算法 85 分常数的解释、数据安全怎么保证、测试够不够 |
| E5 | [x] 截图 v2（功能冻结后重截） | P2 | AI | 已于 2026-12-10 重跑 `capture.mjs`，将发生变化的 20 张（管理端 01–18 + 移动端 19、25）原地替换进 `docs/screenshots/v1-20261209/` 并更新 `INDEX.md` |

---

## 六、可选工程化（答辩不加分，不影响毕业）

| 编号 | 事项 | 优先级 | 说明 |
|---|---|---|---|
| F1 | [ ] Docker 容器化 | P2 | 补 `deploy/` + Dockerfile，能演"一键部署" |
| F2 | [ ] CI 流水线 | P2 | GitHub Actions 跑 mvn test + npm build |
| F3 | [ ] 监控与备份 | P2 | Actuator + 备份脚本 + 恢复演练记录 |

---

## 七、已完成（备查，不要重复做）

| 事项 | 状态 | 证据 |
|---|---|---|
| 业务主线任务 1–16 | 完成 | 提交 `6cf20d0` → `87abc61` |
| 补强任务 17–23 | 完成 | 提交 `82b28f5`、`a71f966` |
| 系统截图 v1 | 完成 | `docs/screenshots/v1-20261209/` 共 **29 张** |
| mermaid 转 PNG | 完成 | `docs/diagrams/` 共 **14 张** |
| 算法五策略对比（60% + 30% 两场景） | 完成 | `docs/data/dispatch-comparison*.csv` |
| 性能对照（开/关 SQL 日志） | 完成 | `docs/data/api-benchmark*.csv` |
| JaCoCo 覆盖率 | 完成 | 行 82.6%，无 excludes |
| 并发派单一致性测试 | 完成 | `ConcurrencyDispatchIntegrationTest`，断言恰好 1 成功 / 9 冲突 |
| 任务 27–29（三端、凭证、定时任务） | 代码完成 | 待提交，见 A1 |
| 任务书草稿 | 完成 | `docs/task-book-draft.md`，已有 docx 在填模板 |
| 格式规范提炼 | 完成 | `docs/thesis-format-spec.md` |
| 图表面板页 | 完成 | `docs/data/charts.html`（3 张图，自包含） |

---

## 八、玩家体验修复任务（2026-12-21，接任务 41；优先级 P1 最高）

> 来源：2026-12-21 玩家视角全流程实测审查（数据库已还原、服务已关闭）。完整提示词见 `docs/antigravity-prompts.md` 任务 42–50。

| 编号 | 事项 | 优先级 | 负责 | 依据 / 验收 |
|---|---|---|---|---|
| 任务 42 | [x] 账号-档案关联闭环 | **P1** | AI | 老人/服务人员表单补“关联登录账号”；新老人绑定后可预约/求助，新服务人员绑定后可接单；紧急页老人空态不再误导“家属绑定” |
| 任务 43 | [x] 全链路站内通知补齐 | **P1** | AI | 审核/派单/接单/拒单/完工/确认/评价均写通知；各角色按节点收到；老人/家属补未读角标；通知枚举 HIGH 改中文 |
| 任务 44 | [x] 派单-排班联动 | **P1** | AI | 推荐空态改为“去排班管理补排班”并预填日期人员；无排班不再写“可手动指定”误导；生成后可返回派单 |
| 任务 45 | [x] 出发-签到-时间线一致性 | P2 | AI | 不允许绕过出发直接签到（或自动补记并推到达通知）；时间线不出现“未出发却已到达”；种子单补 depart_time |
| 任务 46 | [x] 调度端代取消与人工改派 | P2 | AI | 待审核/待派单可代取消（填原因）；已派单未接单可改派（释放原排班）；越权 403，并发只成功一次 |
| 任务 47 | [x] 表单校验与异常空态收口 | P2 | AI | 去原生 required 抢跑；无效订单 ID 出空态不白屏；忘记密码弹窗给社区电话；BookingView 提交加 submitting 守卫 |
| 任务 48 | [x] 文案与看板口径批量修正 | P3 | AI | 家属称谓倒置、待处理脚注、“约 0 分钟”、“调度员管理”混列、首页弹层直达预约、空态文案 |
| 任务 49 | [x] 演示数据基线与工程细节 | P3 | AI | init-data 待办日期贴近当前；两端补 favicon 消 404；处理 /system/roles 死路由 |
| 任务 50 | [x] 全链路回归测试与归档 | 收尾 | AI/人工 | mvn test + 两端构建；五角色闭环回归；更新 README/接口/测试/待办清单并归档 |

---

## 九、如果要只做三件事

1. **A1 + A2**：提交代码、补 `.gitignore`（20 分钟，防丢失）
2. **C2**：去问导师要外文文献，启动 4000 词翻译（这是唯一有硬截止又没开始的事）
3. **B1–B3**：让 AI 同步 README 和两个设计文档（半天，消除答辩最大翻车点）

其余按上表顺序推进。论文（D 组）建议从第 3、4 章开始写——这两章素材最全，写起来最快，能先建立信心。
