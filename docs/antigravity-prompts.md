# Antigravity 任务提示词包（颐邻云 · 第 2–4 阶段业务闭环）

> 用法：一次只发一个任务。任务 0 必须**每个任务都带上**（或存为项目级规则文件）。
> 每个 `text` 代码块都是完整可粘贴内容，复制整块。

---

## 阶段划分（先看这张路线图）

| 段 | 任务 | 目的 | 一句话 |
|---|---|---|---|
| A | 1–8 | 跑通一条完整服务闭环 | 这一段结束，才有能答辩的系统 |
| A+ | 9 | 业务看板 | 答辩演示第一屏，把闭环数据变成图 |
| B | 10–12 | 算法对比、性能基线、可用性记录 | **决定论文是"普通"还是"有实验"** |
| C | 13–15 | 家属绑定、需求评估、应急上报 | 模块从 9 个扩到 12 个 |
| D | 16 | 文档与实物对齐 | 答辩前必做 |

B 段比 C 段值钱：多两个 CRUD 模块不会让分数变化，但一组真实的算法对比数据会。

---

## 当前进度（2026-12-08 16:00 核对）

| 项 | 状态 |
|---|---|
| 任务 1–8 | 已完成并提交（commit 6cf20d0 → 35470b2） |
| 后端 | 61 个接口、13 个 Controller、17/21 张表有实体 |
| 测试 | 9 个类 30 个用例全绿（直连 MySQL 8），端到端闭环 11 步已跑通 |
| 前端 | 管理端 9 个业务页、移动端 7 个页面，`typecheck` 与 `build` 通过 |
| 工作区 | 干净，无未提交改动 |
| **下一步** | **任务 9（业务看板）** |

A 段已完成，剩下的是任务 9–16。

## 使用前必读（4 条硬规矩）

1. **先确认基线是绿的**。动代码前跑一次 `mvn -q test` 与 `npm run build`，确认 30 个用例全通过再开始。现在工作区干净、有 10 个 commit，任何变红都是新引入的。
2. **一次一个任务，验收通过再发下一个**。串行，不要并行，不要让一个会话里连续做两个模块。
3. **测试红了必须停下来报告**。提示词里已写死"禁止改成 H2 / 禁止 Mock 掉 Mapper / 禁止放宽断言"，这是 AI 编码代理最常见的作弊路径，必须盯住。
4. **改测试要谨慎**。现有 30 个用例依赖 `init-data.sql` 的固定 ID（订单 1/2、staff 1、family01 是 user 6）。任务 9 引入的 `demo-data.sql` 必须独立成文件，不能动 `init-data.sql`，否则测试会集体崩。

---

## 任务 0：项目总纲约束（每个任务开头都粘贴）

```text
【项目固定约束 —— 违反任意一条都算失败，不要自行发挥】

项目：颐邻云，社区养老服务管理系统。根目录 d:\project\graduate
后端：backend/elderly-care-server，Spring Boot 3.3.5 + Java 17 + MyBatis-Plus 3.5.9 + Spring Security + JJWT 0.12.6 + MySQL 8
前端：frontend/admin-web（Vue3 + TS + Element Plus + ECharts）、frontend/mobile-web（Vue3 + TS + Vant4）、frontend/shared（共享类型）
包名：com.yilin.elderlycare，模块目录结构：module/{模块名}/{controller,dto,entity,mapper,service}

【不可修改的既有契约】
1. 不要改 database/schema.sql 中已有 21 张表的任何字段。需要改结构时，只能新建 database/migration/V{n}__描述.sql。
2. 不要改已有 20 个接口的路径、参数名、响应结构。已有接口在 module/auth、module/system、module/serviceitem 下。
3. 不要改 application.yml / application-dev.yml 的数据库连接串。
4. 不要引入任何新的 Maven 或 npm 依赖（Lombok、Hutool 都没有，不要用）。
5. 不要新建 Redis、MQ、缓存、定时任务等基础设施。

【编码约定（必须照抄现有风格）】
1. Controller 一律返回 Result<T>，分页返回 PageResult<T>，不要返回 ResponseEntity，不要自己拼 Map 当返回体。
2. 业务错误抛 BusinessException(ResultCode.XXX, "中文提示")，不要 return Result.fail。
3. 实体一律 extends com.yilin.elderlycare.common.entity.BaseEntity，加 @TableName("表名") + @Data + @EqualsAndHashCode(callSuper = true)。
   BaseEntity 已含 id / createTime / updateTime / deleted，实体里不要再声明这四个字段。
   禁止在代码里手工 set createTime、updateTime、deleted —— MybatisPlusConfig 的 MetaObjectHandler 会自动填充。
4. 例外：表 staff_skill_rel 只有 id 和 create_time，没有 update_time / deleted，它的实体不能继承 BaseEntity，只声明 id + createTime + 业务字段。
5. 分页统一用 new Page<>(pageNum, pageSize) + LambdaQueryWrapper，不要写 XML。
6. 权限一律用 @PreAuthorize("hasAuthority('权限码')")。权限码只能从下面这 41 个里取，不许新造：
   analytics:view, dashboard:view, elder:assessment:create, elder:assessment:view, elder:family:apply, elder:family:review, elder:manage, elder:profile:list, elder:profile:write, emergency:handle, emergency:manage, emergency:report, notification:view, order:cancel, order:confirm, order:create, order:dispatch, order:evaluate, order:execute, order:manage, order:review, order:view, service:item:list, service:item:write, service:manage, staff:profile:list, staff:profile:write, staff:schedule:list, staff:schedule:write, system:log:list, system:manage, system:permission:view, system:role:assign, system:role:create, system:role:delete, system:role:list, system:role:update, system:user:create, system:user:delete, system:user:list, system:user:update
7. 所有写操作（POST/PUT/PATCH/DELETE）加 @OperationLog(module = "模块中文名", action = "动作中文名")。
8. DTO 命名：XxxCreateRequest / XxxUpdateRequest / XxxQueryRequest / XxxVO。入参校验用 jakarta.validation 注解，message 写中文。
9. 社区数据范围：从 LoginUser（@AuthenticationPrincipal）取 communityId 过滤。角色 ADMIN 不限社区，STAFF 只能操作本社区，ELDER/FAMILY 只能操作自己关联的数据。越权统一抛 BusinessException(ResultCode.FORBIDDEN, "无权操作其他社区数据")。
10. 所有路径前缀 /api/v1，路径用复数名词，不要用动词。
11. 注释用中文，写"为什么"不写"是什么"。不要生成大段 Javadoc 套话。

【前端约定】
1. 类型定义放 frontend/shared/types/ 下，并在 frontend/shared/index.ts 导出，通过 @shared/index 引用。
2. 接口函数放 frontend/admin-web/src/api/ 或 mobile-web/src/api/ 下，按模块拆文件，不要在 view 里直接写 axios。
3. 管理端新页面放 frontend/admin-web/src/views/{模块}/XxxView.vue，路由挂在 MainLayout 的 children 下，meta.permission 必须是同一个权限码，侧边菜单由路由生成。
4. 提交前必须通过：cd frontend/admin-web && npm run typecheck && npm run build。手机端同理。

【测试约定】
1. 每个模块至少新增 1 个 MockMvc 集成测试，放 src/test/java/com/yilin/elderlycare/，类名 XxxIntegrationTest。
2. 测试直连本地 MySQL 8（不要配 H2，不要用 @MockBean 替换 Mapper）。类上 @SpringBootTest + @AutoConfigureMockMvc，写操作测试加 @Transactional 保证回滚。
3. 断言必须校验真实业务结果（例如订单状态字段变成预期值、库里真有一条记录），不要只断言 code == 200。
4. 如果因为数据库连不上导致测试失败，停下来如实报告"数据库不可用"，不要改成内存库让测试变绿，不要放宽断言，不要删除测试。

【交付汇报格式】
改动的文件清单 → 新增接口清单（方法+路径+权限码）→ mvn test 结果 → npm typecheck/build 结果 → 未完成或存疑的点。
```

---

## 任务 1：老人档案管理

```text
【先粘贴任务 0 的全部约束】

本任务只做：老人档案管理。不要碰其他模块。

已有表 elder_profile（不要改表），字段：
user_id（可空，社工代建档案时为空）, community_id, elder_code(唯一), name, gender(1男 2女), birth_date,
id_card_masked(只存脱敏值，形如 110***********1234), phone, address,
living_status(ALONE/COUPLE/WITH_FAMILY), care_level(SELF_CARE/MILD/MODERATE/SEVERE),
health_tags(逗号分隔，非医疗诊断), emergency_contact_name, emergency_contact_phone, status(1在管 0停用)

后端新建 module/elder 包，交付：
- entity/ElderProfile.java（继承 BaseEntity）
- mapper/ElderProfileMapper.java
- dto/ElderProfileCreateRequest / ElderProfileUpdateRequest / ElderProfileQueryRequest / ElderProfileVO
- service/ElderProfileService.java
- controller/ElderProfileController.java

接口：
1. GET /api/v1/elders 分页，参数 pageNum, pageSize, keyword(姓名/电话/档案编号模糊), careLevel, livingStatus, status。权限 elder:profile:list
2. GET /api/v1/elders/{id} 详情。权限 elder:profile:list
3. POST /api/v1/elders 新增。权限 elder:profile:write
4. PUT /api/v1/elders/{id} 修改。权限 elder:profile:write
5. DELETE /api/v1/elders/{id} 逻辑删除。权限 elder:profile:write

业务规则：
- 新增时 elder_code 由服务端生成：SQ + 社区ID三位 + 4位流水（如 SQ0010001），不要前端传。若前端传了则校验唯一，重复抛 BusinessException(CONFLICT, "档案编号已存在")
- 新增时 community_id 取当前登录用户社区；ADMIN 由请求体指定，必填
- STAFF 查询/修改/删除时强制 wrapper.eq(communityId)，越权访问他人社区档案时抛 FORBIDDEN，不要返回 404 遮掩
- 删除前校验：若该老人在 service_order 中存在 order_status 不在 (COMPLETED, EVALUATED, CANCELLED) 的订单，拒绝删除，抛 CONFLICT("该老人存在进行中的服务订单，无法删除档案")
- id_card_masked 入参做长度与格式校验，拒绝 18 位完整身份证号，抛 BAD_REQUEST("请仅提交脱敏证件号")
- 同社区内 elder_code 唯一性由数据库唯一键保证，捕获 DuplicateKeyException 转 CONFLICT

前端 admin-web 交付：
- api/elder.ts（pageEldersApi / getElderApi / createElderApi / updateElderApi / deleteElderApi）
- views/elder/ElderListView.vue：搜索栏（关键字/照护等级/状态）+ 表格（档案编号、姓名、性别、年龄（由 birth_date 计算）、居住情况、照护等级、电话、状态、操作）+ 分页 + 新增/编辑共用弹窗（el-form 校验）+ 删除二次确认（ElMessageBox）
- 路由 /elders，meta.permission = 'elder:profile:list'，菜单名"老人档案"，图标 User
- 注意：care_level、living_status 的中文映射放 frontend/shared/constants/enums.ts，不要散落在页面里

测试 ElderProfileIntegrationTest：
- admin 新增档案 → 200 且返回 id
- 重复 elder_code → 409
- staff01 查询到本社区数据、staff02 查询不到 staff01 社区数据
- staff02 直接 PUT staff01 社区的档案 id → 403
- 删除后列表查询不再返回该条（逻辑删除生效，直接查库确认 deleted=1）

完成标准：mvn test 全绿；npm run typecheck 与 build 通过。
```

---

## 任务 2：服务项目维护（补齐现有只读模块的写能力）

```text
【先粘贴任务 0 的全部约束】

本任务只做：把服务项目从"只读浏览"补成"可维护"。不要改动已有的 2 个只读接口行为。

已有表 service_item，字段：community_id(可空，空表示全社区通用), item_code(唯一), item_name,
category(MEAL/CLEANING/BATH/ESCORT/REHAB/COMPANION), required_skill_code(对应 service_skill.skill_code),
duration_minutes, price, subsidy_eligible(0/1), description, status(1上架 0下架)

在现有 module/serviceitem 包内追加（不要新建包、不要重写 ServiceItemController 已有的 GET 接口）：
- dto/ServiceItemCreateRequest / ServiceItemUpdateRequest / ServiceItemQueryRequest / ServiceItemVO
- service/ServiceItemService.java
- 在 ServiceItemController 中新增以下端点

接口：
1. GET /api/v1/service-items/page 分页，参数 pageNum,pageSize,keyword,category,status（管理端要能查下架项）。权限 service:item:list
2. POST /api/v1/service-items 新增。权限 service:item:write
3. PUT /api/v1/service-items/{id} 修改。权限 service:item:write
4. PATCH /api/v1/service-items/{id}/status 上下架，body {status:0|1}。权限 service:item:write
5. DELETE /api/v1/service-items/{id} 逻辑删除。权限 service:item:write

业务规则：
- item_code 服务端生成：SV + 4位流水，唯一，重复抛 CONFLICT
- required_skill_code 必须存在于 service_skill 表的 skill_code 中（表已启用），否则抛 BAD_REQUEST("所需技能标签不存在")
- category 必须属于上述 6 个枚举值，其他值抛 BAD_REQUEST
- price 必须 >= 0，duration_minutes 必须在 15–240 之间
- STAFF 只能维护本社区项目（community_id 为本社区或 null 的通用项目只读，不能改通用项目；ADMIN 可改全部）。修改通用项目时若操作人是 STAFF，抛 FORBIDDEN
- 下架（status=0）前不校验订单，允许下架；但若该服务项目存在 PENDING_REVIEW/PENDING_DISPATCH 订单，下架时返回警告字段 warning，不阻断

前端 admin-web：
- api/serviceItem.ts 追加管理端 5 个接口函数
- views/service/ServiceItemView.vue：卡片/表格视图切换任选其一但要做完，含分类筛选、上下架开关（el-switch 直接调 PATCH）、新增编辑弹窗（分类下拉、技能下拉从后端取）
- 路由 /services，meta.permission = 'service:item:list'，菜单名"服务项目"，图标 Dish

测试 ServiceItemIntegrationTest：新增→改价→下架→分页查 status=0 能查到→删除→再查不到；技能标签不存在时 400。
```

---

## 任务 3：服务人员、技能标签与技能关联

```text
【先粘贴任务 0 的全部约束】

本任务只做：服务人员档案 + 技能字典 + 人员技能关联。排班放到下一个任务，本次不要做。

已有表（不要改表）：
service_staff：user_id(可空), community_id, staff_code(唯一), staff_name, phone, gender(1男2女),
job_title, work_years, avg_rating(DECIMAL 3,2，默认5.00), service_status(ACTIVE/LEAVE/INACTIVE)
service_skill：skill_code(唯一), skill_name, description, status(1/0)
staff_skill_rel：staff_id, skill_id, cert_level(默认STANDARD) —— 注意此表只有 id 和 create_time，实体不要继承 BaseEntity

后端新建 module/staff 包，交付：
- entity/ServiceStaff.java（继承 BaseEntity）、entity/ServiceSkill.java（继承 BaseEntity）、entity/StaffSkillRel.java（不继承 BaseEntity）
- mapper/ServiceStaffMapper、ServiceSkillMapper、StaffSkillRelMapper
- dto 对应 Create/Update/Query/VO，另加 StaffSkillVO（技能名 + certLevel）
- service/StaffService.java、service/ServiceSkillService.java
- controller/StaffController.java、controller/ServiceSkillController.java

接口（人员）：
1. GET /api/v1/staff 分页，参数 pageNum,pageSize,keyword,serviceStatus,skillCode。权限 staff:profile:list
2. GET /api/v1/staff/{id} 详情，含技能列表。权限 staff:profile:list
3. POST /api/v1/staff 新增。权限 staff:profile:write
4. PUT /api/v1/staff/{id} 修改。权限 staff:profile:write
5. PATCH /api/v1/staff/{id}/status 改在岗状态。权限 staff:profile:write
6. PUT /api/v1/staff/{id}/skills 全量替换技能，body {skills:[{skillId, certLevel}]}，事务内先删后插。权限 staff:profile:write

接口（技能字典）：
7. GET /api/v1/staff/skills 启用中的技能列表（下拉用），已登录即可
8. POST /api/v1/staff/skills 新增技能。权限 staff:profile:write
9. PUT /api/v1/staff/skills/{id} 修改。权限 staff:profile:write
10. DELETE /api/v1/staff/skills/{id} 删除；若已被 service_item.required_skill_code 或 staff_skill_rel 引用，拒绝并抛 CONFLICT("该技能已被引用，无法删除")。权限 staff:profile:write

业务规则：
- staff_code 服务端生成：ST + 社区ID三位 + 3位流水
- phone 校验 11 位手机号，正则 ^1[3-9]\d{9}$
- avg_rating 不允许通过接口直接修改（只能由评价流程计算），入参忽略该字段
- STAFF 只能看/改本社区人员；ADMIN 全量
- 技能替换时去重，certLevel 为空默认 STANDARD

前端 admin-web：
- api/staff.ts
- views/staff/StaffListView.vue：表格（工号、姓名、岗位、从业年限、评分、在岗状态、技能标签组、操作）+ 分页 + 搜索 + 新增编辑弹窗 + 技能分配弹窗（el-select multiple + 每个技能可填 certLevel）
- views/staff/SkillManageView.vue：技能字典表格 + 增删改
- 路由 /staff、/staff/skills，permission 分别为 staff:profile:list、staff:profile:list

测试 StaffIntegrationTest：新增人员→分配 2 个技能→查详情返回 2 条→替换为 1 个技能→详情 1 条→删除被引用的技能返回 409。
```

---

## 任务 4：服务人员排班管理

```text
【先粘贴任务 0 的全部约束】

本任务只做：排班管理。不要做派单逻辑。

已有表 staff_schedule：staff_id, community_id, work_date, shift_slot(MORNING/AFTERNOON/EVENING),
max_orders(默认2), booked_orders(默认0), schedule_status(AVAILABLE/FULL/OFF), version(乐观锁)
唯一键 (staff_id, work_date, shift_slot)

在 module/staff 包内追加：
- entity/StaffSchedule.java（继承 BaseEntity，version 字段加 @Version 注解，int 类型）
- mapper/StaffScheduleMapper、dto/StaffScheduleVO、StaffScheduleBatchRequest、StaffScheduleQueryRequest
- service/StaffScheduleService.java
- controller/StaffScheduleController.java

接口：
1. GET /api/v1/staff/schedules 分页/列表，参数 staffId?, workDateFrom, workDateTo, shiftSlot?, scheduleStatus?。权限 staff:schedule:list
2. POST /api/v1/staff/schedules 单条新增。权限 staff:schedule:write
3. PUT /api/v1/staff/schedules/{id} 修改（只允许改 max_orders 与 schedule_status）。权限 staff:schedule:write
4. DELETE /api/v1/staff/schedules/{id} 删除；booked_orders > 0 时拒绝，抛 CONFLICT("该班次已被占用，无法删除")。权限 staff:schedule:write
5. POST /api/v1/staff/schedules/batch 批量生成：body {staffIds:[], dateFrom, dateTo, shiftSlots:[], maxOrders}，为每个(人员,日期,班次)组合生成一条，已存在的跳过并在返回体里报告 skippedCount。权限 staff:schedule:write

业务规则：
- 生成时 schedule_status 默认 AVAILABLE
- 日期范围不得超过 31 天，超出抛 BAD_REQUEST
- 人员必须属于操作人社区；STAFF 只能为本社区人员排班
- 同一人员同一天同一班次唯一，重复由唯一键或应用层校验拦截
- 更新 booked_orders 只允许在派单/拒单流程内部原子修改，本任务的修改接口不得改 booked_orders 字段

前端 admin-web：
- api/schedule.ts
- views/staff/ScheduleView.vue：按周视图（7 列 × 3 班次）展示，格子内显示人员姓名与 booked/max；支持选择人员后点格子新增；顶部有"批量生成"按钮弹窗
- 若周视图实现成本过高，可降级为"人员 + 日期区间的表格列表 + 批量生成"，但必须真实调用批量接口
- 路由 /staff/schedules，meta.permission = 'staff:schedule:list'，菜单名"排班管理"

测试 StaffScheduleIntegrationTest：批量生成 3 天 × 2 人 = 6 条；重复调用 skippedCount = 6；删除已占用班次返回 409。
```

---

## 任务 5：服务预约下单与订单查询

