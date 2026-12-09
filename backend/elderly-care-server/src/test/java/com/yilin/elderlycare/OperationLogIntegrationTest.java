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

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 操作审计日志只读查询与权限控制集成测试（直连 MySQL 8，事务回滚）
 */
@SpringBootTest
@AutoConfigureMockMvc
class OperationLogIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    @Transactional
    @DisplayName("1. ADMIN 可分页查询操作日志且非 ADMIN 角色被 403 拦截")
    void adminQuerySuccessAndNonAdminForbidden() throws Exception {
        String adminToken = loginAndGetToken("admin", "Yilin@2026");
        String elderToken = loginAndGetToken("elder01", "Yilin@2026");
        String staffToken = loginAndGetToken("staff01", "Yilin@2026");

        MvcResult adminRes = mockMvc.perform(get("/api/v1/system/logs")
                        .param("pageNum", "1")
                        .param("pageSize", "10")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andReturn();

        JsonNode data = objectMapper.readTree(adminRes.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("data");
        assertTrue(data.path("total").asLong() > 0, "审计日志总数应大于 0");
        JsonNode records = data.path("records");
        assertTrue(records.isArray() && !records.isEmpty(), "分页记录不应为空");

        JsonNode first = records.get(0);
        assertFalse(first.path("module").asText().isBlank());
        assertFalse(first.path("action").asText().isBlank());
        assertFalse(first.path("username").asText().isBlank());
        assertFalse(first.path("ip").asText().isBlank());
        assertTrue(first.has("costMs") && !first.path("costMs").isNull());
        assertFalse(first.path("createTime").asText().isBlank());

        // elder01 与 staff01 均无 system:log:list 权限，必须返回 403
        mockMvc.perform(get("/api/v1/system/logs")
                        .header("Authorization", "Bearer " + elderToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        mockMvc.perform(get("/api/v1/system/logs")
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));
    }

    @Test
    @Transactional
    @DisplayName("2. 模块精确筛选、日期区间筛选与非法参数校验")
    void filterByModuleAndDateRange() throws Exception {
        String adminToken = loginAndGetToken("admin", "Yilin@2026");
        String today = LocalDate.now().toString();

        // 按 module=认证模块 精确筛选，返回结果全部一致
        MvcResult moduleRes = mockMvc.perform(get("/api/v1/system/logs")
                        .param("pageNum", "1")
                        .param("pageSize", "20")
                        .param("module", "认证模块")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode moduleData = objectMapper.readTree(moduleRes.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("data");
        assertTrue(moduleData.path("total").asLong() > 0, "登录操作应产生认证模块审计日志");
        for (JsonNode item : moduleData.path("records")) {
            assertEquals("认证模块", item.path("module").asText());
        }

        // 未来日期区间应排除现有所有记录，返回 total == 0
        mockMvc.perform(get("/api/v1/system/logs")
                        .param("dateFrom", "2099-01-01")
                        .param("dateTo", "2099-01-02")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0))
                .andExpect(jsonPath("$.data.records").isEmpty());

        // 当天日期区间应包含本次测试登录写入的审计记录及操作人真实姓名
        MvcResult todayRes = mockMvc.perform(get("/api/v1/system/logs")
                        .param("dateFrom", today)
                        .param("dateTo", today)
                        .param("module", "认证模块")
                        .param("username", "admin")
                        .param("action", "登录")
                        .param("success", "1")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode todayData = objectMapper.readTree(todayRes.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("data");
        assertTrue(todayData.path("total").asLong() > 0, "当天筛选应命中本次登录日志");
        JsonNode firstToday = todayData.path("records").get(0);
        assertEquals("admin", firstToday.path("username").asText());
        assertEquals("平台管理员", firstToday.path("realName").asText());

        // 非法 success 筛选值返回 400
        mockMvc.perform(get("/api/v1/system/logs")
                        .param("success", "2")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
    }

    @Test
    @Transactional
    @DisplayName("3. 审计日志接口严格只读，写入方法返回 405")
    void writeMethodsNotAllowed() throws Exception {
        String adminToken = loginAndGetToken("admin", "Yilin@2026");

        mockMvc.perform(post("/api/v1/system/logs")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isMethodNotAllowed());

        mockMvc.perform(put("/api/v1/system/logs")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isMethodNotAllowed());

        mockMvc.perform(delete("/api/v1/system/logs")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isMethodNotAllowed());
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
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        String token = root.path("data").path("token").asText();
        assertNotNull(token);
        return token;
    }
}
