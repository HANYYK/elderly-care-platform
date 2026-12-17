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

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.notNullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 任务18：修改密码与个人资料自助接口集成测试
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class PasswordChangeIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("1. 修改密码异常参数校验：原密码错误、纯数字弱口令、系统初始口令、确认密码不一致及与原密码相同")
    void changePasswordShouldRejectInvalidInputs() throws Exception {
        String staffToken = loginAndGetToken("staff02", "Yilin@2026");

        // 1.1 未登录访问返回 401
        mockMvc.perform(post("/api/v1/auth/password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "oldPassword", "Yilin@2026",
                                "newPassword", "Staff@2027",
                                "confirmPassword", "Staff@2027"
                        ))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));

        // 1.2 原密码不正确 -> 400
        mockMvc.perform(post("/api/v1/auth/password")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "oldPassword", "WrongOld@123",
                                "newPassword", "Staff@2027",
                                "confirmPassword", "Staff@2027"
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message", containsString("原密码不正确")));

        // 1.3 纯数字新密码 ("12345678") -> 400
        mockMvc.perform(post("/api/v1/auth/password")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "oldPassword", "Yilin@2026",
                                "newPassword", "12345678",
                                "confirmPassword", "12345678"
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message", containsString("字母和数字")));

        // 1.4 两次输入的新密码不一致 -> 400
        mockMvc.perform(post("/api/v1/auth/password")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "oldPassword", "Yilin@2026",
                                "newPassword", "Staff@2027",
                                "confirmPassword", "Staff@2028"
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message", containsString("不一致")));

        // 1.5 新密码与原密码相同 ("Yilin@2026") -> 400
        mockMvc.perform(post("/api/v1/auth/password")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "oldPassword", "Yilin@2026",
                                "newPassword", "Yilin@2026",
                                "confirmPassword", "Yilin@2026"
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        // 1.6 先改密为非常规口令，再尝试改回系统初始口令 "Yilin@2026" -> 400
        mockMvc.perform(post("/api/v1/auth/password")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "oldPassword", "Yilin@2026",
                                "newPassword", "Staff@2027",
                                "confirmPassword", "Staff@2027"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        String newStaffToken = loginAndGetToken("staff02", "Staff@2027");
        mockMvc.perform(post("/api/v1/auth/password")
                        .header("Authorization", "Bearer " + newStaffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "oldPassword", "Staff@2027",
                                "newPassword", "Yilin@2026",
                                "confirmPassword", "Yilin@2026"
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message", containsString("系统初始口令")));
    }

    @Test
    @DisplayName("2. 合法修改密码后旧 JWT 立即吊销、新密码可登录且旧密码失效")
    void validPasswordChangeShouldRevokeOldTokenAndUpdateCredentials() throws Exception {
        String oldToken = loginAndGetToken("elder01", "Yilin@2026");

        MvcResult changeRes = mockMvc.perform(post("/api/v1/auth/password")
                        .header("Authorization", "Bearer " + oldToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "oldPassword", "Yilin@2026",
                                "newPassword", "Elder@2027",
                                "confirmPassword", "Elder@2027"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.message", containsString("请重新登录")))
                .andReturn();

        JsonNode changeJson = objectMapper.readTree(changeRes.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals(200, changeJson.path("code").asInt());

        // 旧 JWT 已被吊销，调用 /me 返回 401
        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + oldToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));

        // 旧密码无法继续登录
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "elder01",
                                "password", "Yilin@2026"
                        ))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));

        // 新密码登录成功，且响应与 /me 中包含 lastLoginTime
        String newToken = loginAndGetToken("elder01", "Elder@2027");
        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + newToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.username").value("elder01"))
                .andExpect(jsonPath("$.data.lastLoginTime", notNullValue()));
    }

    @Test
    @DisplayName("3. 修改个人资料仅更新 realName 与 phone，忽略越权字段并实时反映到 /me")
    void updateProfileShouldUpdateAllowedFieldsOnlyAndReflectInMe() throws Exception {
        String staffToken = loginAndGetToken("staff02", "Yilin@2026");

        // 3.1 非法手机号应被校验拒绝
        mockMvc.perform(put("/api/v1/auth/profile")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "realName", "李护理",
                                "phone", "12345"
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        // 3.2 携带越权字段（username/userType/communityId）提交更新，仅 realName 和 phone 生效
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("realName", "  李护工新名  ");
        payload.put("phone", "13912345678");
        payload.put("username", "hacked_admin");
        payload.put("userType", "AREA_ADMIN");
        payload.put("communityId", 999L);

        MvcResult updateRes = mockMvc.perform(put("/api/v1/auth/profile")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.realName").value("李护工新名"))
                .andExpect(jsonPath("$.data.phone").value("13912345678"))
                .andExpect(jsonPath("$.data.username").value("staff02"))
                .andExpect(jsonPath("$.data.userType").value("DISPATCHER"))
                .andExpect(jsonPath("$.data.communityId").value(2))
                .andExpect(jsonPath("$.data.lastLoginTime", notNullValue()))
                .andReturn();

        String updateBody = updateRes.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(updateBody.contains("李护工新名"));

        // 3.3 查询 /api/v1/auth/me 验证最新姓名、电话与 lastLoginTime
        MvcResult meRes = mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.realName").value("李护工新名"))
                .andExpect(jsonPath("$.data.phone").value("13912345678"))
                .andExpect(jsonPath("$.data.username").value("staff02"))
                .andExpect(jsonPath("$.data.userType").value("DISPATCHER"))
                .andExpect(jsonPath("$.data.communityId").value(2))
                .andExpect(jsonPath("$.data.lastLoginTime", notNullValue()))
                .andReturn();

        JsonNode meJson = objectMapper.readTree(meRes.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals("staff02", meJson.path("data").path("username").asText());

        // 3.4 核对数据库真实记录未被越权篡改
        Map<String, Object> dbRow = jdbcTemplate.queryForMap(
                "SELECT username, real_name, phone, user_type, community_id, last_login_time FROM sys_user WHERE username = ?",
                "staff02");
        assertEquals("staff02", dbRow.get("username"));
        assertEquals("李护工新名", dbRow.get("real_name"));
        assertEquals("13912345678", dbRow.get("phone"));
        assertEquals("DISPATCHER", dbRow.get("user_type"));
        assertEquals(2L, ((Number) dbRow.get("community_id")).longValue());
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
                .andExpect(jsonPath("$.data.token", notNullValue()))
                .andExpect(jsonPath("$.data.user.lastLoginTime", notNullValue()))
                .andReturn();

        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        return root.path("data").path("token").asText();
    }
}
