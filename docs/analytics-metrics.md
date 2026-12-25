# 安颐云 —— 业务运营看板指标口径说明书

> 本文档严格对应后端接口 `GET /api/v1/dashboard/business` 的真实实现口径（常量定义见 `AnalyticsMetricsConstants.java`，SQL 聚合见 `DashboardAnalyticsMapper.java`，口径组装见 `BusinessDashboardService.java`），可供系统验收与毕业论文“系统设计与统计分析”章节直接引用。

---

## 1. 数据范围与权限过滤规则

| 角色 | 数据范围 | 接口字段差异 | 说明 |
|---|---|---|---|
| `ADMIN`（系统管理员） | 全平台（全部未逻辑删除社区） | 返回完整响应体，包含 `communityComparison` | 用于全局监管与跨社区运营横评 |
| `DISPATCHER`（社区调度员） | 强制按当前登录账号 `community_id` 在数据库层过滤 | **不返回 `communityComparison` 键**（序列化自动省略） | 防止社区工作人员越权窥探其他社区运营数据 |
| `ELDER` / `FAMILY` | 无权访问 | 返回 HTTP 403 | 仅限移动用户端履约场景，禁止访问运营看板 |

---

## 2. 11 项核心指标口径明细

### 2.1 KPI 指标组（`kpi`）

| 序号 | 指标名 | 计算口径 | 数据来源表与字段 | 为什么这样定义 |
|---|---|---|---|---|
| 1 | `monthOrderCount`（本月订单量） | 统计当月 1 日 `00:00:00`（含）至次月 1 日 `00:00:00`（不含）内，且 `deleted = 0` 的订单总笔数 | `service_order`：`create_time`、`deleted`、`community_id` | 以服务下单创建时间归属自然月，反映当月实际产生的社区养老需求总规模，不受后续取消或流转影响 |
| 2 | `monthCompletedCount`（本月已完成订单数） | 在 `monthOrderCount` 统计窗口内，且 `order_status IN ('COMPLETED', 'EVALUATED')` 的订单笔数 | `service_order`：`create_time`、`order_status`、`deleted`、`community_id` | 用户确认完成（`COMPLETED`）与已评价（`EVALUATED`）均代表服务已实际交付并闭环，合并统计可真实反映当月履约交付量 |
| 3 | `pendingOrderCount`（当前待处理订单数） | 全量未逻辑删除订单中，`order_status IN ('PENDING_REVIEW', 'PENDING_DISPATCH', 'DISPATCHED', 'ACCEPTED', 'IN_SERVICE', 'PENDING_CONFIRM')` 的在途订单总数 | `service_order`：`order_status`、`deleted`、`community_id` | 覆盖从“待审核”到“待用户确认”全部尚未终结的 6 个流转状态，剔除已完结、审核驳回和已取消订单，直接刻画社区当前待调度与履约压力 |
| 4 | `avgSatisfaction`（本月平均满意度） | 统计当月提交且关联订单未删除的 `service_evaluation.overall_score` 算术平均值，四舍五入保留 **2 位小数**；当月无评价记录时返回 `null` | `service_evaluation`（`overall_score`、`create_time`、`deleted`）关联 `service_order`（`community_id`、`deleted`） | 仅取本月评价反映当月服务质量水位；无评价时返回 `null`（前端展示“暂无评价”），避免用 `0` 误导为极差评价 |
| 5 | `orderGrowthRate`（本月订单环比增长率） | `(monthOrderCount - 上月订单数) / 上月订单数 × 100`，四舍五入保留 **1 位小数**；当上月订单数为 `0` 时返回 `null` | `service_order`：`create_time`、`deleted`、`community_id` | 衡量社区养老服务需求月度增长趋势；上月基数为 `0` 时分母无意义，返回 `null` 防止除零或虚高百分比 |

---

### 2.2 趋势、分布与排行指标组