```text
【先粘贴任务 0 的全部约束】

本任务只做：订单创建、查询、取消。审核与派单放到下一个任务，本次不要实现。

已有表 service_order，字段：order_no(唯一), community_id, elder_id, requester_user_id,
service_item_id, appointment_date, appointment_slot(MORNING/AFTERNOON/EVENING), service_address,
contact_phone, remark, total_amount, order_status, reviewer_id, reviewed_at, review_remark,
cancel_reason, version(乐观锁)
order_status 枚举见 OrderStatus.java：PENDING_REVIEW/REVIEW_REJECTED/PENDING_DISPATCH/DISPATCHED/
ACCEPTED/IN_SERVICE/PENDING_CONFIRM/COMPLETED/EVALUATED/CANCELLED

后端新建 module/order 包：
- entity/ServiceOrder.java（继承 BaseEntity，version 加 @Version）
- mapper/ServiceOrderMapper
- dto/OrderCreateRequest / OrderQueryRequest / OrderVO / OrderDetailVO
- service/ServiceOrderService.java
- controller/OrderController.java

接口：
1. POST /api/v1/orders 创建预约。权限 order:create
2. GET /api/v1/orders 分页查询。权限 order:view
3. GET /api/v1/orders/{id} 详情。权限 order:view
4. POST /api/v1/orders/{id}/cancel 取消。权限 order:cancel

业务规则（逐条实现，不要简化）：
- order_no 生成：ORD + yyyyMMddHHmmss + 4 位随机数，唯一，冲突重试最多 3 次
- elder_id 必须存在且未删除；ELDER/FAMILY 只能为自己的档案下单：
  · ELDER：elder_profile.user_id = 当前用户 id
  · FAMILY：family_relation 中存在 (elder_id, family_user_id=当前用户id, bind_status='APPROVED') 的记录
  不满足抛 FORBIDDEN("只能为本人或已绑定老人预约")
- service_item 必须 status=1 且在架，且 community_id 为 null 或等于老人的 community_id，否则抛 BAD_REQUEST("该服务项目在当前社区不可预约")
- appointment_date 不能早于今天；appointment_slot 必须属于 3 个枚举
- total_amount 取服务项目当前 price，不由前端传（前端传了也忽略）
- community_id 取老人档案的 community_id
- 初始 order_status = PENDING_REVIEW，requester_user_id = 当前用户 id
- 列表查询按角色过滤（这一步最容易写错，逐个实现）：
  · ADMIN：全部
  · STAFF：wrapper.eq(communityId, 自己社区)
  · ELDER：wrapper.eq(requesterUserId, 自己) 或 elder_id 属于自己（二选一统一即可，写注释说明选择）
  · FAMILY：requester_user_id = 自己 或 elder_id 在自己已审批的绑定关系里
  支持参数：orderStatus, keyword(订单号/老人姓名), dateFrom, dateTo
- 取消：仅 PENDING_REVIEW、PENDING_DISPATCH 可取消；其他状态抛 CONFLICT("当前状态不允许取消")；必须写 cancel_reason；取消时若已派单需同时把 order_dispatch 该条置 CANCELLED（若表里已有数据）
- 详情返回 OrderDetailVO，除订单字段外带 elderName、elderPhone、serviceItemName、serviceItemPrice、communityName。用一次批量查询组装，不要在循环里查库（N+1）

移动端 mobile-web：
- api/order.ts
- views/BookingView.vue：选老人（家属多老人需选择）→ 选服务项目 → 选日期与时段 → 填地址电话备注 → 提交
- views/OrderListView.vue：我的预约列表，状态标签、可取消按钮
- views/OrderDetailView.vue：详情 + 取消入口
- 路由 /booking、/orders、/orders/:id，挂在 MobileLayout 下
- 移动端不新建 Element Plus 风格组件，统一用 Vant

admin-web：本次只加 api/order.ts 与 views/order/OrderListView.vue（只读列表 + 状态筛选 + 详情抽屉），审核派单按钮下一任务再加。

测试 OrderIntegrationTest：
- elder01 为自己档案下单成功，状态 PENDING_REVIEW，total_amount 等于项目价格
- family01 为未绑定老人下单 → 403
- 已下架服务项目下单 → 400
- 取消 PENDING_REVIEW 订单成功，状态 CANCELLED
- 对 COMPLETED 订单取消 → 409
- staff02 查询列表看不到 staff01 社区订单
```

---

## 任务 6：审核与推荐派单（本项目的技术核心，务必按规则实现）

```text
【先粘贴任务 0 的全部约束】

本任务只做：订单审核 + 智能推荐派单 + 人员接单/拒单。不要做执行记录与评价。

已有表 order_dispatch：order_id, staff_id, schedule_id, dispatcher_user_id,
recommend_score(DECIMAL 5,2), dispatch_status(PENDING_ACCEPT/ACCEPTED/REJECTED/REASSIGNED/CANCELLED),
dispatched_at, responded_at, reject_reason
可用表：staff_skill_rel、service_item.required_skill_code、staff_schedule(booked_orders/max_orders/AVAILABLE)、service_staff.avg_rating

在 module/order 包内追加：
- entity/OrderDispatch.java（继承 BaseEntity）
- mapper/OrderDispatchMapper
- dto/ReviewRequest(reviewPass, reviewRemark)、DispatchRequest(staffId, scheduleId)、RecommendStaffVO、DispatchResultVO
- service/OrderReviewService.java、service/DispatchService.java、service/StaffRecommendService.java
- 在 OrderController 追加端点

接口：
1. PUT /api/v1/orders/{id}/review 审核。body {reviewPass:true|false, reviewRemark}。权限 order:review
   · 通过：PENDING_REVIEW → PENDING_DISPATCH，写 reviewer_id、reviewed_at
   · 驳回：PENDING_REVIEW → REVIEW_REJECTED，review_remark 必填
   · 非 PENDING_REVIEW 状态调用抛 CONFLICT
2. GET /api/v1/orders/{id}/recommend-staff 推荐候选。权限 order:dispatch
   · 返回 Top 3 候选列表：staffId, staffName, jobTitle, avgRating, recommendScore, matchReasons(字符串数组)
   · 订单必须是 PENDING_DISPATCH 状态，否则 CONFLICT
3. POST /api/v1/orders/{id}/dispatch 确认派单。body {staffId, scheduleId?}。权限 order:dispatch
   · 校验 staff 与本订单同社区、staff 技能覆盖所需技能（缺技能允许但要在返回体 warning 标注）
   · 写 order_dispatch（dispatch_status=PENDING_ACCEPT, dispatcher_user_id=当前用户, recommend_score=该候选评分，若为手动选人则存 0）
   · 占用排班：booked_orders + 1，用 UPDATE 带条件 booked_orders < max_orders 防超卖，影响行数为 0 抛 CONFLICT("该班次已满，请重选")
   · 订单 → DISPATCHED
4. POST /api/v1/orders/{id}/dispatch/accept 接单。权限 order:execute。dispatch_status → ACCEPTED，responded_at，订单 → ACCEPTED
5. POST /api/v1/orders/{id}/dispatch/reject 拒单。权限 order:execute。body {rejectReason}
   · dispatch_status → REJECTED，回退 booked_orders - 1，订单 → PENDING_DISPATCH，允许重新派单

推荐算法（必须严格实现，评分规则要能解释，这是论文的算法章节）：
总分 100，逐项加分，输出每一项的命中原因：
- 技能匹配 40 分：service_item.required_skill_code 在候选人的 staff_skill_rel 技能集合中，加 40；不匹配直接排除候选，不给分
- 同社区 20 分：service_staff.community_id = 订单 community_id，加 20
- 排班空闲 25 分：该人员在该订单 appointment_date + appointment_slot 有 AVAILABLE 且 booked_orders < max_orders 的排班，加 25；无可用排班直接排除候选
- 服务质量 10 分：avg_rating / 5.0 * 10，保留两位小数
- 负荷均衡 5 分：按该人员当日在岗订单数升序给 5/3/1 分（最少者 5）
- 最终 recommend_score 保留两位小数，按分数降序取前 3
- matchReasons 举例：["技能匹配：助浴服务需 BATH 资质", "同社区：颐邻·阳光社区", "排班空闲：上午时段尚余 1 单", "服务评分：4.80"]
- 在 ServiceStaffMapper 或新 mapper 中用 LambdaQueryWrapper 分步查询，不要写 XML；候选人数量控制在 200 以内

前端：
- admin-web 在 OrderListView 增加操作列按钮：审核（弹窗通过/驳回）、推荐派单（抽屉展示 Top3 候选卡片，每张卡显示分数与命中原因，可点击"派给此人"）
- 移动端 dispatching 不需要，接单/拒单放 admin-web 的"我的派单"或下一任务的执行页面，本任务可先只做接口 + 在管理端点订单详情里显示派单记录

测试 DispatchIntegrationTest：
- 审核通过后状态 PENDING_DISPATCH
- recommend-staff 返回按分数降序，且每个候选 matchReasons 非空
- 候选人技能不匹配的不得出现在结果中
- 派单成功：order 变 DISPATCHED，order_dispatch 一条 PENDING_ACCEPT，对应排班 booked_orders +1
- 排班已满时派单返回 409
- 拒单后排班 booked_orders 回退、订单回到 PENDING_DISPATCH
```

---

## 任务 7：服务执行记录（签到 / 完工提交）

```text
【先粘贴任务 0 的全部约束】

本任务只做：执行记录。不要做用户确认与评价。

已有表 service_execution_record：order_id(唯一), staff_id, check_in_time, check_out_time,
service_summary, abnormal_note, exec_status(IN_PROGRESS/SUBMITTED/CONFIRMED), confirmed_by_user_id, confirmed_at
唯一键 uk_exec_order，一个订单只有一条执行记录

在 module/order 包内追加：
- entity/ServiceExecutionRecord.java
- mapper/ServiceExecutionRecordMapper
- dto/CheckInRequest?(可不带参)、SubmitExecutionRequest(serviceSummary, abnormalNote)、ExecutionRecordVO
- service/ExecutionRecordService.java
- controller/ExecutionRecordController.java，路径 /api/v1/orders/{orderId}/execution 下

接口：
1. POST /api/v1/orders/{orderId}/execution/check-in 上门签到。权限 order:execute
   · 订单必须 ACCEPTED，否则 CONFLICT("订单未接单，不能签到")
   · 当前用户对应的 service_staff 必须是该订单被派单的人员（通过 order_dispatch 校验），否则 FORBIDDEN
   · 创建执行记录，exec_status=IN_PROGRESS，check_in_time=now；订单 → IN_SERVICE
   · 已存在执行记录时抛 CONFLICT("该订单已签到")
2. POST /api/v1/orders/{orderId}/execution/submit 完工提交。权限 order:execute
   · 订单必须 IN_SERVICE；serviceSummary 必填且长度 10–1000
   · 记录 check_out_time=now，exec_status=SUBMITTED；订单 → PENDING_CONFIRM
3. GET /api/v1/orders/{orderId}/execution 查询执行记录。权限 order:view

业务规则：
- 服务时长计算：check_out_time - check_in_time，在 VO 里返回 serviceMinutes，不落库
- 执行记录不得跨订单复用，唯一键冲突要捕获并转 CONFLICT 中文提示
- STAFF 查询执行记录时校验订单属于本社区

前端：
- admin-web：在订单详情抽屉里追加"执行记录"时间线（签到时间 / 完工时间 / 服务时长 / 服务总结 / 异常说明）
- mobile-web：views/ExecutionView.vue（服务人员视角的极简页面：显示今日待服务订单，签到按钮、填写总结、提交），路由 /execution
- 注意：服务人员用的是 STAFF 账号（staff01/staff02），不是 elder 账号。执行页面走 admin-web 更合理时，放 admin-web 的 /my-tasks 路由，菜单名"待办服务"

测试 ExecutionIntegrationTest：
- 未接单订单签到 → 409
- 接单后签到 → 订单 IN_SERVICE，执行记录 IN_PROGRESS
- 重复签到 → 409
- 提交完工 → 订单 PENDING_CONFIRM，exec_status=SUBMITTED，serviceMinutes 大于等于 0
```

---

## 任务 8：用户确认、多维评价与端到端闭环测试

```text
【先粘贴任务 0 的全部约束】

本任务只做：确认完成 + 评价 + 评分回写 + 全链路端到端测试。这是本阶段最后一个业务模块。

已有表 service_evaluation：order_id(唯一), elder_id, staff_id, evaluator_user_id,
overall_score, punctuality_score, attitude_score(均 1-5), comment_text
唯一键 uk_eval_order
service_staff.avg_rating 需要被评价回写

在 module/order 包内追加：
- entity/ServiceEvaluation.java
- mapper/ServiceEvaluationMapper
- dto/ConfirmRequest(可空)、EvaluationRequest(overallScore, punctualityScore, attitudeScore, commentText)、EvaluationVO
- service/EvaluationService.java
- 在 OrderController 追加端点

接口：
1. POST /api/v1/orders/{id}/confirm 确认服务完成。权限 order:confirm
   · 订单必须 PENDING_CONFIRM，否则 CONFLICT
   · 权限校验：老人本人、已绑定家属、或本社区 STAFF 可代确认；其他人 FORBIDDEN
   · 执行记录 exec_status → CONFIRMED，写 confirmed_by_user_id、confirmed_at
   · 订单 → COMPLETED
2. POST /api/v1/orders/{id}/evaluation 提交评价。权限 order:evaluate
   · 订单必须 COMPLETED，否则 CONFLICT("服务未完成，暂不能评价")
   · 三个评分必须 1–5 的整数，越界 BAD_REQUEST
   · 同一订单只能评价一次，冲突转 CONFLICT("该订单已评价")
   · 写 service_evaluation，订单 → EVALUATED
   · 回写 service_staff.avg_rating：new_avg = (原 avg_rating * 原评价数 + overall_score) / (原评价数 + 1)，
     原评价数用 selectCount(该 staff 的 service_evaluation 记录数, 不含本条) 计算，保留两位小数，事务内完成
3. GET /api/v1/orders/{id}/evaluation 查询评价。权限 order:view

前端：
- mobile-web：OrderDetailView 里在 COMPLETED 状态显示"确认完成"按钮，确认后显示评价表单（3 个 van-rate + 文本域），提交后展示"感谢评价"
- admin-web：订单列表状态筛选支持 EVALUATED，详情抽屉显示评价内容与三项评分（el-rate 只读）

测试 ServiceOrderFullLoopTest（这是论文测试章节的核心证据，必须一次跑完整条链路，不要拆成多个测试）：
在同一个 @Test 方法里按顺序走完：
1. admin 登录 → 建老人档案（或复用初始化数据）→ 建服务项目 → 建服务人员并分配技能 → 批量生成排班
2. family01 登录 → 为已绑定老人下单 → 断言 PENDING_REVIEW
3. staff01 登录 → 审核通过 → 断言 PENDING_DISPATCH
4. staff01 调用 recommend-staff → 断言返回的候选里包含刚建的服务人员且 matchReasons 非空
5. staff01 派单 → 断言 DISPATCHED，order_dispatch 1 条，排班 booked_orders=1
6. 服务人员账号接单 → 断言 ACCEPTED
7. 签到 → 断言 IN_SERVICE
8. 提交完工 → 断言 PENDING_CONFIRM
9. family01 确认 → 断言 COMPLETED
10. family01 评价 5/5/4 → 断言 EVALUATED，service_evaluation 1 条，服务人员 avg_rating 已变化
11. 断言：整单状态流转历史完整，且不存在越权访问
最后统一 @Transactional 回滚，不污染数据库。
```

---

## 任务 9：业务运营看板（紧接着任务 8 执行）

```text
【先粘贴任务 0 的全部约束】

本任务把管理端首页从"账号统计"改成"养老业务看板"。
保留现有 /api/v1/dashboard/overview 的字段与用法不动（它继续做账号概览），新增一个业务看板接口。

新增 GET /api/v1/dashboard/business，权限 dashboard:view。

【数据范围，先实现这个再算指标】
- ADMIN：全部社区
- STAFF：强制 community_id = 本人社区；**接口内不得返回 communityComparison 数据块**（该字段直接不出现，不要返回空数组让前端猜）
- 其他角色：403

【返回结构：一次请求返回全部，不要让前端发 6 个请求】
{
  kpi: { monthOrderCount, monthCompletedCount, pendingOrderCount, avgSatisfaction, orderGrowthRate },
  orderTrend: [{ date, total, completed }],
  categoryDistribution: [{ category, label, count }],
  staffLoadTop: [{ staffId, staffName, orderCount, avgRating }],
  satisfactionDistribution: [{ score, count }],
  communityComparison: [{ communityId, communityName, orderCount, completedCount, avgSatisfaction }],
  pendingPreview: { reviews: [...], dispatches: [...] }
}

【指标口径：严格按此实现，代码注释和 docs/analytics-metrics.md 各写一份，论文要用】
1. monthOrderCount：create_time 在当月、deleted=0 的订单数
2. monthCompletedCount：同上范围内 order_status IN ('COMPLETED','EVALUATED')
3. pendingOrderCount：order_status IN ('PENDING_REVIEW','PENDING_DISPATCH','DISPATCHED','ACCEPTED','IN_SERVICE','PENDING_CONFIRM')
4. avgSatisfaction：本月 service_evaluation.overall_score 平均值，保留两位小数；无评价时返回 null，不要用 0 冒充
5. orderGrowthRate：(本月订单数 - 上月订单数) / 上月订单数 * 100，保留一位小数；上月为 0 时返回 null
6. orderTrend：近 30 天逐日，**无订单的日期也必须补 0 出现在结果里**，否则折线会断
7. categoryDistribution：service_order 关联 service_item.category 统计；label 用中文（MEAL=助餐服务、CLEANING=居家保洁、BATH=上门助浴、ESCORT=就医陪诊、REHAB=康复陪伴、COMPANION=关怀陪伴）
8. staffLoadTop：统计 order_dispatch 中 dispatch_status IN ('PENDING_ACCEPT','ACCEPTED') 的派单数，按 staff_id 分组取前 5，带 staff_name 与 avg_rating
9. satisfactionDistribution：overall_score 按 1..5 分组计数，**5 个桶都必须返回，无数据补 0**
10. communityComparison：按社区统计订单总数、完成数、平均满意度；仅 ADMIN 返回
11. pendingPreview：待审核（PENDING_REVIEW）与待派单（PENDING_DISPATCH）各取最新 5 条，字段 orderId、orderNo、elderName、serviceItemName、createTime

【实现约束】
- 聚合可以写成 Mapper 上的 @Select + GROUP BY（推荐，答辩能展示 SQL），也可以在 Service 里查必要字段后 Java 流聚合；两种都行，但**绝不允许在前端聚合，也不允许把明细丢给前端让前端数**
- 所有聚合必须带 community_id 过滤（非 ADMIN），不要查出全部再在内存里筛
- 空表时必须返回空数组和 null，**禁止假数据、随机数、示例值、"看起来合理"的兜底数**

【前端 admin-web/src/views/DashboardView.vue 重写】
- 顶部 4 个 KPI 卡：本月订单、本月完成、待处理、平均满意度（null 显示"暂无评价"）
- 折线图：近 30 天趋势（total 与 completed 双线），X 轴 MM-dd
- 饼图：服务类型占比
- 横向条形图：人员负荷 Top5（姓名 + 单量）
- 柱状图：满意度分布 1-5 分
- 社区对比表：仅 ADMIN 渲染，字段不存在时整块不显示
- 待办两个列表：待审核、待派单，点击跳转订单列表并带状态筛选参数
- 图表无数据时显示"暂无数据"占位，**不要显示空坐标系**
- ECharts 必须监听 window resize 重绘，并在 onUnmounted 时 dispose，避免内存泄漏
- 加载态用 el-skeleton

同步更新 frontend/shared/types/system.ts 增加 BusinessDashboard 类型，并从 @shared/index 导出。

新建 docs/analytics-metrics.md：把上面 11 条逐条写成「指标名 / 计算口径 / 数据来源表与字段 / 为什么这样定义」，供论文引用。不要在这个文件里写任何未实现的指标。

【演示数据，单独一个文件，不要污染 init-data.sql】
新建 database/demo-data.sql：
- 生成 2 个社区、约 200 条 service_order，覆盖近 60 天、覆盖全部 6 种服务分类与所有订单状态
- 配套生成对应的 order_dispatch、service_execution_record、service_evaluation，保证看板每个图表都有真实可算的数据
- 文件头注释必须写明："本文件为演示/截图用数据，与 database/init-data.sql 分离，测试不依赖本文件"
- 不要修改 init-data.sql（现有测试依赖它）
- README 里加一句导入说明

【测试 DashboardBusinessIntegrationTest】
- admin 请求返回全部数据块，五个数组字段均非 null
- staff01 返回体中 communityComparison 不存在或为 null
- staff01 与 staff02 的 monthOrderCount 不相等（证明社区隔离真的生效）
- elder01 请求返回 403
- avgSatisfaction 用 jdbcTemplate 直接查库算一遍，与接口返回值比对，不要只断言非空

完成标准：mvn test 全绿；npm run typecheck && npm run build 通过；导入 demo-data.sql 后首页每个图表都有形状。
```

---

## 任务 10：派单算法对比实验（论文"实验与分析"章的核心）

```text
【先粘贴任务 0 的全部约束】

本任务不改任何业务代码、不改数据库、不改前端。只新增一个可复现的离线实验类和一份结果数据。

新建 backend/elderly-care-server/src/test/java/com/yilin/elderlycare/algorithm/DispatchAlgorithmComparisonTest.java

要求：
1. 用纯内存构造模拟数据，不连数据库、不落库：
   - 3 个社区，每社区 12 名服务人员（技能覆盖率 60%），6 类服务技能
   - 每人每日 3 个班次，每班次 max_orders = 2
   - 生成 1000 笔订单：随机社区、随机技能需求、随机日期与班次
   - 分类枚举、订单状态集合、满意度计算方式，必须与任务 9 看板的口径常量一致；若看板已抽出常量类，直接复用，不要写第二套定义
2. 实现 5 种派单策略，接口统一为「给定订单与候选池，返回被选中的人员」：
   - A 随机分配：在可用人员中随机取
   - B 评分优先：按 avg_rating 降序取第一
   - C 空闲优先：按当日已接单数升序取第一（先到先得）
   - D 现网实现：技能 40 + 同社区 20 + 排班空闲 25 + 评分 10 + 负荷均衡 5，其中技能/社区/排班为**硬过滤**（与任务 6 的业务代码保持同一公式，不要另写一套）
   - E 消融版：把"同社区"从硬过滤改为**软加分**（候选池纳入其他社区在岗人员，同社区仍加 20 分），其余与 D 相同
3. 对每种策略统计 6 个指标，输出到 docs/data/dispatch-comparison.csv（含表头，UTF-8）：
   - skillMatchRate：派出人员具备所需技能的比例
   - avgRating：被派人员平均评分
   - loadStdDev：各人员累计接单数的标准差（越小越均衡）
   - unassignedRate：无人可派（技能无匹配或班次全满）的比例
   - avgIdleUtilization：班次利用率（已占/可容纳）
   - sameCommunityRate：派出人员与订单同社区的比例（E 策略下必然低于 D）
4. **区分度分析（这一条是本实验的核心，必须算）**：
   - 计算 D 策略下"约束满足后固定得分"占总分的比例。按当前实现，技能 40 + 同社区 20 + 排班空闲 25 = 85 分对所有候选人都成立，实际参与排序变化的只有评分 10 + 负荷 5 = 15 分，即 **85% 的分数是常数**。
   - 在结论里必须如实写清这一点：本算法应表述为**"约束筛选 + 排序"两阶段模型**，而不是"五维均衡加权 100 分制"。
   - 用 D 与 E 的对比说明：把同社区改为软约束后，候选池与区分度如何变化、代价是什么（`sameCommunityRate` 下降、跨社区响应风险上升）。
   - 这一段结论是论文"算法设计"章的直接素材，不得为了好看而隐去 85% 常数的结论。
5. 用固定随机种子（如 20261208）保证结果可复现，同一份代码重复运行两次结果必须完全一致。
6. 测试类加 @Disabled 或改为独立 main 方法，不要让它参与 mvn test 的常规执行（避免拖慢构建）。运行方式写进类的 Javadoc。
7. 跑完把结果整理成 Markdown 表格追加到 docs/testing-plan.md 的"算法对比实验"一节，含：5 策略 × 6 指标的完整表、D 与 E 的差异说明、区分度分析结论。结论只能来自 CSV 的实际数字，不得推测或补写。

禁止：伪造或手工填写任何指标数值；为了"结果好看"调整权重让 D 全面领先；修改业务代码；修改 schema.sql；改动 init-data.sql。
```

