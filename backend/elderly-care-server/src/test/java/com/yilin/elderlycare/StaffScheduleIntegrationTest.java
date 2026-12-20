package com.yilin.elderlycare;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 任务4：服务人员排班管理集成测试（直连真实 MySQL 8）
 */
@SpringBootTest
@AutoConfigureMockMvc
class StaffScheduleIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    @Transactional
    @DisplayName("1. 批量生成3天×2人=6条→重复调用skippedCount=6→超过31天返回400")
    void batchGenerateAndSkipDuplicatesShouldWork() throws Exception {
        String adminToken = loginAndGetToken("admin", "Yilin@2026");

        LocalDate batchFrom = LocalDate.now().plusDays(15);
        LocalDate batchTo = batchFrom.plusDays(2);
        Map<String, Object> batchReq = Map.of(
                "staffIds", List.of(1L, 2L),
                "dateFrom", batchFrom.toString(),
                "dateTo", batchTo.toString(),
                "shiftSlots", List.of("MORNING"),
                "maxOrders", 3
        );

        // 首次批量生成 3 天 × 2 人 = 6 条
        mockMvc.perform(post("/api/v1/staff/schedules/batch")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(batchReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.totalRequested").value(6))
                .andExpect(jsonPath("$.data.createdCount").value(6))
                .andExpect(jsonPath("$.data.skippedCount").value(0));

        // 相同参数重复调用应全部跳过：skippedCount = 6
        mockMvc.perform(post("/api/v1/staff/schedules/batch")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(batchReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.createdCount").value(0))
                .andExpect(jsonPath("$.data.skippedCount").value(6));

        // 超过 31 天跨度返回 400
        Map<String, Object> overLimitReq = Map.of(
                "staffIds", List.of(1L),
                "dateFrom", "2026-12-01",
                "dateTo", "2027-01-01",
                "shiftSlots", List.of("MORNING"),
                "maxOrders", 2
        );
        mockMvc.perform(post("/api/v1/staff/schedules/batch")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(overLimitReq)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
    }

    @Test
    @Transactional
    @DisplayName("2. 单条新增→修改(忽略bookedOrders)→删已占单班次409→删空闲班次并重建恢复")
    void singleCrudBookedProtectionAndRestoreShouldWork() throws Exception {
        String adminToken = loginAndGetToken("admin", "Yilin@2026");

        String testWorkDate = LocalDate.now().plusDays(20).toString();
        Map<String, Object> createReq = Map.of(
                "staffId", 1L,
                "workDate", testWorkDate,
                "shiftSlot", "EVENING",
                "maxOrders", 2
        );
        MvcResult createRes = mockMvc.perform(post("/api/v1/staff/schedules")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", notNullValue()))
                .andReturn();
        long scheduleId = objectMapper.readTree(createRes.getResponse().getContentAsString()).path("data").asLong();

        // 修改容量与状态，携带 bookedOrders=99 验证被忽略
        Map<String, Object> updateReq = new LinkedHashMap<>();
        updateReq.put("maxOrders", 4);
        updateReq.put("scheduleStatus", "OFF");
        updateReq.put("bookedOrders", 99);

        mockMvc.perform(put("/api/v1/staff/schedules/" + scheduleId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateReq)))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/staff/schedules")
                        .param("staffId", "1")
                        .param("workDateFrom", testWorkDate)
                        .param("workDateTo", testWorkDate)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].maxOrders").value(4))
                .andExpect(jsonPath("$.data.records[0].scheduleStatus").value("OFF"))
                .andExpect(jsonPath("$.data.records[0].bookedOrders").value(0));

        // 删除已占单班次 id=2 (booked_orders=1) → 409 CONFLICT
        mockMvc.perform(delete("/api/v1/staff/schedules/2")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409))
                .andExpect(jsonPath("$.message", containsString("已被占用")));

        // 删除空闲班次 → 200，再按同唯一键新增应原位恢复成功
        mockMvc.perform(delete("/api/v1/staff/schedules/" + scheduleId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/staff/schedules")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "staffId", 1L,
                                "workDate", testWorkDate,
                                "shiftSlot", "EVENING",
                                "maxOrders", 3
                        ))))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/staff/schedules")
                        .param("staffId", "1")
                        .param("workDateFrom", testWorkDate)
                        .param("workDateTo", testWorkDate)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.records[0].maxOrders").value(3))
                .andExpect(jsonPath("$.data.records[0].scheduleStatus").value("AVAILABLE"));
    }

    @Test
    @Transactional
    @DisplayName("3. DISPATCHER社区边界隔离：只看本社区排班，操作异社区人员/排班返回403")
    void staffCommunityIsolationShouldHold() throws Exception {
        String staff01Token = loginAndGetToken("staff01", "Yilin@2026");

        // 种子数据中共6条排班：社区1有5条，社区2有1条(id=6)
        LocalDate seedFrom = LocalDate.now().minusDays(2);
        LocalDate seedTo = LocalDate.now().plusDays(3);
        mockMvc.perform(get("/api/v1/staff/schedules")
                        .param("workDateFrom", seedFrom.toString())
                        .param("workDateTo", seedTo.toString())
                        .header("Authorization", "Bearer " + staff01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(5));

        // 为社区2人员 staffId=3 单条排班 → 403
        mockMvc.perform(post("/api/v1/staff/schedules")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "staffId", 3L,
                                "workDate", LocalDate.now().plusDays(15).toString(),
                                "shiftSlot", "MORNING",
                                "maxOrders", 2
                        ))))
                .andExpect(status().isForbidden());

        // 批量排班混入社区2人员 staffId=3 → 403
        mockMvc.perform(post("/api/v1/staff/schedules/batch")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "staffIds", List.of(1L, 3L),
                                "dateFrom", "2026-12-20",
                                "dateTo", "2026-12-21",
                                "shiftSlots", List.of("MORNING"),
                                "maxOrders", 2
                        ))))
                .andExpect(status().isForbidden());

        // 修改/删除社区2排班 id=6 → 403
        mockMvc.perform(delete("/api/v1/staff/schedules/6")
                        .header("Authorization", "Bearer " + staff01Token))
                .andExpect(status().isForbidden());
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
