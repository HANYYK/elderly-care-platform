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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 任务6：订单审核与智能推荐派单集成测试（直连真实 MySQL 8）
 */
@SpringBootTest
@AutoConfigureMockMvc
class DispatchIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @Transactional
    @DisplayName("1. 订单审核通过变PENDING_DISPATCH、驳回缺原因400、非PENDING_REVIEW审核返回409")
    void reviewOrderLifecycleAndGuardsShouldWork() throws Exception {
        String staff02Token = loginAndGetToken("staff02", "Yilin@2026");

        // 驳回缺少原因 → 400
        mockMvc.perform(put("/api/v1/orders/5/review")
                        .header("Authorization", "Bearer " + staff02Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "reviewPass", false,
                                "reviewRemark", "  "
                        ))))
                .andExpect(status().isBadRequest());

        // 审核通过 id=5 → PENDING_DISPATCH
        mockMvc.perform(put("/api/v1/orders/5/review")
                        .header("Authorization", "Bearer " + staff02Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "reviewPass", true,
                                "reviewRemark", "核实老人社区与时间无误，准予派单"
                        ))))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/orders/5")
                        .header("Authorization", "Bearer " + staff02Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderStatus").value("PENDING_DISPATCH"));

        // 对已非 PENDING_REVIEW 状态订单再次审核 → 409 CONFLICT
        mockMvc.perform(put("/api/v1/orders/5/review")
                        .header("Authorization", "Bearer " + staff02Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("reviewPass", true))))
                .andExpect(status().isConflict());
    }

    @Test
    @Transactional
    @DisplayName("2. recommend-staff按分数降序、matchReasons非空，且技能不匹配人员被严格排除")
    void recommendStaffShouldSortByScoreAndExcludeMismatchSkill() throws Exception {
        String staff01Token = loginAndGetToken("staff01", "Yilin@2026");
        LocalDate futureDate = LocalDate.now().plusDays(1);
        jdbcTemplate.update("UPDATE service_order SET appointment_date = ? WHERE id = 4", futureDate);
        jdbcTemplate.update("UPDATE staff_schedule SET work_date = ? WHERE id = 4", futureDate);

        // 给社区1孙建华(id=2, 评分4.85, 含SKILL_ESCORT)补充未来日期 MORNING 排班
        mockMvc.perform(post("/api/v1/staff/schedules")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "staffId", 2L,
                                "workDate", futureDate.toString(),
                                "shiftSlot", "MORNING",
                                "maxOrders", 2
                        ))))
                .andExpect(status().isOk());

        // 新增一位社区1但只有 SKILL_MEAL 技能的无陪诊资质护理员，且赋予同一时段可用排班
        MvcResult staffRes = mockMvc.perform(post("/api/v1/staff")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "staffName", "无陪诊技能人员",
                                "phone", "13900008888",
                                "jobTitle", "助餐专员"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        long mismatchStaffId = objectMapper.readTree(staffRes.getResponse().getContentAsString()).path("data").asLong();

        mockMvc.perform(put("/api/v1/staff/" + mismatchStaffId + "/skills")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "skills", List.of(Map.of("skillId", 1L, "certLevel", "SENIOR"))
                        ))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/staff/schedules")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "staffId", mismatchStaffId,
                                "workDate", futureDate.toString(),
                                "shiftSlot", "MORNING",
                                "maxOrders", 2
                        ))))
                .andExpect(status().isOk());

        // 订单 id=4 需要 SKILL_ESCORT，2026-12-09 MORNING
        MvcResult recRes = mockMvc.perform(get("/api/v1/orders/4/recommend-staff")
                        .header("Authorization", "Bearer " + staff01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(2)))
                .andExpect(jsonPath("$.data[0].matchReasons", not(empty())))
                .andExpect(jsonPath("$.data[1].matchReasons", not(empty())))
                .andReturn();

        JsonNode arr = objectMapper.readTree(recRes.getResponse().getContentAsString()).path("data");
        double firstScore = arr.get(0).path("recommendScore").asDouble();
        double secondScore = arr.get(1).path("recommendScore").asDouble();
        assertTrue(firstScore >= secondScore, "推荐列表应按推荐分降序排列");
        assertEquals(1L, arr.get(0).path("staffId").asLong());
        assertEquals(2L, arr.get(1).path("staffId").asLong());
        assertFalse(arr.toString().contains("无陪诊技能人员"), "技能不匹配人员不得出现在推荐列表中");
    }

    @Test
    @Transactional
    @DisplayName("3. 派单占单(+1)→拒单释放(-1回退PENDING_DISPATCH)→重派并接单→已满排班派单返回409")
    void dispatchRejectAcceptAndFullScheduleGuardShouldWork() throws Exception {
        String staff01Token = loginAndGetToken("staff01", "Yilin@2026");
        String worker01Token = loginAndGetToken("worker01", "Yilin@2026");
        String worker02Token = loginAndGetToken("worker02", "Yilin@2026");
        String elder01Token = loginAndGetToken("elder01", "Yilin@2026");

        // 1) 派单订单 id=4 给赵春梅(staffId=1, scheduleId=4, 0/2→1/2)
        mockMvc.perform(post("/api/v1/orders/4/dispatch")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "staffId", 1L,
                                "scheduleId", 4L
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.dispatchStatus").value("PENDING_ACCEPT"))
                .andExpect(jsonPath("$.data.recommendScore").value(org.hamcrest.Matchers.greaterThan(0.0)));

        Map<String, Object> schedAfterDispatch = jdbcTemplate.queryForMap(
                "SELECT booked_orders, schedule_status FROM staff_schedule WHERE id = 4");
        assertEquals(1, ((Number) schedAfterDispatch.get("booked_orders")).intValue());
        assertEquals("AVAILABLE", schedAfterDispatch.get("schedule_status"));

        // 2) worker02 越权响应指派给 worker01 的单 → 403
        mockMvc.perform(post("/api/v1/orders/4/dispatch/accept")
                        .header("Authorization", "Bearer " + worker02Token))
                .andExpect(status().isForbidden());

        // 3) worker01 拒单 → booked_orders 回退为 0，订单回到 PENDING_DISPATCH
        mockMvc.perform(post("/api/v1/orders/4/dispatch/reject")
                        .header("Authorization", "Bearer " + worker01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("rejectReason", "同时段另有长者需协助"))))
                .andExpect(status().isOk());

        Integer bookedAfterReject = jdbcTemplate.queryForObject(
                "SELECT booked_orders FROM staff_schedule WHERE id = 4", Integer.class);
        assertEquals(0, bookedAfterReject);

        mockMvc.perform(get("/api/v1/orders/4")
                        .header("Authorization", "Bearer " + staff01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderStatus").value("PENDING_DISPATCH"))
                .andExpect(jsonPath("$.data.dispatches", hasSize(1)))
                .andExpect(jsonPath("$.data.dispatches[0].dispatchStatus").value("REJECTED"));

        // 4) 重新派单给赵春梅并接单成功 → ACCEPTED
        mockMvc.perform(post("/api/v1/orders/4/dispatch")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("staffId", 1L, "scheduleId", 4L))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/orders/4/dispatch/accept")
                        .header("Authorization", "Bearer " + worker01Token))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/orders/4")
                        .header("Authorization", "Bearer " + staff01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderStatus").value("ACCEPTED"));

        // 5) 排班已满(id=3, 2026-12-08 AFTERNOON 孙建华 FULL)时派单 → 409 CONFLICT
        MvcResult fullOrderRes = mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", "Bearer " + elder01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "elderId", 1L,
                                "serviceItemId", 3L,
                                "appointmentDate", LocalDate.now().plusDays(14).toString(),
                                "appointmentSlot", "AFTERNOON",
                                "serviceAddress", "阳光花园1号楼101室",
                                "contactPhone", "13800000004"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        long fullTestOrderId = objectMapper.readTree(fullOrderRes.getResponse().getContentAsString())
                .path("data").asLong();

        mockMvc.perform(put("/api/v1/orders/" + fullTestOrderId + "/review")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("reviewPass", true))))
                .andExpect(status().isOk());

        // 动态对齐到种子已满排班 id=3 的工作日期
        jdbcTemplate.update(
                "UPDATE service_order SET appointment_date = (SELECT work_date FROM staff_schedule WHERE id = 3) WHERE id = ?",
                fullTestOrderId);

        mockMvc.perform(post("/api/v1/orders/" + fullTestOrderId + "/dispatch")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "staffId", 2L,
                                "scheduleId", 3L
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409))
                .andExpect(jsonPath("$.message", containsString("已满")));
    }

    private String loginAndGetToken(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", username,
                                "password", password
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .path("data").path("token").asText();
    }
}