---

## 任务 11：关键接口性能基线

```text
【先粘贴任务 0 的全部约束】

本任务只做压测与结果记录，不改业务逻辑。

新建 backend/elderly-care-server/src/test/java/com/yilin/elderlycare/benchmark/ApiBenchmark.java（独立 main，@Disabled 不参与常规构建）
用 JDK 自带 java.net.http.HttpClient + CompletableFuture 实现并发压测：
1. 目标接口 3 个：GET /api/v1/orders（分页查询）、GET /api/v1/orders/{id}/recommend-staff、POST /api/v1/auth/login
2. 并发档位：50 / 100 / 200 线程，每档每接口请求 2000 次（登录接口降到 500 次，避免污染 last_login_time）
3. 统计 P50 / P95 / P99 响应时间（毫秒）与吞吐量（req/s），输出 docs/data/api-benchmark.csv
4. 压测前必须用 admin 账号登录拿到 Token，压测中复用 Token，不要每请求都登录
5. 结果整理成 Markdown 表格追加到 docs/testing-plan.md 的"性能基线"一节，并注明测试机器配置（CPU 型号、内存、JDK 版本、MySQL 是否同机）
6. 如果某档位错误率超过 1%，如实记录错误类型（超时/连接拒绝/500），不要隐藏，也不要为了好看删掉那档数据

禁止：调大 Hikari 连接池来美化结果（现有 maximum-pool-size=15 保持不变）；修改业务代码；把压测类混进 mvn test 常规执行。
```

---

## 任务 12：适老化可用性记录（必须你本人做，不能交给 AI）

这一项**不要让 AI 生成数据**。AI 写出来的"5 位老人平均 42 秒完成预约"就是伪造实验数据，答辩被追问细节必崩。做法：

1. 找 3–5 位能操作智能手机的真实使用者（家里长辈最合适），给 3 个任务：
   - 任务 A：登录并找到"助餐服务"
   - 任务 B：为已绑定老人提交一次预约
   - 任务 C：找到并查看自己的预约状态
2. 每人独立完成，记录：是否完成 / 耗时（秒）/ 卡住的位置 / 需要的口头提示次数。
3. 每人做完填一份 SUS 量表（10 题，1–5 分，标准问卷），算总分换算成 0–100 的 SUS 分数。
4. 结果写入 `docs/usability-test.md`，附：参与者编号（不写姓名）、年龄区间、是否首次使用该应用。

如果因为客观原因（找不到人、时间不允许）没做，**论文里就写"未开展真实用户可用性测试，交互设计依据为……文献与设计规范"**，这是干净的写法；编一份数据是学术不端。

---

## 任务 13：家属绑定与审核

```text
【先粘贴任务 0 的全部约束】

本任务只做家属绑定关系。不要动订单模块。

已有表 family_relation：elder_id, family_user_id, relation_type(SON/DAUGHTER/SPOUSE/OTHER),
is_primary(0/1), bind_status(PENDING/APPROVED/REJECTED), reviewer_id, review_remark
唯一键 (elder_id, family_user_id)

在 module/elder 包内追加：
- entity/FamilyRelation.java（继承 BaseEntity）
- mapper/FamilyRelationMapper
- dto/FamilyBindRequest(elderCode 或 elderId, relationType, isPrimary)、FamilyBindReviewRequest(pass, reviewRemark)、FamilyRelationVO
- service/FamilyRelationService.java
- controller/FamilyRelationController.java

接口：
1. POST /api/v1/family-bindings 家属提交绑定申请。权限 elder:family:apply
   · 入参用 elder_code + relation_type，不要暴露任意 elderId 让家属盲试
   · 已存在绑定（无论状态）时抛 CONFLICT("已提交过绑定申请")
   · 初始 bind_status = PENDING
2. GET /api/v1/family-bindings 分页查询。权限 elder:family:review（管理端）
   · STAFF 只看本社区老人的申请；ADMIN 全部；支持 bindStatus 筛选
3. GET /api/v1/family-bindings/mine 我家属自己的绑定列表（移动端展示"我绑定的老人"）。权限 elder:family:apply
4. PUT /api/v1/family-bindings/{id}/review 审核。权限 elder:family:review
   · 通过 → APPROVED，写 reviewer_id、review_remark；驳回 → REJECTED，review_remark 必填
   · 非 PENDING 状态抛 CONFLICT
   · 审核通过时若 is_primary=1，把该老人其他绑定的 is_primary 置 0（第一联系人只能一个）
5. DELETE /api/v1/family-bindings/{id} 解除绑定（仅 APPROVED 可解除，且家属本人或 STAFF 可操作）。权限 elder:family:review

业务规则：
- 校验 elder 存在且未删除；不能把用户自己绑定为自己（family_user_id 等于 elder.user_id 时拒绝）
- 家属提交申请时校验当前登录用户角色必须是 FAMILY

前端：
- mobile-web：views/FamilyBindView.vue（输入档案编号 + 选择关系 → 提交申请；展示"我的绑定"及状态），路由 /family
- admin-web：views/elder/FamilyBindReviewView.vue（待审核列表 + 通过/驳回），路由 /elders/bindings，permission = 'elder:family:review'

测试 FamilyBindIntegrationTest：family01 申请→PENDING→staff01 审核通过→APPROVED→family01 下单时可下单成功；重复申请 409；驳回时未填备注 400。
```

---

## 任务 14：养老需求辅助评估（本项目第二个技术点）

```text
【先粘贴任务 0 的全部约束】

本任务只做需求辅助评估。**必须始终标注"非医学诊断"**，任何输出措辞不得出现诊断、处方、病症判断。

已有表 need_assessment：elder_id, assessor_user_id, adl_score(0-100 默认100),
living_risk_score(0-50), social_support_score(0-50), suggested_level(LEVEL_1_LIGHT/LEVEL_2_MEDIUM/LEVEL_3_INTENSIVE),
recommended_services(逗号分隔), assessment_note, assessed_at

在 module/elder 包内追加：
- entity/NeedAssessment.java
- mapper/NeedAssessmentMapper
- dto/AssessmentSubmitRequest(adlScore, livingRiskScore, socialSupportScore, assessmentNote)、AssessmentVO
- service/NeedAssessmentService.java
- controller/NeedAssessmentController.java

接口：
1. POST /api/v1/elders/{elderId}/assessments 提交评估。权限 elder:assessment:create
2. GET /api/v1/elders/{elderId}/assessments 该老人历史评估列表（按时间倒序）。权限 elder:assessment:view
3. GET /api/v1/elders/{elderId}/assessments/latest 最近一次。权限 elder:assessment:view

分级规则（实现成一个独立方法，注释写清规则出处，不要藏在 if 里）：
- 三项分数必须落在区间内，越界抛 BAD_REQUEST
- 综合需求分 = (100 - adl_score) * 0.5 + living_risk_score * 0.3 + social_support_score * 0.2，保留两位小数
- 若 adl_score < 40 → LEVEL_3_INTENSIVE（优先，不再看综合分）
- 否则综合需求分 >= 45 → LEVEL_2_MEDIUM
- 否则 → LEVEL_1_LIGHT
- recommended_services 按等级+居住情况映射到 6 个服务分类（MEAL/CLEANING/BATH/ESCORT/REHAB/COMPANION）的标签：
  · LEVEL_3：BATH,ESCORT,REHAB,MEAL
  · LEVEL_2：CLEANING,MEAL,REHAB
  · LEVEL_1：MEAL,COMPANION
  再按 elder_profile.living_status 追加：ALONE 追加 COMPANION，WITH_FAMILY 不追加
- 响应体中固定返回 disclaimer 字段："本结果仅用于社区养老服务安排参考，不构成医学诊断或医疗建议"

前端：
- admin-web：views/elder/AssessmentView.vue（选择老人 → 三个滑杆/数字输入 → 提交 → 展示等级与建议服务标签 + 免责声明），路由 /elders/assessments
- mobile-web 不做评估入口（评估由社工执行）

测试 AssessmentIntegrationTest：边界值 adl=39 得 LEVEL_3；adl=100 且其余 0 得 LEVEL_1；三种居住情况下的 recommended_services 差异正确；越界分数 400。
```

---

## 任务 15：紧急事件上报与处置

```text
【先粘贴任务 0 的全部约束】

本任务只做应急事件。做完这个模块，功能点达到 12 个。

已有表 emergency_event：event_no(唯一), community_id, elder_id, reporter_user_id,
event_type(FALL/DISCOMFORT/DEVICE_ALERT/OTHER), severity_level(LOW/MEDIUM/HIGH),
location_text, description, event_status(REPORTED/DISPATCHED/PROCESSING/RESOLVED/FALSE_ALARM),
handler_user_id, handled_at, handle_result, resolved_at

后端新建 module/emergency 包：entity / mapper / dto / service / controller

接口：
1. POST /api/v1/emergencies 上报。权限 emergency:report
   · elder_id 必须是本人或已绑定老人（复用任务 13 的绑定校验逻辑，抽成公共方法不要复制粘贴）
   · event_no 生成：EM + yyyyMMddHHmmss + 3 位随机
   · severity_level 默认 HIGH，event_type 必填枚举校验
   · 初始 event_status = REPORTED
2. GET /api/v1/emergencies 分页。权限 emergency:manage
   · STAFF 只看本社区；ADMIN 全部；支持 eventStatus、severityLevel、dateFrom/dateTo
   · 排序：未结案的按 severity_level 降序（HIGH 在前）+ 上报时间升序
3. PUT /api/v1/emergencies/{id}/handle 受理。权限 emergency:handle
   · REPORTED / DISPATCHED → PROCESSING，写 handler_user_id、handled_at
   · 必须校验事件属于本社区
4. PUT /api/v1/emergencies/{id}/resolve 结案。权限 emergency:handle
   · 仅 PROCESSING 可结案；handle_result 必填（长度 >= 10）
   · body 增加 resultStatus：RESOLVED 或 FALSE_ALARM（误报），对应写 event_status
   · resolved_at = now
5. GET /api/v1/emergencies/{id} 详情。权限 emergency:manage

业务规则：
- 任何状态下都不允许删除事件记录（审计要求），不提供 DELETE 接口
- 状态流转非法时抛 CONFLICT 并带中文原因
- 上报成功后写一条 sys_notification 给该社区全部 STAFF（可直接用 SQL 批量 insert，不要引入 MQ）
   · notify_type = 'EMERGENCY'，biz_id = 事件 id，title = "紧急事件待受理：{event_type 中文}"

前端：
- mobile-web：views/EmergencyView.vue（大按钮一键上报，二次确认，选类型/严重程度/地点，提交后显示"社区已收到"）
   · 入口放在 HomeView 显眼位置，按钮尺寸不小于 88px 高度（适老化）
- admin-web：views/emergency/EmergencyListView.vue（列表按严重程度排序、红色标识 HIGH、受理与结案弹窗）
- 路由 /emergencies，permission = 'emergency:manage'

测试 EmergencyIntegrationTest：上报→状态 REPORTED→受理→PROCESSING→结案 RESOLVED；未填处置结果结案 400；staff02 受理 staff01 社区事件 403；无 DELETE 接口（确认 405）。
```

---

## 任务 16：收尾（文档与实物对齐，避免答辩翻车）

```text
【先粘贴任务 0 的全部约束】

本任务只做文档同步，不改任何业务代码。禁止修改 docs/ 以外的文件（README.md 除外）。

请基于仓库当前真实情况，逐项修正以下文档，不要写入任何未实现的功能：
1. README.md：删掉"deploy/ 目录"整段（该目录不存在）；把"当前处于第一阶段"改为实际进度描述，并列出已实现的接口分组数量。
2. docs/architecture.md："13 个核心业务模块与工程映射矩阵"改为两列——已实现 / 规划中。已实现只列 module 下真实存在的包（auth、system、serviceitem，以及本阶段新增的 elder、staff、order）。
3. docs/api-design.md：按实际 Controller 中的 @RequestMapping + @XxxMapping 重新生成接口清单表，标注权限码与是否已实现。第二至四阶段预留段，把已实现的部分移出预留段。
4. docs/testing-plan.md：删除"待本机 MySQL 8 服务恢复后执行"这类过期表述；把测试策略改为"MockMvc 直连 MySQL 8 集成测试"，并按实际仓库中的 *IntegrationTest 类列出用例数与覆盖模块。
5. docs/database-design.md：只核对表字段与 schema.sql 是否一致，不一致处以 schema.sql 为准修正文档，不要改表。
6. docs/development-plan.md：把第一至四阶段的"已完成/未完成"状态标清楚，未完成项明确写"未实现"。

输出一份"文档改动清单"：文件 → 改了哪几处 → 依据是什么（哪个类、哪张表、哪个测试）。
任何无法从代码中确认的内容，写"未核实"，不要推测。
```

---

## 补充任务包（任务 17–26）：证据与工程加固

> 这 10 项不属于业务主线，任务 1–16 完成后按性价比选做，不必全做。
> 全部可交给 AI 执行，但 **25 与 26 会引入第三方工具**（Playwright / mermaid-cli），装完记得确认没有污染 `frontend/` 下的工程。

| 编号 | 任务 | 成本 | 价值 | 谁做 |
|---|---|---|---|---|
| 17 | 审计日志查询 | 半天 | 答辩必问"操作怎么追溯" | AI |
| 18 | 修改密码与个人资料 | 半天 | 真实系统底线功能 | AI |
| 19 | 并发派单一致性测试 | 2 小时 | 技术亮点，成本极低 | AI |
| 20 | 消融实验极端场景重跑 | 1 小时 | 让消融真正有差异 | AI |
| 21 | 论文图表生成 | 半天 | 论文第 6 章要有图 | AI |
| 22 | 测试覆盖率报告 | 1 小时 | 论文可写覆盖率数字 | AI |
| 23 | 数据导出 CSV | 2 小时 | 社区真实刚需 | AI |
| 24 | 容器化部署 | 半天 | 演示"可一键部署" | AI |
| 25 | 系统截图 v1（29 张，脚本可重跑出 v2） | 半天 | 论文第 5 章必需 | AI（Playwright） |
| 26 | mermaid 图转 PNG | 1 小时 | 论文里不能放源码 | AI（mermaid-cli） |

---

## 任务 17：审计日志查询

```text
【先粘贴任务 0 的全部约束】

背景：sys_operation_log 表从第一阶段起就在写（OperationLogAspect 自动记录），但一直没有查询接口和页面，权限码 system:log:list 已存在于权限字典中但从未使用。本任务只补查询侧，不要改动写入逻辑。

后端在 module/system 包内追加：
- dto/OperationLogQueryRequest（pageNum, pageSize, module, action, username, dateFrom, dateTo, success?）
- dto/OperationLogVO（id, module, action, username, realName, requestUri, requestMethod, ip, success, errorMsg, costMs, createTime）
- service/OperationLogService
- controller 内新增 GET /api/v1/system/logs，权限 system:log:list

要求：
1. 分页查询，按 create_time 倒序；支持 module 精确匹配、action/username 模糊、日期区间
2. 先确认 sys_operation_log 现有字段，不要臆造字段名；若缺 IP/耗时字段，就在 VO 里留 null，不要为此改表
3. 只有 ADMIN 可访问（system:log:list 目前只授予 ADMIN；如需 STAFF 也能看本社区操作，额外加 community_id 过滤，但先不加）
4. 日志只读：不提供任何 PUT/DELETE 接口

前端 admin-web：
- api/log.ts
- views/system/OperationLogView.vue：筛选栏（模块下拉、操作人、日期范围）+ 表格 + 分页 + 展开行看错误信息
- 路由 /system/logs，meta.permission = 'system:log:list'，菜单名"操作日志"，放在系统管理下

测试 OperationLogIntegrationTest：
- admin 查询返回分页结果，total > 0（种子数据或前序操作已产生日志）
- elder01 请求返回 403
- 按 module 筛选后所有记录 module 字段一致
- 日期区间外的记录不返回

完成标准：mvn test 全绿；npm run typecheck && build 通过。
```

---

## 任务 18：修改密码与个人资料

```text
【先粘贴任务 0 的全部约束】

本任务只做"登录后的自助操作"，不涉及管理员改他人口令。

后端在 module/auth 包内追加：
1. POST /api/v1/auth/password 修改本人密码
   - body：oldPassword, newPassword, confirmPassword
   - 校验旧密码（passwordEncoder.matches），错误抛 BAD_REQUEST("原密码不正确")
   - 新密码规则：长度 8-32，必须同时含字母和数字，不得与原密码相同，不得为 Yilin@2026（初始口令）
   - 更新后吊销当前 JWT（写入黑名单）并返回提示"密码已修改，请重新登录"
2. PUT /api/v1/auth/profile 修改本人资料
   - 只允许改 realName、phone；username、userType、communityId、roles 一律不可改（入参出现也忽略）
   - phone 校验 11 位
3. 在 UserProfileResponse 中补 lastLoginTime 字段（用于前端展示）

前端：
- admin-web：views/system/ProfileView.vue（个人资料 + 改密两个 Tab），路由 /profile，菜单放用户下拉里不进侧边栏
- mobile-web：在 ProfileView.vue 增加"修改密码"入口与弹窗，走 Vant 表单
- 两端的密码表单都要二次输入确认，且前端做同样的强度校验（后端仍是唯一权威）

测试 PasswordChangeIntegrationTest：
- 旧密码错误返回 400
- 新密码为纯数字返回 400
- 新密码为 Yilin@2026 返回 400
- 修改成功后旧 Token 访问 /auth/me 返回 401
- 用新密码登录成功

禁止：允许管理员通过该接口修改他人口令（这是另一个功能，不在本任务内）。
```

---

## 任务 19：并发派单一致性测试（技术亮点）

```text
【先粘贴任务 0 的全部约束】

本任务只新增测试，不改业务代码。目的是证明"排班容量不会超卖"这条并发安全性在实现上真的成立。

新建 ConcurrencyDispatchIntegrationTest（@SpringBootTest + @AutoConfigureMockMvc）：
1. 准备：通过 API 建一个服务人员、分配技能、生成一个 max_orders = 1 的班次；批量创建 10 个订单并全部审核通过到 PENDING_DISPATCH
2. 用固定 10 个线程（ExecutorService）同时向同一个 scheduleId 发起 POST /orders/{id}/dispatch
3. 断言（这几条是核心）：
   - 成功后统计：恰好 1 个请求返回 200，其余 9 个返回 409 且提示含"已满"或"冲突"
   - 直接查库：staff_schedule.booked_orders 恰好等于 1，不超过 max_orders
   - order_dispatch 表中 dispatch_status = PENDING_ACCEPT 的记录恰好 1 条
   - 只有 1 个订单变成 DISPATCHED，其余仍是 PENDING_DISPATCH
4. 关键实现要求：
   - **测试方法不能加 @Transactional**（否则多线程不在同一事务，测不出真实并发）；改为在方法末尾手动清理本次插入的数据（按 order_no 前缀或记录的 id 删除）
   - MockMvc 在并发下可用，但要用独立的 ResultActions 收集，不要共享 MockMvc 状态
   - 允许打印每个线程的返回码用于排错，但断言必须是严格相等，不要放宽成"至少 1 个成功"
5. 如果测试失败（说明真的超卖了），**不要改断言让它变绿**，把失败信息完整报告出来，由人判断是修业务还是补约束

完成后在 docs/testing-plan.md 增加一节"并发一致性测试"，写明：测试目的、并发数、断言结果、结论（条件更新 + 乐观锁是否有效）。
```

---

## 任务 20：消融实验极端场景重跑

```text
【先粘贴任务 0 的全部约束】

背景：现有 dispatch-comparison.csv 中 D 与 E 的 sameCommunityRate 是 1.0000 与 0.9980，差异极小，因为候选池充足（unassignedRate 仅 0.0030），"同社区硬约束"从来没成为瓶颈。本任务通过制造候选稀缺，让消融实验产生真实差异。

在现有 DispatchAlgorithmComparisonTest 中增加一组场景参数，不要修改原有 60% 覆盖率的场景（保留作为对照）：
1. 新增常量：SKILL_COVERAGE_SCARCE = 0.30（原 0.60）
2. 用该覆盖率重跑 A/B/C/D/E 五策略，输出到 docs/data/dispatch-comparison-scarce.csv（列与原文件一致）
3. 关键观察项：D 的 unassignedRate 应显著上升（因为技能匹配是硬过滤），E 是否能把无人可派率降回来；两者 sameCommunityRate 的差距是否拉开
4. 保持固定随机种子，两次运行结果必须完全一致

完成后：
- 在 docs/testing-plan.md 的"2.3 D 与 E 差异分析"后追加"2.3.1 极端缺员场景对照"，用表格呈现 60% 与 30% 两种覆盖率下 D/E 的 unassignedRate 与 sameCommunityRate
- 写结论时必须基于实际数字。如果 E 相对 D 的优势在稀缺场景下明显（例如 unassignedRate 从 0.15 降到 0.02），就如实写明"跨社区补位在缺员场景下有实质兜底价值，现网硬约束的代价是 X% 订单需人工改期"
- 如果数字仍无显著差异，也要如实写"即使在 30% 覆盖率下社区约束仍非主要瓶颈"，不要为了对比好看而调参数

禁止：修改业务代码；修改原 60% 场景的 CSV；伪造或手填数字。
```

---

## 任务 21：论文图表生成

