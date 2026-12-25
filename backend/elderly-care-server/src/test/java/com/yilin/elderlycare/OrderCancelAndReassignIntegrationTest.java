package com.yilin.elderlycare;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yilin.elderlycare.common.constant.OrderStatus;
import com.yilin.elderlycare.module.file.service.FileStorageService;
import com.yilin.elderlycare.module.order.entity.OrderDispatch;
import com.yilin.elderlycare.module.order.entity.ServiceOrder;
import com.yilin.elderlycare.module.order.mapper.OrderDispatchMapper;
import com.yilin.elderlycare.module.order.mapper.ServiceOrderMapper;
import com.yilin.elderlycare.module.order.service.ExecutionRecordService;
import com.yilin.elderlycare.module.staff.entity.StaffSchedule;
import com.yilin.elderlycare.module.staff.mapper.StaffScheduleMapper;
import com.yilin.elderlycare.module.system.entity.SysNotification;
import com.yilin.elderlycare.module.system.mapper.SysNotificationMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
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
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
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
 * 任务45/46/47：调度员代取消、人工改派与并发一致性、直调签到补记出发与通知、公开社区联系接口集成测试
 */
@SpringBootTest
@AutoConfigureMockMvc
class OrderCancelAndReassignIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ServiceOrderMapper serviceOrderMapper;

    @Autowired
    private OrderDispatchMapper orderDispatchMapper;

    @Autowired
    private StaffScheduleMapper staffScheduleMapper;

    @Autowired
    private SysNotificationMapper sysNotificationMapper;

    @Autowired
    private FileStorageService fileStorageService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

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
    @DisplayName("1. 调度员代取消待派单订单：状态变 CANCELLED、老人可见原因并收通知；越权/AREA_ADMIN 返回 403")
    void dispatcherCancelOrderAndRbacShouldWork() throws Exception {
        String staff01Token = loginAndGetToken("staff01", "Yilin@2026");
        String staff02Token = loginAndGetToken("staff02", "Yilin@2026");
        String adminToken = loginAndGetToken("admin", "Yilin@2026");
        String elder01Token = loginAndGetToken("elder01", "Yilin@2026");

        // 跨社区调度员 staff02 与 AREA_ADMIN 取消社区1待派单(id=4)均应 403
        mockMvc.perform(post("/api/v1/orders/4/cancel")
                        .header("Authorization", "Bearer " + staff02Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("cancelReason", "跨社区尝试取消"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/orders/4/cancel")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("cancelReason", "区域管理员尝试取消"))))
                .andExpect(status().isForbidden());

        // 本社区调度员 staff01 代取消成功
        mockMvc.perform(post("/api/v1/orders/4/cancel")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("cancelReason", "老人临时外出改期"))))
                .andExpect(status().isOk());

        // 老人详情可见取消原因并收到取消通知
        mockMvc.perform(get("/api/v1/orders/4")
                        .header("Authorization", "Bearer " + elder01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderStatus").value("CANCELLED"))
                .andExpect(jsonPath("$.data.cancelReason").value("老人临时外出改期"));

        Long noticeCount = sysNotificationMapper.selectCount(
                new LambdaQueryWrapper<SysNotification>()
                        .eq(SysNotification::getReceiverUserId, 4L)
                        .eq(SysNotification::getBizId, 4L)
                        .like(SysNotification::getTitle, "取消"));
        assertTrue(noticeCount != null && noticeCount >= 1);
    }

    @Test
    @Transactional
    @DisplayName("2. 人工改派：原派单置 REASSIGNED、满排班恢复 AVAILABLE、通知原人员、可重新派单；越权 403")
    void manualReassignShouldReleaseScheduleAndAllowRedispatch() throws Exception {
        String staff01Token = loginAndGetToken("staff01", "Yilin@2026");
        String staff02Token = loginAndGetToken("staff02", "Yilin@2026");
        String worker01Token = loginAndGetToken("worker01", "Yilin@2026");

        jdbcTemplate.update("INSERT INTO staff_skill_rel(staff_id,skill_id,cert_level) VALUES(1,3,'SENIOR')");
        jdbcTemplate.update("UPDATE service_order SET appointment_date=CURDATE()+INTERVAL 8 DAY WHERE id=3");
        jdbcTemplate.update("UPDATE staff_schedule SET work_date=CURDATE()+INTERVAL 8 DAY WHERE id=3");
        // 种子订单 id=3 当前为社区1 DISPATCHED，派给 staffId=2(worker02, userId=8)，占满排班 id=3(FULL, 1/1)
        mockMvc.perform(post("/api/v1/orders/3/dispatch/reassign")
                        .header("Authorization", "Bearer " + staff02Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("reason", "跨社区越权改派"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/orders/3/dispatch/reassign")
                        .header("Authorization", "Bearer " + worker01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());

        // 本社区调度员改派成功
        mockMvc.perform(post("/api/v1/orders/3/dispatch/reassign")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("reason", "原人员长时间未接单"))))
                .andExpect(status().isOk());

        ServiceOrder order = serviceOrderMapper.selectById(3L);
        assertEquals(OrderStatus.PENDING_DISPATCH.name(), order.getOrderStatus());

        OrderDispatch oldDispatch = orderDispatchMapper.selectById(3L);
        assertEquals("REASSIGNED", oldDispatch.getDispatchStatus());
        assertEquals("原人员长时间未接单", oldDispatch.getRejectReason());

        StaffSchedule releasedSchedule = staffScheduleMapper.selectById(3L);
        assertEquals(0, releasedSchedule.getBookedOrders());
        assertEquals("AVAILABLE", releasedSchedule.getScheduleStatus());

        // 原被派服务人员 worker02(8) 收到改派取消通知
        Long workerNoticeCount = sysNotificationMapper.selectCount(
                new LambdaQueryWrapper<SysNotification>()
                        .eq(SysNotification::getReceiverUserId, 8L)
                        .eq(SysNotification::getBizId, 3L)
                        .like(SysNotification::getTitle, "改派"));
        assertTrue(workerNoticeCount != null && workerNoticeCount >= 1);

        // 重新给 staffId=1 建当日下午班并重派成功，worker01 可接单
        MvcResult newSchedRes = mockMvc.perform(post("/api/v1/staff/schedules")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "staffId", 1L,
                                "workDate", order.getAppointmentDate().toString(),
                                "shiftSlot", order.getAppointmentSlot(),
                                "maxOrders", 2
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        long newSchedId = objectMapper.readTree(newSchedRes.getResponse().getContentAsString()).path("data").asLong();

        mockMvc.perform(post("/api/v1/orders/3/dispatch")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "staffId", 1L,
                                "scheduleId", newSchedId
                        ))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/orders/3/dispatch/accept")
                        .header("Authorization", "Bearer " + worker01Token))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("3. 6 线程并发人工改派同一待接单订单：严格仅 1 次 200 成功、5 次 409，排班仅释放 1 次")
    void concurrentReassignShouldSucceedStrictlyOnce() throws Exception {
        String staff01Token = loginAndGetToken("staff01", "Yilin@2026");
        String elder01Token = loginAndGetToken("elder01", "Yilin@2026");

        String targetDate = LocalDate.now().plusDays(18).toString();
        Long scheduleId = null;
        Long orderId = null;
        try {
            MvcResult schedRes = mockMvc.perform(post("/api/v1/staff/schedules")
                            .header("Authorization", "Bearer " + staff01Token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "staffId", 1L,
                                    "workDate", targetDate,
                                    "shiftSlot", "EVENING",
                                    "maxOrders", 2
                            ))))
                    .andExpect(status().isOk())
                    .andReturn();
            scheduleId = objectMapper.readTree(schedRes.getResponse().getContentAsString()).path("data").asLong();

            MvcResult orderRes = mockMvc.perform(post("/api/v1/orders")
                            .header("Authorization", "Bearer " + elder01Token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "elderId", 1L,
                                    "serviceItemId", 1L,
                                    "appointmentDate", targetDate,
                                    "appointmentSlot", "EVENING",
                                    "serviceAddress", "并发改派测试地址",
                                    "contactPhone", "13800000004"
                            ))))
                    .andExpect(status().isOk())
                    .andReturn();
            orderId = objectMapper.readTree(orderRes.getResponse().getContentAsString()).path("data").asLong();

            mockMvc.perform(put("/api/v1/orders/" + orderId + "/review")
                            .header("Authorization", "Bearer " + staff01Token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("reviewPass", true))))
                    .andExpect(status().isOk());

            mockMvc.perform(post("/api/v1/orders/" + orderId + "/dispatch")
                            .header("Authorization", "Bearer " + staff01Token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "staffId", 1L,
                                    "scheduleId", scheduleId
                            ))))
                    .andExpect(status().isOk());

            int threads = 6;
            ExecutorService pool = Executors.newFixedThreadPool(threads);
            CountDownLatch ready = new CountDownLatch(threads);
            CountDownLatch start = new CountDownLatch(1);
            AtomicInteger okCount = new AtomicInteger();
            AtomicInteger conflictCount = new AtomicInteger();
            Long finalOrderId = orderId;

            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    try {
                        start.await();
                        int httpStatus = mockMvc.perform(post("/api/v1/orders/" + finalOrderId + "/dispatch/reassign")
                                        .header("Authorization", "Bearer " + staff01Token)
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(objectMapper.writeValueAsString(Map.of("reason", "并发改派压测"))))
                                .andReturn()
                                .getResponse()
                                .getStatus();
                        if (httpStatus == 200) {
                            okCount.incrementAndGet();
                        } else if (httpStatus == 409) {
                            conflictCount.incrementAndGet();
                        }
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                }));
            }

            ready.await();
            start.countDown();
            for (Future<?> f : futures) {
                f.get();
            }
            pool.shutdownNow();

            assertEquals(1, okCount.get(), "并发改派应严格仅成功 1 次");
            assertEquals(threads - 1, conflictCount.get(), "其余并发改派请求均应返回 409");
            assertEquals(0, staffScheduleMapper.selectById(scheduleId).getBookedOrders());
        } finally {
            if (orderId != null) {
                jdbcTemplate.update("DELETE FROM sys_notification WHERE biz_id = ?", orderId);
                jdbcTemplate.update("DELETE FROM order_dispatch WHERE order_id = ?", orderId);
                jdbcTemplate.update("DELETE FROM service_order WHERE id = ?", orderId);
            }
            if (scheduleId != null) {
                jdbcTemplate.update("DELETE FROM staff_schedule WHERE id = ?", scheduleId);
            }
        }
    }

    @Test
    @Transactional
    @DisplayName("4. 任务45/47：直调签到自动补记 depart_time 并推到达通知；未登录公开社区联系接口返回 200")
    void directCheckInBackfillsDepartAndPublicContactsAccessible() throws Exception {
        // 1. 公开社区联系接口无需登录返回 200
        mockMvc.perform(get("/api/v1/auth/community-contacts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.length()", greaterThanOrEqualTo(2)))
                .andExpect(jsonPath("$.data[0].communityName", notNullValue()))
                .andExpect(jsonPath("$.data[0].contactPhone", notNullValue()));

        // 2. 手动指定无排班 409 提示包含“请先为该人员在该时段排班”
        String staff01Token = loginAndGetToken("staff01", "Yilin@2026");
        String elder01Token = loginAndGetToken("elder01", "Yilin@2026");
        String noSchedDate = LocalDate.now().plusDays(19).toString();
        MvcResult noSchedOrderRes = mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", "Bearer " + elder01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "elderId", 1L,
                                "serviceItemId", 1L,
                                "appointmentDate", noSchedDate,
                                "appointmentSlot", "EVENING",
                                "serviceAddress", "阳光花园1号楼101室",
                                "contactPhone", "13800000004"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        long noSchedOrderId = objectMapper.readTree(noSchedOrderRes.getResponse().getContentAsString())
                .path("data").asLong();
        mockMvc.perform(put("/api/v1/orders/" + noSchedOrderId + "/review")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("reviewPass", true))))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/orders/" + noSchedOrderId + "/dispatch")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("staffId", 1L))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("请先为该人员在该时段排班")));

        // 3. 直调签到（跳过 /depart）自动补记 depart_time 并推送到达通知
        String worker02Token = loginAndGetToken("worker02", "Yilin@2026");
        mockMvc.perform(post("/api/v1/orders/3/dispatch/accept")
                        .header("Authorization", "Bearer " + worker02Token))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/orders/3/execution/check-in")
                        .header("Authorization", "Bearer " + worker02Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("arrivalConfirmed",true))))
                .andExpect(status().isOk());

        ServiceOrder checkedInOrder = serviceOrderMapper.selectById(3L);
        assertNotNull(checkedInOrder.getDepartTime(), "直调签到应自动补记 depart_time");

        // 种子单 id=2 (ORD202612080001) 已在 init-data.sql 补齐 depart_time
        ServiceOrder seedOrder2 = serviceOrderMapper.selectById(2L);
        assertNotNull(seedOrder2.getDepartTime(), "种子单 ORD202612080001 应具备 depart_time");

        // 验证存在到达通知（订单 3 的老人 3 无登录账号，但若改查订单 4 新接单直签老人 1 可校验通知）
        MvcResult schedRes = mockMvc.perform(post("/api/v1/staff/schedules")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "staffId", 1L,
                                "workDate", noSchedDate,
                                "shiftSlot", "EVENING",
                                "maxOrders", 2
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        long schedId = objectMapper.readTree(schedRes.getResponse().getContentAsString()).path("data").asLong();

        mockMvc.perform(post("/api/v1/orders/" + noSchedOrderId + "/dispatch")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "staffId", 1L,
                                "scheduleId", schedId
                        ))))
                .andExpect(status().isOk());

        String worker01Token = loginAndGetToken("worker01", "Yilin@2026");
        mockMvc.perform(post("/api/v1/orders/" + noSchedOrderId + "/dispatch/accept")
                        .header("Authorization", "Bearer " + worker01Token))
                .andExpect(status().isOk());

        String photoKey2 = uploadPng(worker01Token);
        mockMvc.perform(post("/api/v1/orders/" + noSchedOrderId + "/execution/check-in")
                        .header("Authorization", "Bearer " + worker01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("checkInPhotoKey", photoKey2))))
                .andExpect(status().isOk());

        Long arriveCount = sysNotificationMapper.selectCount(
                new LambdaQueryWrapper<SysNotification>()
                        .eq(SysNotification::getReceiverUserId, 4L)
                        .eq(SysNotification::getBizId, noSchedOrderId)
                        .eq(SysNotification::getTitle, ExecutionRecordService.ARRIVE_NOTIFY_TITLE));
        assertEquals(1L, arriveCount);
    }

    private String uploadPng(String token) throws Exception {
        BufferedImage img = new BufferedImage(12, 12, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.GREEN);
        g.fillRect(0, 0, 12, 12);
        g.dispose();
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "png", baos);

        MockMultipartFile file = new MockMultipartFile(
                "file", "t46_checkin.png", "image/png", baos.toByteArray());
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
