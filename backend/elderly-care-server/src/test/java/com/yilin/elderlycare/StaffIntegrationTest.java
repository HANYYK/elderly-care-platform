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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 任务3：服务人员、技能标签与技能关联集成测试（直连真实 MySQL 8）
 */
@SpringBootTest
@AutoConfigureMockMvc
class StaffIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    @Transactional
    @DisplayName("1. 新增人员→分配2个技能(含去重与默认level)→详情返回2条→替换为1个技能→删除被引用技能返回409")
    void adminFullLifecycleShouldWorkAndRejectReferencedSkillDelete() throws Exception {
        String adminToken = loginAndGetToken("admin", "Yilin@2026");

        Map<String, Object> createPayload = new LinkedHashMap<>();
        createPayload.put("communityId", 1L);
        createPayload.put("staffName", "周测试护理员");
        createPayload.put("phone", "13900001111");
        createPayload.put("gender", 2);
        createPayload.put("jobTitle", "资深居家照护员");
        createPayload.put("workYears", 5);
        // 验证前端恶意传入低评分时会被服务端忽略并保持 5.00
        createPayload.put("avgRating", 1.20);

        MvcResult createRes = mockMvc.perform(post("/api/v1/staff")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createPayload)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data", notNullValue()))
                .andReturn();

        long staffId = objectMapper.readTree(createRes.getResponse().getContentAsString()).path("data").asLong();

        // 查详情确认工号格式 ST001xxx 与评分 5.0
        mockMvc.perform(get("/api/v1/staff/" + staffId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.staffCode", matchesPattern("^ST001\\d{3}$")))
                .andExpect(jsonPath("$.data.avgRating").value(5.0));

        // 分配技能：含重复 skillId=1 以及 certLevel 空白，应去重为 2 条且空 certLevel 填充 STANDARD
        Map<String, Object> replaceTwoReq = Map.of(
                "skills", List.of(
                        Map.of("skillId", 1L, "certLevel", "SENIOR"),
                        Map.of("skillId", 1L, "certLevel", "EXPERT"),
                        Map.of("skillId", 2L, "certLevel", " ")
                )
        );
        mockMvc.perform(put("/api/v1/staff/" + staffId + "/skills")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(replaceTwoReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(2)))
                .andExpect(jsonPath("$.data[0].certLevel").value("SENIOR"))
                .andExpect(jsonPath("$.data[1].certLevel").value("STANDARD"));

        // 查详情返回 2 条技能
        mockMvc.perform(get("/api/v1/staff/" + staffId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.skills", hasSize(2)));

        // 替换为 1 个技能
        Map<String, Object> replaceOneReq = Map.of(
                "skills", List.of(Map.of("skillId", 3L, "certLevel", "SENIOR"))
        );
        mockMvc.perform(put("/api/v1/staff/" + staffId + "/skills")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(replaceOneReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(1)));

        mockMvc.perform(get("/api/v1/staff/" + staffId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.skills", hasSize(1)))
                .andExpect(jsonPath("$.data.skills[0].skillCode").value("SKILL_BATH"));

        // 删除已被 service_item / staff_skill_rel 引用的技能 id=1 → 409 CONFLICT
        mockMvc.perform(delete("/api/v1/staff/skills/1")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409))
                .andExpect(jsonPath("$.message", containsString("已被引用")));

        // 新增临时技能 → 关联后不可删除(409) → 取消关联后可删除(200)
        MvcResult skillRes = mockMvc.perform(post("/api/v1/staff/skills")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "skillCode", "skill_temp_care",
                                "skillName", "临时认知照护",
                                "description", "用于集成测试"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        long tempSkillId = objectMapper.readTree(skillRes.getResponse().getContentAsString()).path("data").asLong();

        mockMvc.perform(put("/api/v1/staff/" + staffId + "/skills")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "skills", List.of(Map.of("skillId", tempSkillId))
                        ))))
                .andExpect(status().isOk());

        mockMvc.perform(delete("/api/v1/staff/skills/" + tempSkillId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409));

        mockMvc.perform(put("/api/v1/staff/" + staffId + "/skills")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("skills", List.of()))))
                .andExpect(status().isOk());

        mockMvc.perform(delete("/api/v1/staff/skills/" + tempSkillId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
    }

    @Test
    @Transactional
    @DisplayName("2. DISPATCHER社区隔离、手机号格式校验与在岗状态修改")
    void staffCommunityIsolationAndValidationShouldHold() throws Exception {
        String staff01Token = loginAndGetToken("staff01", "Yilin@2026");

        // staff01 属于社区1，应仅查到2名本社区服务人员
        mockMvc.perform(get("/api/v1/staff")
                        .header("Authorization", "Bearer " + staff01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2));

        // 越权查看社区2人员 id=3 → 403
        mockMvc.perform(get("/api/v1/staff/3")
                        .header("Authorization", "Bearer " + staff01Token))
                .andExpect(status().isForbidden());

        // 越权给社区2人员配技能 → 403
        mockMvc.perform(put("/api/v1/staff/3/skills")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("skills", List.of()))))
                .andExpect(status().isForbidden());

        // 手机号格式非法 → 400
        mockMvc.perform(post("/api/v1/staff")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "staffName", "格式校验人员",
                                "phone", "12345"
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        // 合法变更本社区人员在岗状态为 LEAVE
        mockMvc.perform(patch("/api/v1/staff/1/status")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("serviceStatus", "LEAVE"))))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/staff/1")
                        .header("Authorization", "Bearer " + staff01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.serviceStatus").value("LEAVE"));
    }

    @Test
    @Transactional
    @DisplayName("3. 技能下拉权限开放(已登录可查)与按技能编码筛选服务人员")
    void skillDropdownAuthAndSkillFilterShouldWork() throws Exception {
        String elderToken = loginAndGetToken("elder01", "Yilin@2026");
        String adminToken = loginAndGetToken("admin", "Yilin@2026");

        // elder01 已登录无管理权限，仍可查启用技能下拉(5条)，但无权看停用列表或新增技能
        mockMvc.perform(get("/api/v1/staff/skills")
                        .header("Authorization", "Bearer " + elderToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(5)));

        mockMvc.perform(get("/api/v1/staff/skills")
                        .param("includeDisabled", "true")
                        .header("Authorization", "Bearer " + elderToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/staff/skills")
                        .header("Authorization", "Bearer " + elderToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "skillCode", "SKILL_ELDER_DENY",
                                "skillName", "无权新增"
                        ))))
                .andExpect(status().isForbidden());

        // admin 按 skillCode=SKILL_BATH 筛选，精确命中 孙建华
        mockMvc.perform(get("/api/v1/staff")
                        .param("skillCode", "SKILL_BATH")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].staffName").value("孙建华"));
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