```text
【先粘贴任务 0 的全部约束】

本任务不写业务代码、不改前端工程，只产出一个可以浏览器打开并导出 PNG 的图表页面。

新建 docs/data/charts.html（单文件，零构建）：
1. 用 CDN 引入 ECharts（https://cdn.jsdelivr.net/npm/echarts@5/dist/echarts.min.js），**不要**接入项目前端工程
2. 数据直接内联在 JS 里（从 CSV 复制），不要 fetch 本地文件（file:// 下会被 CORS 拦）
3. 三张图，纵向排列，每张 800×500，白底，字号 14，适合直接截图放进论文：
   - 图 1 算法五策略对比：分组柱状图，X 轴为 5 个策略，Y 轴为 skillMatchRate / loadStdDev / unassignedRate 三组（数值量级差异大时改用双 Y 轴或分组小图，自行判断并说明）
   - 图 2 性能对照：折线图，X 轴为并发数（50/100/200），Y 轴为吞吐量，两条线分别是"开启 SQL 日志"与"关闭 SQL 日志"，数据取自 api-benchmark.csv 与 api-benchmark-nolog.csv 的 GET /api/v1/orders
   - 图 3 性能对照（延迟）：折线图，同样两条件，Y 轴为 P95 延迟（ms）
4. 每张图上方有一行标题和一行数据来源说明（例如"数据来源：docs/data/api-benchmark.csv"）
5. 页面顶部写清楚：打开方式、截图建议尺寸、以及"本页仅用于生成论文插图"

交付后如实报告：三张图分别在哪个位置、用的哪些数据列、有没有做过量级调整。
禁止：为了让图好看而修改数据；引入 npm 依赖；改动前端工程。
```

---

## 任务 22：测试覆盖率报告

```text
【先粘贴任务 0 的全部约束】

只改 pom.xml 的构建插件，不改依赖版本、不改业务代码。

1. 在 pom.xml 的 <build><plugins> 中加入 jacoco-maven-plugin（版本 0.8.12），绑定 prepare-agent 与 report（report 绑到 test 阶段后执行）
2. 执行 mvn test 后生成 target/site/jacoco/index.html
3. 读取报告，把以下数字写进 docs/testing-plan.md 新增的"3.x 测试覆盖率"一节：
   - 总行覆盖率、分支覆盖率
   - 按包统计：controller / service / mapper / common 各自的行覆盖率
   - 覆盖率最低的 5 个类及原因（例如 DTO/VO 无逻辑、异常分支未覆盖）
4. 如实记录数字，不要通过排除包（excludes）把 DTO/VO 剔除以抬高整体覆盖率；如果确实要排除，必须在文中说明排除了哪些包和为什么

完成后报告：总行覆盖率、分支覆盖率、最低的 5 个类。
```

---

## 任务 23：运营数据导出（CSV）

```text
【先粘贴任务 0 的全部约束】

社区工作人员的真实需求：把名单和订单导出来做台账。用 CSV 实现，**不要引入 EasyExcel/POI 等任何依赖**。

后端新增：
1. GET /api/v1/elders/export 导出老人档案。权限 elder:profile:list
2. GET /api/v1/orders/export 导出订单。权限 order:view
3. 两者都要复用现有的社区数据范围过滤逻辑（STAFF 只导本社区，ADMIN 全部），不要另写一套过滤
4. 实现要求：
   - 响应 Content-Type: text/csv;charset=UTF-8，Content-Disposition: attachment; filename="elders_20261208.csv"（文件名带日期）
   - 输出 UTF-8 BOM（\uFEFF）开头，否则 Excel 打开中文乱码
   - 字段用双引号包裹，内部双引号转义为两个双引号；字段内含逗号或换行必须正确转义
   - 用 StreamingResponseBody 或直接写 HttpServletResponse 的 OutputStream 流式输出，不要先把全部记录堆进内存 List
   - 导出字段不含任何完整证件号，phone 只输出后四位

前端 admin-web：
- 老人档案页与订单列表页各加一个"导出 CSV"按钮，点击直接 window.open 或 axios blob 下载，带上当前筛选条件

测试 ExportIntegrationTest：
- 导出老人档案返回 200，Content-Type 含 text/csv，响应体以 BOM 开头
- 用逗号/引号构造一条含特殊字符的数据，验证转义正确（CSV 解析后字段值不变）
- staff02 导出看不到 staff01 社区的记录
- 断言不含完整手机号（正则匹配 11 位纯数字不应出现）

禁止：新增依赖；把全表 selectList 后一次性组装成巨大 String。
```

---

## 任务 24：容器化部署

```text
【先粘贴任务 0 的全部约束】

本任务只新增部署文件，不改任何业务代码与 application*.yml 的既有配置项（可新增环境变量占位）。

新建：
1. backend/elderly-care-server/Dockerfile —— 多阶段构建
   - 构建阶段：maven:3.9-eclipse-temurin-17，先 COPY pom.xml 执行 dependency:go-offline 利用缓存，再 COPY src 打包
   - 运行阶段：eclipse-temurin:17-jre-alpine，非 root 用户运行，时区 Asia/Shanghai，暴露 8080
   - 启动参数带上 -Duser.timezone=Asia/Shanghai
2. frontend/Dockerfile —— 构建两个前端
   - 阶段一：node:20-alpine，分别 npm ci && npm run build（admin-web 与 mobile-web）
   - 阶段二：nginx:1.27-alpine，把 admin-web/dist 放到 /usr/share/nginx/html/admin，mobile-web/dist 放到 /usr/share/nginx/html/m
3. deploy/docker-compose.yml
   - mysql:8.0：挂载 database/schema.sql 与 database/init-data.sql 到 /docker-entrypoint-initdb.d（注意只在该数据卷为空时执行），字符集 utf8mb4，healthcheck 用 mysqladmin ping
   - backend：depends_on mysql（condition: service_healthy），环境变量 DB_HOST=mysql、SPRING_PROFILES_ACTIVE=prod、JWT_SECRET 从 .env 读取
   - nginx：80 端口，代理 /api 到 backend:8080，静态资源指向两个前端 dist；加 /api 的 proxy_read_timeout
   - 所有服务加 restart: unless-stopped，backend 加 healthcheck 打 /api/v1/health
4. deploy/nginx/conf.d/default.conf
   - / → admin 前端；/m → mobile 前端（history 模式需要 try_files $uri $uri/ /index.html）
   - /api → proxy_pass http://backend:8080
   - 前端 Vite 构建时 base 路径要与 /admin 或 /m 对应，若不改构建配置则直接挂在根路径并用不同端口，二选一，说明你的选择
5. deploy/.env.example（JWT_SECRET、DB_PASSWORD、DB_NAME 占位，不含真实值）
6. deploy/README.md：三条启动命令、如何重置数据库、如何看日志

验收（必须实际执行，不能只写文件）：
- docker compose up -d 后 docker compose ps 三个服务 healthy
- curl http://localhost/api/v1/health 返回 UP
- 浏览器打开首页能登录
- 把执行过程中的实际命令输出（含任何报错与解决方式）写进 deploy/README.md 的"实际验证记录"一节

禁止：把 .env 提交进仓库（确认 .gitignore 已包含 deploy/.env）；改 application-prod.yml 里已有的连接参数名；把 MySQL root 密码写成明文默认值。
```

---

## 任务 25：系统截图（Playwright 自动化，第一批 v1）

```text
【先粘贴任务 0 的全部约束】

本任务只产出截图，不改业务代码、不改前端样式。目标：产出能放进论文第 5 章的规范截图。

【版本与批次，先读这段】
这是**第一批（v1）**，不是最终版。因为截图之后还会继续加功能，部分页面会变。
- 输出目录：docs/screenshots/v1-<今天日期，如 v1-20261209>/，用目录名区分批次，**不要覆盖已有目录**
- 脚本必须支持通过环境变量 SHOT_VERSION 指定版本目录（默认 v1-<当天日期>），不要为每一版改代码
- 本批目的：把**稳定页面**先固定下来，避免数据状态变化后无法复现
- 稳定页面（本批之后基本不用重截）：01、03、04、05、06、07、08、10、11、12、13、14、15、16、17、18、19、22、23、24、25、26、27、29
- 易变页面（功能冻结后必须重截）：**02 看板**（会加图）、**09 订单列表**（会加按钮/列）、**20 与 21 移动端首页**（会加入口，且这两张是适老化对比的核心证据）、**28 个人中心**

【工具与位置】
1. 在 tools/screenshot/ 下建**独立** npm 工程：package.json + capture.mjs，安装 playwright（npm i -D playwright && npx playwright install chromium）
2. **不要把 playwright 装进 frontend/ 下任何工程**，不要改它们的 package.json 与 lock 文件
3. 在 .gitignore 追加 tools/screenshot/node_modules/

【前置准备（你自己做，不要问我）】
1. 确认后端（8080，dev profile）、admin-web（5173）、mobile-web（5174）三个服务都在跑；启动不了就先如实报告，不要伪造截图
2. 数据库先导入 database/demo-data.sql，让看板与列表有真实数据
3. 截图完成后提醒用户：重新导入 database/init-data.sql 恢复测试基线

【截图清单（逐项产出，缺一项要说明原因）】
桌面端 1440x900，deviceScaleFactor = 2：
01 login          登录页
02 dashboard      运营看板（必须等 5 张图渲染完成，不要截到骨架屏）
03 elder-list     老人档案列表
04 elder-form     老人档案新增弹窗
05 service-item   服务项目列表
06 staff-list     服务人员列表
07 staff-skill    技能分配弹窗
08 schedule       排班管理
09 order-list     订单列表（带状态筛选）
10 order-detail   订单详情抽屉（含派单记录）
11 order-review   审核弹窗
12 dispatch-recommend  推荐派单抽屉（Top3 候选卡片 + 命中原因，**这是全套里最重要的一张**）
13 my-tasks       待办服务页
14 emergency-list 应急事件列表
15 emergency-handle  应急处置弹窗
16 sys-log        操作日志（若任务 17 未完成则跳过并说明）
17 sys-role       角色权限管理
18 sys-user       用户管理

移动端 390x844，deviceScaleFactor = 3：
19 m-login        移动端登录
20 m-home-standard 首页（标准字号）
21 m-home-large   首页（大字版，与 20 成对，用于适老化对比）
22 m-services     服务分类
23 m-booking      预约下单（含老人选择、时段快捷按钮）
24 m-order-list   我的订单
25 m-order-detail 订单详情
26 m-evaluate     评价表单（van-rate 星星）
27 m-emergency    紧急上报入口（首页大按钮，体现 88px 触控区）
28 m-profile      个人中心
29 m-notification 通知列表

【技术要求】
1. 角色与账号：管理端用 admin 与 staff01；移动端用 family01（下单/评价）与 elder01（首页/通知）
2. 必须等数据加载完成再截：用 waitForSelector 等列表行或图表 canvas 出现，或等 loading/skeleton 元素消失；ECharts 需要额外等 800ms 渲染
3. 文件名格式：docs/screenshots/{SHOT_VERSION}/02-dashboard.png（两位序号 + 短横线 + 英文短名），与上面清单一一对应
4. 输出 docs/screenshots/{SHOT_VERSION}/INDEX.md，表格列为：文件名 / 页面名称 / 截图账号 / 建议放入论文第 5 章哪一节 / 本批是否可能过时（是/否）
5. 在 INDEX.md 顶部记录：截图日期、批次号（v1）、`git rev-parse --short HEAD` 得到的提交号、后端与前端各自的运行端口、是否导入了 demo-data.sql
6. 确认截图内不含真实个人信息（当前均为虚拟数据，扫一眼即可）

【本批之后的安排，写进交付报告】
- 功能冻结后会用**同一份 capture.mjs** 原样重跑，输出到 v2-<日期>/，所以脚本不要写死路径、不要把截图逻辑和具体页面版本绑死
- 交付报告里必须列出：本批哪些页面在 v2 时**极可能失效**（对照上面"易变页面"清单逐条确认），以及判据（例如"订单列表当前无导出按钮，加导出后列宽会变"）

【交付报告】
实际产出张数、跳过项与原因、Playwright 安装或启动遇到的问题及解决方式、本批易失效页面清单。
禁止：为了截图好看改前端 CSS；把 node_modules 提交进仓库；用占位图或旧图冒充；覆盖已有版本目录。
```

---

## 任务 26：mermaid 图转 PNG

```text
【先粘贴任务 0 的全部约束】

本任务只做图表转换，**不修改 docs 下任何 .md 原文**。

【工具】
1. 在 tools/diagram/ 下建独立 npm 工程，安装 @mermaid-js/mermaid-cli
2. .gitignore 追加 tools/diagram/node_modules/

【流程】
1. 写 extract.mjs：扫描 docs/architecture.md、docs/business-flows.md、docs/database-design.md，提取所有 ```mermaid 代码块
2. 同时记录每个代码块上方最近的一个二级或三级标题，生成映射表 tools/diagram/mapping.json（字段：源文件、块序号、原图所属章节标题、导出文件名）
3. 先导出到 tools/diagram/src/*.mmd，再用 mmdc 批量转换：
   - 白底（-b white）、宽度 1600、PNG、背景不透明
   - 输出到 docs/diagrams/，文件名先用英文序号（architecture-01.png 等）
4. 按映射表重命名为中文短名（如 01-系统总体分层架构图.png），命名不要超过 20 个汉字，避免命令行编码问题
5. 输出 docs/diagrams/INDEX.md：文件名 / 来源文档与章节 / 图类型（分层图/时序图/流程图/状态机/ER 图）/ 建议插入论文哪一章哪一节
6. INDEX.md 顶部记录：转换日期、`git rev-parse --short HEAD` 的提交号、三个源 md 文件各自的最后修改时间。文档后续改动后重跑本脚本即可覆盖更新，**不要手工修图**
7. 脚本要可重复执行：重复跑不能产生重复文件或残留旧文件；重跑前先清空 docs/diagrams/ 下的 PNG（保留 INDEX.md）

【已知坑，提前处理】
1. Windows 下 mmdc 可能报 Chromium 找不到：用环境变量 PUPPETEER_EXECUTABLE_PATH 指向本机 Chrome/Edge，或在 tools/diagram/ 下加 puppeteer 配置文件；把最终解决方案写进 tools/diagram/README.md
2. database-design.md 里的 ER 图（erDiagram，21 个实体）会很宽，转换时宽度调到 2400，否则文字会糊
3. 若某个 mermaid 块语法有误导致转换失败，**不要改原 md**，单独列出失败清单（文件 + 块序号 + 报错摘要）让人判断

【交付报告】
成功转换张数、失败清单与原因、每张图建议插入的论文章节、转换时的提交号。
说明：这批图对应的是当前文档版本；**如果后续改了 architecture.md 或 database-design.md，必须重跑本脚本重新出图**，不要让论文里的图和文档对不上。
禁止：修改 docs 下 .md 原文；用在线转换服务（有网络与隐私风险）；把 node_modules 提交进仓库；手工修图而不更新源文件。
```

---

## 业务补全任务（27–29）：三端协同与服务留痕

> 这三项补的是**真实业务缺口**，不是凑功能数量。做完就冻结，不要再往上加。
> **顺序不能乱**：27 → 28 → 29。28 要用 27 建立的页面，29 独立但最后做。

| 编号 | 任务 | 补的缺口 | 成本 |
|---|---|---|---|
| 27 | 服务人员移动端 | 护理员上门只能开电脑签到的假场景 | 1 天 |
| 28 | 服务凭证（拍照 + 定位） | 服务过程没有客观证据 | 半天 |
| 29 | 订单超时自动处理 | 无定时任务，异常路径全靠人工盯 | 半天 |

---

## 任务 27：服务人员移动端（第三端）

```text
【先粘贴任务 0 的全部约束】

背景：当前 mobile-web 只有老人/家属视角的 10 个页面，服务人员的签到与执行记录做在 admin-web 的 MyTasksView 里（电脑端）。真实场景中护理员在老人家门口只有手机，这个流程不成立。本任务补上服务人员视角，不改管理端已有页面。

【先确认现状再动手】
1. 读 frontend/mobile-web/src/stores/auth.ts 与 router/index.ts，确认当前**没有角色准入校验**（任何角色都能登录移动端）
2. 读 admin-web/src/views/order/MyTasksView.vue，了解现有签到/完工调用的是哪几个接口，复用同一套后端接口，不要新造业务接口
3. 读 shared/constants/enums.ts 里的角色与状态枚举，直接复用

【角色准入，这是本任务的安全底线】
1. 在 mobile 的 auth store 里新增 STAFF 支持：登录后按角色分流
   - ADMIN、STAFF → /staff/tasks
   - ELDER、FAMILY → /home
   - ADMIN 不进入移动端业务页（管理端才是它的入口），登录后提示"请使用管理后台"
2. 路由 meta 增加 roles 字段，守卫里做双向拦截：
   - STAFF 访问 /home、/booking、/orders、/services、/family → 重定向到 /staff/tasks
   - ELDER、FAMILY 访问 /staff/** → 重定向到 /home
   - 未登录 → /login
3. **前端分流只是体验，后端权限才是权威**。所有接口仍由后端 @PreAuthorize 校验，不要因为前端做了拦截就放宽后端

【新增页面（4 个）】
1. views/staff/StaffTasksView.vue —— 我的待服务
   - 顶部三个 tab：待接单（DISPATCHED）、服务中（IN_SERVICE）、待确认（PENDING_CONFIRM）
   - 卡片显示：订单号、老人姓名、服务项目、预约日期与时段、地址、电话
   - 操作按钮：接单 / 拒单（填原因）/ 签到 / 完工提交
   - 空态用 van-empty，文案"今日暂无待服务订单"
2. views/staff/StaffTaskDetailView.vue —— 任务详情
   - 老人信息、服务地址（电话可点击拨号 van-icon phone-o + tel: 链接）
   - 执行记录时间线：签到时间、完工时间、服务时长
3. views/staff/StaffProfileView.vue —— 服务人员个人页
   - 姓名、工号、岗位、评分、本月完成单量
   - 退出登录
4. 复用现有 LoginView，不要新建登录页

【路由】
在 MobileLayout 下新增：
- /staff/tasks（列表）、/staff/tasks/:id（详情）、/staff/profile
- 底部导航对 STAFF 角色显示三项：待服务 / 我的
- 老人/家属角色的底部导航保持原样，不要改

【接口复用，不要新造】
- 待接单列表：现有订单列表接口 + orderStatus=DISPATCHED 筛选
- 接单 / 拒单：POST /api/v1/orders/{id}/dispatch/accept 与 /reject
- 签到 / 完工：POST /api/v1/orders/{id}/execution/check-in 与 /submit
- 若现有列表接口对 STAFF 只返回本社区全部订单、无法筛「派给我的」，则在**前端按当前登录人过滤**不够安全，应在后端列表查询里增加可选参数 assignedToMe=true，仅对 STAFF 生效，按 order_dispatch 中 staff_id 对应本人过滤

【测试】
新增 StaffMobileIntegrationTest（后端角度验证接口契约，不测前端）：
- staff01 查询 assignedToMe=true 只返回派给自己的人员订单
- staff02 调用 staff01 订单的 accept → 403
- elder01 调用 accept → 403
- 前后端都通过 typecheck / build

完成标准：mvn test 全绿；两个前端 typecheck 与 build 通过；用 staff01 登录移动端能进 /staff/tasks，用 elder01 登录进不了。
禁止：改动 admin-web 已有机能；新增业务接口重复实现签到逻辑；在 localStorage 里存角色做前端判断（角色以 /auth/me 返回为准）。
```

---

## 任务 28：服务凭证（签到拍照 + 定位）

```text
【先粘贴任务 0 的全部约束】

背景：当前系统没有任何文件上传能力（全库无 MultipartFile）。服务签到时只有时间戳，出事时无法证明服务人员确实到过现场。本任务补上传能力与签到凭证。

【数据库变更，必须走 migration】
不要改 database/schema.sql 里已有 21 张表的定义，新建 database/migration/V3__add_execution_proof_columns.sql：
- ALTER TABLE service_execution_record ADD COLUMN check_in_photo_url VARCHAR(500) NULL COMMENT '上门签到照片访问路径'
- ALTER TABLE service_execution_record ADD COLUMN check_in_lng DECIMAL(10,7) NULL COMMENT '签到经度'
- ALTER TABLE service_execution_record ADD COLUMN check_in_lat DECIMAL(10,7) NULL COMMENT '签到纬度'
每列都要有 COMMENT 与默认值 NULL。同时在 database/migration/README.md 记录本次变更。

【后端：上传接口】
1. 配置类读取 app.upload.dir（application.yml 增加，默认 ./uploads，prod 用环境变量覆盖）
2. POST /api/v1/files/upload，权限：已登录即可（签到场景由 STAFF 调用）
3. **安全校验必须逐条实现，这是本任务的重点**：
   - 双白名单：扩展名 ∈ {jpg, jpeg, png, webp} **且** 探测到的真实图片格式（用 ImageIO.read 读取，读不出即拒绝）也在允许集合内。不允许 svg
   - 大小上限 5MB，同时配置 spring.servlet.multipart.max-file-size=5MB 兜底
   - 文件名由服务端生成 UUID + 原扩展名，**绝不使用客户端传来的 filename**（防 ../ 路径穿越）
   - 存储路径由服务端拼：{uploadDir}/{yyyyMMdd}/{uuid}.{ext}，构造前对最终路径做规范化并断言仍在 uploadDir 之下
   - 返回 {fileKey}，不要返回服务器绝对路径
4. GET /api/v1/files/{fileKey} 读取图片
   - **不允许**用 addResourceHandlers 把上传目录裸暴露（否则任何人猜到路径即可看他人照片）
   - 读取时校验：当前用户与该图片所属订单有权限关系（老人本人、已绑定家属、本社区 STAFF、ADMIN），否则 403
   - fileKey 用 UUID，不可枚举

【后端：签到接口扩展】
在 POST /api/v1/orders/{id}/execution/check-in 的请求体增加可选字段：checkInPhotoKey、lng、lat
- 照片为必填（服务凭证的意义就在此），缺失抛 BAD_REQUEST("请上传签到照片")
- 经纬度可选；传入时校验范围（lng -180~180，lat -90~90），越界抛 BAD_REQUEST
- 不实现地理围栏（老人档案没有坐标，无法比对），不要自造"距离校验"
- 落库写入三个新字段

【前端】
1. mobile STAFF 签到页（任务 27 的 StaffTasksView 内）：
   - van-uploader 调用摄像头（capture="environment"），最多 1 张
   - 上传成功后拿到 fileKey 再调签到接口
   - 用 navigator.geolocation 获取经纬度，5 秒超时或用户拒绝时**允许跳过定位但仍需照片**，并在界面提示"未获取定位"
2. 服务详情与家属侧订单详情展示签到照片：用 van-image + 后端 /api/v1/files/{key} 地址

【测试】
新增 FileUploadSecurityTest：
- 上传 .jpg 真图片 → 200，返回 fileKey
- 上传 .txt 改名为 .jpg（内容非图片）→ 400
- 上传 .svg → 400
- 上传超过 5MB → 400
- 文件名传 `../../evil.jpg` → 服务端生成的文件名不含路径成分，最终文件落在 uploadDir 内
- 未登录访问 /api/v1/files/{key} → 401
- elder02 访问不属于自己订单的照片 → 403
- 签到不传照片 → 400

完成标准：mvn test 全绿；typecheck/build 通过；真实上传一张照片后能在详情页看到。
禁止：用公开免费图床或第三方存储；把绝对路径写进响应；允许 svg；用客户端文件名落盘。
```

---

## 任务 29：订单超时自动处理（定时任务）

```text
【先粘贴任务 0 的全部约束】

背景：当前全库没有任何 @Scheduled，所有异常路径都靠人工盯。真实系统必须有超时兜底。本任务只补定时任务，不改已有业务流程。

【基础设施】
1. 在启动类或独立配置类上加 @EnableScheduling
2. 新增配置项（application.yml）：
   app.schedule.enabled: true
   app.schedule.review-timeout-hours: 24
   app.schedule.dispatch-timeout-hours: 2
3. 任务类用 @ConditionalOnProperty(prefix="app.schedule", name="enabled", havingValue="true")，便于测试与生产开关

【三个任务，全部要求幂等】
1. 审核超时提醒
   - 扫描 order_status = PENDING_REVIEW 且 create_time 早于 now - 24h 的订单
   - 动作：向该订单所属社区的 STAFF 写一条 sys_notification（notify_type='ORDER'，title="预约待审核超时提醒"），biz_id=订单 id
   - **不自动改订单状态**，只提醒（自动驳回会误伤真实业务）
   - 幂等：同一订单同一天只提醒一次，通过查询当日是否已存在同 biz_id + 同标题的通知来判断

2. 派单超时回退（这个要真的改状态）
   - 扫描 order_dispatch 中 dispatch_status = 'PENDING_ACCEPT' 且 dispatched_at 早于 now - 2h 的记录
   - 动作（同一事务内）：
     a. 该派单记录置 REASSIGNED，responded_at = now，reject_reason = '派单超时未响应'
     b. 释放在占排班：booked_orders - 1，若原为 FULL 则恢复 AVAILABLE（用条件更新，不要先查后改）
     c. 订单状态 DISPATCHED → PENDING_DISPATCH
   - 幂等：用 UPDATE ... WHERE dispatch_status='PENDING_ACCEPT' 条件更新，影响行数为 0 则跳过
   - 若订单已被人接单（状态已变），跳过并记日志，不要强行回退

3. 过期排班关闭（可选，最后做）
   - work_date < 今天 且 schedule_status = AVAILABLE 且 booked_orders = 0 → 置 OFF
   - 只在本社区范围内批量更新，单次最多处理 500 条

【实现要求】
1. cron 用可读表达式，例如每天 02:00、每 10 分钟。写在配置里，不要硬编码
2. **把业务逻辑抽成 public 方法**（如 reviewTimeoutScan()、dispatchTimeoutScan()），@Scheduled 方法只做调用与异常兜底。这样测试可以直接调方法，不用等真实时间
3. 每个任务：开始与结束各打一条日志（处理条数、耗时），异常捕获后用 log.error 记录，**不要让一个任务抛异常导致后续任务不执行**
4. 不要引入 Quartz、XXL-Job，用 Spring 自带 @Scheduled

【测试】
新增 ScheduledTaskIntegrationTest：
- **不要 sleep 等待**，直接构造数据后调用 public 扫描方法
- 造一条 create_time = now-25h 的 PENDING_REVIEW 订单 → 调用 reviewTimeoutScan() → 断言该社区 STAFF 收到 1 条通知；再调用一次 → 断言仍只有 1 条（幂等）
- 造一条 dispatched_at = now-3h 的 PENDING_ACCEPT 派单（排班 booked=1, status=FULL）→ 调用 dispatchTimeoutScan() → 断言：派单变 REASSIGNED、排班 booked=0 且 AVAILABLE、订单回 PENDING_DISPATCH
- 再调一次 dispatchTimeoutScan() → 断言无变化（幂等）
- 订单已被接单（ACCEPTED）时不回退
- 测试类加 @Transactional 回滚，避免污染种子数据

完成标准：mvn test 全绿；手动调用扫描方法能观察到日志输出与状态变化。
禁止：在定时任务里直接 new 线程或另起事务导致回滚失效；自动驳回/自动取消订单；引入额外调度框架。
```

---

## 权限收口任务（30）：区分社工与上门服务人员

> 这是补设计缺陷，不是加功能。改动小，但必须在做之前确认现有 65 个用例全绿，做完再跑一次对比。

```text
【先粘贴任务 0 的全部约束】

【背景，先理解再动手】
系统只有 4 个角色（ADMIN/STAFF/ELDER/FAMILY），其中 STAFF 同时承担两种职责：
- 社区社工：建档、审核、派单、排班、应急受理
- 上门护理员：接单、签到、执行记录、完工

后果：护理员账号（种子数据 worker01/user_id=7、worker02/user_id=8，均已在 service_staff 表建档）登录管理端后，可以审核订单、派单、修改老人档案——这些本应只有社工能做。

本任务用"接口级身份校验"收口，**不新增角色、不改权限表、不动前端路由**。

【现状确认，动手前必须逐项核对】
1. service_staff 表：id=1 对应用户 7（赵春梅）、id=2 对应用户 8（孙建华）、id=3 的 user_id 为 NULL（社工代建档案，不关联账号）
2. staff01（user_id=2）、staff02（user_id=3）**没有** service_staff 档案 → 他们是纯社工，校验不能误伤
3. admin 没有档案 → 管理员必须直接放行

【实现：新增一个公共校验组件】
在 com.yilin.elderlycare.common.security 下新建 StaffIdentityGuard：

- 注入 ServiceStaffMapper
- 方法 void assertSchedulerOnly(LoginUser loginUser)：
  · loginUser 为 null → 抛 BusinessException(UNAUTHORIZED)
  · 若角色包含 ADMIN → 直接 return（管理员放行）
  · 查询 service_staff 表中 user_id = loginUser.getUserId() 的记录数（MyBatis-Plus 会自动带 deleted=0，不要手写该条件）
  · 记录数 > 0 → 抛 BusinessException(FORBIDDEN, "当前账号为上门服务人员，无权执行调度类操作，请联系社区管理员")
- 加一个开关字段 app.security.segregate-worker-permissions，默认 true；为 false 时方法直接 return（便于线上出问题快速回退）。用 @Value 或独立的 @ConfigurationProperties 读取，不要硬编码

【接入点：只加这三处，不要扩散】
1. OrderReviewService 的审核方法（PUT /api/v1/orders/{id}/review）入口第一行
2. DispatchService 的派单方法（POST /api/v1/orders/{id}/dispatch，含改派逻辑）入口第一行
3. ElderProfileService 的新增与修改方法（POST /api/v1/elders、PUT /api/v1/elders/{id}）入口第一行

【明确不要加的地方】
- 接单 accept / 拒单 reject / 签到 check-in / 完工 submit：这些正是护理员该做的，加了就废了业务
- 订单与执行记录的查询接口：护理员要能查自己的单
- 排班、服务项目、应急受理：本次不处理，避免改动面过大（可在 README 或 docs 里注明为已知范围限制）

【测试】新建 WorkerPermissionSegregationTest
正向（必须拦住）：
- worker01 调审核 → 403，message 包含"服务人员"
- worker01 调派单 → 403
- worker01 调 POST /elders → 403
反向（绝对不能误伤）：
- staff01 调审核同一订单 → 200
- staff01 调派单 → 200
- staff01 调 POST /elders → 200
- admin 调上述任一接口 → 200
- worker01 对自己被指派的订单调 accept / check-in → 仍然 200（执行权限不受影响）
开关：
- 把 app.security.segregate-worker-permissions 置 false 后，worker01 调审核 → 200（验证回退开关有效）
测试类加 @Transactional 回滚，不污染种子数据。

【回归要求】
- 跑完整 mvn test，确认 65 个原有用例仍全绿。重点检查 ServiceOrderFullLoopTest：其中 staff01 负责审核与派单（无档案，应通过），测试内建的 worker_e2e 只做接单/签到/完工（有档案，但不应被影响）
- 如果原有用例因本次改动变红，先如实报告是哪一条、原因是什么，不要改测试断言迁就代码

【文档同步】
- docs/api-design.md：在 2.12 的审核与派单两行、2.7 的新增修改两行，说明后加"上门服务人员账号调用返回 403"
- docs/architecture.md：权限章节补一句"STAFF 角色内部按是否存在服务人员档案细分调度权限与执行权限"
- 在 docs/todo-checklist.md 记一条：本次未覆盖排班/服务项目/应急受理的同类校验，属于已知范围限制

禁止：新增角色、改 sys_role/sys_role_permission 数据、改前端路由与菜单、把校验加在接单与签到接口上。
```

---

## 缺陷修复任务（31）：管理端整页横向滚动，侧栏跟着横移

```text
【先粘贴任务 0 的全部约束】

本任务只修布局溢出缺陷，不改任何业务逻辑、不改路由、不改菜单结构、不动移动端。

【复现路径，先自己复现再改】
1. 启动 admin-web，用 admin 登录
2. 进入"订单管理"（表格列较多的页面），把浏览器窗口宽度缩到 1200px 左右
3. 现象：页面底部出现横向滚动条；拖动它时，**左侧导航栏跟着一起横向移动**
4. 进入"老人档案""服务人员"等列表页，现象相同

【根因，已定位，不要重新猜】
- `.admin-shell`（MainLayout.vue 第 389 行附近）使用 `min-height: 100vh` 且没有 overflow 约束
- `.admin-main`（第 622 行附近）只有 `flex: 1` 与 padding，**没有 overflow-x / overflow-y**
- 因此内容（宽表格）溢出后没有被裁剪，溢出量传导到 body，导致整页横向滚动；而 `.admin-sidebar` 是普通 flex 子项、不是 fixed/sticky，于是跟着横移

【修法：按下面的值改，不要另设计一套】
.admin-shell {
  display: flex;
  height: 100vh;          /* 原 min-height: 100vh 改为固定高度 */
  overflow: hidden;       /* 新增：整页不滚动 */
  background-color: var(--yilin-bg);
}

