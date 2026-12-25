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

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 任务15：紧急事件上报、站内预警通知、社区受理与结案集成测试（直连 MySQL 8，事务回滚）
 */
@SpringBootTest
@AutoConfigureMockMvc
class EmergencyIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private com.yilin.elderlycare.module.emergency.service.EmergencyEventService emergencyService;

    @Test
    @Transactional
    void repeatedReportAndReminderMustNotDuplicate() throws Exception {
        String token=loginAndGetToken("elder01","Yilin@2026");
        String body=objectMapper.writeValueAsString(Map.of("elderId",1,"eventType","FALL",
                "locationText","虚拟测试地址","description","测试重复提交与超时提醒","requestId","test-emergency-01"));
        long id=0;
        for(int i=0;i<2;i++) {
            var response=mockMvc.perform(post("/api/v1/emergencies").header("Authorization","Bearer "+token)
                    .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk()).andReturn();
            long actual=objectMapper.readTree(response.getResponse().getContentAsString()).path("data").path("id").asLong();
            if(i==0) id=actual;
            else assertEquals(id,actual);
        }
        jdbcTemplate.update("UPDATE emergency_event SET response_due_at=NOW()-INTERVAL 1 MINUTE WHERE id=?",id);
        emergencyService.remind(id);
        emergencyService.remind(id);
        assertEquals(1,jdbcTemplate.queryForObject("SELECT COUNT(*) FROM sys_notification WHERE receiver_user_id=2 AND biz_id=? AND title='紧急求助超时未受理'",Integer.class,id));
        assertEquals(1,jdbcTemplate.queryForObject("SELECT COUNT(*) FROM emergency_event WHERE id=? AND reminded_at IS NOT NULL AND escalated_at IS NOT NULL",Integer.class,id));
    }

    @Test
    @Transactional
    @DisplayName("1. 全链路：上报→REPORTED+仅向社区DISPATCHER发通知→受理→PROCESSING→结案→RESOLVED")
    void reportNotifyHandleAndResolveFullFlow() throws Exception {
        String elder01Token = loginAndGetToken("elder01", "Yilin@2026");
        String staff01Token = loginAndGetToken("staff01", "Yilin@2026");
        String worker01Token = loginAndGetToken("worker01", "Yilin@2026");

        // 1.1 elder01 上报跌倒求助（不传 severityLevel 默认 HIGH）
        MvcResult reportRes = mockMvc.perform(post("/api/v1/emergencies")
                        .header("Authorization", "Bearer " + elder01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "elderId", 1,
                                "eventType", "FALL",
                                "locationText", "阳光花园1号楼101室卫生间",
                                "description", "起身时滑倒无法自行站立，请求社区人员上门协助"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.eventStatus").value("REPORTED"))
                .andExpect(jsonPath("$.data.severityLevel").value("HIGH"))
                .andExpect(jsonPath("$.data.eventTypeLabel").value("跌倒求助"))
                .andReturn();

        JsonNode created = objectMapper.readTree(reportRes.getResponse().getContentAsString()).path("data");
        long eventId = created.path("id").asLong();
        String eventNo = created.path("eventNo").asText();
        assertTrue(eventNo.matches("^EM\\d{17}$"), "事件编号应符合 EM + yyyyMMddHHmmss + 3位随机格式");

        // 1.2 验证仅向社区1在用 DISPATCHER（staff01 共1人）写入 EMERGENCY 站内通知，不通知 WORKER（worker01/worker02）
        Integer notifyCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_notification WHERE notify_type = 'EMERGENCY' AND biz_id = ? AND title = ?",
                Integer.class, eventId, "紧急事件待受理：跌倒求助");
        assertEquals(1, notifyCount, "社区1仅DISPATCHER(staff01)应收到紧急预警通知");

        Integer workerNotifyCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_notification WHERE notify_type = 'EMERGENCY' AND biz_id = ? AND receiver_user_id IN (7, 8)",
                Integer.class, eventId);
        assertEquals(0, workerNotifyCount, "WORKER(worker01/worker02)不应收到应急调度通知");

        // worker01 无权上报、查看列表或受理应急事件 -> 403
        mockMvc.perform(post("/api/v1/emergencies")
                        .header("Authorization", "Bearer " + worker01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "elderId", 1,
                                "eventType", "FALL",
                                "locationText", "阳光花园1号楼101室",
                                "description", "服务人员尝试越权上报"
                        ))))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/emergencies")
                        .header("Authorization", "Bearer " + worker01Token))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/v1/emergencies/" + eventId + "/handle")
                        .header("Authorization", "Bearer " + worker01Token))
                .andExpect(status().isForbidden());

        // 1.3 未受理前直接结案 -> 409 CONFLICT
        mockMvc.perform(put("/api/v1/emergencies/" + eventId + "/resolve")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "resultStatus", "RESOLVED",
                                "handleResult", "社区工作人员已上门排查并妥善处置完成"
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409));

        // 1.4 staff01 受理 -> PROCESSING
        mockMvc.perform(put("/api/v1/emergencies/" + eventId + "/handle")
                        .header("Authorization", "Bearer " + staff01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.eventStatus").value("PROCESSING"))
                .andExpect(jsonPath("$.data.handlerUserId").value(2));

        // 重复受理 -> 409 CONFLICT
        mockMvc.perform(put("/api/v1/emergencies/" + eventId + "/handle")
                        .header("Authorization", "Bearer " + staff01Token))
                .andExpect(status().isConflict());

        // 1.5 staff01 结案 -> RESOLVED
        mockMvc.perform(put("/api/v1/emergencies/" + eventId + "/resolve")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "resultStatus", "RESOLVED",
                                "handleResult", "社工5分钟内上门核查，协助老人起身无外伤并已通知家属到场照看"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.eventStatus").value("RESOLVED"))
                .andExpect(jsonPath("$.data.resolvedAt").isNotEmpty());

        String dbStatus = jdbcTemplate.queryForObject(
                "SELECT event_status FROM emergency_event WHERE id = ?", String.class, eventId);
        assertEquals("RESOLVED", dbStatus);

        // 1.6 查询详情验证落库字段完整
        mockMvc.perform(get("/api/v1/emergencies/" + eventId)
                        .header("Authorization", "Bearer " + staff01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.eventNo").value(eventNo))
                .andExpect(jsonPath("$.data.eventStatus").value("RESOLVED"));
    }

    @Test
    @Transactional
    @DisplayName("2. 结案未填处置结果或字数不足返回 400，支持 FALSE_ALARM 误报结案")
    void resolveValidationAndFalseAlarm() throws Exception {
        String family01Token = loginAndGetToken("family01", "Yilin@2026");
        String staff01Token = loginAndGetToken("staff01", "Yilin@2026");

        // family01 为已审核绑定老人 1 上报设备告警
        MvcResult reportRes = mockMvc.perform(post("/api/v1/emergencies")
                        .header("Authorization", "Bearer " + family01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "elderId", 1,
                                "eventType", "DEVICE_ALERT",
                                "severityLevel", "MEDIUM",
                                "locationText", "阳光花园1号楼101室卧室",
                                "description", "床头紧急呼叫按钮触发告警，请核查确认"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        long eventId = objectMapper.readTree(reportRes.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        // staff01 受理
        mockMvc.perform(put("/api/v1/emergencies/" + eventId + "/handle")
                        .header("Authorization", "Bearer " + staff01Token))
                .andExpect(status().isOk());

        // 未填处置结果 -> 400 BAD_REQUEST
        mockMvc.perform(put("/api/v1/emergencies/" + eventId + "/resolve")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "resultStatus", "RESOLVED",
                                "handleResult", ""
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        // 处置结果不足 10 字 -> 400 BAD_REQUEST
        mockMvc.perform(put("/api/v1/emergencies/" + eventId + "/resolve")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "resultStatus", "FALSE_ALARM",
                                "handleResult", "已核实误触"
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        // 正确填写 >= 10 字并以 FALSE_ALARM 结案 -> 200 OK
        mockMvc.perform(put("/api/v1/emergencies/" + eventId + "/resolve")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "resultStatus", "FALSE_ALARM",
                                "handleResult", "电话并上门核实为老人整理被褥时不慎误触呼叫器，现场状态正常"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.eventStatus").value("FALSE_ALARM"));
    }

    @Test
    @Transactional
    @DisplayName("3. 权限隔离（未绑定403、跨社区staff02受理403）、高危优先排序与无DELETE接口(405)")
    void permissionsOrderingAndNoDelete() throws Exception {
        String family01Token = loginAndGetToken("family01", "Yilin@2026");
        String elder01Token = loginAndGetToken("elder01", "Yilin@2026");
        String staff01Token = loginAndGetToken("staff01", "Yilin@2026");
        String staff02Token = loginAndGetToken("staff02", "Yilin@2026");
        String adminToken = loginAndGetToken("admin", "Yilin@2026");

        // 3.1 family01 不能为未审核绑定的老人 3 上报 -> 403
        mockMvc.perform(post("/api/v1/emergencies")
                        .header("Authorization", "Bearer " + family01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "elderId", 3,
                                "eventType", "OTHER",
                                "locationText", "阳光花园5号楼304室",
                                "description", "尝试越权上报未绑定老人的紧急事件"
                        ))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        // 3.2 elder01 上报一条 HIGH 紧急事件（社区1），随后验证排序 HIGH 在种子 MEDIUM（id=2）之前
        MvcResult highRes = mockMvc.perform(post("/api/v1/emergencies")
                        .header("Authorization", "Bearer " + elder01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "elderId", 1,
                                "eventType", "FALL",
                                "severityLevel", "HIGH",
                                "locationText", "阳光花园1号楼101室客厅",
                                "description", "高危跌倒求助用于验证高危优先排序"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        long highEventId = objectMapper.readTree(highRes.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        // 3.3 staff02（社区2）尝试受理或查看社区1事件 -> 403 FORBIDDEN
        mockMvc.perform(put("/api/v1/emergencies/" + highEventId + "/handle")
                        .header("Authorization", "Bearer " + staff02Token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        mockMvc.perform(get("/api/v1/emergencies/" + highEventId)
                        .header("Authorization", "Bearer " + staff02Token))
                .andExpect(status().isForbidden());

        // 3.4 分页列表排序：未结案 HIGH 必须排在未结案 MEDIUM 与已结案 RESOLVED 前面
        MvcResult pageRes = mockMvc.perform(get("/api/v1/emergencies")
                        .param("pageNum", "1")
                        .param("pageSize", "10")
                        .header("Authorization", "Bearer " + staff01Token))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode records = objectMapper.readTree(pageRes.getResponse().getContentAsString())
                .path("data").path("records");
        assertTrue(records.size() >= 3);
        assertEquals(highEventId, records.get(0).path("id").asLong(), "未结案 HIGH 事件应排在首位");
        assertTrue(records.get(0).path("elderPhone").asText().contains("****"));
        assertEquals(records.get(0).path("communityName"),records.get(0).path("locationText"));
        mockMvc.perform(get("/api/v1/emergencies/" + highEventId)
                        .header("Authorization", "Bearer " + staff01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.locationText").value("阳光花园1号楼101室客厅"));
        assertEquals(1,jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_sensitive_access_log WHERE object_id=? AND action_code='VIEW_EMERGENCY'",
                Integer.class,highEventId));
        assertEquals("HIGH", records.get(0).path("severityLevel").asText());
        assertEquals("MEDIUM", records.get(1).path("severityLevel").asText());
        assertEquals("RESOLVED", records.get(records.size() - 1).path("eventStatus").asText());

        // 3.5 审计要求严禁提供 DELETE 接口 -> 405 Method Not Allowed
        mockMvc.perform(delete("/api/v1/emergencies/" + highEventId)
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
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
        String token = root.path("data").path("token").asText();
        assertNotNull(token);
        return token;
    }
}
