package com.yilin.elderlycare;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yilin.elderlycare.module.elder.service.NeedAssessmentService;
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

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 任务14：社区养老需求辅助评估（非医学诊断）集成测试（直连 MySQL 8，事务回滚）
 */
@SpringBootTest
@AutoConfigureMockMvc
class AssessmentIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @Transactional
    @DisplayName("1. 分级边界值验证：adl=39优先LEVEL_3、adl=100其余0得LEVEL_1、综合分45分临界LEVEL_2")
    void gradingBoundaryRules() throws Exception {
        String staff01Token = loginAndGetToken("staff01", "Yilin@2026");

        // 1.1 adl=39, risk=0, social=0 -> 综合分 30.50 < 45，但 adl < 40 优先判定 LEVEL_3_INTENSIVE
        MvcResult level3Res = mockMvc.perform(post("/api/v1/elders/1/assessments")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "adlScore", 39,
                                "livingRiskScore", 0,
                                "socialSupportScore", 0,
                                "assessmentNote", "起居辅助需求较高，优先重点照护"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.suggestedLevel").value("LEVEL_3_INTENSIVE"))
                .andExpect(jsonPath("$.data.compositeScore").value(30.50))
                .andExpect(jsonPath("$.data.disclaimer").value(NeedAssessmentService.NON_MEDICAL_DISCLAIMER))
                .andReturn();

        long savedId = objectMapper.readTree(level3Res.getResponse().getContentAsString())
                .path("data").path("id").asLong();
        String dbLevel = jdbcTemplate.queryForObject(
                "SELECT suggested_level FROM need_assessment WHERE id = ?", String.class, savedId);
        assertEquals("LEVEL_3_INTENSIVE", dbLevel);

        // 1.2 adl=100, risk=0, social=0 -> 综合分 0.00 -> LEVEL_1_LIGHT
        mockMvc.perform(post("/api/v1/elders/1/assessments")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "adlScore", 100,
                                "livingRiskScore", 0,
                                "socialSupportScore", 0,
                                "assessmentNote", "日常自理良好，安排轻度基础助餐与陪伴"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.suggestedLevel").value("LEVEL_1_LIGHT"))
                .andExpect(jsonPath("$.data.compositeScore").value(0.00))
                .andExpect(jsonPath("$.data.disclaimer").value(NeedAssessmentService.NON_MEDICAL_DISCLAIMER));

        // 1.3 adl=40, risk=30, social=30 -> 综合分 = 30 + 9 + 6 = 45.00 -> LEVEL_2_MEDIUM
        mockMvc.perform(post("/api/v1/elders/1/assessments")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "adlScore", 40,
                                "livingRiskScore", 30,
                                "socialSupportScore", 30
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.suggestedLevel").value("LEVEL_2_MEDIUM"))
                .andExpect(jsonPath("$.data.compositeScore").value(45.00));

        // 1.4 adl=40, risk=29, social=30 -> 综合分 = 30 + 8.7 + 6 = 44.70 < 45 -> LEVEL_1_LIGHT
        mockMvc.perform(post("/api/v1/elders/1/assessments")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "adlScore", 40,
                                "livingRiskScore", 29,
                                "socialSupportScore", 30
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.suggestedLevel").value("LEVEL_1_LIGHT"))
                .andExpect(jsonPath("$.data.compositeScore").value(44.70));
    }

    @Test
    @Transactional
    @DisplayName("2. 三种居住情况（ALONE / COUPLE / WITH_FAMILY）下的 recommended_services 差异正确")
    void recommendedServicesByLivingStatus() throws Exception {
        String adminToken = loginAndGetToken("admin", "Yilin@2026");

        // 同样的 LEVEL_2_MEDIUM 评分：adl=50, risk=40, social=40 -> 综合分 = 25 + 12 + 8 = 45.00
        String mediumPayload = objectMapper.writeValueAsString(Map.of(
                "adlScore", 50,
                "livingRiskScore", 40,
                "socialSupportScore", 40,
                "assessmentNote", "中度照护需求评估对比"
        ));

        // 老人 3（ALONE 独居）：LEVEL_2 基础 CLEANING,MEAL,REHAB + 追加 COMPANION
        mockMvc.perform(post("/api/v1/elders/3/assessments")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mediumPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.livingStatus").value("ALONE"))
                .andExpect(jsonPath("$.data.suggestedLevel").value("LEVEL_2_MEDIUM"))
                .andExpect(jsonPath("$.data.recommendedServices").value("CLEANING,MEAL,REHAB,COMPANION"))
                .andExpect(jsonPath("$.data.disclaimer").value(NeedAssessmentService.NON_MEDICAL_DISCLAIMER));

        // 老人 1（COUPLE 老两口）：LEVEL_2 基础 CLEANING,MEAL,REHAB + 追加 ESCORT
        mockMvc.perform(post("/api/v1/elders/1/assessments")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mediumPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.livingStatus").value("COUPLE"))
                .andExpect(jsonPath("$.data.suggestedLevel").value("LEVEL_2_MEDIUM"))
                .andExpect(jsonPath("$.data.recommendedServices").value("CLEANING,MEAL,REHAB,ESCORT"))
                .andExpect(jsonPath("$.data.disclaimer").value(NeedAssessmentService.NON_MEDICAL_DISCLAIMER));

        // 老人 2（WITH_FAMILY 与子女同住）：LEVEL_2 基础 CLEANING,MEAL,REHAB，不追加
        mockMvc.perform(post("/api/v1/elders/2/assessments")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mediumPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.livingStatus").value("WITH_FAMILY"))
                .andExpect(jsonPath("$.data.suggestedLevel").value("LEVEL_2_MEDIUM"))
                .andExpect(jsonPath("$.data.recommendedServices").value("CLEANING,MEAL,REHAB"))
                .andExpect(jsonPath("$.data.disclaimer").value(NeedAssessmentService.NON_MEDICAL_DISCLAIMER));
    }

    @Test
    @Transactional
    @DisplayName("3. 越界分数返回 400，查询接口倒序/最近一次及跨社区/家属权限隔离正确")
    void validationOutOfRangeAndQueryPermissions() throws Exception {
        String staff01Token = loginAndGetToken("staff01", "Yilin@2026");
        String staff02Token = loginAndGetToken("staff02", "Yilin@2026");
        String family01Token = loginAndGetToken("family01", "Yilin@2026");

        // 3.1 越界分数 -> 400 BAD_REQUEST
        mockMvc.perform(post("/api/v1/elders/1/assessments")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "adlScore", 101,
                                "livingRiskScore", 10,
                                "socialSupportScore", 10
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        mockMvc.perform(post("/api/v1/elders/1/assessments")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "adlScore", 80,
                                "livingRiskScore", -1,
                                "socialSupportScore", 10
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        mockMvc.perform(post("/api/v1/elders/1/assessments")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "adlScore", 80,
                                "livingRiskScore", 10,
                                "socialSupportScore", 51
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        // 3.2 跨社区 staff02 不能评估或查看社区1老人1 -> 403
        mockMvc.perform(post("/api/v1/elders/1/assessments")
                        .header("Authorization", "Bearer " + staff02Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "adlScore", 70,
                                "livingRiskScore", 20,
                                "socialSupportScore", 20
                        ))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        mockMvc.perform(get("/api/v1/elders/1/assessments")
                        .header("Authorization", "Bearer " + staff02Token))
                .andExpect(status().isForbidden());

        // 3.3 family01 不能提交评估 -> 403，但可查看已审核绑定老人1的历史与最近一次评估，不能查看待审核老人3
        mockMvc.perform(post("/api/v1/elders/1/assessments")
                        .header("Authorization", "Bearer " + family01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "adlScore", 70,
                                "livingRiskScore", 20,
                                "socialSupportScore", 20
                        ))))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/elders/3/assessments/latest")
                        .header("Authorization", "Bearer " + family01Token))
                .andExpect(status().isForbidden());

        // staff01 提交一条新评估后，查询历史列表和 latest 均应最新排第一且包含免责声明
        MvcResult createRes = mockMvc.perform(post("/api/v1/elders/1/assessments")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "adlScore", 65,
                                "livingRiskScore", 25,
                                "socialSupportScore", 20,
                                "assessmentNote", "季度回访社区辅助评估"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        long newId = objectMapper.readTree(createRes.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        MvcResult listRes = mockMvc.perform(get("/api/v1/elders/1/assessments")
                        .header("Authorization", "Bearer " + family01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value(newId))
                .andExpect(jsonPath("$.data[0].disclaimer").value(NeedAssessmentService.NON_MEDICAL_DISCLAIMER))
                .andReturn();
        JsonNode listArr = objectMapper.readTree(listRes.getResponse().getContentAsString()).path("data");
        assertTrue(listArr.size() >= 2, "老人1应至少包含种子记录与本次新增记录");

        mockMvc.perform(get("/api/v1/elders/1/assessments/latest")
                        .header("Authorization", "Bearer " + family01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(newId))
                .andExpect(jsonPath("$.data.disclaimer").value(NeedAssessmentService.NON_MEDICAL_DISCLAIMER));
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