.admin-workspace {
  flex: 1;
  min-width: 0;           /* 已有，保留 */
  display: flex;
  flex-direction: column;
  height: 100vh;          /* 新增 */
  overflow: hidden;       /* 新增 */
}

.admin-main {
  flex: 1;
  min-width: 0;           /* 新增 */
  overflow-y: auto;       /* 新增：内容区纵向自滚 */
  overflow-x: auto;       /* 新增：横向滚动限制在内容区内 */
  padding: 20px 24px;
  box-sizing: border-box;
}

【必须一并检查的三处副作用，改完逐项确认】
1. **吸顶失效**：改成内容区内部滚动后，原先依赖 window 滚动的 `position: sticky`（顶栏、表头、工具栏）可能失效。若 `.admin-header` 需要始终可见，把它保持在 `.admin-workspace` 的固定区域（不要放进 `.admin-main` 内），或在 `.admin-main` 内用 `position: sticky; top: 0; z-index: 2` 并确认父级没有 `overflow: hidden` 阻断
2. **双滚动条**：改完后如果内容区出现"外层一个、内层一个"两条纵向滚动条，说明某层多加了 overflow，逐层排查 `.admin-shell` / `.admin-workspace` / `.admin-main`
3. **高度塌陷**：`height: 100vh` 后，空数据页面（如空列表）必须仍然撑满可视区、背景色连续，不能出现下方留白露出 body 底色

【逐页验证清单，不能只看一个页面】
依次打开并确认「无整页横向滚动、侧栏不动、无双重滚动条、无高度塌陷」：
运营看板、老人档案、服务项目、服务人员、技能字典、排班管理、订单管理、待办服务、应急事件、操作日志、角色权限、用户管理、个人资料
另需检查三类浮层：订单详情抽屉、推荐派单抽屉、新增/编辑弹窗（浮层不能因父级 overflow 被裁剪或错位）

【验收标准】
1. 窗口缩到 1024px，打开订单管理，横向滚动条只出现在内容区（`.admin-main` 内）
2. 拖动该滚动条时，左侧导航栏位置完全不动
3. 侧边栏折叠（点顶部收起按钮）到 64px 后，上述行为仍成立
4. 打开任一新增弹窗，弹窗完整显示、不被裁切、垂直居中
5. 18 个管理端页面逐一目视检查通过

【不要做】
- 不要改移动端 `MobileLayout`（它的滚动是正常行为）
- 不要顺手调整配色、字号、间距、图标
- 不要为了"更容易修"去改 DOM 层级或删掉 header 区域
- 不要给 `.admin-main` 加 `overflow: hidden`（那会把宽表格直接裁掉，用户看不到后面的列）

完成后报告：改了哪几处 CSS、18 个页面的检查结果、是否出现 sticky 失效及如何处理。
```

---

## 任务 32：管理端视觉统一与看板升级（组件化 + 刻度 + 首屏）

```text
【先粘贴任务 0 的全部约束】

**前置条件：任务 31（整页横向滚动修复）已完成并验收通过。** 本任务在同一批文件上改样式，若 31 未做，滚动缺陷会被互相掩盖。

本任务只做视觉与结构统一，**不改任何业务逻辑、不改接口调用、不改路由与菜单、不改表格字段与列**。移动端完全不动。

【背景：现状与要解决的问题】
- 管理端 18 个页面里，列表页结构高度相似但**靠复制粘贴维持**：同为容器，一处写 `<section class="toolbar-card yilin-card">`、一处写 `<div class="yilin-card toolbar-card">`；搜索框宽度一处 220px、一处 230px，全部硬编码在模板里
- 已有主题变量（theme.css 的 `--yilin-*`）但缺少间距与字号刻度，页面内大量写死 `padding: 20px 24px`、`font-size: 13px`
- 运营看板是答辩演示第一屏，但目前视觉平实，缺少层次

【步骤 1：抽三个最小公共组件】
在 frontend/admin-web/src/components/ 下新建（若目录不存在则创建）：

1. `PageContainer.vue`
   - 作用：页面最外层容器，统一内边距与区块间距
   - props：`title?: string`（页面标题，可选）、`description?: string`（副标题，可选）
   - 默认插槽放内容；有 title 时渲染统一的标题区（标题 + 副标题 + 右侧操作插槽 `actions`）
   - 内部只用现有 CSS 变量，不要新造视觉风格

2. `FilterCard.vue`
   - 作用：列表页顶部筛选卡
   - 默认插槽放筛选控件；具名插槽 `actions` 放右侧按钮组
   - 统一：控件高度 32px、标签与控件间距、按钮组右对齐、窄屏时自动换行（`flex-wrap: wrap`）

3. `DataTableCard.vue`
   - 作用：列表页表格卡，封装 el-table 与分页
   - props：`loading: boolean`、`total: number`、`pageNum: number`、`pageSize: number`、`emptyText?: string`
   - emits：`update:pageNum`、`update:pageSize`
   - 默认插槽放 el-table-column；内部统一：loading 骨架、空态文案、分页器位置（右对齐）、表格高度自适应
   - **只封装结构与样式，不封装业务**：不要接管数据请求、不要内置筛选逻辑

【组件抽象的红线】
- 三个组件加起来不超过 300 行，做不成就说明抽象过度，退回只做 PageContainer
- 不要为"通用性"加一堆用不上的 props
- 不要改造 el-table 的行为（排序、选择、展开行保持原样）

【步骤 2：统一间距与字号刻度】
1. 在 frontend/admin-web/src/styles/theme.css 的 `:root` 中补充刻度变量（数值按现有页面实际使用归纳，不要凭空定一套）：
   --yilin-space-1: 4px;  --yilin-space-2: 8px;  --yilin-space-3: 12px;
   --yilin-space-4: 16px; --yilin-space-5: 24px; --yilin-space-6: 32px;
   --yilin-font-xs: 12px; --yilin-font-sm: 13px; --yilin-font-base: 14px;
   --yilin-font-lg: 16px; --yilin-font-xl: 20px;
   --yilin-radius-sm: 6px; --yilin-radius-md: 10px; --yilin-radius-lg: 14px;
2. 把 18 个页面里写死的 padding / margin / font-size / border-radius **替换为上述变量**（同类值统一映射，不要逐个改数值造成视觉跳变）
3. **不要改**：侧栏 220px/64px、顶栏 60px、表格行高、按钮尺寸——这些是布局骨架，改了会连带影响任务 31 的滚动行为

【步骤 3：运营看板视觉升级（只改 DashboardView.vue）】
1. KPI 卡：加图标、数值层级（数值 28px 加粗、标签 13px 次要色）、卡片微阴影与 1px 边框，四张卡保持等高
2. 数值变化用 CSS transition 做轻量过渡，**不要引入 countUp、animate.css 等任何新依赖**
3. 图表统一配色：主色 `#0f766e` 系，辅助色从现有 `--el-color-primary-light-*` 取，不要出现默认 ECharts 蓝
4. 图表开启 `animation` 与 `grid` 内边距调整，坐标轴文字统一 12px 次要色
5. 待办列表：状态用色标区分（待审核橙、待派单蓝），条目 hover 有背景变化
6. 保持现有数据结构与接口调用不变，只改模板与样式

【验收：必须逐项做，不能只看首页】
1. `npm run typecheck` 与 `npm run build` 均通过
2. 18 个管理端页面逐一打开，确认：无控制台报错、无双重滚动条、无元素错位、筛选卡与表格卡间距一致、空数据页面布局不塌陷
3. 侧边栏折叠到 64px 后，页面内容不错位
4. 打开订单详情抽屉、推荐派单抽屉、新增/编辑弹窗，确认浮层不被裁切
5. 运营看板截图（1440×900）与改造前对比，说明提升了哪几点

【不要做】
- 不改任何业务字段、表格列、表单项、按钮文案
- 不改路由、菜单名称与顺序
- 不改移动端 frontend/mobile-web
- 不引入任何 npm 依赖（含图标库、动画库、图表封装库）
- 不重写页面逻辑，不"顺手优化"接口调用

【交付报告】
新建了哪些组件、哪些页面替换了容器、刻度变量替换了多少处硬编码、看板改了哪几点、18 个页面检查结果、typecheck/build 结果。
```

---

## 任务 33：服务人员出发与到达留痕（方案 A）

```text
【先粘贴任务 0 的全部约束】

【本任务做什么，不做什么】
做：服务人员点"出发"记录时间与位置 → 到达签到时记录到达时间 → 计算路程耗时 → 向老人与已绑定家属推送通知 → 三端可见。
不做：不做地图、不做轨迹、不做持续定位、不做 WebSocket、不做"预计 X 分钟到达"的时长预测（没有真实路程数据，预测就是编造）。

【合规前提，写进代码注释与文档】
行踪轨迹属敏感个人信息。本功能只记录**服务订单执行期间的两个工作节点**（出发、到达），不采集服务中与下班后的位置，不存轨迹点序列。所有位置字段允许为空（用户拒绝授权定位时应正常走完流程）。

【数据库变更，走 migration，不改 schema.sql】
新建 database/migration/V5__add_order_departure_columns.sql：
ALTER TABLE service_order
  ADD COLUMN depart_time DATETIME NULL COMMENT '服务人员出发时间',
  ADD COLUMN depart_lng DECIMAL(10,7) NULL COMMENT '出发位置经度（可选）',
  ADD COLUMN depart_lat DECIMAL(10,7) NULL COMMENT '出发位置纬度（可选）';
位置信息放在订单维度，**不要动 service_execution_record**：该表有 uk_exec_order 唯一键，在签到时才创建，若为出发提前插入会破坏既有签到的"已存在则拒绝"逻辑。

【后端接口】
1. POST /api/v1/orders/{id}/depart 出发
   - 权限 order:execute
   - 请求体可选：lng、lat（前端拿不到定位时允许不传）
   - 校验顺序：订单存在 → 状态必须为 ACCEPTED（否则 CONFLICT("订单未接单，无法出发")）→ 当前用户对应的 service_staff 必须是该订单的被指派人员（复用 ExecutionRecordService 里已有的归属校验逻辑，抽公共方法，不要复制）→ 已存在 depart_time 则直接返回当前值（幂等，不报错）
   - 写入 depart_time=now、depart_lng/lat
   - 经纬度传入时校验范围（lng -180~180、lat -90~90），越界 BAD_REQUEST
   - 写通知（见下）

2. 扩展现有 POST /api/v1/orders/{orderId}/execution/check-in
   - 不改现有请求参数与照片必填规则
   - 签到成功后，若该订单存在 depart_time：在一个事务内往通知表写"已到达"通知；路程耗时在查询时计算，不落库

3. 查询侧：在 OrderDetailVO 增加 departTime、checkInTime、travelMinutes 三个字段
   - travelMinutes = checkInTime - departTime 的分钟数（取整），任一为空则返回 null
   - 不要新增独立接口，复用 GET /api/v1/orders/{id}

【通知内容，文案不要编造时长】
- 出发："服务人员已出发前往，请留意上门服务"
- 到达："服务人员已到达，即将开始服务"
- notify_type = 'ORDER'，biz_id = 订单 id
- 接收人：该老人的登录账号（elder_profile.user_id，非空时）+ 该老人的全部已审批家属（family_relation 中 bind_status='APPROVED' 的 family_user_id），去重后批量插入
- 若订单由家属代下，下单人也应收到（去重时合并）
- 通知写入失败不能让主流程回滚（用 try-catch 包住并 log.error），位置留痕比通知重要

【前端】
1. mobile STAFF 任务详情（StaffTaskDetailView.vue）
   - 订单为 ACCEPTED 且未出发时，显示主按钮"我已出发"（高 54px，符合适老化）
   - 点击调用 depart 接口，成功后就地变为"已出发 HH:mm"，按钮禁用
   - 已签到时显示"已到达 HH:mm · 路程 X 分钟"
   - 定位权限被拒绝时：仍允许出发，界面提示"未获取位置，仅记录时间"
2. mobile 老人/家属订单详情（OrderDetailView.vue）
   - 在服务进度中新增两个节点：已出发、已到达（时间来自接口，无则灰显）
   - 进度条顺序：已接单 → 已出发 → 已到达 → 服务中 → 待确认 → 已完成
3. admin 订单详情抽屉
   - 显示出发时间、到达时间、路程耗时三行；为空显示 "-"

