package com.yilin.elderlycare;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yilin.elderlycare.module.auth.service.CaptchaService;
import com.yilin.elderlycare.security.RegisterRateLimiter;
import org.junit.jupiter.api.BeforeEach;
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

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 任务40：区域管理员自主注册、人机校验限流与上下级建号链路集成测试
 */
@SpringBootTest
@AutoConfigureMockMvc
class RegisterAndHierarchyIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private CaptchaService captchaService;

    @Autowired
    private RegisterRateLimiter registerRateLimiter;

    @BeforeEach
    void resetRateLimit() {
        registerRateLimiter.clearAll();
    }

    @Test
    @Transactional
    @DisplayName("1. 区域管理员自助注册成功：创建社区与账号并自动绑定，支持登录")
    void registerAreaAdminShouldCreateUserCommunityAndAllowLogin() throws Exception {
        CaptchaPair captcha = fetchCaptcha();

        Map<String, Object> body = Map.of(
                "username", "area_reg_01",
                "password", "AreaPass2026",
                "realName", "张区域",
                "phone", "13900001122",
                "communityName", "颐邻·滨江新苑",
                "captchaId", captcha.id(),
                "captchaAnswer", captcha.answer()
        );

        MvcResult res = mockMvc.perform(post("/api/v1/auth/register-area-admin")
                        .with(req -> {
                            req.setRemoteAddr("10.10.0.1");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.userId").isNumber())
                .andExpect(jsonPath("$.data.communityId").isNumber())
                .andReturn();

        JsonNode data = objectMapper.readTree(res.getResponse().getContentAsString()).path("data");
        long userId = data.path("userId").asLong();
        long communityId = data.path("communityId").asLong();

        // 核验数据库记录
        String userType = jdbcTemplate.queryForObject(
                "SELECT user_type FROM sys_user WHERE id = ?", String.class, userId);
        assertEquals("AREA_ADMIN", userType);

        String roleCode = jdbcTemplate.queryForObject(
                "SELECT r.role_code FROM sys_user_role ur JOIN sys_role r ON ur.role_id = r.id WHERE ur.user_id = ?",
                String.class, userId);
        assertEquals("AREA_ADMIN", roleCode);

        Integer boundCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_user_community WHERE user_id = ? AND community_id = ?",
                Integer.class, userId, communityId);
        assertEquals(1, boundCount);

        String commName = jdbcTemplate.queryForObject(
                "SELECT community_name FROM community_info WHERE id = ?", String.class, communityId);
        assertEquals("颐邻·滨江新苑", commName);

        // 新账号可正常登录并查出绑定社区
        String token = loginAndGetToken("area_reg_01", "AreaPass2026");
        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.roles[0]").value("AREA_ADMIN"))
                .andExpect(jsonPath("$.data.boundCommunityIds[0]").value(communityId));
    }

    @Test
    @Transactional
    @DisplayName("2. 注册失败校验：重名账号/逻辑删除同名/重名社区409，弱密码/错验证码400，同IP超5次429")
    void registerFailuresShouldReturnExpectedStatusCodes() throws Exception {
        // 2.1 弱密码 -> 400
        CaptchaPair c1 = fetchCaptcha();
        mockMvc.perform(post("/api/v1/auth/register-area-admin")
                        .with(req -> {
                            req.setRemoteAddr("10.10.0.2");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "weak_reg_01",
                                "password", "123456",
                                "realName", "弱密用户",
                                "communityName", "弱密社区",
                                "captchaId", c1.id(),
                                "captchaAnswer", c1.answer()
                        ))))
                .andExpect(status().isBadRequest());

        // 2.2 错误验证码 & 一次性验证码复用 -> 400
        CaptchaPair c2 = fetchCaptcha();
        mockMvc.perform(post("/api/v1/auth/register-area-admin")
                        .with(req -> {
                            req.setRemoteAddr("10.10.0.3");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "bad_cap_01",
                                "password", "ValidPass2026",
                                "realName", "验证码测试",
                                "communityName", "验证码测试社区",
                                "captchaId", c2.id(),
                                "captchaAnswer", "999"
                        ))))
                .andExpect(status().isBadRequest());

        // 同一个 captchaId 已被消耗，再传正确答案也必须失败
        mockMvc.perform(post("/api/v1/auth/register-area-admin")
                        .with(req -> {
                            req.setRemoteAddr("10.10.0.4");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "reuse_cap_01",
                                "password", "ValidPass2026",
                                "realName", "复用验证码",
                                "communityName", "复用验证码社区",
                                "captchaId", c2.id(),
                                "captchaAnswer", c2.answer()
                        ))))
                .andExpect(status().isBadRequest());

        // 2.3 重复用户名（与已有 admin 同名）-> 409
        CaptchaPair c3 = fetchCaptcha();
        mockMvc.perform(post("/api/v1/auth/register-area-admin")
                        .with(req -> {
                            req.setRemoteAddr("10.10.0.5");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "admin",
                                "password", "ValidPass2026",
                                "realName", "重名管理员",
                                "communityName", "重名账号新社区",
                                "captchaId", c3.id(),
                                "captchaAnswer", c3.answer()
                        ))))
                .andExpect(status().isConflict());

        // 2.4 重复社区名称（与社区1同名）-> 409
        String existingCommName = jdbcTemplate.queryForObject(
                "SELECT community_name FROM community_info WHERE id = 1", String.class);
        CaptchaPair c4 = fetchCaptcha();
        mockMvc.perform(post("/api/v1/auth/register-area-admin")
                        .with(req -> {
                            req.setRemoteAddr("10.10.0.6");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "dup_comm_reg",
                                "password", "ValidPass2026",
                                "realName", "重名社区用户",
                                "communityName", existingCommName,
                                "captchaId", c4.id(),
                                "captchaAnswer", c4.answer()
                        ))))
                .andExpect(status().isConflict());

        // 2.5 逻辑删除过的账号同名依然撞唯一索引 -> 409
        CaptchaPair c5 = fetchCaptcha();
        mockMvc.perform(post("/api/v1/auth/register-area-admin")
                        .with(req -> {
                            req.setRemoteAddr("10.10.0.7");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "deleted_reg_01",
                                "password", "ValidPass2026",
                                "realName", "待删账号",
                                "communityName", "独立待删社区A",
                                "captchaId", c5.id(),
                                "captchaAnswer", c5.answer()
                        ))))
                .andExpect(status().isOk());
        jdbcTemplate.update("UPDATE sys_user SET deleted = 1 WHERE username = 'deleted_reg_01'");

        CaptchaPair c6 = fetchCaptcha();
        mockMvc.perform(post("/api/v1/auth/register-area-admin")
                        .with(req -> {
                            req.setRemoteAddr("10.10.0.8");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "deleted_reg_01",
                                "password", "ValidPass2026",
                                "realName", "冲突已删账号",
                                "communityName", "独立待删社区B",
                                "captchaId", c6.id(),
                                "captchaAnswer", c6.answer()
                        ))))
                .andExpect(status().isConflict());

        // 2.6 同 IP 超过 5 次注册请求 -> 第 6 次返回 429
        for (int i = 0; i < 5; i++) {
            CaptchaPair cx = fetchCaptcha();
            mockMvc.perform(post("/api/v1/auth/register-area-admin")
                            .with(req -> {
                                req.setRemoteAddr("10.99.99.99");
                                return req;
                            })
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "username", "rate_user_" + i,
                                    "password", "ValidPass2026",
                                    "realName", "限流测试" + i,
                                    "communityName", "限流测试社区" + i,
                                    "captchaId", cx.id(),
                                    "captchaAnswer", cx.answer()
                            ))))
                    .andExpect(status().isOk());
        }
        CaptchaPair cx6 = fetchCaptcha();
        mockMvc.perform(post("/api/v1/auth/register-area-admin")
                        .with(req -> {
                            req.setRemoteAddr("10.99.99.99");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "rate_user_5",
                                "password", "ValidPass2026",
                                "realName", "限流测试5",
                                "communityName", "限流测试社区5",
                                "captchaId", cx6.id(),
                                "captchaAnswer", cx6.answer()
                        ))))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    @Transactional
    @DisplayName("3-4. 上下级建号链路：AREA_ADMIN 仅建绑定社区 DISPATCHER，DISPATCHER 仅建本社区 WORKER/ELDER/FAMILY")
    void hierarchicalUserCreationShouldEnforceStrictRoleAndCommunityRules() throws Exception {
        // 先注册一个只绑定新社区 cNewId 的 AREA_ADMIN
        CaptchaPair cap = fetchCaptcha();
        MvcResult regRes = mockMvc.perform(post("/api/v1/auth/register-area-admin")
                        .with(req -> {
                            req.setRemoteAddr("10.20.0.1");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "hier_area_01",
                                "password", "HierPass2026",
                                "realName", "层级区域管理员",
                                "communityName", "层级测试新社区",
                                "captchaId", cap.id(),
                                "captchaAnswer", cap.answer()
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        long cNewId = objectMapper.readTree(regRes.getResponse().getContentAsString())
                .path("data").path("communityId").asLong();

        String areaToken = loginAndGetToken("hier_area_01", "HierPass2026");
        long dispatcherRoleId = roleIdByCode("DISPATCHER");
        long workerRoleId = roleIdByCode("WORKER");
        long elderRoleId = roleIdByCode("ELDER");
        long familyRoleId = roleIdByCode("FAMILY");

        // 3.1 AREA_ADMIN 在绑定社区建 DISPATCHER -> 200
        mockMvc.perform(post("/api/v1/system/users")
                        .header("Authorization", "Bearer " + areaToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "hier_disp_01",
                                "password", "HierPass2026",
                                "realName", "新社区调度员",
                                "communityId", cNewId,
                                "userType", "DISPATCHER",
                                "status", 1,
                                "roleIds", List.of(dispatcherRoleId)
                        ))))
                .andExpect(status().isOk());

        // 3.2 AREA_ADMIN 在未绑定社区(1L)建 DISPATCHER -> 403
        mockMvc.perform(post("/api/v1/system/users")
                        .header("Authorization", "Bearer " + areaToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "hier_disp_unbound",
                                "password", "HierPass2026",
                                "realName", "越界调度员",
                                "communityId", 1L,
                                "userType", "DISPATCHER",
                                "status", 1,
                                "roleIds", List.of(dispatcherRoleId)
                        ))))
                .andExpect(status().isForbidden());

        // 3.3 AREA_ADMIN 越级直接建 WORKER / ELDER / FAMILY -> 403
        for (Map.Entry<String, Long> entry : Map.of(
                "WORKER", workerRoleId,
                "ELDER", elderRoleId,
                "FAMILY", familyRoleId).entrySet()) {
            mockMvc.perform(post("/api/v1/system/users")
                            .header("Authorization", "Bearer " + areaToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "username", "area_skip_" + entry.getKey().toLowerCase(),
                                    "password", "HierPass2026",
                                    "realName", "越级建号",
                                    "communityId", cNewId,
                                    "userType", entry.getKey(),
                                    "status", 1,
                                    "roleIds", List.of(entry.getValue())
                            ))))
                    .andExpect(status().isForbidden());
        }

        // 3.4 多角色传参绕过 -> 400
        mockMvc.perform(post("/api/v1/system/users")
                        .header("Authorization", "Bearer " + areaToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "multi_role_01",
                                "password", "HierPass2026",
                                "realName", "多角色拦截",
                                "communityId", cNewId,
                                "userType", "DISPATCHER",
                                "status", 1,
                                "roleIds", List.of(dispatcherRoleId, workerRoleId)
                        ))))
                .andExpect(status().isBadRequest());

        // 4.1 新调度员登录，建本社区 WORKER/ELDER/FAMILY -> 200
        String dispToken = loginAndGetToken("hier_disp_01", "HierPass2026");
        for (Map.Entry<String, Long> entry : Map.of(
                "WORKER", workerRoleId,
                "ELDER", elderRoleId,
                "FAMILY", familyRoleId).entrySet()) {
            mockMvc.perform(post("/api/v1/system/users")
                            .header("Authorization", "Bearer " + dispToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "username", "disp_child_" + entry.getKey().toLowerCase(),
                                    "password", "HierPass2026",
                                    "realName", "成员_" + entry.getKey(),
                                    "communityId", cNewId,
                                    "userType", entry.getKey(),
                                    "status", 1,
                                    "roleIds", List.of(entry.getValue())
                            ))))
                    .andExpect(status().isOk());
        }

        // 4.2 DISPATCHER 建 DISPATCHER -> 403
        mockMvc.perform(post("/api/v1/system/users")
                        .header("Authorization", "Bearer " + dispToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "disp_peer_01",
                                "password", "HierPass2026",
                                "realName", "平级建号拦截",
                                "communityId", cNewId,
                                "userType", "DISPATCHER",
                                "status", 1,
                                "roleIds", List.of(dispatcherRoleId)
                        ))))
                .andExpect(status().isForbidden());

        // 4.3 DISPATCHER 建到其他社区(1L) -> 403
        mockMvc.perform(post("/api/v1/system/users")
                        .header("Authorization", "Bearer " + dispToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "disp_cross_01",
                                "password", "HierPass2026",
                                "realName", "跨社区建号拦截",
                                "communityId", 1L,
                                "userType", "ELDER",
                                "status", 1,
                                "roleIds", List.of(elderRoleId)
                        ))))
                .andExpect(status().isForbidden());
    }

    @Test
    @Transactional
    @DisplayName("5-8. 用户列表可见范围、跨区/越级/自我操作隔离与终端角色403")
    void listScopeAndManageIsolationShouldBeEnforced() throws Exception {
        String staff01Token = loginAndGetToken("staff01", "Yilin@2026");

        // 5. DISPATCHER 用户列表（即便是传入 communityId=2 也仅返回社区1的 WORKER/ELDER/FAMILY，排除自己与 DISPATCHER）
        MvcResult staffListRes = mockMvc.perform(get("/api/v1/system/users")
                        .param("pageNum", "1")
                        .param("pageSize", "100")
                        .param("communityId", "2")
                        .header("Authorization", "Bearer " + staff01Token))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode staffRecords = objectMapper.readTree(staffListRes.getResponse().getContentAsString())
                .path("data").path("records");
        assertTrue(staffRecords.size() > 0);
        for (JsonNode rec : staffRecords) {
            assertEquals(1L, rec.path("communityId").asLong());
            String ut = rec.path("userType").asText();
            assertFalse("AREA_ADMIN".equals(ut) || "DISPATCHER".equals(ut),
                    "DISPATCHER 列表不应包含管理员或调度员");
            assertFalse("staff01".equals(rec.path("username").asText()),
                    "DISPATCHER 列表不应包含自己");
        }

        // 6. AREA_ADMIN（只绑定新社区）查列表不含社区1用户，且不能改/删社区1用户(id=4)
        CaptchaPair cap = fetchCaptcha();
        MvcResult regRes = mockMvc.perform(post("/api/v1/auth/register-area-admin")
                        .with(req -> {
                            req.setRemoteAddr("10.30.0.1");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "scope_only_area",
                                "password", "ScopePass2026",
                                "realName", "独立区管理员",
                                "communityName", "独立可见测试社区",
                                "captchaId", cap.id(),
                                "captchaAnswer", cap.answer()
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        long ownCommId = objectMapper.readTree(regRes.getResponse().getContentAsString())
                .path("data").path("communityId").asLong();
        String isolatedAreaToken = loginAndGetToken("scope_only_area", "ScopePass2026");

        MvcResult areaListRes = mockMvc.perform(get("/api/v1/system/users")
                        .param("pageNum", "1")
                        .param("pageSize", "100")
                        .header("Authorization", "Bearer " + isolatedAreaToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode areaRecords = objectMapper.readTree(areaListRes.getResponse().getContentAsString())
                .path("data").path("records");
        assertTrue(areaRecords.size() > 0);
        for (JsonNode rec : areaRecords) {
            if (!"scope_only_area".equals(rec.path("username").asText())) {
                assertEquals(ownCommId, rec.path("communityId").asLong());
            }
        }

        // 尝试修改/删除社区1的调度员 staff01(id=2) -> 403
        mockMvc.perform(patch("/api/v1/system/users/2/status")
                        .header("Authorization", "Bearer " + isolatedAreaToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", 0))))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/v1/system/users/2")
                        .header("Authorization", "Bearer " + isolatedAreaToken))
                .andExpect(status().isForbidden());

        // 7.1 DISPATCHER 修改/禁用其他社区用户（社区2的 elder02 id=5）-> 403
        mockMvc.perform(patch("/api/v1/system/users/5/status")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", 0))))
                .andExpect(status().isForbidden());

        // 7.2 DISPATCHER 修改自己(id=2) -> 400
        long dispatcherRoleId = roleIdByCode("DISPATCHER");
        mockMvc.perform(put("/api/v1/system/users/2")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "realName", "自改拦截",
                                "communityId", 1L,
                                "userType", "DISPATCHER",
                                "status", 1,
                                "roleIds", List.of(dispatcherRoleId)
                        ))))
                .andExpect(status().isBadRequest());

        // 8. WORKER / ELDER / FAMILY 调用户管理接口 -> 403
        for (String[] pair : new String[][]{
                {"worker01", "Yilin@2026"},
                {"elder01", "Yilin@2026"},
                {"family01", "Yilin@2026"}
        }) {
            String tok = loginAndGetToken(pair[0], pair[1]);
            mockMvc.perform(get("/api/v1/system/users")
                            .header("Authorization", "Bearer " + tok))
                    .andExpect(status().isForbidden());
        }
    }

    private CaptchaPair fetchCaptcha() throws Exception {
        MvcResult res = mockMvc.perform(get("/api/v1/auth/captcha"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.captchaId").isString())
                .andExpect(jsonPath("$.data.question").isString())
                .andReturn();
        String id = objectMapper.readTree(res.getResponse().getContentAsString())
                .path("data").path("captchaId").asText();
        String ans = captchaService.getAnswerForTest(id);
        assertNotNull(ans);
        return new CaptchaPair(id, ans);
    }

    private Long roleIdByCode(String roleCode) {
        return jdbcTemplate.queryForObject(
                "SELECT id FROM sys_role WHERE role_code = ?", Long.class, roleCode);
    }

    private String loginAndGetToken(String username, String password) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", username,
                                "password", password
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).path("data").path("token").asText();
    }

    private record CaptchaPair(String id, String answer) {
    }
}