| 序号 | 指标名 | 计算口径 | 数据来源表与字段 | 为什么这样定义 |
|---|---|---|---|---|
| 6 | `orderTrend`（近 30 天订单趋势） | 以今天为终点往前推共 **30 个连续自然日**，按 `DATE_FORMAT(create_time, '%Y-%m-%d')` 统计每日总下单数（`total`）与其中已完成数（`completed`，状态为 `COMPLETED`/`EVALUATED`）；**无订单的日期补 `0`** | `service_order`：`create_time`、`order_status`、`deleted`、`community_id` | 固定输出完整 30 天时间序列并补齐零值日期，确保前端双折线图 X 轴等距连续、不因某日无单而产生折线断点 |
| 7 | `categoryDistribution`（服务类型占比） | 按 `service_item.category` 分组统计有效订单数（`deleted = 0`）并按单量降序排列，映射标准中文标签：`MEAL`（助餐服务）、`CLEANING`（居家保洁）、`BATH`（上门助浴）、`ESCORT`（就医陪诊）、`REHAB`（康复陪伴）、`COMPANION`（关怀陪伴）；无订单时返回空数组 | `service_order`（`service_item_id`、`community_id`、`deleted`）关联 `service_item`（`id`、`category`） | 识别社区老年人高频刚需服务品类，为后续服务项目供给调优与护理员技能培训结构调整提供依据 |
| 8 | `staffLoadTop`（人员在手负荷 Top 5） | 统计 `order_dispatch` 中 `dispatch_status IN ('PENDING_ACCEPT', 'ACCEPTED')` 且订单与人员均未逻辑删除的在手派单数，按 `staff_id` 分组取前 **5** 名（按单量降序、评分降序），附带 `staffName` 与 `avgRating` | `order_dispatch`（`staff_id`、`dispatch_status`、`deleted`）关联 `service_staff`（`staff_name`、`avg_rating`、`deleted`）与 `service_order`（`community_id`、`deleted`） | 仅统计“待接单”与“已接单”两类占用人员即时精力的在手派单（排除已拒单/改派/取消），用于实时预警护理员工作过载 |
| 9 | `satisfactionDistribution`（满意度 1–5 分分布） | 按 `service_evaluation.overall_score` 分组统计历史有效评价条数；服务层固定按 `1, 2, 3, 4, 5` 顺序输出 **5 个分值桶**，无评价的分数桶补 `0` | `service_evaluation`（`overall_score`、`deleted`）关联 `service_order`（`community_id`、`deleted`） | 固定 1–5 星全量桶位使柱状图横轴保持标准五星刻度，能够直观看出服务质量是否呈现正向偏态或存在低分异常 |
| 10 | `communityComparison`（社区运营对比，仅 ADMIN） | 以全部未删除社区为主表，分别独立聚合各社区的总订单数（`orderCount`）、已完成数（`completedCount`）与历史评价平均满意度（`avgSatisfaction`，保留 2 位小数，无评价为 `null`），按订单总数降序排列；**DISPATCHER 角色不返回此字段** | `community_info`（`id`、`community_name`、`deleted`）分别左连接 `service_order` 聚合子查询与 `service_evaluation` 聚合子查询 | 采用“双独立聚合子查询再左连接”避免订单与评价多表直连产生重复计数；仅向平台管理员开放，兼顾跨社区考核与基层数据隔离 |
| 11 | `pendingPreview`（待办预览列表） | 分别筛选当前未删除的 `PENDING_REVIEW`（待审核）与 `PENDING_DISPATCH`（待派单）订单，各自按 `create_time DESC, id DESC` 取最新 **5** 条，返回 `orderId`、`orderNo`、`elderName`、`serviceItemName`、`createTime` | `service_order` 左连接 `elder_profile`（`name`）与 `service_item`（`item_name`） | 将社区运营人员最关注的两类前置审核/调度待办置于看板首屏，点击可直接携带对应状态参数跳转订单列表处理 |