【测试】新建 OrderDepartureIntegrationTest
- 未接单（PENDING_DISPATCH）时出发 → 409
- staff02 对 staff01 被指派的订单出发 → 403
- 被指派人员出发 → 200，departTime 非空
- 同一订单重复出发 → 200 且 departTime 不变（幂等）
- 出发后查订单详情 → departTime 有值、travelMinutes 为 null
- 签到后查订单详情 → travelMinutes 为数字且 >= 0
- 出发后：老人账号收到 1 条通知；已绑定家属各收到 1 条；未通过审核的家属收不到
- 经纬度传 200 → 400
- 不传经纬度 → 仍能成功出发

【文档同步】
- docs/api-design.md 2.12 增加 depart 接口，check-in 说明补一句"若已出发则计算路程耗时"
- docs/database-design.md 补 V5 三列
- docs/architecture.md 服务记录一行补"出发/到达节点留痕"

禁止：引入任何地图 SDK；新增轨迹表；做定时上报；把位置字段设成必填；预测到达时长；改动 service_execution_record 表结构。
```

---

## 任务 34：移动端默认大字版改造

```text
【先粘贴任务 0 的全部约束】

本任务只改移动端 frontend/mobile-web，不动管理端、不改后端、不改业务逻辑与接口。

【动手前先读这四个文件，摸清现状】
1. src/styles/elder-theme.css —— 现有 `--elder-scale-small/body/title/hero` 四档刻度（15/17/20/24px）、`--van-font-size-*`、`--van-button-large-height: 54px`
2. src/layout/MobileLayout.vue —— 已有「大字版/标准字」切换按钮，状态在 authStore.largeText
3. src/stores/auth.ts —— largeText 的持久化方式
4. src/styles/elder-theme.css 里的 `.touch-target` 与 focus 样式（当前最小触控 48px）

【目标 1：默认即大字版】
把默认档位从「标准」改为「大字」，并按下表提升整体刻度（数值是目标值，不要更小）：

| 语义 | 当前 | 目标 |
|---|---|---|
| 正文 body | 17px | **20px** |
| 标题 title | 20px | **24px** |
| 主视觉 hero | 24px | **28px** |
| 辅助 small | 15px | **17px** |
| 大按钮高度 | 54px | **60px** |
| 最小触控区 | 48px | **56px** |

要求：
- 修改 `--elder-scale-*` 与 `--van-font-size-*` 的默认值即可，**不要在 39 个页面里逐个改 font-size**
- **不保留字号选择**：固定单一「大字」档（下方目标值即最终值），不设「标准 / 超大」切换按钮，也不保存任何字号档位（localStorage 不存字号）；任务 36 负责清理已有的切换代码，若未先执行则本任务直接按此实现、不要新增切换

【目标 2：提高对比度】
按 WCAG 2.1 AA 校验（正文 ≥ 4.5:1，大字 ≥ 3:1）：
- 正文主色 `--elder-text-primary` 保持 `#111827`（已足够深）
- 次要文字 `--elder-text-secondary` 由 `#374151` 加深至 `#1f2937`
- 弱化文字 `--elder-text-muted` 由 `#6b7280` 加深至 `#4b5563`（原值在白底约 4.9:1，偏临界）
- 危险色 `--elder-urgent` 保持 `#dc2626`，但其**文字**不得用于小号文本，按钮底色用 `#b91c1c`
- 品牌色 `#0f766e` 作为正文文字时仅可用于 ≥ 20px 的大字（18px 以下改用 `#0f5f59`）
改完在 CSS 注释里写明每组配色的对比度数值，便于论文引用。

【目标 3：放大后不能破版】
字号整体放大约 18%，逐页检查以下高风险位置，必须仍然单行不溢出、不遮挡：
- 底部导航四项文字（`MobileLayout` 底部栏）
- 首页服务分类宫格（图标 + 两字标签）
- 订单列表卡片的「状态标签」与金额
- 预约页的日期/时段快捷按钮组
- 表单 label 与输入框（Vant field 的 label 宽度要随之调整）
- 弹窗（`van-popup`）高度不超过视口，内容可滚动
如某处因放大溢出，**改该处的布局（换行、缩短标签、图标与文字上下排）**，不要为了不溢出把字号改小。

【绝对不能做的事】
- 不改任何业务接口调用、不改路由与权限、不改数据字段
- 不为了塞下大字号而缩小字号或隐藏功能入口
- 不引入新依赖、不改 Vant 组件库版本

【验收：逐条手动确认】
1. `npm run typecheck` 与 `npm run build` 通过
2. 用 elder01 登录，界面默认即为大字（正文 20px、标题 24px、大按钮 60px）
3. 底部导航四项、首页服务宫格、订单卡片状态标签、预约页按钮组、表单 label 均无溢出、无换行错位
4. 任一弹窗（预约确认、评价提交）高度不超过视口且内容可滚动
5. 页面无任何字号切换入口（顶栏无按钮、无选择器）；清空 localStorage 后重新登录仍为固定大字
6. Chrome DevTools 的 Lighthouse Accessibility 跑一次，无障碍得分不低于改版前
7. 抽查 3 个页面正文，用取色工具确认对比度 ≥ 4.5:1

【交付报告】
改了哪些 CSS 变量、10 个移动端页面走查结果、哪些页面因放大调整了布局（列出文件名与调整方式）

```

---

## 任务 35：老年端与家属端差异化（两套信息架构）

```text
【先粘贴任务 0 的全部约束】

**先完整阅读 `docs/mobile-port-differentiation.md`**：里面有审查结论、六维度差异定位、目标信息架构、逐文件调整清单、文案对照表。本提示词是该文档的执行版，两者冲突时以本文为准。

【不可越界】
- 只改 `frontend/mobile-web`；**不改后端任何代码、不改接口、不改权限码、不改 Data Scope**（后端已按角色过滤，本任务只是前端信息架构与文案）
- **不新增任何后端接口**。FAMILY 总览只用现有：`GET /orders`（多老人按 elderId 分组）、`GET /notifications/unread-count`、现有绑定列表接口；取不到就不显示，不造接口
- **不削弱老年端**：ELDER 的大字、大按钮、一键求助大入口、所有现有可用功能保持原样（不得因本次改版缩小字号、隐藏入口或增加层级）
- 角色判断用 `authStore` 的 `roles.includes(RoleCode.FAMILY)` 判断是否家属视角；不要只读 `userType` 字符串
- 不引入新依赖

【步骤 1：布局层给根元素加端口标记】
`layout/MobileLayout.vue`：
- 计算 `port`：`FAMILY` → `'family'`，其余（ELDER）→ `'elder'`
- 端口标记用 **`document.documentElement.dataset.port`**（html 根，由任务 36 设置）；本任务直接读取/沿用，不要只写在局部 div（Vant popup 会 teleport 到 body，局部变量覆盖不到）
- 底部导航按 port 渲染两套（**ELDER 保持现状不变**）：
  · ELDER：首页 `/home`、服务 `/services`、订单 `/orders`、我的 `/profile`
  · FAMILY：总览 `/home`、预约 `/booking`、记录 `/orders`、我的 `/profile`
- FAMILY 的 tab 文案/图标见下方文案对照；tab 点击路由不变（复用同一页面，页面内再按角色分叉）

【步骤 2：首页按端口分叉（HomeView）】
ELDER：**完全保留现有首页**（一键紧急求助大按钮 + 我要预约 + 服务推荐 + 精选服务），不要增删改。
FAMILY：改为「家人总览」视图（新建同文件内的 family 分支或抽 `views/FamilyHomeView.vue`，路由仍指向 `/home`）：
- 顶部一句提示（如"随时看看家人今天的情况"）
- 每张绑定老人卡：头像/姓名/关系（只显示现有接口能拿到的字段，没有就只显示姓名）、**进行中订单数**、**待确认数**、最近一条通知时间（能拿到才显示）
- 卡片内按钮：「为 TA 预约」→ `/booking?elderId=...`；「看记录」→ `/orders?elderId=...`
- 无任何绑定老人时：空态「还没有绑定家人」+ 按钮「去绑定」（跳 `/family-bind`）
- 顶部若有未读紧急事件/通知，用现有未读数接口显示一行提醒（不要造新通知类型）
- **FAMILY 的首页不放"一键紧急求助"大按钮**（紧急上报由老人端主责；家属入口放"紧急情况上报（家人）"在"我的"或记录页，保留可达即可）

【步骤 3：预约页按端口分叉（BookingView）】
- ELDER（或书签/本人视角）：**隐藏"选择老人"控件**，直接取本人 `elderId`（如果接口返回数组恰含本人；若返回空则显示引导"请先完善档案"而不是死空白）；标题改「我要预约」；保留时段快捷按钮、默认地址带出
- FAMILY：顶部固定一条「正在为 **{老人姓名}**（{关系/或省略}）预约 · 切换」；点击切换弹出现有老人选择列表；**记住上次选择（localStorage，key 带 userId）**；无绑定时保留现有空态引导，不崩
- 其余表单字段与提交逻辑不动

【步骤 4：列表/个人中心/绑定入口的差异化】
- `OrderListView` 标题按端口：ELDER「我的订单」，FAMILY「服务记录」；FAMILY 顶部加"全部家人 / 某老人"筛选条（用已有 `elderId` 查询参数）；ELDER 不显示该筛选
- `ProfileView`：ELDER **不显示「家属绑定」入口**（现在 ELDER 也能进 FamilyBindView，本次在 ELDER 侧隐藏该入口，路由可保留）；FAMILY 显示「我的绑定」与「紧急情况上报（家人）」，并去掉与「服务记录」重复的入口
- `FamilyBindView`：ELDER 直接访问时仍可用（不破坏现有能力），但不在任何导航暴露；FAMILY 正常
- 全局文案按 `docs/mobile-port-differentiation.md` 的「文案对照」表替换：ELDER 保持第一人称；FAMILY 不出现「我的订单/我要预约/一键紧急求助」这类本人视角词，统一用「服务记录 / 为家人预约 / 紧急情况上报（家人）」
- 底部导航 ELDER 的「服务分类」保留原名；FAMILY 不设独立"服务分类" tab（服务需要时从预约流程进入或从总览卡片 → 选服务）

【步骤 5：视觉分叉（用作用域覆盖，不重做主题）】
`family-theme.css` 由任务 36 创建（含 FAMILY 标准字号变量覆盖）；**若已存在就追加，不要重建、不要覆盖其字号变量**；本任务只在其后追加：
- 信息密度与状态色标差异（多列/双列老人卡、状态色标变量）；字号档位沿用任务 36 的标准档，**不要重复定义字号**
- 引入状态色标变量（进行中/待确认/已完成/紧急），在订单与总览卡片使用
- **禁止**在 `elder-theme.css` 的全局规则上调小任何字号；ELDER 仍走现有大字体系
- 不改管理端任何 CSS

【步骤 6：不破版检查（字号/布局约束仍生效）】
两端口在 360/390/430 宽度下都要无横向滚动、无文字溢出、底部 tab 4 项不挤；ELDER 侧所有交互控件触控 ≥56px 的规则不得被本次覆盖。

【验收：两个账号分别走查，逐条记录】
1. `npm run typecheck` 与 `npm run build` 通过
2. elder01 登录：底部为 首页/服务/订单/我的；首页仍有一键求助+我要预约+服务推荐；点"我要预约"**看不到"选择老人"步骤**；"我的"里**没有家属绑定入口**；订单页标题"我的订单"且无老人筛选
3. family01 登录：底部为 总览/预约/记录/我的；首页为家人总览卡（能看到绑定老人与状态数）；点"为 TA 预约"进入预约页，顶部显示"正在为 XX 预约"且可切换；切换后刷新仍记住上次选择
4. family01 的"记录"页标题"服务记录"，可切"全部家人/单老人"
5. family01 的"我的"有"我的绑定"与"紧急情况上报（家人）"；无重复入口
6. 两个角色在 360px 宽度下无横向滚动；ELDER 的大按钮仍 ≥56px、大字样式未被覆盖
7. 新 FAMILY 账号（无绑定）进入首页 → 看到"还没有绑定家人"+ 去绑定，不白屏不报错
8. 不出现两端口仍共用"我的订单"等完全相同文案的情况（按文案对照表核对）

【交付报告】
新增/改动文件清单、两套导航与页面分支的实现方式（是否新增 FamilyHomeView）、文案替换对照结果、未绑定空态处理、360px 走查结果。
```

---

## 任务 36：移除字号切换；ELDER 固定大字、FAMILY 标准字号（html 级 data-port 分档）

```text
【先粘贴任务 0 的全部约束】

现状：任务 34 把整个 mobile-web 改为默认大字（body 20px）并保留「超大字体 / 恢复默认」切换（`fontLevel: 'default' | 'xlarge'`、`FONT_LEVEL_KEY`、顶栏 `font-toggle-btn`、`App.vue` 的 `is-xlarge-text`）。
本次要求：**删除所有字号切换；ELDER 固定大字；FAMILY 用标准字号**——两档按角色自动分，不给用户任何选择。

【步骤 1：html 级端口标记（必须放 documentElement，不能只用局部 div）】
- `src/stores/auth.ts`：新增 computed `port`（`FAMILY` → `'family'`，其余 `'elder'`，判断走 `roles.includes(RoleCode.FAMILY)`）
- 在 `fetchCurrentUser` 成功、`clearSession`、初始化处同步 `document.documentElement.dataset.port = port.value`（退出时置 `'elder'` 或移除）
- 必须写在 html 上：Vant 的 popup / toast / dialog 会 teleport 到 body，写在 `.mobile-layout` 的 `data-port` 覆盖不到它们

【步骤 2：FAMILY 标准字号（只覆盖变量，不改任何页面）】
新建 `src/styles/family-theme.css`，在 `main.ts` 引入（放在 `elder-theme.css` 之后）：
:root[data-port="family"] {
  --elder-scale-small: 0.9375rem;   /* 15px 标准档 */
  --elder-scale-body: 1.0625rem;    /* 17px */
  --elder-scale-title: 1.25rem;     /* 20px */
  --elder-scale-hero: 1.5rem;       /* 24px */
  --van-font-size-sm: 0.9375rem;
  --van-font-size-md: 1.0625rem;
  --van-font-size-lg: 1.1875rem;
  --van-button-large-height: 54px;
  /* 触控变量按 elder-theme.css 实际变量名覆盖为 48px */
}
- 替标准档一：body 17 / title 20 / hero 24 / small 15 / 按钮 54 / 触控 48
- 写之前先 grep `elder-theme.css` 里所有数值化 `--elder-*` 变量，除字号外的触控/间距类一并按标准档覆盖
- **不要改 `elder-theme.css` 的默认值**（ELDER 仍走大字档：body 20 / title 24 / hero 28 / small 17 / 按钮 60 / 触控 56）

【步骤 3：删除字号切换代码（清理任务 34 遗留）】
1. `stores/auth.ts`：删 `FontLevel`、`FONT_LEVEL_KEY`、`LEGACY_LARGE_TEXT_KEY`、`readFontLevel`、`fontLevel`、`isExtraLargeText`、`setFontLevel`、`toggleExtraLargeText`；`topbarOffset` 固定 72；加入步骤 1 的 `port`
2. `layout/MobileLayout.vue`：删顶栏 `font-toggle-btn`（模板、@click、样式）及对 `isExtraLargeText` / `toggleExtraLargeText` 的引用
3. `App.vue`：删 `is-xlarge-text` 动态类及依赖
4. `elder-theme.css`：若有 `.is-xlarge-text` 覆盖块，删除
5. 全局 grep `largeText|ExtraLarge|xlarge|FONT_LEVEL|fontLevel|font-toggle|超大字体|恢复默认` → 0（说明性注释"按角色自动分档、无切换"不算）

【不要做】
- 不改 ELDER 的默认大字刻度与布局/按钮/卡片
- 不改管理端、后端
- 不加依赖
- **不要用 localStorage 存字号档位**（档位由角色决定，不是用户偏好）

【验收】
1. `npm run typecheck` 与 `npm run build` 通过
2. elder01 登录：无字号按钮；正文 20px；弹窗（如预约确认）文字也是大字
3. family01 登录：无字号按钮；正文 17px；弹窗/toast 也是标准字号（验证 teleport 到 body 后仍生效）
4. 退出 family01 后用 elder01 登录，字号自动切回大字（不残留 family 覆盖）
5. 全局 grep 无切换残留；localStorage 无 `FONT_LEVEL` 键
6. 360px 下两端口均无溢出；ELDER 按钮 ≥56px / FAMILY 按钮 54px

【文档】
- docs/mobile-port-differentiation.md 视觉行已写明 FAMILY 标准字号；若实现与文档冲突，以文档为准
```

---

## 任务 37：管理端双视角区分（ADMIN 平台治理 / DISPATCHER 社区运营）

```text
【先粘贴任务 0 的全部约束】

**先读 `docs/pc-port-differentiation.md`**：审查结论、六维度定位、两套信息架构、逐文件调整清单、文案对照表。本提示词是执行版；冲突时以本文为准。

【只改 frontend/admin-web；不改后端、不改权限码、不改 Data Scope、不改移动端】
- 角色判断：`authStore.user.roles.includes(RoleCode.ADMIN)`；一个账号同时有 ADMIN 与 DISPATCHER 时按 ADMIN 视角
- 不删旧路由 `/dashboard`（ADMIN 仍可访问它作为"全社区监管"看板）
- 不弱化 DISPATCHER 对"本社区业务"的任何现有能力（只是重命名与重分组）
- 不改 `theme.css` 的全局主色；视觉分叉用作用域变量覆盖
- 不引入新依赖

【步骤 1：角色标记与顶栏身份徽标】
1. `layout/MainLayout.vue` 根元素加 `:data-role="isAdmin ? 'admin' : 'dispatcher'"`
2. 顶栏身份区（`user-role` + `community-pill` 一带）改为**身份徽标**：
   - ADMIN：`🛡 平台管理员 · 全平台`
   - DISPATCHER：`📍 社区调度员 · {communityName}`
   - 字号 ≥13px 加粗（目前 12px 弱化色，几乎看不见）
3. 顶栏副标题（brand-sub）：ADMIN 显示「平台管理后台」，DISPATCHER 显示「社区调度工作台」

【步骤 2：落地页与路由（核心）】
1. 新增 `views/PlatformOverviewView.vue`（路由 `/platform`，`meta: { title: '平台总览', permission: 'dashboard:view', requiresAuth: true }`）
   - 数据用现有 `GET /dashboard/overview`（不要新接口）：用户数 / 角色数 / 社区数 / 角色分布 / 最近操作日志
   - 加三个快捷入口：用户管理、角色权限、操作日志
2. 根重定向（`/` 的 redirect 以及登录成功后的 `defaultRoute`）按角色：
   - ADMIN → `/platform`
   - DISPATCHER → `/dashboard`
   - 不要写死 `/dashboard`；改在路由守卫或登录跳转处按角色计算
3. `/dashboard` 保留：DISPATCHER 看到「社区工作台」（`/dashboard/business`）；ADMIN 访问 `/dashboard` 时按「全社区监管」渲染（含 communityComparison，沿用现有逻辑）
4. DISPATCHER 直接访问 `/platform` → 重定向回 `/dashboard`（前端路由 guard 判断，不依赖后端 403）

【步骤 3：DashboardView 按角色分叉 + 文案】
- `tasks`/标题等文案按角色：
  · ADMIN：页面标题「平台运行概况」；保留"社区对比"板块
  · DISPATCHER：页面标题「本社区今日运营」；**不渲染社区对比**（原本靠后端不返回字段来隐藏，改为显式 `isAdmin` 判断 + 字段判断双重）
- 顶部增加"今日待办"区（DISPATCHER）：待审核 / 待派单 / 待确认 / 待受理应急 四个数字入口，点进对应列表（用现有 list 接口的 total 或看板已有字段；取不到就不显示，不造接口）
- ADMIN 的 `/platform` 与 `/dashboard` 都不显示"今日待办"

【步骤 4：侧栏分组与菜单顺序】
在 `MainLayout.vue` 菜单构建处，按 `data-role` 给分组标题换名（路由 meta 的 group 不变，仅在展示层映射）：
- ADMIN：
  · 原「养老业务」→ 「社区监管」
  · 原「系统管理」→ 「平台治理」
  · menu 顺序：平台治理组（平台总览 `/platform` 置于最前，其次 用户管理/角色权限/操作日志）、社区监管组（运营概览 `/dashboard` 为首，其余 老人档案 … 应急事件）
- DISPATCHER：
  · 原「养老业务」→ 「本社区业务」
  · 不显示「系统管理」（按现状权限过滤即可，确认不会出现空分组头）
  · 最上方加「工作台」分组：社区工作台 `/dashboard`（用现有 dashboard 路由，仅改展示名为"社区工作台"）
- 分组头若过滤后为空 → 不渲染

【步骤 5：视觉分叉（作用域覆盖，不重做主题）】
新增 `src/styles/role-theme.css`（在 `main.ts` 引入，放在 theme.css 之后）：
- `[data-role="admin"]`：侧栏深色（背景 `#0f1e3a` 系，文字浅色）、顶部一条深蓝识别条、选中项高亮为深蓝；顶栏品牌色不变
- `[data-role="dispatcher"]`：保持现有青绿主题，不做覆盖
- 只覆盖变量/局部选择器，**不要**在全局改 `--el-color-primary`；确保文字对比度仍达 AA（深色侧栏文字 ≥ 4.5:1）
- 侧栏深色后，折叠态（64px）与展开态（220px）都要正确

【步骤 6：登录页与错误页文案】
- `LoginView.vue` 登录表单下方加一行说明：「管理员与社区调度员使用同一入口，登录后按账号自动进入对应工作台」
- 403/无权限提示：ADMIN 访问业务页正常；DISPATCHER 访问 `/system/*` 或 `/platform` 时提示「该功能仅平台管理员可用」；「该数据属于其他社区」保持
- 危险操作（禁用账号、删除角色、删除用户）确认文案加「该操作影响全平台」，与 DISPATCHER 的业务确认区分（仅文案，行为不变）

