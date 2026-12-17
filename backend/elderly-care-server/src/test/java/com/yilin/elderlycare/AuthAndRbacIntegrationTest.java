package com.yilin.elderlycare;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yilin.elderlycare.common.exception.BusinessException;
import com.yilin.elderlycare.module.system.service.SysRoleService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.notNullValue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 第一阶段认证授权与 RBAC 集成测试（直连真实 MySQL 8 数据库）
 */
@SpringBootTest
@AutoConfigureMockMvc
class AuthAndRbacIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private SysRoleService sysRoleService;

    @Test
    @DisplayName("1. 健康检查接口应验证真实 MySQL 连通性与基础社区数据")
    void healthCheckShouldVerifyRealDatabase() throws Exception {
        mockMvc.perform(get("/api/v1/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.status").value("UP"))
                .andExpect(jsonPath("$.data.database").value("UP"))
                .andExpect(jsonPath("$.data.communityCount").value(greaterThanOrEqualTo(2)));
    }

    @Test
    @Transactional
    @DisplayName("2. 登录、获取当前用户信息与退出吊销 Token 全流程验证")
    void loginLogoutAndMeFlowShouldWorkWithRealDatabase() throws Exception {
        // 2.1 参数校验：缺失密码返回 400
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("username", "admin", "password", ""))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        // 2.2 错误密码登录返回 401
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("username", "admin", "password", "WrongPass123"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));

        // 2.3 未携带 Token 访问 /me 返回 401
        mockMvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));

        // 2.4 正确登录获取真实 JWT
        String adminToken = loginAndGetToken("admin", "Yilin@2026");

        // 2.5 携带 JWT 请求 /me 验证角色与权限
        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.username").value("admin"))
                .andExpect(jsonPath("$.data.roles", hasItem("AREA_ADMIN")))
                .andExpect(jsonPath("$.data.permissions", hasItem("system:user:list")));

        // 2.6 登出吊销 Token 后再次访问 /me 应返回 401
        mockMvc.perform(post("/api/v1/auth/logout")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
    }

    @Test
    @Transactional
    @DisplayName("3. RBAC 权限边界验证：不同角色访问管理端与看板接口")
    void rbacAuthorizationShouldEnforceRoleBoundaries() throws Exception {
        String elderToken = loginAndGetToken("elder01", "Yilin@2026");
        String staffToken = loginAndGetToken("staff01", "Yilin@2026");
        String workerToken = loginAndGetToken("worker01", "Yilin@2026");
        String adminToken = loginAndGetToken("admin", "Yilin@2026");

        // 老人用户无权访问看板与用户管理
        mockMvc.perform(get("/api/v1/dashboard/overview")
                        .header("Authorization", "Bearer " + elderToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        mockMvc.perform(get("/api/v1/system/users")
                        .header("Authorization", "Bearer " + elderToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        // 社区调度员(DISPATCHER)无权访问区域概览看板（含审计日志），但可访问业务运营看板及本社区成员列表
        mockMvc.perform(get("/api/v1/dashboard/overview")
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        mockMvc.perform(get("/api/v1/dashboard/business")
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        MvcResult staffUsersRes = mockMvc.perform(get("/api/v1/system/users")
                        .param("pageNum", "1")
                        .param("pageSize", "100")
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andReturn();
        JsonNode staffUserRecords = objectMapper.readTree(staffUsersRes.getResponse().getContentAsString())
                .path("data").path("records");
        for (JsonNode rec : staffUserRecords) {
            org.junit.jupiter.api.Assertions.assertEquals(1L, rec.path("communityId").asLong(),
                    "DISPATCHER 用户列表仅允许包含本社区用户");
            String ut = rec.path("userType").asText();
            org.junit.jupiter.api.Assertions.assertTrue(
                    "WORKER".equals(ut) || "ELDER".equals(ut) || "FAMILY".equals(ut),
                    "DISPATCHER 用户列表仅允许包含 WORKER/ELDER/FAMILY");
        }

        // 上门服务人员(WORKER)无权访问管理端看板、用户管理与老人档案
        mockMvc.perform(get("/api/v1/dashboard/overview")
                        .header("Authorization", "Bearer " + workerToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        mockMvc.perform(get("/api/v1/system/users")
                        .header("Authorization", "Bearer " + workerToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        mockMvc.perform(get("/api/v1/elders")
                        .header("Authorization", "Bearer " + workerToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        // 系统管理员可访问全部第一阶段系统接口并获得真实数据库数据
        mockMvc.perform(get("/api/v1/dashboard/overview")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalRoles").value(greaterThanOrEqualTo(4)))
                .andExpect(jsonPath("$.data.totalPermissions").value(greaterThanOrEqualTo(41)));

        mockMvc.perform(get("/api/v1/system/users")
                        .param("pageNum", "1")
                        .param("pageSize", "10")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(greaterThanOrEqualTo(8)));

        mockMvc.perform(get("/api/v1/system/roles")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(greaterThanOrEqualTo(4)));

        mockMvc.perform(get("/api/v1/system/permissions")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(greaterThanOrEqualTo(41)));

        mockMvc.perform(get("/api/v1/system/communities")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(greaterThanOrEqualTo(2)));
    }

    @Test
    @Transactional
    @DisplayName("4. 管理员用户与角色完整 CRUD 生命周期及内置保护校验")
    void adminShouldPerformUserAndRoleCrudLifecycle() throws Exception {
        String adminToken = loginAndGetToken("admin", "Yilin@2026");

        // 4.0 拒绝旧版 userType = "STAFF"
        Map<String, Object> legacyUserReq = Map.of(
                "username", "legacy_staff_01",
                "password", "Test@2026",
                "realName", "旧分类测试",
                "phone", "13800009998",
                "gender", 1,
                "communityId", 1L,
                "userType", "STAFF",
                "status", 1,
                "roleIds", List.of(2L)
        );
        mockMvc.perform(post("/api/v1/system/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(legacyUserReq)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        // 4.1 新增用户
        Map<String, Object> createUserReq = Map.of(
                "username", "test_user_01",
                "password", "Test@2026",
                "realName", "测试员甲",
                "phone", "13800009999",
                "gender", 1,
                "communityId", 1L,
                "userType", "DISPATCHER",
                "status", 1,
                "roleIds", List.of(2L)
        );
        MvcResult createUserRes = mockMvc.perform(post("/api/v1/system/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createUserReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", notNullValue()))
                .andReturn();
        long newUserId = objectMapper.readTree(createUserRes.getResponse().getContentAsString()).path("data").asLong();

        // 4.2 查询用户详情
        mockMvc.perform(get("/api/v1/system/users/" + newUserId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.username").value("test_user_01"))
                .andExpect(jsonPath("$.data.realName").value("测试员甲"));

        // 4.3 修改用户
        Map<String, Object> updateUserReq = Map.of(
                "realName", "测试员乙",
                "phone", "13800008888",
                "gender", 2,
                "communityId", 2L,
                "userType", "DISPATCHER",
                "status", 1,
                "roleIds", List.of(2L)
        );
        mockMvc.perform(put("/api/v1/system/users/" + newUserId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateUserReq)))
                .andExpect(status().isOk());

        // 4.4 禁用用户状态
        mockMvc.perform(patch("/api/v1/system/users/" + newUserId + "/status")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", 0))))
                .andExpect(status().isOk());

        // 4.5 逻辑删除新建用户
        mockMvc.perform(delete("/api/v1/system/users/" + newUserId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());

        // 4.6 校验内置 admin 用户不可删除
        mockMvc.perform(delete("/api/v1/system/users/1")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        // 4.7 AREA_ADMIN 已裁剪角色体系变更写权限（create/update/assign/delete），相关接口返回 403
        Map<String, Object> createRoleReq = Map.of(
                "roleCode", "AUDITOR_TEMP",
                "roleName", "临时审计角色",
                "dataScope", "COMMUNITY",
                "description", "集成测试自定义角色"
        );
        mockMvc.perform(post("/api/v1/system/roles")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createRoleReq)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        // 4.8 AREA_ADMIN 调用角色权限分配接口返回 403
        mockMvc.perform(put("/api/v1/system/roles/2/permissions")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("permissionIds", List.of(100L, 112L)))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        // 4.9 AREA_ADMIN 调用修改角色接口返回 403
        Map<String, Object> updateRoleReq = Map.of(
                "roleName", "临时审计角色已更新",
                "dataScope", "COMMUNITY_SET",
                "description", "集成测试更新描述",
                "status", 1
        );
        mockMvc.perform(put("/api/v1/system/roles/2")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateRoleReq)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        // 4.10 AREA_ADMIN 调用删除角色接口返回 403，且服务层仍保护内置角色不可删除
        mockMvc.perform(delete("/api/v1/system/roles/1")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));
        assertThrows(BusinessException.class, () -> sysRoleService.deleteRole(1L));
    }

    @Test
    @Transactional
    @DisplayName("5. 移动端服务目录接口应真实查询并按用户所属社区隔离")
    void serviceItemCatalogShouldEnforceCommunityScope() throws Exception {
        String elderSunToken = loginAndGetToken("elder01", "Yilin@2026");
        String elderLakeToken = loginAndGetToken("elder02", "Yilin@2026");
        String adminToken = loginAndGetToken("admin", "Yilin@2026");

        // 阳光社区老人：可见通用项目 + 阳光社区专属项目（5项，含 SRV_BATH_01，不含 SRV_REHAB_01）
        mockMvc.perform(get("/api/v1/service-items")
                        .header("Authorization", "Bearer " + elderSunToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(5))
                .andExpect(jsonPath("$.data[*].itemCode", hasItem("SRV_BATH_01")));

        // 翠湖社区老人：可见通用项目 + 翠湖社区专属项目（5项，含 SRV_REHAB_01，不含 SRV_BATH_01）
        mockMvc.perform(get("/api/v1/service-items")
                        .header("Authorization", "Bearer " + elderLakeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(5))
                .andExpect(jsonPath("$.data[*].itemCode", hasItem("SRV_REHAB_01")));

        // 分类筛选测试
        mockMvc.perform(get("/api/v1/service-items")
                        .param("category", "MEAL")
                        .header("Authorization", "Bearer " + elderSunToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].itemCode").value("SRV_MEAL_01"));

        // 分类统计接口
        mockMvc.perform(get("/api/v1/service-items/categories")
                        .header("Authorization", "Bearer " + elderSunToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(5));

        // 管理员全平台可见全部 6 项
        mockMvc.perform(get("/api/v1/service-items")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(6));
    }

    @Test
    @Transactional
    @DisplayName("6. 防权限锁死保护与异常分页参数边界处理验证")
    void adminRoleShouldRejectLockoutPermissionChange() throws Exception {
        String adminToken = loginAndGetToken("admin", "Yilin@2026");

        // 尝试清空内置 AREA_ADMIN 角色权限：接口返回 403 且服务层防锁死拦截
        mockMvc.perform(put("/api/v1/system/roles/1/permissions")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("permissionIds", List.of()))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));
        assertThrows(BusinessException.class, () -> sysRoleService.assignPermissions(1L, List.of(), null));

        // 异常分页参数（pageNum=0, pageSize=999）应被安全裁剪并正常返回 200
        mockMvc.perform(get("/api/v1/system/users")
                        .param("pageNum", "0")
                        .param("pageSize", "999")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pageNum").value(1))
                .andExpect(jsonPath("$.data.pageSize").value(100));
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
                .andReturn();

        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
        return root.path("data").path("token").asText();
    }
}
