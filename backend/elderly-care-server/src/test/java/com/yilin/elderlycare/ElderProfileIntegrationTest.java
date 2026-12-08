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

import java.util.LinkedHashMap;
import java.util.Map;

import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 任务1：老人档案管理模块集成测试（直连真实 MySQL 8）
 */
@SpringBootTest
@AutoConfigureMockMvc
class ElderProfileIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @Transactional
    @DisplayName("1. admin 新增老人档案应自动生成编号并真实入库")
    void adminShouldCreateAndQueryElderProfile() throws Exception {
        String adminToken = loginAndGetToken("admin", "Yilin@2026");

        Map<String, Object> req = buildCreatePayload(1L, null, "测试长者甲", "310101********1234");
        MvcResult createRes = mockMvc.perform(post("/api/v1/elders")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data", notNullValue()))
                .andReturn();

        long newId = objectMapper.readTree(createRes.getResponse().getContentAsString()).path("data").asLong();

        mockMvc.perform(get("/api/v1/elders/" + newId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("测试长者甲"))
                .andExpect(jsonPath("$.data.elderCode", startsWith("SQ001")))
                .andExpect(jsonPath("$.data.communityName").value("颐邻·阳光社区"));
    }

    @Test
    @Transactional
    @DisplayName("2. 重复提交 elderCode 应返回 409 CONFLICT")
    void duplicateElderCodeShouldReturnConflict() throws Exception {
        String adminToken = loginAndGetToken("admin", "Yilin@2026");
        Map<String, Object> req = buildCreatePayload(1L, "ELD20260001", "重号测试", "310101********8888");

        mockMvc.perform(post("/api/v1/elders")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409));
    }

    @Test
    @Transactional
    @DisplayName("3. 提交18位完整身份证号应返回 400 BAD_REQUEST")
    void rawIdCardShouldBeRejectedWithBadRequest() throws Exception {
        String adminToken = loginAndGetToken("admin", "Yilin@2026");
        Map<String, Object> req = buildCreatePayload(1L, null, "未脱敏测试", "110101195001011234");

        mockMvc.perform(post("/api/v1/elders")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
    }

    @Test
    @Transactional
    @DisplayName("4. 社区工作人员只能查询本社区老人，跨社区修改应返回 403")
    void staffShouldBeIsolatedByCommunityAndForbiddenCrossCommunity() throws Exception {
        String staff01Token = loginAndGetToken("staff01", "Yilin@2026");
        String staff02Token = loginAndGetToken("staff02", "Yilin@2026");

        // staff01 属社区 1，返回记录均应为 communityId=1
        mockMvc.perform(get("/api/v1/elders")
                        .header("Authorization", "Bearer " + staff01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.records[*].communityId", everyItem(is(1))));

        // staff02 属社区 2，返回记录均应为 communityId=2（看不到社区 1 数据）
        mockMvc.perform(get("/api/v1/elders")
                        .header("Authorization", "Bearer " + staff02Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[*].communityId", everyItem(is(2))));

        // staff02 直接 PUT staff01 社区的档案 id=1 -> 403
        Map<String, Object> updateReq = buildUpdatePayload(1L, "越权修改", "310101********0001");
        mockMvc.perform(put("/api/v1/elders/1")
                        .header("Authorization", "Bearer " + staff02Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateReq)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));
    }

    @Test
    @Transactional
    @DisplayName("5. 存在进行中订单不可删除（409）；无订单档案逻辑删除后列表不返回且库中 deleted=1")
    void deleteElderShouldEnforceActiveOrderGuardAndLogicDelete() throws Exception {
        String adminToken = loginAndGetToken("admin", "Yilin@2026");

        // 老人 id=1 存在 IN_SERVICE / DISPATCHED 订单，删除应返回 409
        mockMvc.perform(delete("/api/v1/elders/1")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409));

        // 新增一条无订单档案后删除
        Map<String, Object> createReq = buildCreatePayload(2L, null, "可删除长者", "310101********6666");
        MvcResult createRes = mockMvc.perform(post("/api/v1/elders")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createReq)))
                .andExpect(status().isOk())
                .andReturn();
        long newId = objectMapper.readTree(createRes.getResponse().getContentAsString()).path("data").asLong();

        mockMvc.perform(delete("/api/v1/elders/" + newId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        // 列表查询不到（通过 keyword 精确查姓名）
        mockMvc.perform(get("/api/v1/elders")
                        .param("keyword", "可删除长者")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));

        // 直接查库确认 deleted = 1
        Integer deletedFlag = jdbcTemplate.queryForObject(
                "SELECT deleted FROM elder_profile WHERE id = ?",
                Integer.class,
                newId
        );
        assertEquals(1, deletedFlag);
    }

    private Map<String, Object> buildCreatePayload(Long communityId, String elderCode, String name, String idCardMasked) {
        Map<String, Object> map = new LinkedHashMap<>();
        if (elderCode != null) {
            map.put("elderCode", elderCode);
        }
        map.put("communityId", communityId);
        map.put("name", name);
        map.put("gender", 1);
        map.put("birthDate", "1948-06-15");
        map.put("idCardMasked", idCardMasked);
        map.put("phone", "13800001234");
        map.put("address", "阳光社区测试路8号楼102室");
        map.put("livingStatus", "ALONE");
        map.put("careLevel", "MILD");
        map.put("healthTags", "低盐饮食");
        map.put("emergencyContactName", "测试联系人");
        map.put("emergencyContactPhone", "13800005678");
        map.put("status", 1);
        return map;
    }

    private Map<String, Object> buildUpdatePayload(Long communityId, String name, String idCardMasked) {
        return buildCreatePayload(communityId, null, name, idCardMasked);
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
        return root.path("data").path("token").asText();
    }
}
