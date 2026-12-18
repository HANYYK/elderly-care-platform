package com.yilin.elderlycare;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yilin.elderlycare.common.constant.OrderStatus;
import com.yilin.elderlycare.module.order.dto.RecommendStaffVO;
import com.yilin.elderlycare.module.order.entity.ServiceOrder;
import com.yilin.elderlycare.module.order.mapper.ServiceOrderMapper;
import com.yilin.elderlycare.module.order.service.StaffRecommendService;
import com.yilin.elderlycare.security.LoginRateLimiter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 全库排查修复回归集成测试（P1/P2/P3 核心修复点验证，真库事务自动回滚）
 */
@SpringBootTest
@AutoConfigureMockMvc
class BugfixRegressionIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private StaffRecommendService staffRecommendService;

    @Autowired
    private ServiceOrderMapper serviceOrderMapper;

    @Autowired
    private LoginRateLimiter loginRateLimiter;

    @AfterEach
    void cleanupRateLimit() {
        loginRateLimiter.clearAll();
    }

    @Test
    @Transactional
    @DisplayName("1. P1-1: 跨社区迁移冲突拦截、保留绑定同步sys_user及可置空字段落库NULL")
    void p1_crossCommunityTransferAndNullableClearShouldWork() throws Exception {
        String adminToken = loginAndGetToken("admin", "Yilin@2026");
        String worker01Token = loginAndGetToken("worker01", "Yilin@2026");

        // 1.1 worker01 (staffId=1) 当前存在未终结订单(order=2 IN_SERVICE, ACCEPTED) 及未来已占单排班，迁移社区2应返409
        Map<String, Object> staffTransferReq = Map.of(
                "communityId", 2L,
                "staffName", "赵春梅",
                "phone", "13800000007",
                "gender", 2,
                "jobTitle", "高级养老护理员",
                "workYears", 6,
                "serviceStatus", "ACTIVE"
        );
        mockMvc.perform(put("/api/v1/staff/1")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(staffTransferReq)))
                .andExpect(status().isConflict());

        // 1.2 新建无在途单但已绑定纯 WORKER 账号的服务人员，不传 userId 迁移至社区2：user_id 保留，sys_user.community_id 同步，旧 token 失效
        Long freeWorkerUserId = insertUser("free_worker_t1", "自由护理员", 1L, "WORKER", 5L);
        String freeWorkerOldToken = loginAndGetToken("free_worker_t1", "Yilin@2026");
        jdbcTemplate.update("""
                INSERT INTO service_staff (user_id, community_id, staff_code, staff_name, phone, gender, job_title, work_years, avg_rating, service_status)
                VALUES (?, 1, 'ST_T1_001', '自由护理员', '13800007788', 2, '护理员', 2, 5.00, 'ACTIVE')
                """, freeWorkerUserId);
        Long freeStaffId = jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);

        mockMvc.perform(put("/api/v1/staff/" + freeStaffId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "communityId", 2L,
                                "staffName", "自由护理员",
                                "phone", "13800007788",
                                "gender", 2,
                                "jobTitle", "护理员",
                                "workYears", 2,
                                "serviceStatus", "ACTIVE"
                        ))))
                .andExpect(status().isOk());

        Long persistedStaffUserId = jdbcTemplate.queryForObject(
                "SELECT user_id FROM service_staff WHERE id = ?", Long.class, freeStaffId);
        Long persistedSysCommId = jdbcTemplate.queryForObject(
                "SELECT community_id FROM sys_user WHERE id = ?", Long.class, freeWorkerUserId);
        assertEquals(freeWorkerUserId, persistedStaffUserId);
        assertEquals(2L, persistedSysCommId);
        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + freeWorkerOldToken))
                .andExpect(status().isUnauthorized());

        // 1.3 老人(id=1)存在在途订单，跨社区迁移返回409
        Map<String, Object> elderTransferReq = new LinkedHashMap<>();
        elderTransferReq.put("communityId", 2L);
        elderTransferReq.put("name", "周长青");
        elderTransferReq.put("gender", 1);
        elderTransferReq.put("address", "阳光花园1号楼101室");
        elderTransferReq.put("livingStatus", "COUPLE");
        elderTransferReq.put("careLevel", "MILD");
        mockMvc.perform(put("/api/v1/elders/1")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(elderTransferReq)))
                .andExpect(status().isConflict());

        // 1.4 老人(id=3)清空可置空字段(healthTags, emergencyContactPhone) 与服务项目(id=3)清空 requiredSkillCode/description 后落库为 NULL
        mockMvc.perform(put("/api/v1/elders/3")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "communityId", 1L,
                                "name", "郑海川",
                                "gender", 1,
                                "address", "阳光花园5号楼304室",
                                "livingStatus", "ALONE",
                                "careLevel", "MODERATE",
                                "healthTags", "",
                                "emergencyContactPhone", ""
                        ))))
                .andExpect(status().isOk());
        assertNull(jdbcTemplate.queryForObject("SELECT health_tags FROM elder_profile WHERE id = 3", String.class));
        assertNull(jdbcTemplate.queryForObject("SELECT emergency_contact_phone FROM elder_profile WHERE id = 3", String.class));

        mockMvc.perform(put("/api/v1/service-items/3")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "communityId", 1L,
                                "itemName", "上门安全助浴服务",
                                "category", "BATH",
                                "durationMinutes", 60,
                                "price", 120.00
                        ))))
                .andExpect(status().isOk());
        assertNull(jdbcTemplate.queryForObject("SELECT required_skill_code FROM service_item WHERE id = 3", String.class));
        assertNull(jdbcTemplate.queryForObject("SELECT description FROM service_item WHERE id = 3", String.class));
        // worker01 token 未受影响
        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + worker01Token))
                .andExpect(status().isOk());
    }

    @Test
    @Transactional
    @DisplayName("2. P1-4: 非内置区域管理员禁止修改全局服务项目与全局技能字典")
    void p1_globalItemsAndSkillsShouldRequireBuiltinAdmin() throws Exception {
        Long otherAreaId = insertUser("area_other_t2", "其他区域管理员", null, "AREA_ADMIN", 1L);
        jdbcTemplate.update("INSERT INTO sys_user_community (user_id, community_id) VALUES (?, 2)", otherAreaId);
        String otherAreaToken = loginAndGetToken("area_other_t2", "Yilin@2026");

        // 新建全局服务项目(communityId=null) -> 403
        mockMvc.perform(post("/api/v1/service-items")
                        .header("Authorization", "Bearer " + otherAreaToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "itemName", "越权通用项目",
                                "category", "MEAL",
                                "durationMinutes", 30,
                                "price", 30.00
                        ))))
                .andExpect(status().isForbidden());

        // 下架既有全局项目 id=1 -> 403
        mockMvc.perform(patch("/api/v1/service-items/1/status")
                        .header("Authorization", "Bearer " + otherAreaToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", 0))))
                .andExpect(status().isForbidden());

        // 创建自身绑定社区 2 专属项目 -> 200
        mockMvc.perform(post("/api/v1/service-items")
                        .header("Authorization", "Bearer " + otherAreaToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "communityId", 2L,
                                "itemName", "翠湖专属陪护",
                                "category", "COMPANION",
                                "durationMinutes", 45,
                                "price", 60.00
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        // 增删改全局技能字典 -> 403
        mockMvc.perform(post("/api/v1/staff/skills")
                        .header("Authorization", "Bearer " + otherAreaToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "skillCode", "SKILL_X_99",
                                "skillName", "越权技能"
                        ))))
                .andExpect(status().isForbidden());
    }

    @Test
    @Transactional
    @DisplayName("3. P1-5: 用户变更角色/社区联动拦截与会话吊销，删除账号清理档案与社区绑定")
    void p1_userUpdateAndDeleteShouldGuardArchivesAndCleanBindings() throws Exception {
        String staff01Token = loginAndGetToken("staff01", "Yilin@2026");

        // 3.1 调度员试图将已绑定 service_staff 的 worker01(id=7) 改为 ELDER 角色 -> 409
        mockMvc.perform(put("/api/v1/system/users/7")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "realName", "赵春梅",
                                "phone", "13800000007",
                                "gender", 2,
                                "communityId", 1L,
                                "userType", "ELDER",
                                "status", 1,
                                "roleIds", List.of(3L)
                        ))))
                .andExpect(status().isConflict());

        // 3.2 修改无档案绑定用户角色 -> 旧 JWT 立刻失效 (401)
        Long plainUserId = insertUser("plain_member_t3", "普通居民", 1L, "ELDER", 3L);
        String plainOldToken = loginAndGetToken("plain_member_t3", "Yilin@2026");
        mockMvc.perform(put("/api/v1/system/users/" + plainUserId)
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "realName", "普通居民",
                                "phone", "",
                                "gender", 1,
                                "communityId", 1L,
                                "userType", "FAMILY",
                                "status", 1,
                                "roleIds", List.of(4L)
                        ))))
                .andExpect(status().isOk());
        assertNull(jdbcTemplate.queryForObject("SELECT phone FROM sys_user WHERE id = ?", String.class, plainUserId));
        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + plainOldToken))
                .andExpect(status().isUnauthorized());

        // 3.3 删除存在进行中订单的 worker01(id=7) -> 409；删除无在途业务的已绑定服务人员账号 -> 200 且 staff.user_id 置 NULL
        mockMvc.perform(delete("/api/v1/system/users/7")
                        .header("Authorization", "Bearer " + staff01Token))
                .andExpect(status().isConflict());

        Long idleWorkerUserId = insertUser("idle_worker_t3", "空闲护理员", 1L, "WORKER", 5L);
        jdbcTemplate.update("""
                INSERT INTO service_staff (user_id, community_id, staff_code, staff_name, phone, gender, job_title, work_years, avg_rating, service_status)
                VALUES (?, 1, 'ST_T3_002', '空闲护理员', '13800007799', 2, '护理员', 1, 5.00, 'ACTIVE')
                """, idleWorkerUserId);
        Long idleStaffId = jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);

        mockMvc.perform(delete("/api/v1/system/users/" + idleWorkerUserId)
                        .header("Authorization", "Bearer " + staff01Token))
                .andExpect(status().isOk());
        assertNull(jdbcTemplate.queryForObject(
                "SELECT user_id FROM service_staff WHERE id = ?", Long.class, idleStaffId));
    }

    @Test
    @Transactional
    @DisplayName("4. P2-1/P2-2/P2-5: 调度员社区及角色人数隔离、自助改资料双档案同步")
    void p2_dispatcherIsolationAndProfileSyncShouldWork() throws Exception {
        String staff01Token = loginAndGetToken("staff01", "Yilin@2026");

        // 4.1 DISPATCHER 仅可见本社区 1
        MvcResult commRes = mockMvc.perform(get("/api/v1/system/communities")
                        .header("Authorization", "Bearer " + staff01Token))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode comms = objectMapper.readTree(commRes.getResponse().getContentAsString()).path("data");
        assertEquals(1, comms.size());
        assertEquals(1L, comms.get(0).path("id").asLong());

        // 4.2 角色列表 userCount 不包含社区 2 用户（社区1无 AREA_ADMIN 常驻 community_id=1 且社区2有 elder02）
        Long totalEldersInDb = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_user u JOIN sys_user_role ur ON u.id = ur.user_id WHERE u.deleted = 0 AND ur.role_id = 3",
                Long.class);
        Long c1EldersInDb = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_user u JOIN sys_user_role ur ON u.id = ur.user_id WHERE u.deleted = 0 AND u.community_id = 1 AND ur.role_id = 3",
                Long.class);
        assertTrue(totalEldersInDb > c1EldersInDb);

        MvcResult roleRes = mockMvc.perform(get("/api/v1/system/roles")
                        .header("Authorization", "Bearer " + staff01Token))
                .andExpect(status().isOk())
                .andReturn();
        for (JsonNode r : objectMapper.readTree(roleRes.getResponse().getContentAsString()).path("data")) {
            if ("ELDER".equals(r.path("roleCode").asText())) {
                assertEquals(c1EldersInDb.longValue(), r.path("userCount").asLong());
            }
        }

        // 4.3 worker01 与 elder01 自助修改资料同步关联档案
        String worker01Token = loginAndGetToken("worker01", "Yilin@2026");
        mockMvc.perform(put("/api/v1/auth/profile")
                        .header("Authorization", "Bearer " + worker01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "realName", "赵春梅改名",
                                "phone", "13911112222"
                        ))))
                .andExpect(status().isOk());
        assertEquals("赵春梅改名", jdbcTemplate.queryForObject(
                "SELECT staff_name FROM service_staff WHERE user_id = 7", String.class));
        assertEquals("13911112222", jdbcTemplate.queryForObject(
                "SELECT phone FROM service_staff WHERE user_id = 7", String.class));

        String elder01Token = loginAndGetToken("elder01", "Yilin@2026");
        mockMvc.perform(put("/api/v1/auth/profile")
                        .header("Authorization", "Bearer " + elder01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "realName", "周长青新名",
                                "phone", "13933334444"
                        ))))
                .andExpect(status().isOk());
        assertEquals("周长青新名", jdbcTemplate.queryForObject(
                "SELECT name FROM elder_profile WHERE user_id = 4", String.class));
        assertEquals("13933334444", jdbcTemplate.queryForObject(
                "SELECT phone FROM elder_profile WHERE user_id = 4", String.class));
    }

    @Test
    @Transactional
    @DisplayName("5. P2-6/P2-8/NEW-P2-1: 推荐分算法一致、非数字编号后缀防冲突、非法参数返400")
    void p2_recommendScoreConsistencyCodeSeqAndBadRequestMappingShouldWork() throws Exception {
        String adminToken = loginAndGetToken("admin", "Yilin@2026");

        // 5.1 存在非数字手工编码时自动流水号仍正常递增
        jdbcTemplate.update("""
                INSERT INTO service_item (community_id, item_code, item_name, category, duration_minutes, price, subsidy_eligible, status)
                VALUES (1, 'SV_CUSTOM_X', '手工编码项目', 'MEAL', 30, 30.00, 1, 1)
                """);
        mockMvc.perform(post("/api/v1/service-items")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "communityId", 1L,
                                "itemName", "自动生成编码项目",
                                "category", "MEAL",
                                "durationMinutes", 30,
                                "price", 35.00
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        // 5.2 非法路径参数与查询日期格式返回 400 而非 500
        mockMvc.perform(get("/api/v1/orders/not-a-number")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        mockMvc.perform(get("/api/v1/emergencies")
                        .param("dateFrom", "2026-99-99")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        // 5.3 推荐分 findScoreForStaff 与 computeCandidates 分值一致
        ServiceOrder pendingOrder = serviceOrderMapper.selectById(4L);
        if (pendingOrder != null && OrderStatus.PENDING_DISPATCH.name().equals(pendingOrder.getOrderStatus())) {
            List<RecommendStaffVO> candidates = staffRecommendService.computeCandidates(pendingOrder);
            for (RecommendStaffVO c : candidates) {
                BigDecimal score = staffRecommendService.findScoreForStaff(pendingOrder, c.getStaffId());
                assertEquals(c.getRecommendScore(), score);
            }
        }
    }

    @Test
    @Transactional
    @DisplayName("6. P3: 停用老人禁下单、未满排班禁设FULL、解绑家属不收出发通知、限流IP桶不因成功登录清零")
    void p3_businessGuardsNotificationsAndRateLimiterShouldWork() throws Exception {
        String staff01Token = loginAndGetToken("staff01", "Yilin@2026");
        String family01Token = loginAndGetToken("family01", "Yilin@2026");
        String worker01Token = loginAndGetToken("worker01", "Yilin@2026");

        // 6.1 停用老人下单应返回 400
        jdbcTemplate.update("UPDATE elder_profile SET status = 0 WHERE id = 1");
        mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", "Bearer " + family01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "elderId", 1L,
                                "serviceItemId", 1L,
                                "appointmentDate", LocalDate.now().plusDays(1).toString(),
                                "appointmentSlot", "MORNING",
                                "serviceAddress", "阳光花园1号楼101室",
                                "contactPhone", "13800000006"
                        ))))
                .andExpect(status().isBadRequest());
        jdbcTemplate.update("UPDATE elder_profile SET status = 1 WHERE id = 1");

        // 6.2 未满排班手工设 FULL 返回 400
        jdbcTemplate.update("""
                INSERT INTO staff_schedule (staff_id, community_id, work_date, shift_slot, max_orders, booked_orders, schedule_status, version)
                VALUES (1, 1, ?, 'EVENING', 3, 1, 'AVAILABLE', 0)
                """, LocalDate.now().plusDays(5));
        Long notFullScheduleId = jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        mockMvc.perform(put("/api/v1/staff/schedules/" + notFullScheduleId)
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "maxOrders", 3,
                                "scheduleStatus", "FULL"
                        ))))
                .andExpect(status().isBadRequest());

        // 6.3 家属代约后解除绑定，服务人员出发不再向已解绑家属发通知
        jdbcTemplate.update("""
                INSERT INTO service_order (order_no, community_id, elder_id, requester_user_id, service_item_id, appointment_date, appointment_slot, service_address, contact_phone, total_amount, order_status, version)
                VALUES ('ORD_P3_UNBIND', 1, 1, 6, 1, ?, 'MORNING', '阳光花园1号楼101室', '13800000006', 25.00, 'ACCEPTED', 1)
                """, LocalDate.now());
        Long testOrderId = jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        jdbcTemplate.update("""
                INSERT INTO order_dispatch (order_id, staff_id, schedule_id, dispatcher_user_id, recommend_score, dispatch_status, dispatched_at, responded_at)
                VALUES (?, 1, 1, 2, 90.00, 'ACCEPTED', NOW(), NOW())
                """, testOrderId);
        // 解绑 family01(user_id=6)
        jdbcTemplate.update("UPDATE family_relation SET deleted = 1 WHERE elder_id = 1 AND family_user_id = 6");
        long notifyBefore = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_notification WHERE receiver_user_id = 6 AND biz_id = ?",
                Long.class, testOrderId);
        mockMvc.perform(post("/api/v1/orders/" + testOrderId + "/depart")
                        .header("Authorization", "Bearer " + worker01Token))
                .andExpect(status().isOk());
        long notifyAfter = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_notification WHERE receiver_user_id = 6 AND biz_id = ?",
                Long.class, testOrderId);
        assertEquals(notifyBefore, notifyAfter);

        // 6.4 维持既有角色隔离契约：WORKER 不可查看客户评价详情 (403)
        mockMvc.perform(get("/api/v1/orders/1/evaluation")
                        .header("Authorization", "Bearer " + worker01Token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        // 6.5 LoginRateLimiter.clearOnSuccess 不重置来源 IP 连续失败计数
        String attackerIp = "203.0.113.55";
        for (int i = 0; i < 20; i++) {
            loginRateLimiter.recordFailure("target_user_" + (i % 5), attackerIp);
        }
        loginRateLimiter.clearOnSuccess("legit_user", attackerIp);
        assertThrows(RuntimeException.class, () -> loginRateLimiter.checkAllowed("another_target", attackerIp));
    }

    private Long insertUser(String username, String realName, Long communityId, String userType, Long roleId) {
        jdbcTemplate.update("""
                INSERT INTO sys_user (username, password_hash, real_name, phone, gender, community_id, user_type, status, token_version)
                VALUES (?, ?, ?, '13800007777', 1, ?, ?, 1, 0)
                """, username, passwordEncoder.encode("Yilin@2026"), realName, communityId, userType);
        Long userId = jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        jdbcTemplate.update("INSERT INTO sys_user_role (user_id, role_id) VALUES (?, ?)", userId, roleId);
        return userId;
    }

    private String loginAndGetToken(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", username,
                                "password", password
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .path("data").path("token").asText();
    }
}