【验收：两个账号分别走，逐条记录】
1. `npm run typecheck` 与 `npm run build` 通过
2. admin 登录：落地 `/platform`（平台总览，显示社区/用户/角色数与最近日志与 3 个快捷入口）；侧栏为「平台治理 / 社区监管」；顶栏徽标「🛡 平台管理员 · 全平台」；`/dashboard` 可见社区对比
3. staff01（DISPATCHER）登录：落地 `/dashboard`（社区工作台，标题「本社区今日运营」）；侧栏为「工作台 / 本社区业务」，**无系统管理**；顶栏徽标「📍 社区调度员 · 阳光社区」；**无社区对比板块**
4. staff01 直接输入 `/platform` 与 `/system/users` → 被拦截并提示文案（不白屏、不停留在空页）
5. staff01 的侧栏/页面仍为青绿主色；admin 为深蓝侧栏（分叉生效）；admin 的移动端不受影响
6. admin 退出、staff01 登录后 `data-role` 与徽标正确切换（不残留）
7. 折叠侧栏（64px）两角色均不破；桌面 1280px、1440px 无布局溢出
8. DISPATCHER 的"今日待办"数字与对应列表 total 一致（抽查一个）
9. 18 个管理端页面在 admin 视角下均能正常打开（未被新分组/主题弄坏）

【交付报告】
新增/改动文件清单、落地页与分组映射表、深色侧栏对比度检查、两账号走查结果、`/platform` 与 `/dashboard` 的权限守卫位置说明。
```

---

## 任务 38：上门服务人员工作台补全（排班 / 消息 / 历史 / 服务须知）

```text
【先粘贴任务 0 的全部约束】

【背景】
WORKER（上门服务人员）移动端目前只有 3 个页面（我的待服务、任务详情、我的），底部导航 2 项（待服务 / 我的）。
后端已经给了 WORKER 权限：`staff:schedule:list`、`notification:view`、`order:view`、`order:execute`，
其中排班查询与订单查询都已在 Service 层按登录身份收口（WORKER 只看到本人排班 / 本人被派订单，忽略前端传入的 staffId），**但前端没有入口**。
本任务只改 `frontend/mobile-web`，**不改后端、不改权限码、不改数据范围**。

【先验证一件事（决定历史 tab 是否可行）】
1. 用 worker01 登录，调 `GET /api/v1/orders?orderStatus=COMPLETED&pageNum=1&pageSize=10`
2. 若返回本人已完成的订单 → 历史数据可直接用现有查询，前端加 tab 即可
3. 若返回为空，检查完工后 `order_dispatch.dispatch_status` 是否仍为 `ACCEPTED`；若已被改成其他值，**停下来如实报告**，不要改后端去绕过
（本次不要求改后端；如果验证失败，历史 tab 先不做，其余照做并在报告里写明）

【一、底部导航扩为 4 项（仅 WORKER 视角）】
`layout/MobileLayout.vue` 的 WORKER tabbar 现为「待服务 / 我的」，改为：
- 待服务 `/staff/tasks`（icon: todo-list-o）
- 排班 `/staff/schedule`（icon: calendar-o）
- 消息 `/staff/messages`（icon: chat-o，带未读红点）
- 我的 `/staff/profile`（icon: user-o）
ELDER / FAMILY / DISPATCHER 的导航不受影响。

【二、新页面：我的排班（/staff/schedule）】
- 调 `GET /api/v1/staff/schedules`（**不要传 staffId/communityId**，后端会强制按本人过滤）
- 顶部分段：今天 / 本周
- 按日期倒序分组卡片：日期（含星期）、班次（上午/下午/晚间按接口字段展示）、时段、状态
- 状态标签：可接单（AVAILABLE）、已满/已占（FULL）、停班（OFF）
- 卡片上如有可用名额，显示「已约 X / 最多 Y」（用接口返回字段；取不到就不显示）
- 空态：「暂无排班安排」
- 只读，不提供任何修改操作

【三、新页面：消息（/staff/messages）】
- 复用 ELDER/FAMILY 的 `NotificationView`（可直接新页面包装或抽公共组件，不要复制两份代码）
- 数据走现有 `GET /api/v1/notifications`、`/unread-count`、`/read`、`/read-all`
- 顶部未读条 + 全部已读按钮；点单条标记已读
- `MobileLayout` 的「消息」tab 上显示未读数红点（复用 unread-count）
- 进入该页后自动或其他操作后刷新未读数（按现有 NotificationView 的做法）

【四、待服务页加「已完成」历史（/staff/tasks）】
现有 tabs：待接单（DISPATCHED）/ 服务中（IN_SERVICE）/ 待确认（PENDING_CONFIRM）
新增第 4 个 tab：**已完成**（按下文验证结果，传 `orderStatus=COMPLETED`，若能同时看已评价则标注或合并，用一个 tab 展示即可）
- 历史卡片：与现有卡片一致，但把操作区替换为「查看详情」与（若可评）评分/评价信息
- 已完成订单点进详情只读，不显示接单/出发/签到/完工按钮
- 空态：「还没有完成的服务」

【五、我的页加「服务须知」（/staff/notice）】
在 `StaffProfileView` 加一行入口「服务须知」→ 新页面 `StaffNoticeView.vue`（静态内容，无接口）：
分 4 段（大字、卡片）：
1. 上门服务礼仪：准时、着装、进门问候、离开道别
2. 签到与凭证：到达后拍照签到、如实填写执行记录
3. 现场异常处置：老人不在家 / 身体不适 / 拒绝服务 / 地址错误 四类各自该怎么办（先联系社区调度员，再按需上报）
4. 应急与边界：遇到生命危险立即拨打 120，**系统不替代急救**；随后告知社区
文案要简短、肯定、无歧义，适合一线人员快速看；**不要编造补贴、考核、处罚等政策条款**

【不要做】
- 不改后端任何文件、不改权限码、不新增接口
- 不在前端传 staffId / userId 去查别人数据
- 不改 ELDER/FAMILY/DISPATCHER 的页面与导航
- 不给排班页加"改班/请假"等编辑功能（后端没有）
- 不引入新依赖

【验收（worker01 登录逐条走）】
1. `npm run typecheck` 与 `npm run build` 通过
2. 底部 4 项：待服务 / 排班 / 消息 / 我的；ELDER、FAMILY、DISPATCHER 的导航未受影响
3. 排班页只显示本人的班（换 worker02 登录看到的是另一人的）；今天/本周切换正常
4. 消息页能看到本人通知；顶部红点未读数与接口一致；点「全部已读」后红点消失
5. 待服务页出现「已完成」tab；有历史单时显示卡片，点进详情无操作按钮
6. 我的 → 服务须知：4 段内容可读、大字不溢出、返回正常
7. 360px 宽度下排班卡片与须知页无溢出
8. 新功能不影响现有「接单/出发/签到/完工」链路（走一单完整流程确认）

【交付报告】
验证结果（历史 tab 是否可行及依据）、新增/改动文件、4 个 tab 的截图或文字描述、worker01/worker02 各自排班是否隔离的验证结果。
```

---

## 任务 39：角色体系与数据范围重构 —— 取消平台超管，引入区域管理员（绑定 N 社区）

```text
【先粘贴任务 0 的全部约束】

【目标角色树】
区域管理员 AREA_ADMIN（绑定 N 个社区，只看到这几个社区）
  └─ 社区调度员 DISPATCHER（1 个社区）
       ├─ 老人 ELDER
       ├─ 家属 FAMILY（绑定老人）
       └─ 护理员 WORKER

本任务只做「角色替换 + 多社区数据范围 + 看板范围 + 权限裁剪 + 测试 + 文档」。
**不做**：公开注册接口、上下级建号规则（任务 40）、社区新建/编辑、成员管理新页面（任务 41）。注册与建号仍沿用现有管理端"用户管理"。

【步骤 1：角色与表结构迁移（新建 database/migration/V{n}__...，先看 migration 目录最大编号，当前应为 V8）】
1. `sys_role`：把内置 `ADMIN` 行原地改为 AREA_ADMIN
   UPDATE sys_role SET role_code='AREA_ADMIN', role_name='区域管理员', data_scope='COMMUNITY_SET',
     description='区域管理员，管理绑定的多个社区及其下调度员与业务数据'
   WHERE role_code='ADMIN' AND is_builtin=1;
   （原地改，role_id 不变，sys_role_permission / sys_user_role 不需重绑）
2. 新表 `sys_user_community`（用户-社区多对多绑定）：
   字段 id, user_id, community_id, create_time；UNIQUE(user_id, community_id)；两外键分别指向 sys_user/community_info；含 deleted 采用逻辑删除（与主表一致）。
3. `sys_user`：`UPDATE sys_user SET user_type='AREA_ADMIN' WHERE user_type='ADMIN'`。
   说明：`sys_user.community_id` 仍给 DISPATCHER / WORKER 用，**不动其语义**；AREA_ADMIN 的社区范围来自 sys_user_community。
4. 数据：把现有 admin 账号绑定到全部现有社区：
   INSERT INTO sys_user_community(user_id, community_id) SELECT id, id FROM ... （按实际：admin 用户 id × community_info 全部 id）
5. 同步 `database/init-data.sql` 的内置角色、admin 的 user_type、以及绑定表初始数据；
   `docs/migration/README.md` 记录本次变更。

【步骤 2：数据范围统一收口（关键，不许各 service 再自己 if/else）】
1. `SecurityScopeUtils`：
   - 删除/改名 `isAdmin`（不再有 ADMIN）；新增 `isAreaAdmin(loginUser)`
   - 新增 `visibleCommunityIds(LoginUser)`：返回 `List<Long>`，语义：
     · AREA_ADMIN → 该用户 sys_user_community 中的 community_id 列表（去重；为空返回空列表）
     · DISPATCHER → 仅当 loginUser.communityId != null 返回单元素列表，否则空列表
     · 其他角色不适用（调用方按 SELF 逻辑处理，不要在工具方法里返回 null 表示"全部"）
   - 新增 `assertCommunityAllowed(LoginUser, Long communityId)`：不在可见集合内则抛 FORBIDDEN("无权访问该社区数据")
   - 新增统一包装方法（名字自定，如 `applyCommunityScope(wrapper, loginUser, columnName)`）：集合为空时 `wrapper.apply("1 = 0")`；集合只有 1 个时用 eq；多个用 in；**严禁返回 null 代表"全部"**
2. 改造下列 Service 中所有 `isAdmin ? null : communityId` 的写法与单值社区过滤（已 grep 出 16 个文件；改前自行再 grep 一遍 `isAdmin|communityId` 确认无漏）：
   AuthService、ElderProfileService、FamilyRelationService、NeedAssessmentService、EmergencyEventService、
   EvaluationService、ExecutionRecordService、OrderReviewService、OrderTimeoutTxService、ServiceOrderService、
   ServiceItemService、StaffScheduleService、StaffService、BusinessDashboardService、SysRoleService、SysUserService
   要求：
   - 读查询：社区范围一律用 visibleCommunityIds / applyCommunityScope
   - 写操作：创建/修改/删除目标实体时，目标 communityId 必须经 assertCommunityAllowed（AREA_ADMIN 不能操作非绑定社区）
   - 跨社区的对象校验（如老人归属社区、订单社区）不得跳过
   - **不要改变 ELDER / FAMILY / WORKER 的 SELF 过滤逻辑**
3. `SysUserService`：建号/改号的社区校验仍保留（目标社区存在 + 必须在操作者可见社区内）。
   （上下级可建的角色限制是任务 40，本任务只确保"目标社区属于可见集合"）
4. `SysRoleService` / 权限相关：不删代码，但确保没有任何角色拥有写权限（见步骤 4）→ 接口自然 403。

【步骤 3：看板按绑定社区聚合 + 单社区切换参数】
1. `GET /api/v1/dashboard/business` 增加可选 query 参数 `communityId`：
   - AREA_ADMIN：未传 → 按绑定社区集合聚合（KPI = 集合内合计，趋势/占比/满意度等同样按集合过滤）
   - AREA_ADMIN：传了 → 必须在绑定集合内，否则 403；按该单社区返回
   - DISPATCHER：永远本社区，忽略传入参数
   - 其他角色：无权（现状如何处理保持不变）
2. `communityComparison`：对 AREA_ADMIN 返回，且**仅包含绑定社区**；单社区视图下可比对绑定集合内的其他社区（可保留现有结构，仅过滤范围）
3. 汇总视图的"人员负荷 Top5"（个人维度）不返回或置空——避免跨社区列人名；单社区视图保持显示
4. `GET /api/v1/dashboard/overview`：改为"区域概览"——社区数=绑定数、用户数=绑定社区内用户、角色分布=绑定社区内用户、最近日志=绑定社区；不再统计未绑定社区
5. 不改响应字段名与整体结构（前端只需加一个选择器，字段只增不删）

【步骤 4：权限裁剪（防止区域管理员给自己提权/改体系）】
1. 原 ADMIN 的权限通过 role_id 自动继承给 AREA_ADMIN —— 需要**删除**以下不该有的权限绑定（sys_role_permission）：
   - system:role:create、system:role:update、system:role:assign、system:role:delete
   - system:permission:view
   - 其他仅属于"平台超管"的：自行核对 sys_permission 字典，列出并删除，在报告中说明
   - **保留** system:role:list（用户管理页选角色下拉需要）
2. 前端：无 role:assign 写权限的人不显示「角色权限」菜单（若菜单按 permission 过滤，确认 role:list 不致让整页可编辑；编辑按钮用写权限控制）；
   若页面仍可达，页面内所有写操作按钮按权限隐藏、只读提示"角色为系统内置，不可修改"
3. 保留 `system:user:*` 权限给 AREA_ADMIN（任务 40 再加层级限制）
4. 确认：AREA_ADMIN 无法通过任何接口修改 sys_role / sys_role_permission / 给用户赋 ADMIN（已无 ADMIN）

【步骤 5：前端最小同步（只做让系统跑起来的改造，新页面留给任务 41）】
1. `frontend/shared/constants/enums.ts` 与各处 `RoleCode`：删除 `ADMIN`，新增 `AREA_ADMIN`；`RoleLabelMap`：AREA_ADMIN → 区域管理员
2. `admin-web`：`ADMIN_PORTAL_ROLES` 改为 `[RoleCode.AREA_ADMIN, RoleCode.DISPATCHER]`；
   `mobile-web`：`isPortalManager` 等引用 ADMIN 的地方改为 AREA_ADMIN；确保只有 AREA_ADMIN / DISPATCHER 能进管理端
3. 顶栏文案/身份徽标：原「系统管理员/全平台」→「区域管理员 · N 个社区」（可先显示社区数，详细切换器放任务 41）
4. 全局 grep `RoleCode.ADMIN|'ADMIN'|\"ADMIN\"` 清零（测试与迁移脚本除外）

【步骤 6：测试】
1. 修改现有用例：所有 `admin` 账号相关断言按新角色（用户名 admin 保留，角色为 AREA_ADMIN）；`AuthAndRbacIntegrationTest` 中关于 ADMIN 角色的断言同步
2. 新增 `AreaAdminScopeIntegrationTest`：
   - 准备：AREA_ADMIN 绑定社区 1、2（不绑 3）；社区 3 有一条老人/订单
   - 老人列表只返回社区 1、2 的数据；按 id 查社区 3 的老人 → 403
   - 订单列表、应急列表、排班列表同样只含 1、2
   - 建用户时 communityId=3 → 403（或业务异常）
   - `/dashboard/business` 不带参 → 合计只含 1、2；带 communityId=1 → 只含 1；带 communityId=3 → 403
   - `communityComparison` 只含 1、2
   - 绑定为空的新 AREA_ADMIN（直接库里造）→ 所有列表返回空（不是全量），看板不报 500（返回空/零值）
   - DISPATCHER 传入 communityId=别社区 → 被忽略，仍返回本社区
3. 原有 76 条用例全绿（除因角色改名而必须改的断言，**不许删用例**）

【步骤 7：文档】
- architecture.md：角色定义改五角色（AREA_ADMIN 替换 ADMIN）、Data Scope 图与权限矩阵（AREA_ADMIN 列 = 绑定社区集合）、设计演进说明加一段
- requirements.md / README / database-design（新表 + 角色枚举） / api-design（dashboard 参数）
- docs/todo-checklist.md 或 memory：记录任务 40/41 待办

【验收】
1. `mvn test` 全绿（改完的 76 条 + 新增 AreaAdminScope 用例）
2. 前端 `npm run typecheck && build`（两个前端）通过
3. admin 登录 → 是「区域管理员」，绑定全部现有社区；能看全部、能建号
4. 造一个只绑社区 1 的 AREA_ADMIN：看板只看到社区 1；查社区 2 的老人/订单 403；建 communityId=2 的账号 403
5. 原「系统管理员」角色不再存在（sys_role 无 ADMIN、sys_user 无 user_type=ADMIN）
6. 全仓 grep 无 RoleCode.ADMIN 残留（除迁移脚本/历史注释）

【禁止】
- 不新增注册接口、不做"谁建谁"的角色层级限制（任务 40）
- 不新增社区管理/成员管理前端页面（任务 41）
- 不留 `null = 全部` 的半吊子语义在 visibleCommunityIds 里；不把 ALL 当兜底
- 不删除 sys_role 等表或历史数据（原地更新，保留兼容）
- 不跳过「集合为空 → 1=0」的边界
```

---

## 任务 40：区域管理员自助注册 + 上下级建号链路

```text
【先粘贴任务 0 的全部约束】

**前提：任务 39 已完成**（角色 AREA_ADMIN / DISPATCHER / WORKER / ELDER / FAMILY；`visibleCommunityIds` 已收口；无 ADMIN）。
本任务只做：公开注册 AREA_ADMIN、谁建谁的层级校验、DISAPATCHER 成员管理权限、前端注册页与用户管理页适配。**不做看板社区选择器、不做"我的社区"页（任务 41）**。

【建号权限唯一真相表】
| 操作者 | 可创建 / 可管理 | 可选社区 |
|---|---|---|
| 公开注册（无需登录） | 注册即 AREA_ADMIN | 注册时**新建 1 个社区**并自动绑定 |
| AREA_ADMIN | DISPATCHER | 自己绑定的社区内 |
| DISPATCHER | WORKER / ELDER / FAMILY | 本社区（固定，不可选） |
| WORKER / ELDER / FAMILY | 无 | —— |

> 说明：这里的"注册/建号"指创建 `sys_user` 账号并分配角色；老人档案 `elder_profile`、服务人员档案 `service_staff` 的建立仍走各自现有页面，不在本任务改变。

【一、后端：公开注册 AREA_ADMIN】
1. `POST /api/v1/auth/register-area-admin`（SecurityConfig 放行，无需登录）
   请求体（新建 DTO）：username、password、realName、phone（可空）、communityName、captchaId、captchaAnswer
   校验规则必须与建号一致：username 3–50 `^[a-zA-Z0-9_.-]+$`；password 8–32 且含字母和数字；realName 非空 ≤50；phone 空或 `^1[3-9]\d{9}$`；communityName 2–50 非空
   人机校验：见下第 2 条
   事务内顺序：
   a. 校验验证码
   b. username 是否已存在 → 409「该账号名不可用」（逻辑删除的同名也会撞唯一索引，用 try-catch DuplicateKeyException 兜底）
   c. communityName 去重 → 409「社区名称已存在」
   d. 新建 `community_info`（按 schema 真实字段：名称 + 启用状态等；不要漏必填列）
   e. 新建 `sys_user`：user_type='AREA_ADMIN'、status=1、token_version=0、password BCrypt
   f. 按 `role_code='AREA_ADMIN'` 查角色 id 并写 `sys_user_role`（**禁止硬编码 role_id**）
   g. 写 `sys_user_community(user_id, community_id)`
   返回：`{ userId, communityId }`（不返回 token，要求用户去登录）
2. 人机校验（零依赖，不引第三方、不接短信）
   - `GET /api/v1/auth/captcha` → `{ captchaId, question }`（两位 1–9 随机整数的加/减法，结果非负，如 `7 + 3 = ?`）
   - 服务端内存 `ConcurrentHashMap` 存答案，2 分钟过期，**校验即删（一次性）**
   - 注册时带 `captchaId` + `captchaAnswer`；失败 → 400「验证码错误或已过期」
3. 注册限流
   - 按 IP：同一 IP 每小时最多 5 次（可配置 `app.security.register-limit-per-hour: 5`，环境变量可覆盖）
   - 参照现有 `LoginRateLimiter` 实现方式（内存计数，不引 Redis）；超限返回与现有限流一致的错误码/429
4. 安全：注册接口出错不暴露堆栈；对 `username` 先 trim；密码不进日志

【二、后端：为 DISPATCHER 开放成员管理权限】
1. 新迁移（接 39 的编号，如 V10）：给 DISPATCHER 角色授予 `system:user:list`、`system:user:create`、`system:user:update`、`system:user:delete`
   （`INSERT IGNORE ... SELECT role_id, permission_id` 按 `role_code` 与 `perm_code IN (...)` 关联，禁止写死 id）
2. 拿到 `system:user:*` 后 DISPATCHER 能调整个用户管理接口 —— **必须靠下面第 三 步的可见/可管理范围兜底**

【三、后端：可见范围与可管理范围（核心，逐接口加）】
1. 用户列表（`SysUserService` 分页/详情）：按登录角色强制过滤
   - AREA_ADMIN：`community_id IN visibleCommunityIds(loginUser)`（绑定社区内全部用户）
   - DISPATCHER：`community_id = 本人社区` 且 角色 ∈ {WORKER, ELDER, FAMILY}（看不到自己与其他 DISPATCHER）
   - 其他角色：FORBIDDEN
   - 前端传入的 communityId / roleCode 只能进一步缩小范围，不能扩大
2. 建号 `createUser`：新增 `assertCanCreateUser(operator, targetRoleCodes, communityId)`
   - AREA_ADMIN：目标角色集合必须恰为 {DISPATCHER}；`communityId` 必填且 ∈ visibleCommunityIds
   - DISPATCHER：目标角色集合必须恰为 {WORKER} 或 {ELDER} 或 {FAMILY} 之一；`communityId` 必须 = operator.communityId（传别的值 → 403，不能静默覆盖）
   - 其他角色：FORBIDDEN
   - **多角色绕过**：`roleIds` 数量必须为 1（本任务只允许单选角色），否则 400
3. 修改 / 禁用 / 删除 / 重置密码 `updateUser`：新增 `assertCanManageUser(operator, targetUser)`
   - AREA_ADMIN：目标用户角色必须含 DISPATCHER 且其社区 ∈ 绑定社区
   - DISPATCHER：目标用户社区 = 本人社区 且 角色 ∈ {WORKER, ELDER, FAMILY}
   - 不能操作自己（禁用自己已有校验；补齐"不能改/删自己"）
   - 目标用户不可跨社区
4. 复用 39 的 `SecurityScopeUtils` 与 `visibleCommunityIds`，不要另起一套判断

