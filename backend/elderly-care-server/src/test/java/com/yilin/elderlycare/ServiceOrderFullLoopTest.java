package com.yilin.elderlycare;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yilin.elderlycare.module.file.service.FileStorageService;
import com.yilin.elderlycare.module.system.entity.SysUser;
import com.yilin.elderlycare.module.system.mapper.SysUserMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 任务8：服务订单全生命周期端到端闭环集成测试（直连真实 MySQL 8，全程事务回滚）
 */
@SpringBootTest
@AutoConfigureMockMvc
class ServiceOrderFullLoopTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private SysUserMapper sysUserMapper;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private FileStorageService fileStorageService;

    private final List<Path> uploadedTempFiles = new ArrayList<>();

    @AfterEach
    void cleanupUploadedTempFiles() {
        for (Path p : uploadedTempFiles) {
            try {
                Files.deleteIfExists(p);
            } catch (Exception ignored) {
            }
        }
        uploadedTempFiles.clear();
    }

    @Test
    @Transactional
    @DisplayName("1. 全链路闭环：建项目建人员排班→family01下单→staff01审核→推荐→派单→接单→签到→完工→确认→多维评价回写评分")
    void fullServiceOrderLifecycleEndToEnd() throws Exception {
        String adminToken = loginAndGetToken("admin", "Yilin@2026");
        String staff01Token = loginAndGetToken("staff01", "Yilin@2026");
        String staff02Token = loginAndGetToken("staff02", "Yilin@2026");
        String family01Token = loginAndGetToken("family01", "Yilin@2026");
        String elder02Token = loginAndGetToken("elder02", "Yilin@2026");

        // 1. admin 建服务项目、建专属服务人员账号+档案、分配技能并批量生成排班（复用已与 family01 绑定的老人 id=1）
        MvcResult itemRes = mockMvc.perform(post("/api/v1/service-items")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "communityId", 1L,
                                "itemName", "全链路测试营养送餐",
                                "category", "MEAL",
                                "requiredSkillCode", "SKILL_MEAL",
                                "durationMinutes", 45,
                                "price", 38.00,
                                "subsidyEligible", 1,
                                "description", "全链路闭环集成测试专用服务项目",
                                "status", 1
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andReturn();
        long serviceItemId = readDataAsLong(itemRes);

        // 在同一事务内建立测试服务人员账号并动态绑定 WORKER 角色
        Long workerRoleId = jdbcTemplate.queryForObject(
                "SELECT id FROM sys_role WHERE role_code = 'WORKER' AND deleted = 0 LIMIT 1",
                Long.class);
        assertNotNull(workerRoleId, "WORKER 角色必须存在");

        SysUser workerUser = new SysUser();
        workerUser.setUsername("worker_e2e");
        workerUser.setPasswordHash(passwordEncoder.encode("Yilin@2026"));
        workerUser.setRealName("全链路测试护理员");
        workerUser.setPhone("13988887777");
        workerUser.setGender(2);
        workerUser.setCommunityId(1L);
        workerUser.setUserType("WORKER");
        workerUser.setStatus(1);
        sysUserMapper.insert(workerUser);
        jdbcTemplate.update("INSERT INTO sys_user_role (user_id, role_id) VALUES (?, ?)", workerUser.getId(), workerRoleId);

        Map<String, Object> staffPayload = new LinkedHashMap<>();
        staffPayload.put("userId", workerUser.getId());
        staffPayload.put("communityId", 1L);
        staffPayload.put("staffName", "全链路测试护理员");
        staffPayload.put("phone", "13988887777");
        staffPayload.put("gender", 2);
        staffPayload.put("jobTitle", "全链路金牌护理员");
        staffPayload.put("workYears", 6);

        MvcResult staffRes = mockMvc.perform(post("/api/v1/staff")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(staffPayload)))
                .andExpect(status().isOk())
                .andReturn();
        long newStaffId = readDataAsLong(staffRes);

        mockMvc.perform(put("/api/v1/staff/" + newStaffId + "/skills")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "skills", List.of(Map.of("skillId", 1L, "certLevel", "EXPERT"))
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(1)));

        String targetDate = java.time.LocalDate.now().plusDays(10).toString();
        mockMvc.perform(post("/api/v1/staff/schedules/batch")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "staffIds", List.of(newStaffId),
                                "dateFrom", targetDate,
                                "dateTo", targetDate,
                                "shiftSlots", List.of("MORNING"),
                                "maxOrders", 2
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.createdCount").value(1));

        Long scheduleId = jdbcTemplate.queryForObject(
                "SELECT id FROM staff_schedule WHERE staff_id = ? AND work_date = ? AND shift_slot = 'MORNING' AND deleted = 0",
                Long.class, newStaffId, targetDate);
        assertNotNull(scheduleId);

        // 2. family01 登录 → 为已绑定老人(id=1)下单 → 断言 PENDING_REVIEW
        MvcResult createOrderRes = mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", "Bearer " + family01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "elderId", 1L,
                                "serviceItemId", serviceItemId,
                                "appointmentDate", targetDate,
                                "appointmentSlot", "MORNING",
                                "serviceAddress", "阳光花园1号楼101室",
                                "contactPhone", "13800000006",
                                "remark", "请于上午准时送餐"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        long orderId = readDataAsLong(createOrderRes);

        mockMvc.perform(get("/api/v1/orders/" + orderId)
                        .header("Authorization", "Bearer " + family01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderStatus").value("PENDING_REVIEW"))
                .andExpect(jsonPath("$.data.totalAmount").value(38.0));

        // 3. staff01 登录 → 审核通过 → 断言 PENDING_DISPATCH
        mockMvc.perform(put("/api/v1/orders/" + orderId + "/review")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "reviewPass", true,
                                "reviewRemark", "审核通过，准予派单"
                        ))))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/orders/" + orderId)
                        .header("Authorization", "Bearer " + staff01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderStatus").value("PENDING_DISPATCH"));

        // 4. staff01 调用 recommend-staff → 断言候选包含新建人员且 matchReasons 非空
        MvcResult recommendRes = mockMvc.perform(get("/api/v1/orders/" + orderId + "/recommend-staff")
                        .header("Authorization", "Bearer " + staff01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].staffId", hasItem((int) newStaffId)))
                .andReturn();
        JsonNode candidates = objectMapper.readTree(recommendRes.getResponse().getContentAsString()).path("data");
        boolean foundCandidateWithReasons = false;
        for (JsonNode cand : candidates) {
            if (cand.path("staffId").asLong() == newStaffId) {
                foundCandidateWithReasons = cand.path("matchReasons").isArray() && cand.path("matchReasons").size() > 0;
            }
        }
        assertTrue(foundCandidateWithReasons, "推荐候选池应包含新建人员且 matchReasons 非空");

        // 5. staff01 派单 → 断言 DISPATCHED，order_dispatch 1 条，排班 booked_orders=1
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/dispatch")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "staffId", newStaffId,
                                "scheduleId", scheduleId
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.dispatchStatus").value("PENDING_ACCEPT"));

        mockMvc.perform(get("/api/v1/orders/" + orderId)
                        .header("Authorization", "Bearer " + staff01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderStatus").value("DISPATCHED"))
                .andExpect(jsonPath("$.data.dispatches", hasSize(1)));

        Integer bookedOrders = jdbcTemplate.queryForObject(
                "SELECT booked_orders FROM staff_schedule WHERE id = ?", Integer.class, scheduleId);
        assertEquals(1, bookedOrders);

        // 6. 服务人员账号登录接单 → 断言 ACCEPTED
        String workerE2eToken = loginAndGetToken("worker_e2e", "Yilin@2026");
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/dispatch/accept")
                        .header("Authorization", "Bearer " + workerE2eToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/orders/" + orderId)
                        .header("Authorization", "Bearer " + workerE2eToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderStatus").value("ACCEPTED"));

        // 7. 上传签到照片凭证并签到 → 断言 IN_SERVICE
        String photoKey = uploadTestPhoto(workerE2eToken);
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/execution/check-in")
                        .header("Authorization", "Bearer " + workerE2eToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("checkInPhotoKey", photoKey))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.execStatus").value("IN_PROGRESS"));

        mockMvc.perform(get("/api/v1/orders/" + orderId)
                        .header("Authorization", "Bearer " + staff01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderStatus").value("IN_SERVICE"));

        // 8. 提交完工 → 断言 PENDING_CONFIRM
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/execution/submit")
                        .header("Authorization", "Bearer " + workerE2eToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "serviceSummary", "已准时送达少盐营养午餐，并协助整理好餐桌与防滑垫",
                                "abnormalNote", "门口照明不足，需协调维修",
                                "careAdvice", "下次上门复查照明"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.execStatus").value("SUBMITTED"))
                .andExpect(jsonPath("$.data.serviceMinutes", greaterThanOrEqualTo(0)));

        mockMvc.perform(get("/api/v1/orders/" + orderId)
                        .header("Authorization", "Bearer " + family01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderStatus").value("PENDING_CONFIRM"));

        // 校验异常跟进通知、照护建议、时间线与调度员跟进闭环
        assertEquals(3, jdbcTemplate.queryForObject(
                "SELECT COUNT(DISTINCT receiver_user_id) FROM sys_notification WHERE biz_id=? " +
                        "AND title='服务异常待跟进' AND receiver_user_id IN (2,4,6)", Integer.class, orderId));
        mockMvc.perform(get("/api/v1/orders/" + orderId + "/execution").header("Authorization", "Bearer " + family01Token))
                .andExpect(jsonPath("$.data.careAdvice").value("下次上门复查照明"));
        String follow = "/api/v1/orders/" + orderId + "/follow";
        mockMvc.perform(get("/api/v1/orders/timeline/1").header("Authorization", "Bearer " + family01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.kind == '异常待跟进')]").isNotEmpty());
        mockMvc.perform(post(follow).header("Authorization", "Bearer " + staff02Token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"action\":\"start\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post(follow).header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"action\":\"start\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(post(follow).header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"action\":\"close\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post(follow).header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("action", "close", "result", "已更换照明"))))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/orders/" + orderId).header("Authorization", "Bearer " + family01Token))
                .andExpect(jsonPath("$.data.followStatus").value("CLOSED"))
                .andExpect(jsonPath("$.data.followResult").value("已更换照明"));

        // 9. 越权确认校验 + family01 确认完成 → 断言 COMPLETED
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/confirm")
                        .header("Authorization", "Bearer " + staff02Token))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/confirm")
                        .header("Authorization", "Bearer " + elder02Token))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/orders/" + orderId + "/confirm")
                        .header("Authorization", "Bearer " + family01Token))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/orders/" + orderId)
                        .header("Authorization", "Bearer " + family01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderStatus").value("COMPLETED"));

        mockMvc.perform(get("/api/v1/orders/" + orderId + "/execution")
                        .header("Authorization", "Bearer " + family01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.execStatus").value("CONFIRMED"))
                .andExpect(jsonPath("$.data.confirmedByUserId").value(6));

        // 10. 越权评价校验 + family01 评价 (overall=4, punctuality=5, attitude=5) → 断言 EVALUATED，评分从 5.00 回写为 4.00
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/evaluation")
                        .header("Authorization", "Bearer " + elder02Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "overallScore", 5,
                                "punctualityScore", 5,
                                "attitudeScore", 5
                        ))))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/orders/" + orderId + "/evaluation")
                        .header("Authorization", "Bearer " + family01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "overallScore", 4,
                                "punctualityScore", 5,
                                "attitudeScore", 5,
                                "commentText", "送餐准时、态度很好，老人吃得很满意"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.overallScore").value(4))
                .andExpect(jsonPath("$.data.punctualityScore").value(5))
                .andExpect(jsonPath("$.data.attitudeScore").value(5));

        mockMvc.perform(get("/api/v1/orders/" + orderId)
                        .header("Authorization", "Bearer " + family01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderStatus").value("EVALUATED"));

        Integer evalCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM service_evaluation WHERE order_id = ? AND deleted = 0", Integer.class, orderId);
        assertEquals(1, evalCount);

        BigDecimal updatedAvgRating = jdbcTemplate.queryForObject(
                "SELECT avg_rating FROM service_staff WHERE id = ?", BigDecimal.class, newStaffId);
        assertEquals(0, new BigDecimal("4.00").compareTo(updatedAvgRating), "评价后服务人员 avg_rating 应由 5.00 精确回写为 4.00");

        // 11. 整单状态流转历史完整校验，且不存在越权访问
        mockMvc.perform(get("/api/v1/orders/" + orderId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderStatus").value("EVALUATED"))
                .andExpect(jsonPath("$.data.reviewedAt", notNullValue()))
                .andExpect(jsonPath("$.data.dispatches", hasSize(1)))
                .andExpect(jsonPath("$.data.dispatches[0].dispatchStatus").value("ACCEPTED"));

        mockMvc.perform(get("/api/v1/orders/" + orderId + "/evaluation")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.commentText").value("送餐准时、态度很好，老人吃得很满意"));

        mockMvc.perform(get("/api/v1/orders/" + orderId)
                        .header("Authorization", "Bearer " + elder02Token))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/orders/" + orderId + "/evaluation")
                        .header("Authorization", "Bearer " + staff02Token))
                .andExpect(status().isForbidden());
    }

    @Test
    @Transactional
    @DisplayName("2. 确认与评价边界校验：未完工评价409、非待确认确认409、重复评价409、越界评分400、同社区DISPATCHER代确认及多人评价均值回写")
    void confirmAndEvaluationGuardsShouldWork() throws Exception {
        String staff01Token = loginAndGetToken("staff01", "Yilin@2026");
        String worker01Token = loginAndGetToken("worker01", "Yilin@2026");
        String elder01Token = loginAndGetToken("elder01", "Yilin@2026");

        // 种子订单 id=2 当前处于 IN_SERVICE：直接确认 → 409；直接评价 → 409("服务未完成")
        mockMvc.perform(post("/api/v1/orders/2/confirm")
                        .header("Authorization", "Bearer " + elder01Token))
                .andExpect(status().isConflict());

        mockMvc.perform(post("/api/v1/orders/2/evaluation")
                        .header("Authorization", "Bearer " + elder01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "overallScore", 5,
                                "punctualityScore", 5,
                                "attitudeScore", 5
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("服务未完成")));

        // 种子订单 id=1 已评价：重复评价 → 409("该订单已评价")
        mockMvc.perform(post("/api/v1/orders/1/evaluation")
                        .header("Authorization", "Bearer " + elder01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "overallScore", 5,
                                "punctualityScore", 5,
                                "attitudeScore", 5
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("已评价")));

        // 越界评分 6 星 → 400 BAD_REQUEST
        mockMvc.perform(post("/api/v1/orders/2/evaluation")
                        .header("Authorization", "Bearer " + elder01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "overallScore", 6,
                                "punctualityScore", 5,
                                "attitudeScore", 5
                        ))))
                .andExpect(status().isBadRequest());

        // worker01 提交订单 id=2 完工 → PENDING_CONFIRM
        mockMvc.perform(post("/api/v1/orders/2/execution/submit")
                        .header("Authorization", "Bearer " + worker01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "serviceSummary", "已完成居家保洁与厨房台面清理防滑检查"
                        ))))
                .andExpect(status().isOk());

        // 同社区 staff01 代确认完成 → 200 COMPLETED
        mockMvc.perform(post("/api/v1/orders/2/confirm")
                        .header("Authorization", "Bearer " + staff01Token))
                .andExpect(status().isOk());

        // elder01 提交 4 分评价：staff_id=1 原 avg_rating=5.00、原有 1 条评价 → (5.00*1 + 4)/(1+1) = 4.50
        mockMvc.perform(post("/api/v1/orders/2/evaluation")
                        .header("Authorization", "Bearer " + elder01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "overallScore", 4,
                                "punctualityScore", 5,
                                "attitudeScore", 5,
                                "commentText", "细致认真"
                        ))))
                .andExpect(status().isOk());

        BigDecimal staff1Rating = jdbcTemplate.queryForObject(
                "SELECT avg_rating FROM service_staff WHERE id = 1", BigDecimal.class);
        assertEquals(0, new BigDecimal("4.50").compareTo(staff1Rating));
    }

    private long readDataAsLong(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString()).path("data").asLong();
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

    private String uploadTestPhoto(String token) throws Exception {
        BufferedImage img = new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(new Color(15, 118, 110));
        g.fillRect(0, 0, 8, 8);
        g.dispose();
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "png", baos);
        MvcResult uploadRes = mockMvc.perform(multipart("/api/v1/files/upload")
                        .file(new MockMultipartFile("file", "loop-checkin.png", "image/png", baos.toByteArray()))
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        String key = objectMapper.readTree(uploadRes.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("fileKey").asText();
        Path stored = fileStorageService.locateStoredFile(key);
        if (stored != null) {
            uploadedTempFiles.add(stored);
        }
        return key;
    }
}
