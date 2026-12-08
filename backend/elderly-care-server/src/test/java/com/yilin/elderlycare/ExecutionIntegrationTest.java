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

import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 任务7：服务执行记录（签到/完工提交）集成测试（直连真实 MySQL 8）
 */
@SpringBootTest
@AutoConfigureMockMvc
class ExecutionIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    @Transactional
    @DisplayName("1. 未接单签到409→接单后非本人签到403→本人签到成功IN_SERVICE→重复签到409→完工PENDING_CONFIRM且serviceMinutes>=0")
    void fullExecutionLifecycleAndGuardsShouldWork() throws Exception {
        String worker01Token = loginAndGetToken("worker01", "Yilin@2026");
        String worker02Token = loginAndGetToken("worker02", "Yilin@2026");
        String staff01Token = loginAndGetToken("staff01", "Yilin@2026");
        String staff02Token = loginAndGetToken("staff02", "Yilin@2026");

        // 订单 id=3 当前处于 DISPATCHED（待 worker02 接单），直接签到 → 409 CONFLICT
        mockMvc.perform(post("/api/v1/orders/3/execution/check-in")
                        .header("Authorization", "Bearer " + worker02Token))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409))
                .andExpect(jsonPath("$.message", containsString("未接单")));

        // worker02 接单 → ACCEPTED
        mockMvc.perform(post("/api/v1/orders/3/dispatch/accept")
                        .header("Authorization", "Bearer " + worker02Token))
                .andExpect(status().isOk());

        // worker01 越权签到他人接单订单 → 403
        mockMvc.perform(post("/api/v1/orders/3/execution/check-in")
                        .header("Authorization", "Bearer " + worker01Token))
                .andExpect(status().isForbidden());

        // worker02 签到成功 → 执行记录 IN_PROGRESS，订单 IN_SERVICE
        mockMvc.perform(post("/api/v1/orders/3/execution/check-in")
                        .header("Authorization", "Bearer " + worker02Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.execStatus").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.data.checkInTime", notNullValue()));

        mockMvc.perform(get("/api/v1/orders/3")
                        .header("Authorization", "Bearer " + staff01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderStatus").value("IN_SERVICE"));

        // 重复签到 → 409 CONFLICT
        mockMvc.perform(post("/api/v1/orders/3/execution/check-in")
                        .header("Authorization", "Bearer " + worker02Token))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("已签到")));

        // 过短服务总结(<10字) → 400
        mockMvc.perform(post("/api/v1/orders/3/execution/submit")
                        .header("Authorization", "Bearer " + worker02Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("serviceSummary", "已完工"))))
                .andExpect(status().isBadRequest());

        // 提交合法完工总结 → 订单 PENDING_CONFIRM，execStatus=SUBMITTED，serviceMinutes >= 0
        mockMvc.perform(post("/api/v1/orders/3/execution/submit")
                        .header("Authorization", "Bearer " + worker02Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "serviceSummary", "已完成防滑助浴与安全测温，老人配合良好、身体无异常",
                                "abnormalNote", "浴室地面稍湿，已协助擦干并提示防滑"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.execStatus").value("SUBMITTED"))
                .andExpect(jsonPath("$.data.serviceMinutes", greaterThanOrEqualTo(0)));

        mockMvc.perform(get("/api/v1/orders/3")
                        .header("Authorization", "Bearer " + staff01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderStatus").value("PENDING_CONFIRM"));

        // staff02 越权查社区1执行记录 → 403；staff01 正常查 → 200
        mockMvc.perform(get("/api/v1/orders/3/execution")
                        .header("Authorization", "Bearer " + staff02Token))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/orders/3/execution")
                        .header("Authorization", "Bearer " + staff01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.execStatus").value("SUBMITTED"))
                .andExpect(jsonPath("$.data.serviceMinutes", greaterThanOrEqualTo(0)));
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
