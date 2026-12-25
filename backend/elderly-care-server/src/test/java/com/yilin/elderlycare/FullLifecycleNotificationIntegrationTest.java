package com.yilin.elderlycare;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yilin.elderlycare.module.file.service.FileStorageService;
import com.yilin.elderlycare.module.system.entity.SysNotification;
import com.yilin.elderlycare.module.system.mapper.SysNotificationMapper;
import com.yilin.elderlycare.module.system.service.SysNotificationService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 任务43：全链路站内通知补齐、全中文文案（无英文枚举泄漏）及短窗口防重集成测试
 */
@SpringBootTest
@AutoConfigureMockMvc
class FullLifecycleNotificationIntegrationTest {
    @org.springframework.beans.factory.annotation.Autowired javax.sql.DataSource testDataSource;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private SysNotificationMapper sysNotificationMapper;

    @Autowired
    private SysNotificationService sysNotificationService;

    @Autowired
    private FileStorageService fileStorageService;

    private final List<Path> createdFiles = new ArrayList<>();

    @AfterEach
    void cleanupFiles() {
        for (Path p : createdFiles) {
            try {
                Files.deleteIfExists(p);
            } catch (Exception ignored) {
                // ignore
            }
        }
        createdFiles.clear();
    }

    @Test
    @Transactional
    @DisplayName("1. 完整订单闭环与拒单/应急全节点均写入对应角色可读中文通知，绝不暴露 HIGH 等英文枚举")
    void fullOrderAndEmergencyLifecycleShouldProduceChineseNotifications() throws Exception {
        String elder01Token = loginAndGetToken("elder01", "Yilin@2026");
        String staff01Token = loginAndGetToken("staff01", "Yilin@2026");
        String worker01Token = loginAndGetToken("worker01", "Yilin@2026");
        String worker02Token = loginAndGetToken("worker02", "Yilin@2026");

        new org.springframework.jdbc.core.JdbcTemplate(testDataSource).update(
                "INSERT INTO staff_skill_rel(staff_id,skill_id,cert_level) VALUES(2,1,'STANDARD')");
        String targetDate = LocalDate.now().plusDays(4).toString();
        // 给 staffId=1(worker01, userId=7) 和 staffId=2(worker02, userId=8) 排班
        long sched1 = createSchedule(staff01Token, 1L, targetDate, "MORNING");
        long sched2 = createSchedule(staff01Token, 2L, targetDate, "MORNING");

        // 1. 下单 → 通知本社区调度员 staff01(userId=2)
        MvcResult createRes = mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", "Bearer " + elder01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "elderId", 1L,
                                "serviceItemId", 1L,
                                "appointmentDate", targetDate,
                                "appointmentSlot", "MORNING",
                                "serviceAddress", "阳光花园1号楼101室",
                                "contactPhone", "13800000004"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        long orderId = objectMapper.readTree(createRes.getResponse().getContentAsString()).path("data").asLong();
        assertHasNotification(2L, orderId, "新服务预约待审核");

        // 2. 审核通过 → 通知老人 elder01(4) 与已审批家属 family01(6)
        mockMvc.perform(put("/api/v1/orders/" + orderId + "/review")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "reviewPass", true,
                                "reviewRemark", "审核通过，立即安排"
                        ))))
                .andExpect(status().isOk());
        assertHasNotification(4L, orderId, "服务预约审核已通过");
        assertHasNotification(6L, orderId, "服务预约审核已通过");

        // 3. 派单给 worker02(8) → 通知 worker02(8)
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/dispatch")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "staffId", 2L,
                                "scheduleId", sched2
                        ))))
                .andExpect(status().isOk());
        assertHasNotification(8L, orderId, "新服务派单待接单");

        // 4. worker02 拒单 → 通知调度员(2)与老人/家属(4,6)
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/dispatch/reject")
                        .header("Authorization", "Bearer " + worker02Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("rejectReason", "临时身体不适无法前往"))))
                .andExpect(status().isOk());
        assertHasNotification(2L, orderId, "服务人员已拒单");
        assertHasNotification(4L, orderId, "重新安排人员");

        // 5. 重派给 worker01(7) → worker01 接单 → 通知调度员(2)与老人/家属(4,6)
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/dispatch")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "staffId", 1L,
                                "scheduleId", sched1
                        ))))
                .andExpect(status().isOk());
        assertHasNotification(7L, orderId, "新服务派单待接单");

        mockMvc.perform(post("/api/v1/orders/" + orderId + "/dispatch/accept")
                        .header("Authorization", "Bearer " + worker01Token))
                .andExpect(status().isOk());
        assertHasNotification(2L, orderId, "服务人员已确认接单");
        assertHasNotification(4L, orderId, "服务人员已接单");
        assertHasNotification(6L, orderId, "服务人员已接单");

        // 6. 出发 → 签到 → 完工提交 → 通知老人/家属(4,6)
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/depart")
                        .header("Authorization", "Bearer " + worker01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk());
        assertHasNotification(4L, orderId, "服务人员已出发");

        String photoKey = uploadPng(worker01Token);
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/execution/check-in")
                        .header("Authorization", "Bearer " + worker01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("checkInPhotoKey", photoKey))))
                .andExpect(status().isOk());
        assertHasNotification(4L, orderId, "服务人员已到达");

        mockMvc.perform(post("/api/v1/orders/" + orderId + "/execution/submit")
                        .header("Authorization", "Bearer " + worker01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "serviceSummary", "已准时送达热腾腾的低盐营养餐并确认长者顺利进餐"
                        ))))
                .andExpect(status().isOk());
        assertHasNotification(4L, orderId, "服务已完工");
        assertHasNotification(6L, orderId, "服务已完工");

        // 7. 老人确认完成 + 提交评价 → 通知服务人员 worker01(7)
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/confirm")
                        .header("Authorization", "Bearer " + elder01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk());
        assertHasNotification(7L, orderId, "服务已确认完成");

        mockMvc.perform(post("/api/v1/orders/" + orderId + "/evaluation")
                        .header("Authorization", "Bearer " + elder01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "overallScore", 5,
                                "punctualityScore", 5,
                                "attitudeScore", 5,
                                "commentText", "非常贴心准时"
                        ))))
                .andExpect(status().isOk());
        assertHasNotification(7L, orderId, "收到新的服务评价");

        // 8. 紧急上报 HIGH 级别 → 通知正文必须包含“高危紧急”，不得暴露“HIGH”；受理与结案通知老人/家属
        MvcResult emgRes = mockMvc.perform(post("/api/v1/emergencies")
                        .header("Authorization", "Bearer " + elder01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "elderId", 1L,
                                "eventType", "FALL",
                                "severityLevel", "HIGH",
                                "locationText", "阳光花园1号楼101室客厅",
                                "description", "起立时滑倒需社区值班协助"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        long emergencyId = objectMapper.readTree(emgRes.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        List<SysNotification> emgStaffNotices = sysNotificationMapper.selectList(
                new LambdaQueryWrapper<SysNotification>()
                        .eq(SysNotification::getReceiverUserId, 2L)
                        .eq(SysNotification::getNotifyType, "EMERGENCY")
                        .eq(SysNotification::getBizId, emergencyId));
        assertFalse(emgStaffNotices.isEmpty());
        String emgContent = emgStaffNotices.get(0).getContent();
        assertTrue(emgContent.contains("高危紧急"), "应急通知应包含中文程度：高危紧急，实际：" + emgContent);
        assertFalse(emgContent.contains("HIGH"), "应急通知禁止暴露英文枚举 HIGH，实际：" + emgContent);

        mockMvc.perform(put("/api/v1/emergencies/" + emergencyId + "/handle")
                        .header("Authorization", "Bearer " + staff01Token))
                .andExpect(status().isOk());
        assertHasNotification(4L, emergencyId, "紧急求助已由社区受理");

        mockMvc.perform(put("/api/v1/emergencies/" + emergencyId + "/resolve")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "resultStatus", "RESOLVED",
                                "handleResult", "社区网格员已上门核查老人平安无碍并已通知家属"
                        ))))
                .andExpect(status().isOk());
        assertHasNotification(4L, emergencyId, "紧急求助已结案");
    }

    @Test
    @Transactional
    @DisplayName("2. 统一通知写入方法在短窗口内对相同事件防重复推送")
    void duplicateNotificationWithinWindowShouldBeSkipped() {
        long bizId = 987654L;
        sysNotificationService.sendNotification(4L, "ORDER", "防重测试标题", "防重测试正文内容", bizId);
        sysNotificationService.sendNotification(4L, "ORDER", "防重测试标题", "防重测试正文内容", bizId);

        Long count = sysNotificationMapper.selectCount(
                new LambdaQueryWrapper<SysNotification>()
                        .eq(SysNotification::getReceiverUserId, 4L)
                        .eq(SysNotification::getBizId, bizId)
                        .eq(SysNotification::getTitle, "防重测试标题"));
        assertEquals(1L, count);
    }

    private void assertHasNotification(Long receiverUserId, Long bizId, String titleKeyword) {
        List<SysNotification> list = sysNotificationMapper.selectList(
                new LambdaQueryWrapper<SysNotification>()
                        .eq(SysNotification::getReceiverUserId, receiverUserId)
                        .eq(SysNotification::getBizId, bizId));
        boolean matched = list.stream().anyMatch(n -> n.getTitle() != null && n.getTitle().contains(titleKeyword));
        assertTrue(matched, "未找到预期通知: receiver=" + receiverUserId + ", bizId=" + bizId + ", keyword=" + titleKeyword);
    }

    private long createSchedule(String token, Long staffId, String workDate, String slot) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/staff/schedules")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "staffId", staffId,
                                "workDate", workDate,
                                "shiftSlot", slot,
                                "maxOrders", 3
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).path("data").asLong();
    }

    private String uploadPng(String token) throws Exception {
        BufferedImage img = new BufferedImage(12, 12, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.BLUE);
        g.fillRect(0, 0, 12, 12);
        g.dispose();
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "png", baos);

        MockMultipartFile file = new MockMultipartFile(
                "file", "notify_checkin.png", "image/png", baos.toByteArray());
        MvcResult res = mockMvc.perform(multipart("/api/v1/files/upload")
                        .file(file)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        String fileKey = objectMapper.readTree(res.getResponse().getContentAsString())
                .path("data").path("fileKey").asText();
        Path stored = fileStorageService.locateStoredFile(fileKey);
        if (stored != null) {
            createdFiles.add(stored);
        }
        return fileKey;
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