【四、前端（最小改动）】
1. 注册页 `admin-web/src/views/RegisterView.vue` + 路由 `/register`（无布局、免登录）
   - 登录页底部加链接「注册区域管理员」
   - 表单：登录账号、密码、确认密码、姓名、手机号（选填）、社区名称、验证码（显示题目 + 输入答案 + 「换一题」按钮，调用 `/auth/captcha`）
   - 前端校验与后端一致（密码 8–32 含字母和数字、账号同规则、两次密码一致、手机号正则）
   - 成功 → 跳登录并提示「注册成功，请登录」；失败展示后端 message
2. 用户管理页（`UserManageView.vue`）适配：
   - 新建/编辑的角色下拉只显示"当前登录者能建的角色"：AREA_ADMIN → DISPATCHER；DISPATCHER → WORKER/ELDER/FAMILY
   - 社区选择：AREA_ADMIN → 绑定社区列表（必选）；DISPATCHER → 固定本人社区并禁用选择（不显示下拉）
   - 页签/标题可保留现有；不新增页面

【五、测试】新建 `RegisterAndHierarchyIntegrationTest`
1. 注册成功：返回 userId/communityId；新账号可登录；user_type=AREA_ADMIN；角色 AREA_ADMIN；sys_user_community 有该社区；community_info 新增了该社区
2. 注册失败：账号重复→409；社区名重复→409；弱密码→400；验证码错/过期→400；同 IP 超 5 次→429（用独立 IP 头或直调计数避免影响其它用例）
3. AREA_ADMIN 建 DISPATCHER（绑定社区）→ 200；建到非绑定社区 → 403；建 WORKER/ELDER/FAMILY → 403；建多角色 → 400
4. DISPATCHER 建 WORKER/ELDER/FAMILY（本社区）→ 200；建 DISPATCHER → 403；建到别社区 → 403
5. DISPATCHER 的用户列表只含本社区 WORKER/ELDER/FAMILY（不含其他 DISPATCHER 与自己）；传 `communityId=别社区` 仍只返回本社区
6. AREA_ADMIN 的用户列表只含绑定社区；不能改/删非绑定社区用户
7. DISPATCHER 改/禁用其他社区用户 → 403；改自己 → 400/403
8. WORKER/ELDER/FAMILY 调用户管理接口 → 403
9. 原有全部用例仍通过（除因角色变化必须调整的）

【六、文档】
- `api-design.md`：注册接口、验证码接口、用户管理接口的"按角色可见/可管理范围"说明
- `architecture.md`：补"谁建谁"链路（表）
- `README.md`：登录页说明、注册入口说明

【禁止】
- 不做"区域管理员可建 ELDER/WORKER/FAMILY"（越级）
- 不让 DISPATCHER 建 DISPATCHER / AREA_ADMIN
- 不在前端做范围过滤代替后端校验（后端必须是权威）
- 不接短信/第三方验证码；不引 Redis
- 不改任务 39 的数据范围基础逻辑
```

---

## 任务 41：区域管理员前端收尾（看板社区切换 / 我的社区 / 菜单命名 / 文档截图）

```text
【先粘贴任务 0 的全部约束】

**前提：任务 39、40 已完成。** 先花 1 分钟确认现状：`/platform`（任务 37 产物）是否存在、菜单分组是否已按双视角改过——存在就沿用，不存在就用当前现有结构做最小改动，不要推翻已有成果。

【一、运营看板：社区范围选择器（管理端）】
1. `DashboardView.vue` 顶部增加范围选择器：
   - 选项：「全部我的社区（N）」+ 每个绑定社区（数据来自 `/auth/me` 或绑定社区接口）
   - AREA_ADMIN 默认「全部」：调用 `GET /dashboard/business`（不传 communityId）→ 汇总视图
   - 选中某社区：调用 `GET /dashboard/business?communityId={id}` → 单社区视图
   - **汇总视图不显示"人员负荷 Top5"**（后端已不返回则前端判断缺失就不渲染）；单社区视图正常显示
   - DISPATCHER 不显示该选择器（固定本社区）
   - 记住上次选择：localStorage（key 含 userId）；所选社区已不在绑定列表 → 回退「全部」
   - 绑定社区数为 0：显示空态「尚未绑定任何社区」，不报错、不白屏
2. 切换时重新拉取并重渲染图表（ECharts 的 `setOption` / 重新 init 注意销毁，避免叠加）

【二、区域概览】
- 若 `/platform` 已存在（任务 37）：把平台总览改造为「区域概览」：社区数=绑定社区数；列出绑定社区卡片（名称 + 状态 + 「进入看板」按钮 → 带 communityId 跳 /dashboard）
- 若 `/platform` 不存在：在现有 `/dashboard` 或 `/dashboard/overview` 的页面位置呈现同样的区域概览（不另造新层级）
- 未绑定社区时显示引导「请先在『我的社区』中创建社区」
- 不再出现"全平台/系统管理员"字样

【三、我的社区（/communities）】
- AREA_ADMIN 专属页面（路由 + 侧栏菜单）
- 列表：绑定社区（名称、状态）；空态引导新建
- 「新建社区」：名称 2–50、重名校验；创建成功后**自动绑定当前 AREA_ADMIN**（调专用接口，见下）
- 后端若缺少"区域管理员新建社区"接口，本任务补一个：`POST /api/v1/system/communities`（权限：AREA_ADMIN），事务内插 community_info + sys_user_community；名称唯一；不提供编辑/删除（本任务不做）
- 不要出现"删除社区"入口

【四、菜单与命名收尾】
- 「用户管理」按角色改名（仅展示层）：AREA_ADMIN → 「调度员管理」；DISPATCHER → 「成员管理」
- 「角色权限」页面：无 `system:role:assign` 等写权限 → 菜单不显示、直连路由被拦截（确认 39 的权限裁剪已生效）
- 侧栏「我的社区」仅 AREA_ADMIN 显示
- 若任务 37 做了 `data-role` / 深色侧栏：沿用；否则不做视觉大改
- 顶栏身份徽标：AREA_ADMIN → 「区域管理员 · N 个社区」（N 从绑定列表实时取）；DISPATCHER → 保持现有

【五、文档与截图】
- `docs/architecture.md`：确认五角色、谁建谁、区域看板（全部/单社区）说明
- `docs/requirements.md`、`README.md`：注册入口与区域管理员说明；测试账号说明（admin 现为区域管理员）
- 截图：出 `docs/screenshots/v3-<日期>/`（用 `tools/screenshot` 跑或手动按清单），至少覆盖：注册页、登录页、区域概览、运营看板（全部汇总）、运营看板（单社区）、我的社区、调度员管理、调度员登录后的成员管理；移动端未变可不重截
- `docs/todo-checklist.md`：更新已完成项

【验收（两个账号 + 一个新注册账号走）】
1. 两个前端 `npm run typecheck && npm run build` 通过
2. 新注册 → 登录 → 进区域概览（1 个社区）→ 运营看板只有该社区、无 Top5 或 Top5 为空 → 我的社区可新建第 2 个社区 → 看板选择器出现两个社区 → 切单社区看板显示 Top5
3. AREA_ADMIN 的「调度员管理」：只能建 DISPATCHER，社区下拉为绑定社区
4. DISPATCHER 登录：无社区选择器；看板为本社区；菜单为「成员管理」；可建 WORKER/ELDER/FAMILY
5. 绑定社区为 0 的账号：区域概览/看板不白屏、有引导文案
6. 看板切换多次后无重复图表叠加；刷新后记住上次所选社区
7. 角色权限页不可达（菜单不显示、直连被拦）
8. 截图 v3 已产出并更新 INDEX.md

【禁止】
- 不改后端数据范围（39 的收口）；不放松 40 的建号层级校验
- 不做社区删除/编辑、不做邀请链接注册
- 不引入新依赖、不改移动端
```

---

## 任务 42：账号-档案关联闭环（P1，玩家体验审查产物）

```text
【先粘贴任务 0 的全部约束】
**前提：任务 39–41 已完成。** 本任务只补“登录账号 ↔ 业务档案”关联，不改现有权限与数据隔离。

【现象（2026-12-21 实测）】
- 调度员在「成员管理」新建 ELDER 账号后，后台无任何入口把该账号关联到 elder_profile.user_id：新老人登录移动端，预约页提示“当前账号暂未关联本人老人档案”，紧急页甚至提示“家属账号需先完成绑定/前往家属绑定”；新建 WORKER 账号登录后显示“未绑定护理工号”、无任务。
- 后端 ElderProfileCreateRequest / StaffCreateRequest 已有 userId 字段及校验，前端 ElderListView.vue / StaffListView.vue 表单未暴露。

【改动】
1. ElderListView.vue 新增/编辑档案弹窗增加「关联登录账号」下拉：仅列同社区、ELDER 角色且未绑定其它档案的账号；可清空；提交带 userId。
2. StaffListView.vue 新增/编辑人员弹窗增加同款「关联登录账号」下拉（WORKER 角色、未绑定 staff 的账号）。
3. 后端仅复用既有校验；不新增权限码；列表过滤用现有用户分页接口按 roleCode 查询后前端过滤。
4. mobile-web EmergencyView 空态按角色区分：ELDER 显示“当前账号尚未关联老人档案，请联系社区服务驿站完善档案”；FAMILY 保留“前往家属绑定”。

【验收】
- 新建 ELDER 账号 → 绑定老人档案 → 可预约、可发起紧急求助；未绑定时提示正确且无“家属绑定”误导。
- 新建 WORKER 账号 → 绑定服务人员档案 → 可接单/签到；未绑定时个人页提示明确。
- 新增集成测试覆盖“建号→绑档→下单/接单”；mvn test、两端 build 通过。
```

## 任务 43：全链路站内通知补齐（P1）

```text
【现象】审核通过/驳回、派单、接单、拒单、完工、确认、评价均不写 sys_notification；仅出发/到达、应急、超时提醒有通知（全库只有 ExecutionRecordService、OrderTimeoutScheduledTask、EmergencyEventMapper 三处 insert）。通知文案还暴露枚举“紧急程度：HIGH”。

【改动】
1. 抽统一通知写入方法（事务内写入、异常隔离不回滚；同一事件防重复推送）。
2. 接收人：新预约→本社区调度员；审核通过/驳回→下单人+已绑定家属；派单→被派服务人员；接单/拒单→调度员+下单人/家属；完工提交→老人/家属；确认→服务人员；评价→服务人员；改派/超时沿用现有。
3. 文案全中文，禁止暴露枚举（HIGH → 高危紧急）；应急通知同步修。
4. 移动端：老人/家属首页或“我的”增加未读角标；worker 消息 tab 角标保持。

【验收】完整走一单，各节点对应角色在通知中心均收到可读通知；重复调用不产生重复通知；新增集成测试通过。
```

## 任务 44：派单-排班联动，消除无排班死路（P1）

```text
【现象】预约默认“明天”，若该日期/时段无 staff_schedule，推荐抽屉为空并写“可在下方手动指定”，但手动指定必报 409“该人员在预约时段暂无可用排班”，且没有任何去排班的引导。

【改动】
1. OrderListView 推荐抽屉空态改为明确原因（“该日期/班次尚未排班”）+「去排班管理」按钮，带 dateFrom/dateTo（订单预约日）与人员预选跳 /staff/schedules；排班页读取 query 自动打开批量生成弹窗并预填日期/人员。
2. 批量生成成功后刷新或返回订单（可带 returnTo），让调度员能立即回到推荐派单。
3. 手动指定失败的 409 文案补充“请先为该人员在该时段排班”。
4. 预约页对无排班日期/时段给非阻断提示“该时段尚未开放排班，仍可提交由社区安排”（若复用不到排班查询接口可只做 1–2，不新增复杂接口）。

【验收】新单 12-22 无排班 → 抽屉点去排班 → 生成 → 返回订单推荐出现候选人 → 派单成功；空态不再出现“可手动指定”的误导文案。
```

## 任务 45：出发-签到-时间线一致性（P2）

```text
【现象】StaffTasksView 对“已接单待服务”卡片直接提供“上门签到”，绕过“我已出发”；ExecutionRecordService.checkIn 不要求 departTime，且仅 departTime != null 才推到达通知。结果老人/家属时间线出现“已出发 暂未到达此节点”却在“已到达”有时间的矛盾；种子订单 ORD202612080001 首屏同样如此。

【改动】
1. 任务列表 ACCEPTED 卡片只保留“查看详情/去出发”，到详情点“我已出发”后才可签到；或签到弹窗内强制“先记录出发”一步（二选一，选改动小的）。
2. 后端统一到达通知条件：若允许不记录出发直接签到，则自动补记 departTime 并推送到达通知；否则 checkIn 前置校验 departTime 并返回明确提示。
3. OrderDetailView 时间线逻辑修正：未出发但已到达时不渲染矛盾的“已出发 暂未到达”。
4. 更新 database/init-data.sql 为 ORD202612080001 补 depart_time（同步检查集成测试断言）。

【验收】新单完整走“接单→出发→签到”，时间线连续；不存在“未出发却已到达”；到达通知可收到；种子订单时间线正常。
```

## 任务 46：调度端代取消与人工改派（P2）

```text
【现象】DISPATCHER 有 order:cancel 权限、POST /api/v1/orders/{id}/cancel 可用，但 OrderListView 操作列没有“取消”按钮；订单处于 DISPATCHED 时无人工改派入口，服务人员不接单只能等 2 小时超时任务。业务文档写明“下单人/工作人员取消”“工作人员改派”。

【改动】
1. OrderListView 对 PENDING_REVIEW / PENDING_DISPATCH 增加「取消订单」：仅 hasPermission('order:cancel') 显示（AREA_ADMIN 无此权限不显示；如确需授权走迁移脚本，不硬编码）；弹窗必填原因，成功后刷新。
2. DISPATCHED 且未接单增加「改派」：后端补 POST /api/v1/orders/{id}/dispatch/reassign（或复用拒单+派单事务）——原 dispatch 置 REASSIGNED、释放原排班、订单回 PENDING_DISPATCH，前端随后打开推荐抽屉；权限沿用 order:dispatch；写操作日志与通知。
3. 排班名额持有更新继续用乐观锁，保证并发改派只成功一次。

【验收】调度员可代取消且老人端显示取消原因；改派后原人员任务消失、排班名额恢复、新人员可接单；越权 403；并发改派只成功一次。
```

## 任务 47：表单校验与异常空态收口（P2）

```text
【现象】管理端/移动端登录页、EmergencyView 使用原生 required，空提交先弹浏览器“请填写字段。”，自定义中文提示不生效；/orders/999999、/staff/tasks/999999 打开只剩头尾导航的空白页；移动端登录“忘记密码/联系社区”弹窗只说打热线不给号码；BookingView.handleSubmit 缺 submitting 前置守卫（同一事件循环多次调用会重复下单）。

【改动】
1. 表单去 required 或加 novalidate，保留现有 JS 校验文案与 errorHint/toast。
2. OrderDetailView / StaffTaskDetailView 在 !loading && !detail 时渲染空态卡片（订单不存在或已失效 + 返回列表按钮）。
3. 移动端登录帮助弹窗展示当前社区联系人姓名+电话（tel 链接），取不到时给兜底提示。
4. BookingView 等提交函数首行加 if (submitting.value) return。

【验收】三处空提交均出现业务中文提示；无效 ID 不是白屏；帮助弹窗有可拨号码；脚本同步 3 连击只产生 1 次 POST。
```

## 任务 48：文案与看板口径批量修正（P3）

```text
【清单】
1. 家属端称谓倒置：BookingView“正在为 周长青（儿子）预约”、FamilyHomeView“周长青 / 儿子 / 主联系人” → 改为“以儿子身份为 周长青 预约”“周长青（我的父亲）”类表述；仅前端展示映射，不改接口字段。
2. 看板“当前待处理”脚注补全为“含待审核、待派单、待接单、服务中及待确认”（与 SQL 六个状态一致）。
3. 完工 toast “约 0 分钟” → “不足 1 分钟”（StaffTasksView、StaffTaskDetailView）。
4. 管理端「调度员管理」列表仅展示 DISPATCHER（或改标题/描述为全部成员），消除老人/家属/人员混列且按钮禁用。
5. 登录页“还没有管理区？” → “还没有管理账号？”。
6. 服务人员任务空态“今日暂无待服务订单” → “暂无待服务订单”（列表并不限日期）。
7. 首页服务“查看详情”弹层增加「立即预约」主按钮（带 serviceItemId 跳 /booking）。

【验收】逐页走查对应文案与口径；看板数字与可见分项一致；不改接口。
```

## 任务 49：演示数据基线与工程细节清理（P3）

```text
【清单】
1. 种子数据时效：系统时间 12-21，init-data.sql 待派单订单仍为 12-08/09、通知停在 12-17 → 更新为贴近当前演示日的日期（或提供导库前刷新日期的脚本）；同步检查集成测试日期断言。
2. 两端补 favicon（可复用品牌 SVG/ico），消除 5173/5174 的 /favicon.ico 404。
3. /system/roles 路由与 RoleManageView 对现有角色均 403 且无菜单入口：确认废弃则删路由与 view，或明确可达角色（二选一，不留死页面）。

【验收】刷新页面控制台无 404；首屏待办日期合理；无不可达路由遗留。
```

## 任务 50：全链路回归测试与归档（收尾）

```text
【前提】任务 42–49 完成。

【步骤】
1. 后端 mvn test 全绿；admin-web / mobile-web npm run typecheck && npm run build。
2. 五角色回归：注册管理员 → 建调度员 → 建老人账号并绑档案 → 预约 → 审核 → 无排班提示 → 补排班 → 推荐派单 → 接单 → 出发 → 签到 → 完工 → 确认 → 评价；拒单重派、改派、代取消、家属绑定/审核/代约、应急上报/受理/结案、无效 ID 空态、忘记密码弹窗。
3. 核对时间线、排班名额、逐节点通知、看板口径与分项一致。
4. 更新 docs/todo-checklist.md（勾选 42–50）；按需更新 README/接口文档/截图 v4；git commit "fix: 任务42-50 玩家体验缺陷修复"。

【验收】新增与既有测试全绿；回归清单逐项通过；文档与代码一致。
```

---

## 执行顺序与验收节奏

| 顺序 | 任务 | 产出验收 | 建议 |
|---|---|---|---|
| 0 | 总纲约束 | —— | 每个任务都贴 |
| 1 | 老人档案 | 5 接口 + 1 页面 + 5 用例 | A 段，后续都依赖它 |
| 2 | 服务项目维护 | 5 接口 + 1 页面 + 4 用例 | A 段，轻，当热身 |
| 3 | 人员与技能 | 10 接口 + 2 页面 + 3 用例 | A 段，派单前置 |
| 4 | 排班 | 5 接口 + 1 页面 + 3 用例 | A 段，派单前置 |
| 5 | 预约下单 | 4 接口 + 3 移动页 + 3 用例 | A 段，闭环起点 |
| 6 | 审核派单 | 5 接口 + 推荐算法 + 3 用例 | A 段，**技术核心** |
| 7 | 执行记录 | 3 接口 + 1 页面 + 1 用例 | A 段 |
| 8 | 确认评价 | 3 接口 + 端到端 11 步测试 | A 段，**测试章核心证据** |
| 9 | 业务看板 | 1 接口 + 5 图 + 口径文档 | **答辩演示第一屏** |
| 10 | 算法对比实验 | CSV + 5 指标 4 策略 | B 段，**论文加分关键** |
| 11 | 性能基线 | CSV + P95/吞吐 | B 段 |
| 12 | 可用性记录 | 你本人实测 | B 段，不能交给 AI |
| 13 | 家属绑定 | 5 接口 + 2 页面 + 3 用例 | C 段 |
| 14 | 需求评估 | 3 接口 + 1 页面 + 4 用例 | C 段，**第二技术点** |
| 15 | 应急上报 | 5 接口 + 2 页面 + 4 用例 | C 段 |
| 16 | 文档收尾 | 6 份文档 + 改动清单 | D 段，最后做 |
| 27 | 服务人员移动端 | 4 页面 + 角色准入 | 补真实缺口，**演示效果最好** |
| 28 | 服务凭证 | 上传 + 拍照签到 + 安全测试 | 依赖 27 |
| 29 | 超时定时任务 | 3 个任务 + 幂等测试 | 可独立做 |
| 30 | 权限收口 | 3 处接口校验 + 正反向测试 | 补设计缺陷，**改动小收益实** |
| 31 | 滚动缺陷修复 | 三段 CSS + 18 页验证 | **先做这个**，再动视觉 |
| 32 | 视觉统一与看板 | 3 组件 + 刻度变量 + 看板 | 改完需重拍截图 v2 |
| 33 | 出发与到达留痕 | 1 接口 + 1 迁移 + 2 端展示 | 只记工作节点，不做地图 |

> 任务 1–16 是主线。**任务 17–24 是补充包**（审计日志、改密、并发一致性、消融极端场景、论文图表、覆盖率、数据导出、容器化），主线跑完再按性价比选修，不必全做。
> 补充包里 **任务 20 必须在任务 21 之前做**（先重跑消融得到新 CSV，再出图）。

关于用例数：表里写的是提示词中的最低要求。当前仓库实际是 30 个用例，任务 5/6/7 的异常分支被压缩过（订单 3/6、派单 3/6、执行 1/4），补齐后大致到 40 个。

每完成一个任务，立刻执行：

```bash
cd d:/project/graduate/backend/elderly-care-server && mvn -q test
cd d:/project/graduate/frontend/admin-web && npm run typecheck && npm run build
cd d:/project/graduate && git add -A && git commit -m "feat: 任务N 模块名"
```

如果命令行找不到 `mvn`（只有 IDEA 内置 Maven），先配 PATH 或直接用 IDE 的 Maven 面板，**不要因为跑不起来就跳过测试**。

---

## 四个必须盯住的失败信号

1. **AI 把测试改成 H2 或加 `@MockBean`**——它的目的通常是"让测试变绿"，与你的验收无关。发现即回滚。
2. **AI 顺手改 `schema.sql`**——包括"加个字段更好用"。一律拒绝，要求走 `database/migration/`。
3. **AI 自己发明权限码**——比如 `hasAuthority('elder:edit')`。权限码不在库里时该接口对所有人 403，等你演示当天才发现就晚了。
4. **统计类接口的数字"太整齐"或刷新会变**——小数位过于工整是硬编码，两次刷新不一致是随机数。验收看板、图表、排行榜时，**刷新两次对比**。
