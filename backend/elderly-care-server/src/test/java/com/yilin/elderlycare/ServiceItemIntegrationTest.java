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

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 任务2：服务项目维护集成测试（直连真实 MySQL 8）
 */
@SpringBootTest
@AutoConfigureMockMvc
class ServiceItemIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @Transactional
    @DisplayName("1. 新增→改价→下架→分页查status=0→逻辑删除完整生命周期")
    void adminFullLifecycleShouldWorkAndLogicDelete() throws Exception {
        String adminToken = loginAndGetToken("admin", "Yilin@2026");

        Map<String, Object> createReq = buildPayload(1L, "测试助餐套餐", "MEAL", "SKILL_MEAL", 45, 35.00);
        MvcResult createRes = mockMvc.perform(post("/api/v1/service-items")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data", notNullValue()))
                .andReturn();

        long newId = objectMapper.readTree(createRes.getResponse().getContentAsString()).path("data").asLong();

        // 修改价格为 48.50
        Map<String, Object> updateReq = buildPayload(1L, "测试助餐套餐升级版", "MEAL", "SKILL_MEAL", 50, 48.50);
        mockMvc.perform(put("/api/v1/service-items/" + newId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        // 下架 status=0
        mockMvc.perform(patch("/api/v1/service-items/" + newId + "/status")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", 0))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(0));

        // 分页查 status=0 应能查到新编码 SVxxxx 与更新后的价格
        mockMvc.perform(get("/api/v1/service-items/page")
                        .param("status", "0")
                        .param("keyword", "测试助餐套餐升级版")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].itemCode", startsWith("SV")))
                .andExpect(jsonPath("$.data.records[0].price").value(48.5));

        // 逻辑删除后分页查不到且库中 deleted = 1
        mockMvc.perform(delete("/api/v1/service-items/" + newId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/service-items/page")
                        .param("keyword", "测试助餐套餐升级版")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));

        Integer deletedFlag = jdbcTemplate.queryForObject(
                "SELECT deleted FROM service_item WHERE id = ?",
                Integer.class,
                newId
        );
        assertEquals(1, deletedFlag);
    }

    @Test
    @Transactional
    @DisplayName("2. 技能标签不存在、分类非法或时长越界应返回 400")
    void invalidSkillOrCategoryShouldReturnBadRequest() throws Exception {
        String adminToken = loginAndGetToken("admin", "Yilin@2026");

        // 技能不存在 -> 400
        Map<String, Object> badSkill = buildPayload(1L, "异常技能测试", "MEAL", "SKILL_NOT_EXISTS", 30, 20.00);
        mockMvc.perform(post("/api/v1/service-items")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(badSkill)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        // 分类非法 -> 400
        Map<String, Object> badCat = buildPayload(1L, "非法分类测试", "UNKNOWN_CAT", null, 30, 20.00);
        mockMvc.perform(post("/api/v1/service-items")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(badCat)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        // 时长越界 (< 15) -> 400
        Map<String, Object> badDuration = buildPayload(1L, "超时长测试", "MEAL", null, 5, 20.00);
        mockMvc.perform(post("/api/v1/service-items")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(badDuration)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        // 技能字典下拉接口应返回启用中的 5 个技能
        mockMvc.perform(get("/api/v1/service-items/skills")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(5))
                .andExpect(jsonPath("$.data[*].skillCode", hasItem("SKILL_MEAL")));
    }

    @Test
    @Transactional
    @DisplayName("3. DISPATCHER 修改全平台通用项目或其他社区项目应返回 403，修改本社区项目允许")
    void staffShouldBeForbiddenFromModifyingCommonOrOtherCommunityItems() throws Exception {
        String staff01Token = loginAndGetToken("staff01", "Yilin@2026");

        // ID=1 为全平台通用项目 -> staff01 修改返回 403
        Map<String, Object> updateCommon = buildPayload(1L, "篡改通用项目", "MEAL", "SKILL_MEAL", 30, 30.00);
        mockMvc.perform(put("/api/v1/service-items/1")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateCommon)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        // ID=5 为翠湖社区项目 -> staff01 下架返回 403
        mockMvc.perform(patch("/api/v1/service-items/5/status")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", 0))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        // ID=3 为阳光社区专属项目 -> staff01 修改成功 200
        Map<String, Object> updateOwn = buildPayload(1L, "上门安全助浴服务(升级)", "BATH", "SKILL_BATH", 60, 128.00);
        mockMvc.perform(put("/api/v1/service-items/3")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateOwn)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
    }

    @Test
    @Transactional
    @DisplayName("4. 下架存在待审核/待派单订单的项目时应允许下架并附带 warning 提醒")
    void takeOffShelfWithPendingOrdersShouldReturnWarningWithoutBlocking() throws Exception {
        String adminToken = loginAndGetToken("admin", "Yilin@2026");

        // ID=4 (SRV_ESCORT_01) 关联有 PENDING_DISPATCH 订单
        mockMvc.perform(patch("/api/v1/service-items/4/status")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", 0))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.status").value(0))
                .andExpect(jsonPath("$.data.warning", notNullValue()));

        Integer currentStatus = jdbcTemplate.queryForObject(
                "SELECT status FROM service_item WHERE id = 4",
                Integer.class
        );
        assertEquals(0, currentStatus);
    }

    private Map<String, Object> buildPayload(Long communityId,
                                             String itemName,
                                             String category,
                                             String requiredSkillCode,
                                             int durationMinutes,
                                             double price) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("communityId", communityId);
        map.put("itemName", itemName);
        map.put("category", category);
        if (requiredSkillCode != null) {
            map.put("requiredSkillCode", requiredSkillCode);
        }
        map.put("durationMinutes", durationMinutes);
        map.put("price", price);
        map.put("subsidyEligible", 1);
        map.put("description", "集成测试服务项目说明");
        map.put("status", 1);
        return map;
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
