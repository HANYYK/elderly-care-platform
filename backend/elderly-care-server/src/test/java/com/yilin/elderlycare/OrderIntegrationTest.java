package com.yilin.elderlycare;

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
import java.util.LinkedHashMap;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 任务5：服务预约下单与订单查询集成测试（直连真实 MySQL 8）
 */
@SpringBootTest
@AutoConfigureMockMvc
class OrderIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @Transactional
    void resourceGapNamesRequiredSkillWhenNoShiftIsAvailable() throws Exception {
        String token = loginAndGetToken("admin", "Yilin@2026");
        LocalDate day = LocalDate.now().plusDays(3);
        jdbcTemplate.update("UPDATE service_order SET appointment_date=?,order_status='PENDING_DISPATCH' WHERE id=1",day);
        jdbcTemplate.update("UPDATE staff_schedule SET schedule_status='OFF' WHERE work_date=?",day);
        mockMvc.perform(get("/api/v1/dashboard/resource-gap").header("Authorization","Bearer "+token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.orderId == 1)].reason",
                        org.hamcrest.Matchers.hasItem(containsString("老年营养配餐与送餐"))));
    }

    @Test
    @Transactional
    void recurringCareIsScopedAndIdempotent() throws Exception {
        String family = "Bearer " + loginAndGetToken("family01", "Yilin@2026");
        String elder = "Bearer " + loginAndGetToken("elder01", "Yilin@2026");
        var start = LocalDate.now().plusDays(16);
        var booking = Map.of("elderId", 1, "serviceItemId", 1, "appointmentDate", start,
                "appointmentSlot", "MORNING", "serviceAddress", "测试地址", "contactPhone", "13800000004",
                "requestId", "aabbccdd11223344aabbccdd11223344");
        String data = objectMapper.writeValueAsString(Map.of("booking", booking, "dates", java.util.List.of(start, start.plusWeeks(1))));
        long id = objectMapper.readTree(mockMvc.perform(post("/api/v1/orders/plans").header("Authorization", family)
                        .contentType(MediaType.APPLICATION_JSON).content(data))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).path("data").asLong();
        mockMvc.perform(post("/api/v1/orders/plans").header("Authorization", family)
                        .contentType(MediaType.APPLICATION_JSON).content(data))
                .andExpect(jsonPath("$.data").value(id));
        String path = "/api/v1/orders/" + id + "/plan/";
        mockMvc.perform(post(path + "pause").header("Authorization", elder)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/orders/timeline/2").header("Authorization", family)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/elders/1/assessments/latest").header("Authorization", elder)).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/elders/1/assessments/latest").header("Authorization", family)).andExpect(status().isOk());
        for (String action : java.util.List.of("pause", "resume")) {
            mockMvc.perform(post(path + action).header("Authorization", family))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data").value(2));
        }
        jdbcTemplate.update("UPDATE service_order SET order_status='ACCEPTED' WHERE id=?", id);
        mockMvc.perform(post(path + "cancel").header("Authorization", family))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data").value(1));
        mockMvc.perform(get("/api/v1/orders/" + id).header("Authorization", family))
                .andExpect(jsonPath("$.data.orderStatus").value("ACCEPTED"));
        mockMvc.perform(post(path + "resume").header("Authorization", family)).andExpect(status().isBadRequest());
    }

    @Test
    @Transactional
    @DisplayName("1. elder01为本人下单(忽略前端金额)成功→状态PENDING_REVIEW→取消成功变CANCELLED")
    void elderCreateAndCancelPendingReviewOrderShouldSucceed() throws Exception {
        String elderToken = loginAndGetToken("elder01", "Yilin@2026");

        Map<String, Object> createPayload = new LinkedHashMap<>();
        createPayload.put("requestId", "1234567890abcdef1234567890abcdef");
        createPayload.put("elderId", 1L);
        createPayload.put("serviceItemId", 1L);
        createPayload.put("appointmentDate", LocalDate.now().plusDays(14).toString());
        createPayload.put("appointmentSlot", "MORNING");
        createPayload.put("serviceAddress", "阳光花园1号楼101室");
        createPayload.put("contactPhone", "13800000004");
        createPayload.put("remark", "少盐少油");
        // 恶意篡改金额应被服务端忽略，仍按服务项目定价 25.00 计算
        createPayload.put("totalAmount", 0.01);

        MvcResult createRes = mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", "Bearer " + elderToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createPayload)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data", notNullValue()))
                .andReturn();

        long orderId = objectMapper.readTree(createRes.getResponse().getContentAsString()).path("data").asLong();

        // 同 requestId 幂等重试返回原订单号，且支持多状态 statuses 与 elderId 筛选
        mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", "Bearer " + elderToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createPayload)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(orderId));
        String family = "Bearer " + loginAndGetToken("family01", "Yilin@2026");
        mockMvc.perform(get("/api/v1/orders").header("Authorization", family)
                        .param("statuses", "PENDING_REVIEW,ACCEPTED").param("elderId", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.records[0].id").value(orderId));
        mockMvc.perform(get("/api/v1/orders").header("Authorization", family)
                        .param("elderId", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));

        // 详情验证：状态 PENDING_REVIEW、金额 25.00、订单号 ORD 开头、组装字段完整
        mockMvc.perform(get("/api/v1/orders/" + orderId)
                        .header("Authorization", "Bearer " + elderToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderNo", startsWith("ORD")))
                .andExpect(jsonPath("$.data.orderStatus").value("PENDING_REVIEW"))
                .andExpect(jsonPath("$.data.totalAmount").value(25.0))
                .andExpect(jsonPath("$.data.elderName").value("周长青"))
                .andExpect(jsonPath("$.data.serviceItemName").value("长者营养午餐配送"));

        // 取消刚刚创建的 PENDING_REVIEW 订单
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/cancel")
                        .header("Authorization", "Bearer " + elderToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("cancelReason", "临时外出改期"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        mockMvc.perform(get("/api/v1/orders/" + orderId)
                        .header("Authorization", "Bearer " + elderToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderStatus").value("CANCELLED"))
                .andExpect(jsonPath("$.data.cancelReason").value("临时外出改期"));
    }

    @Test
    @Transactional
    @DisplayName("2. family01为未绑定/未审批老人下单→403；已下架项目或异社区项目下单→400")
    void forbiddenElderAndInvalidServiceItemShouldFail() throws Exception {
        String familyToken = loginAndGetToken("family01", "Yilin@2026");
        String elderToken = loginAndGetToken("elder01", "Yilin@2026");
        String adminToken = loginAndGetToken("admin", "Yilin@2026");
        String tomorrow = LocalDate.now().plusDays(1).toString();

        // family01 对待审核绑定老人 elderId=3 下单 → 403
        mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", "Bearer " + familyToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "elderId", 3L,
                                "serviceItemId", 1L,
                                "appointmentDate", tomorrow,
                                "appointmentSlot", "MORNING",
                                "serviceAddress", "阳光花园5号楼304室",
                                "contactPhone", "13800000006"
                        ))))
                .andExpect(status().isForbidden());

        // family01 对无绑定关系老人 elderId=2 下单 → 403
        mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", "Bearer " + familyToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "elderId", 2L,
                                "serviceItemId", 1L,
                                "appointmentDate", tomorrow,
                                "appointmentSlot", "MORNING",
                                "serviceAddress", "翠湖雅苑3号楼202室",
                                "contactPhone", "13800000006"
                        ))))
                .andExpect(status().isForbidden());

        // 临时下架项目 id=1 后再下单 → 400
        mockMvc.perform(patch("/api/v1/service-items/1/status")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", 0))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", "Bearer " + elderToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "elderId", 1L,
                                "serviceItemId", 1L,
                                "appointmentDate", tomorrow,
                                "appointmentSlot", "AFTERNOON",
                                "serviceAddress", "阳光花园1号楼101室",
                                "contactPhone", "13800000004"
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("不可预约")));

        // 社区1老人预约社区2专属项目 id=5 → 400
        mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", "Bearer " + elderToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "elderId", 1L,
                                "serviceItemId", 5L,
                                "appointmentDate", tomorrow,
                                "appointmentSlot", "AFTERNOON",
                                "serviceAddress", "阳光花园1号楼101室",
                                "contactPhone", "13800000004"
                        ))))
                .andExpect(status().isBadRequest());
    }

    @Test
    @Transactional
    @DisplayName("3. COMPLETED订单取消返回409(elder01)、ADMIN取消返回403；staff02查询仅见社区2订单且越权查社区1订单返回403")
    void cancelCompletedReturnsConflictAndStaffCommunityIsolationHolds() throws Exception {
        String adminToken = loginAndGetToken("admin", "Yilin@2026");
        String elder01Token = loginAndGetToken("elder01", "Yilin@2026");
        String staff02Token = loginAndGetToken("staff02", "Yilin@2026");

        // ADMIN 已被收回 order:cancel 权限 -> 403
        mockMvc.perform(post("/api/v1/orders/2/cancel")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("cancelReason", "管理员无权取消订单"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        // 事务内将订单 id=2 状态置为 COMPLETED，使用 elder01 验证取消拦截 409
        jdbcTemplate.update("UPDATE service_order SET order_status = 'COMPLETED' WHERE id = 2");

        mockMvc.perform(post("/api/v1/orders/2/cancel")
                        .header("Authorization", "Bearer " + elder01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("cancelReason", "测试取消已完成订单"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409))
                .andExpect(jsonPath("$.message", containsString("不允许取消")));

        // staff02 属社区2，仅可见社区2订单 ORD202612090002（看不到社区1的4笔订单）
        mockMvc.perform(get("/api/v1/orders")
                        .header("Authorization", "Bearer " + staff02Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].orderNo").value("ORD202612090002"));

        // staff02 越权查看社区1订单 id=4 详情 → 403
        mockMvc.perform(get("/api/v1/orders/4")
                        .header("Authorization", "Bearer " + staff02Token))
                .andExpect(status().isForbidden());
    }

    @Test
    @Transactional
    void replayAndConflictPolicies() throws Exception {
        String token=loginAndGetToken("elder01","Yilin@2026");
        Map<String,Object> body=new LinkedHashMap<>(Map.of("elderId",1,"serviceItemId",2,
            "appointmentDate",LocalDate.now().plusDays(22).toString(),"appointmentSlot","MORNING",
            "serviceAddress","虚拟地址","contactPhone","13800000004","requestId","test-booking-01",
            "serviceDetails",Map.of("areas","卧室","supplies","家中提供","tasks","地面清洁")));
        long first=submit(token,body,200);
        org.junit.jupiter.api.Assertions.assertEquals(first,submit(token,body,200));
        body.put("remark","changed");
        submit(token,body,409);
        body.put("requestId","test-booking-02");
        submit(token,body,409);
        body.put("serviceItemId",4);
        body.remove("serviceDetails");
        submit(token,body,409);
        body.put("confirmSlotConflict",true);
        submit(token,body,200);
        org.junit.jupiter.api.Assertions.assertEquals(2,jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM service_order WHERE request_id LIKE 'test-booking-%'",Integer.class));
    }

    private long submit(String token,Map<String,Object> body,int code) throws Exception {
        var result=mockMvc.perform(post("/api/v1/orders").header("Authorization","Bearer "+token)
            .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body)))
            .andExpect(status().is(code)).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).path("data").asLong();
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
