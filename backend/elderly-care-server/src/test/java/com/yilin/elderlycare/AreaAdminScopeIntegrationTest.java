package com.yilin.elderlycare;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 任务39：区域管理员 AREA_ADMIN 多社区数据范围隔离与看板聚合集成测试
 */
@SpringBootTest
@AutoConfigureMockMvc
class AreaAdminScopeIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    @Transactional
    @DisplayName("1. AREA_ADMIN(绑定社区1、2)严格隔离未绑定社区3的业务、用户与看板数据")
    void areaAdminShouldOnlyAccessBoundCommunitiesAndBlockUnboundCommunity() throws Exception {
        Long c3Id = insertCommunity("COMM_SCOPE_3", "颐邻·海湾三社区");
        Long c3UserId = insertUser("scope_elder_3", "海湾老人账号", c3Id, "ELDER", 3L);
        Long c3ElderId = insertElder(c3UserId, c3Id, "SQ_SCOPE_03", "海湾李大爷");
        Long c3OrderId = insertOrder("ORD_SCOPE_301", c3Id, c3ElderId, c3UserId, 1L);
        Long c3EmgId = insertEmergency("EMG_SCOPE_301", c3Id, c3ElderId, c3UserId);
        Long c3StaffId = insertStaff(c3Id, "ST_SCOPE_3", "海湾护理员");
        insertSchedule(c3StaffId, c3Id, LocalDate.now().plusDays(1));

        insertUser("area_scope_12", "区域测试员12", null, "AREA_ADMIN", 1L);
        Long area12UserId = jdbcTemplate.queryForObject(
                "SELECT id FROM sys_user WHERE username = 'area_scope_12'", Long.class);
        jdbcTemplate.update("INSERT INTO sys_user_community (user_id, community_id) VALUES (?, 1), (?, 2)",
                area12UserId, area12UserId);

        String area12Token = loginAndGetToken("area_scope_12", "Yilin@2026");

        // 1. 老人列表不含社区3，按 ID 查社区3老人返回 403
        MvcResult elderListRes = mockMvc.perform(get("/api/v1/elders")
                        .param("pageNum", "1")
                        .param("pageSize", "100")
                        .header("Authorization", "Bearer " + area12Token))
                .andExpect(status().isOk())
                .andReturn();
        for (JsonNode rec : readRecords(elderListRes)) {
            long commId = rec.path("communityId").asLong();
            assertTrue(commId == 1L || commId == 2L, "老人列表不得包含未绑定社区");
        }
        mockMvc.perform(get("/api/v1/elders/" + c3ElderId)
                        .header("Authorization", "Bearer " + area12Token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        // 2. 订单列表、应急列表、排班列表仅含 1、2
        MvcResult orderListRes = mockMvc.perform(get("/api/v1/orders")
                        .param("pageNum", "1")
                        .param("pageSize", "100")
                        .header("Authorization", "Bearer " + area12Token))
                .andExpect(status().isOk())
                .andReturn();
        for (JsonNode rec : readRecords(orderListRes)) {
            long commId = rec.path("communityId").asLong();
            assertTrue(commId == 1L || commId == 2L, "订单列表不得包含未绑定社区");
        }
        mockMvc.perform(get("/api/v1/orders/" + c3OrderId)
                        .header("Authorization", "Bearer " + area12Token))
                .andExpect(status().isForbidden());

        MvcResult emgListRes = mockMvc.perform(get("/api/v1/emergencies")
                        .param("pageNum", "1")
                        .param("pageSize", "100")
                        .header("Authorization", "Bearer " + area12Token))
                .andExpect(status().isOk())
                .andReturn();
        for (JsonNode rec : readRecords(emgListRes)) {
            long commId = rec.path("communityId").asLong();
            assertTrue(commId == 1L || commId == 2L, "应急列表不得包含未绑定社区");
        }
        mockMvc.perform(get("/api/v1/emergencies/" + c3EmgId)
                        .header("Authorization", "Bearer " + area12Token))
                .andExpect(status().isForbidden());

        MvcResult schedRes = mockMvc.perform(get("/api/v1/staff/schedules")
                        .param("pageNum", "1")
                        .param("pageSize", "500")
                        .header("Authorization", "Bearer " + area12Token))
                .andExpect(status().isOk())
                .andReturn();
        for (JsonNode rec : readRecords(schedRes)) {
            long commId = rec.path("communityId").asLong();
            assertTrue(commId == 1L || commId == 2L, "排班列表不得包含未绑定社区");
        }

        // 3. 建号到未绑定社区3 -> 403
        Long dispatcherRoleId = jdbcTemplate.queryForObject(
                "SELECT id FROM sys_role WHERE role_code = 'DISPATCHER' LIMIT 1", Long.class);
        Map<String, Object> createInC3 = Map.of(
                "username", "dispatcher_c3_test",
                "password", "Test@2026",
                "realName", "跨区调度员",
                "communityId", c3Id,
                "userType", "DISPATCHER",
                "status", 1,
                "roleIds", List.of(dispatcherRoleId)
        );
        mockMvc.perform(post("/api/v1/system/users")
                        .header("Authorization", "Bearer " + area12Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createInC3)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        // 4. 运营看板：不带参汇总仅统计社区1+2、staffLoadTop为空；带communityId=1返回单社区且有staffLoadTop；带c3Id->403
        MvcResult dashAllRes = mockMvc.perform(get("/api/v1/dashboard/business")
                        .header("Authorization", "Bearer " + area12Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.staffLoadTop", hasSize(0)))
                .andExpect(jsonPath("$.data.communityComparison", hasSize(2)))
                .andReturn();
        JsonNode dashAllData = objectMapper.readTree(dashAllRes.getResponse().getContentAsString()).path("data");
        long boundPendingCount = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM service_order
                WHERE deleted = 0 AND community_id IN (1, 2)
                  AND order_status IN ('PENDING_REVIEW','PENDING_DISPATCH','DISPATCHED','ACCEPTED','IN_SERVICE','PENDING_CONFIRM')
                """, Long.class);
        assertEquals(boundPendingCount, dashAllData.path("kpi").path("pendingOrderCount").asLong());
        for (JsonNode comp : dashAllData.path("communityComparison")) {
            long cid = comp.path("communityId").asLong();
            assertTrue(cid == 1L || cid == 2L, "社区对比仅允许返回绑定社区");
        }

        MvcResult dashC1Res = mockMvc.perform(get("/api/v1/dashboard/business")
                        .param("communityId", "1")
                        .header("Authorization", "Bearer " + area12Token))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode dashC1Data = objectMapper.readTree(dashC1Res.getResponse().getContentAsString()).path("data");
        long c1PendingCount = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM service_order
                WHERE deleted = 0 AND community_id = 1
                  AND order_status IN ('PENDING_REVIEW','PENDING_DISPATCH','DISPATCHED','ACCEPTED','IN_SERVICE','PENDING_CONFIRM')
                """, Long.class);
        assertEquals(c1PendingCount, dashC1Data.path("kpi").path("pendingOrderCount").asLong());
        assertFalse(dashC1Data.path("staffLoadTop").isEmpty(), "单社区视图应正常返回人员负荷Top5");

        mockMvc.perform(get("/api/v1/dashboard/business")
                        .param("communityId", String.valueOf(c3Id))
                        .header("Authorization", "Bearer " + area12Token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        // 5. 区域概览社区数仅等于绑定数 2
        mockMvc.perform(get("/api/v1/dashboard/overview")
                        .header("Authorization", "Bearer " + area12Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalCommunities").value(2));
    }

    @Test
    @Transactional
    @DisplayName("2. 绑定社区为空的新 AREA_ADMIN 所有列表返回空、看板返回零值且不报 500")
    void emptyBoundAreaAdminShouldReturnEmptyListsAndZeroDashboardWithoutError() throws Exception {
        insertUser("area_empty_0", "空绑定区域管理员", null, "AREA_ADMIN", 1L);
        String emptyToken = loginAndGetToken("area_empty_0", "Yilin@2026");

        mockMvc.perform(get("/api/v1/elders")
                        .header("Authorization", "Bearer " + emptyToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0))
                .andExpect(jsonPath("$.data.records", hasSize(0)));

        mockMvc.perform(get("/api/v1/orders")
                        .header("Authorization", "Bearer " + emptyToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));

        mockMvc.perform(get("/api/v1/emergencies")
                        .header("Authorization", "Bearer " + emptyToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));

        mockMvc.perform(get("/api/v1/staff/schedules")
                        .header("Authorization", "Bearer " + emptyToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));

        mockMvc.perform(get("/api/v1/system/users")
                        .header("Authorization", "Bearer " + emptyToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));

        mockMvc.perform(get("/api/v1/system/communities")
                        .header("Authorization", "Bearer " + emptyToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(0)));

        mockMvc.perform(get("/api/v1/dashboard/business")
                        .header("Authorization", "Bearer " + emptyToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.kpi.monthOrderCount").value(0))
                .andExpect(jsonPath("$.data.kpi.pendingOrderCount").value(0))
                .andExpect(jsonPath("$.data.communityComparison", hasSize(0)))
                .andExpect(jsonPath("$.data.staffLoadTop", hasSize(0)));

        mockMvc.perform(get("/api/v1/dashboard/overview")
                        .header("Authorization", "Bearer " + emptyToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalCommunities").value(0))
                .andExpect(jsonPath("$.data.totalUsers").value(0));
    }

    @Test
    @Transactional
    @DisplayName("3. DISPATCHER 传入其他社区 communityId 时应被忽略，仍返回本社区看板数据")
    void dispatcherShouldIgnoreCommunityIdParamOnBusinessDashboard() throws Exception {
        String staff01Token = loginAndGetToken("staff01", "Yilin@2026");

        MvcResult baselineRes = mockMvc.perform(get("/api/v1/dashboard/business")
                        .header("Authorization", "Bearer " + staff01Token))
                .andExpect(status().isOk())
                .andReturn();
        MvcResult tamperedRes = mockMvc.perform(get("/api/v1/dashboard/business")
                        .param("communityId", "2")
                        .header("Authorization", "Bearer " + staff01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.communityComparison").doesNotExist())
                .andReturn();

        JsonNode baseKpi = objectMapper.readTree(baselineRes.getResponse().getContentAsString()).path("data").path("kpi");
        JsonNode tamperedKpi = objectMapper.readTree(tamperedRes.getResponse().getContentAsString()).path("data").path("kpi");
        assertEquals(baseKpi, tamperedKpi);
    }

    @Test
    @Transactional
    @DisplayName("4. AREA_ADMIN 新建社区后自动绑定并立即可见，重名返回 409，DISPATCHER 调用返回 403")
    void areaAdminCanCreateCommunityAndAutoBindWhileOthersBlocked() throws Exception {
        insertUser("area_comm_creator", "新建社区测试员", null, "AREA_ADMIN", 1L);
        String areaToken = loginAndGetToken("area_comm_creator", "Yilin@2026");

        // 新建社区成功并自动绑定到当前 AREA_ADMIN 名下
        MvcResult createRes = mockMvc.perform(post("/api/v1/system/communities")
                        .header("Authorization", "Bearer " + areaToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "communityName", "颐邻·秋月社区",
                                "address", "秋月路188号",
                                "contactName", "李主任",
                                "contactPhone", "13900008899"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.id").isNumber())
                .andExpect(jsonPath("$.data.communityName").value("颐邻·秋月社区"))
                .andReturn();
        long createdId = objectMapper.readTree(createRes.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        // /auth/me 与 /system/communities 立即可见新建社区（无需重新登录）
        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + areaToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.boundCommunityIds[0]").value(createdId));

        MvcResult commListRes = mockMvc.perform(get("/api/v1/system/communities")
                        .header("Authorization", "Bearer " + areaToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode commArr = objectMapper.readTree(commListRes.getResponse().getContentAsString()).path("data");
        assertEquals(1, commArr.size());
        assertEquals(createdId, commArr.get(0).path("id").asLong());

        // 同名社区 -> 409
        mockMvc.perform(post("/api/v1/system/communities")
                        .header("Authorization", "Bearer " + areaToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "communityName", "颐邻·秋月社区"
                        ))))
                .andExpect(status().isConflict());

        // DISPATCHER 调新建社区 -> 403
        String staff01Token = loginAndGetToken("staff01", "Yilin@2026");
        mockMvc.perform(post("/api/v1/system/communities")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "communityName", "越界新建社区"
                        ))))
                .andExpect(status().isForbidden());
    }

    private JsonNode readRecords(MvcResult res) throws Exception {
        return objectMapper.readTree(res.getResponse().getContentAsString()).path("data").path("records");
    }

    private Long insertCommunity(String code, String name) {
        jdbcTemplate.update("""
                INSERT INTO community_info (community_code, community_name, province, city, district, address, contact_name, contact_phone, status)
                VALUES (?, ?, '上海市', '上海市', '浦东新区', '海湾测试路99号', '海湾联系人', '13800009988', 1)
                """, code, name);
        return jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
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

    private Long insertElder(Long userId, Long communityId, String elderCode, String name) {
        jdbcTemplate.update("""
                INSERT INTO elder_profile (user_id, community_id, elder_code, name, gender, birth_date, phone, address, living_status, care_level, status)
                VALUES (?, ?, ?, ?, 1, '1945-01-01', '13800006666', '海湾3号楼', 'ALONE', 'MILD', 1)
                """, userId, communityId, elderCode, name);
        return jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    private Long insertOrder(String orderNo, Long communityId, Long elderId, Long requesterId, Long serviceItemId) {
        jdbcTemplate.update("""
                INSERT INTO service_order (order_no, community_id, elder_id, requester_user_id, service_item_id, appointment_date, appointment_slot, service_address, contact_phone, total_amount, order_status, version)
                VALUES (?, ?, ?, ?, ?, ?, 'MORNING', '海湾3号楼', '13800006666', 50.00, 'PENDING_REVIEW', 0)
                """, orderNo, communityId, elderId, requesterId, serviceItemId, LocalDate.now().plusDays(1));
        return jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    private Long insertEmergency(String eventNo, Long communityId, Long elderId, Long reporterId) {
        jdbcTemplate.update("""
                INSERT INTO emergency_event (event_no, community_id, elder_id, reporter_user_id, event_type, severity_level, location_text, description, event_status)
                VALUES (?, ?, ?, ?, 'OTHER', 'LOW', '海湾3号楼', '跨社区隔离测试用例', 'REPORTED')
                """, eventNo, communityId, elderId, reporterId);
        return jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    private Long insertStaff(Long communityId, String staffCode, String staffName) {
        jdbcTemplate.update("""
                INSERT INTO service_staff (community_id, staff_code, staff_name, phone, gender, job_title, work_years, avg_rating, service_status)
                VALUES (?, ?, ?, '13800005555', 2, '测试护理员', 3, 5.00, 'ACTIVE')
                """, communityId, staffCode, staffName);
        return jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    private void insertSchedule(Long staffId, Long communityId, LocalDate workDate) {
        jdbcTemplate.update("""
                INSERT INTO staff_schedule (staff_id, community_id, work_date, shift_slot, max_orders, booked_orders, schedule_status, version)
                VALUES (?, ?, ?, 'MORNING', 2, 0, 'AVAILABLE', 0)
                """, staffId, communityId, workDate);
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
