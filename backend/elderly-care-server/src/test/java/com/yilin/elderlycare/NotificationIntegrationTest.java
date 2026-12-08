package com.yilin.elderlycare;

import com.fasterxml.jackson.databind.JsonNode;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 站内通知读取、未读计数、单条/全部已读与任务15紧急上报联动集成测试（直连 MySQL 8，事务回滚）
 */
@SpringBootTest
@AutoConfigureMockMvc
class NotificationIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    @Transactional
    @DisplayName("1. 初始未读计数 + 联动紧急上报递增 + 单条已读幂等 + 全部已读归零")
    void notificationReadAndEmergencyLinkFlow() throws Exception {
        String staff01Token = loginAndGetToken("staff01", "Yilin@2026");
        String elder01Token = loginAndGetToken("elder01", "Yilin@2026");

        // 1.1 staff01 初始有 1 条未读 EMERGENCY 种子通知（id=3）
        mockMvc.perform(get("/api/v1/notifications/unread-count")
                        .header("Authorization", "Bearer " + staff01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(1));

        // 1.2 elder01 上报一条紧急求助 -> staff01 未读数应增至 2，且列表首位为新预警
        MvcResult emgRes = mockMvc.perform(post("/api/v1/emergencies")
                        .header("Authorization", "Bearer " + elder01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "elderId", 1,
                                "eventType", "FALL",
                                "locationText", "阳光花园1号楼101室客厅",
                                "description", "联动通知测试：老人滑倒求助"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        long eventId = objectMapper.readTree(emgRes.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        mockMvc.perform(get("/api/v1/notifications/unread-count")
                        .header("Authorization", "Bearer " + staff01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(2));

        MvcResult listRes = mockMvc.perform(get("/api/v1/notifications")
                        .param("pageNum", "1")
                        .param("pageSize", "10")
                        .param("isRead", "0")
                        .param("notifyType", "EMERGENCY")
                        .header("Authorization", "Bearer " + staff01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.records[0].bizId").value(eventId))
                .andExpect(jsonPath("$.data.records[0].title").value("紧急事件待受理：跌倒求助"))
                .andReturn();

        long newestNotifyId = objectMapper.readTree(listRes.getResponse().getContentAsString())
                .path("data").path("records").get(0).path("id").asLong();

        // 1.3 单条标记已读 -> isRead=1, readTime 非空, 未读数减为 1
        MvcResult firstReadRes = mockMvc.perform(put("/api/v1/notifications/" + newestNotifyId + "/read")
                        .header("Authorization", "Bearer " + staff01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.isRead").value(1))
                .andExpect(jsonPath("$.data.readTime").isNotEmpty())
                .andReturn();
        String firstReadTime = objectMapper.readTree(firstReadRes.getResponse().getContentAsString())
                .path("data").path("readTime").asText();

        // 重复标记幂等，且保留原 readTime
        MvcResult secondReadRes = mockMvc.perform(put("/api/v1/notifications/" + newestNotifyId + "/read")
                        .header("Authorization", "Bearer " + staff01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.isRead").value(1))
                .andReturn();
        String secondReadTime = objectMapper.readTree(secondReadRes.getResponse().getContentAsString())
                .path("data").path("readTime").asText();
        assertEquals(firstReadTime, secondReadTime);

        mockMvc.perform(get("/api/v1/notifications/unread-count")
                        .header("Authorization", "Bearer " + staff01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(1));

        // 1.4 一键全部标记已读 -> 返回更新条数 1，未读数归零
        mockMvc.perform(put("/api/v1/notifications/read-all")
                        .header("Authorization", "Bearer " + staff01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(1));

        mockMvc.perform(get("/api/v1/notifications/unread-count")
                        .header("Authorization", "Bearer " + staff01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(0));
    }

    @Test
    @Transactional
    @DisplayName("2. 越权标记他人通知返回 403，非法筛选参数返回 400")
    void forbiddenCrossUserAndBadFilterParams() throws Exception {
        String staff02Token = loginAndGetToken("staff02", "Yilin@2026");

        // id=3 属于 staff01(user_id=2)，staff02 标记已读应被拒绝 403
        mockMvc.perform(put("/api/v1/notifications/3/read")
                        .header("Authorization", "Bearer " + staff02Token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        // 非法 isRead 参数 -> 400
        mockMvc.perform(get("/api/v1/notifications")
                        .param("isRead", "2")
                        .header("Authorization", "Bearer " + staff02Token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        // 非法 notifyType 参数 -> 400
        mockMvc.perform(get("/api/v1/notifications")
                        .param("notifyType", "INVALID")
                        .header("Authorization", "Bearer " + staff02Token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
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
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
        String token = root.path("data").path("token").asText();
        assertNotNull(token);
        return token;
    }
}
