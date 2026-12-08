# Antigravity 任务提示词包（颐邻云 · 第 2–4 阶段业务闭环）

> 用法：一次只发一个任务。任务 0 必须**每个任务都带上**（或存为项目级规则文件）。
> 每个 `text` 代码块都是完整可粘贴内容，复制整块。

---

## 使用前必读（3 条硬规矩）

1. **先提交、再放手**。当前仓库只有 1 个 commit，还有 `frontend/`、`src/test/`、`serviceitem/` 未跟踪。先执行 `git add -A && git commit -m "stage1 baseline" && git tag stage1`，否则 AI 改坏了没有回滚点。
2. **一次一个模块，验收通过再发下一个**。8 个任务串行，不要并行，不要让一个会话里连续做两个模块。
3. **测试红了必须停下来报告**。提示词里已写死"禁止改成 H2 / 禁止 Mock 掉 Mapper / 禁止放宽断言"，这是 AI 编码代理最常见的作弊路径，必须盯住。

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

## 任务 15：收尾（文档与实物对齐，避免答辩翻车）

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

## 阶段划分（时间富余时按这条线走）

- **A 段（必做，任务 1–8）**：跑通一条完整服务闭环。这一段结束，才有了能答辩的系统。
- **B 段（证据强化，任务 9–11）**：这一步决定论文属于"普通"还是"有实验"层次。**不要跳过，这两项比多两个 CRUD 模块值钱得多**。
- **C 段（横向扩展，任务 12–14）**：模块数量在这里涨，功能点从 8 个扩到 12 个。
- **D 段（任务 15）**：文档对齐，答辩前必做。

---

## 任务 9：派单算法对比实验（论文"实验与分析"章的核心）

```text
【先粘贴任务 0 的全部约束】

本任务不改任何业务代码、不改数据库、不改前端。只新增一个可复现的离线实验类和一份结果数据。

新建 backend/elderly-care-server/src/test/java/com/yilin/elderlycare/algorithm/DispatchAlgorithmComparisonTest.java

要求：
1. 用纯内存构造模拟数据，不连数据库、不落库：
   - 3 个社区，每社区 12 名服务人员（技能覆盖率 60%），6 类服务技能
   - 每人每日 3 个班次，每班次 max_orders = 2
   - 生成 1000 笔订单：随机社区、随机技能需求、随机日期与班次
2. 实现 4 种派单策略，接口统一为「给定订单与候选池，返回被选中的人员」：
   - A 随机分配：在可用人员中随机取
   - B 评分优先：按 avg_rating 降序取第一
   - C 空闲优先：按当日已接单数升序取第一（先到先得）
   - D 五维加权：技能匹配 40 + 同社区 20 + 排班空闲 25 + 评分 10 + 负荷均衡 5（与任务 6 的业务实现保持同一公式，不要另写一套）
3. 对每种策略统计 5 个指标，输出到 docs/data/dispatch-comparison.csv（含表头，UTF-8）：
   - skillMatchRate：派出人员具备所需技能的比例
   - avgRating：被派人员平均评分
   - loadStdDev：各人员累计接单数的标准差（越小越均衡）
   - unassignedRate：无人可派（技能无匹配或班次全满）的比例
   - avgIdleUtilization：班次利用率（已占/可容纳）
4. 用固定随机种子（如 20261208）保证结果可复现，同一份代码重复运行两次结果必须完全一致。
5. 测试类加 @Disabled 或改为独立 main 方法，不要让它参与 mvn test 的常规执行（避免拖慢构建）。运行方式写进类的 Javadoc。
6. 跑完把结果整理成 Markdown 表格追加到 docs/testing-plan.md 的"算法对比实验"一节，并写一段结论：说明 D 策略相对 A/B/C 在哪些指标上更优、代价是什么（例如均衡性提升但单人评分略降）。结论只能来自 CSV 的实际数字，不得推测。

禁止：伪造或手工填写任何指标数值；修改业务代码；修改 schema.sql。
```

---

## 任务 10：关键接口性能基线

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

## 任务 11：适老化可用性记录（必须你本人做，不能交给 AI）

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

## 任务 12：家属绑定与审核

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

## 任务 13：养老需求辅助评估（本项目第二个技术点）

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

## 任务 14：紧急事件上报与处置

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
   · elder_id 必须是本人或已绑定老人（复用任务 12 的绑定校验逻辑，抽成公共方法不要复制粘贴）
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

## 执行顺序与验收节奏

| 顺序 | 任务 | 产出验收 | 建议 |
|---|---|---|---|
| 0 | 总纲约束 | —— | 每个任务都贴 |
| 1 | 老人档案 | 5 接口 + 1 页面 + 5 用例 | A 段，后续都依赖它 |
| 2 | 服务项目维护 | 5 接口 + 1 页面 + 2 用例 | A 段，轻，可当热身 |
| 3 | 人员与技能 | 10 接口 + 2 页面 + 3 用例 | A 段，派单前置 |
| 4 | 排班 | 5 接口 + 1 页面 + 3 用例 | A 段，派单前置 |
| 5 | 预约下单 | 4 接口 + 3 移动页 + 6 用例 | A 段，闭环起点 |
| 6 | 审核派单 | 5 接口 + 推荐算法 + 6 用例 | A 段，**技术核心** |
| 7 | 执行记录 | 3 接口 + 1 页面 + 4 用例 | A 段 |
| 8 | 确认评价 | 3 接口 + 端到端测试 | A 段，**测试章核心证据** |
| 9 | 算法对比实验 | CSV + 5 指标 4 策略 | B 段，**论文加分关键** |
| 10 | 性能基线 | CSV + P95/吞吐 | B 段 |
| 11 | 可用性记录 | 你本人实测 | B 段，不能交给 AI |
| 12 | 家属绑定 | 5 接口 + 2 页面 + 3 用例 | C 段 |
| 13 | 需求评估 | 3 接口 + 1 页面 + 4 用例 | C 段，**第二技术点** |
| 14 | 应急上报 | 5 接口 + 2 页面 + 4 用例 | C 段 |
| 15 | 文档收尾 | 6 份文档 + 改动清单 | D 段，最后做 |

每完成一个任务，立刻执行：

```bash
cd d:/project/graduate/backend/elderly-care-server && mvn -q test
cd d:/project/graduate/frontend/admin-web && npm run typecheck && npm run build
cd d:/project/graduate && git add -A && git commit -m "feat: 任务N 模块名"
```

## 三个必须盯住的失败信号

1. **AI 把测试改成 H2 或加 @MockBean**——它的目的通常是"让测试变绿"，与你无关。发现即回滚。
2. **AI 顺手改 schema.sql**——包括"加个字段更好用"。一律拒绝，要求走 migration。
3. **AI 自己发明权限码**——比如写 `hasAuthority('elder:edit')`。权限码不存在时该接口对所有人 403，演示时才发现就晚了。
