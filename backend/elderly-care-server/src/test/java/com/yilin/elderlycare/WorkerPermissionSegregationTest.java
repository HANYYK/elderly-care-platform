package com.yilin.elderlycare;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yilin.elderlycare.common.api.ResultCode;
import com.yilin.elderlycare.common.constant.OrderStatus;
import com.yilin.elderlycare.common.exception.BusinessException;
import com.yilin.elderlycare.common.security.StaffIdentityGuard;
import com.yilin.elderlycare.module.elder.entity.ElderProfile;
import com.yilin.elderlycare.module.elder.mapper.ElderProfileMapper;
import com.yilin.elderlycare.module.file.service.FileStorageService;
import com.yilin.elderlycare.module.order.entity.OrderDispatch;
import com.yilin.elderlycare.module.order.entity.ServiceExecutionRecord;
import com.yilin.elderlycare.module.order.entity.ServiceOrder;
import com.yilin.elderlycare.module.order.mapper.OrderDispatchMapper;
import com.yilin.elderlycare.module.order.mapper.ServiceExecutionRecordMapper;
import com.yilin.elderlycare.module.order.mapper.ServiceOrderMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.NestedTestConfiguration;
import org.springframework.test.context.NestedTestConfiguration.EnclosingConfiguration;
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
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 任务30：区分社区社工与上门服务人员的接口级权限收口集成测试（直连 MySQL 8，事务自动回滚）
 */
@SpringBootTest
@AutoConfigureMockMvc
class WorkerPermissionSegregationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private StaffIdentityGuard staffIdentityGuard;

    @Autowired
    private ServiceOrderMapper serviceOrderMapper;

    @Autowired
    private OrderDispatchMapper orderDispatchMapper;

    @Autowired
    private ServiceExecutionRecordMapper executionRecordMapper;

    @Autowired
    private ElderProfileMapper elderProfileMapper;

    @Autowired
    private FileStorageService fileStorageService;

    private final List<Path> createdFiles = new ArrayList<>();

    @AfterEach
    void cleanupUploadedFiles() {
        for (Path p : createdFiles) {
            try {
                Files.deleteIfExists(p);
            } catch (Exception ignored) {
                // 测试临时上传文件清理兜底
            }
        }
        createdFiles.clear();
    }

    @Test
    @Transactional
    @DisplayName("1. 正向拦截：worker01 调用审核、派单与老人建档/改档均返回 403 且数据未被篡改")
    void worker01ShouldBeBlockedFromSchedulerOperations() throws Exception {
        ServiceOrder pendingOrder = createCommunity1PendingReviewOrder("ORD_SEG_BLOCK_01");
        String worker01Token = loginAndGetToken("worker01", "Yilin@2026");

        // 1) worker01 调审核 → 403，message 包含"服务人员"
        mockMvc.perform(put("/api/v1/orders/" + pendingOrder.getId() + "/review")
                        .header("Authorization", "Bearer " + worker01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "reviewPass", true,
                                "reviewRemark", "护理员尝试越权审核"
                        ))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403))
                .andExpect(jsonPath("$.message", containsString("服务人员")));

        ServiceOrder orderAfterReview = serviceOrderMapper.selectById(pendingOrder.getId());
        assertEquals(OrderStatus.PENDING_REVIEW.name(), orderAfterReview.getOrderStatus(),
                "被拦截后订单状态必须保持 PENDING_REVIEW");

        // 2) worker01 调派单（种子订单 id=4 为社区 1 PENDING_DISPATCH）→ 403
        mockMvc.perform(post("/api/v1/orders/4/dispatch")
                        .header("Authorization", "Bearer " + worker01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "staffId", 1L,
                                "scheduleId", 4L
                        ))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403))
                .andExpect(jsonPath("$.message", containsString("服务人员")));

        ServiceOrder order4After = serviceOrderMapper.selectById(4L);
        assertEquals(OrderStatus.PENDING_DISPATCH.name(), order4After.getOrderStatus(),
                "被拦截后订单 4 状态必须保持 PENDING_DISPATCH");

        // 3) worker01 调新增老人档案 → 403
        Map<String, Object> createElderReq = buildElderPayload(1L, "越权建档长者");
        mockMvc.perform(post("/api/v1/elders")
                        .header("Authorization", "Bearer " + worker01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createElderReq)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403))
                .andExpect(jsonPath("$.message", containsString("服务人员")));

        // 4) worker01 调修改老人档案 → 403 且姓名未被篡改
        ElderProfile elderBefore = elderProfileMapper.selectById(1L);
        Map<String, Object> updateElderReq = buildElderPayload(1L, "越权篡改姓名");
        mockMvc.perform(put("/api/v1/elders/1")
                        .header("Authorization", "Bearer " + worker01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateElderReq)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403))
                .andExpect(jsonPath("$.message", containsString("服务人员")));

        ElderProfile elderAfter = elderProfileMapper.selectById(1L);
        assertEquals(elderBefore.getName(), elderAfter.getName(), "被拦截后老人档案姓名不得变更");
    }

    @Test
    @Transactional
    @DisplayName("2. 反向放行：staff01 与 admin 正常执行审核/派单/建档，worker01 接单与签到不受影响")
    void schedulerAndAdminShouldPassAndWorkerExecutionShouldWork() throws Exception {
        ServiceOrder community1Order = createCommunity1PendingReviewOrder("ORD_SEG_PASS_01");
        String staff01Token = loginAndGetToken("staff01", "Yilin@2026");
        String worker01Token = loginAndGetToken("worker01", "Yilin@2026");
        String adminToken = loginAndGetToken("admin", "Yilin@2026");

        // 1) staff01 审核同一订单 → 200
        mockMvc.perform(put("/api/v1/orders/" + community1Order.getId() + "/review")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "reviewPass", true,
                                "reviewRemark", "社工审核通过"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        assertEquals(OrderStatus.PENDING_DISPATCH.name(),
                serviceOrderMapper.selectById(community1Order.getId()).getOrderStatus());

        // 2) staff01 派单给 worker01（排班 id=4：2026-12-09 MORNING，max=2, booked=0）→ 200
        mockMvc.perform(post("/api/v1/orders/" + community1Order.getId() + "/dispatch")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "staffId", 1L,
                                "scheduleId", 4L
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.staffId").value(1));

        assertEquals(OrderStatus.DISPATCHED.name(),
                serviceOrderMapper.selectById(community1Order.getId()).getOrderStatus());
        OrderDispatch dispatch = orderDispatchMapper.selectOne(
                new LambdaQueryWrapper<OrderDispatch>()
                        .eq(OrderDispatch::getOrderId, community1Order.getId())
                        .last("LIMIT 1"));
        assertNotNull(dispatch, "staff01 派单后应真实落库 order_dispatch 记录");

        // 3) worker01 对自己被指派的订单调 accept 与 check-in → 仍然 200（执行权限不受影响）
        mockMvc.perform(post("/api/v1/orders/" + community1Order.getId() + "/dispatch/accept")
                        .header("Authorization", "Bearer " + worker01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        assertEquals(OrderStatus.ACCEPTED.name(),
                serviceOrderMapper.selectById(community1Order.getId()).getOrderStatus());

        String photoKey = uploadValidPng(worker01Token);
        mockMvc.perform(post("/api/v1/orders/" + community1Order.getId() + "/execution/check-in")
                        .header("Authorization", "Bearer " + worker01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "checkInPhotoKey", photoKey,
                                "lng", new BigDecimal("120.311910"),
                                "lat", new BigDecimal("31.491170")
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        assertEquals(OrderStatus.IN_SERVICE.name(),
                serviceOrderMapper.selectById(community1Order.getId()).getOrderStatus());
        ServiceExecutionRecord execRecord = executionRecordMapper.selectOne(
                new LambdaQueryWrapper<ServiceExecutionRecord>()
                        .eq(ServiceExecutionRecord::getOrderId, community1Order.getId())
                        .last("LIMIT 1"));
        assertNotNull(execRecord, "worker01 签到后应真实写入 service_execution_record");

        // 4) staff01 调新增与修改老人档案 → 200
        MvcResult staffElderRes = mockMvc.perform(post("/api/v1/elders")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(buildElderPayload(1L, "社工建档长者"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andReturn();
        long staffElderId = objectMapper.readTree(staffElderRes.getResponse().getContentAsString())
                .path("data").asLong();
        assertNotNull(elderProfileMapper.selectById(staffElderId));

        mockMvc.perform(put("/api/v1/elders/" + staffElderId)
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(buildElderPayload(1L, "社工更新长者"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        assertEquals("社工更新长者", elderProfileMapper.selectById(staffElderId).getName());

        // 5) admin 调审核、派单与新增老人档案 → 均 200
        ServiceOrder adminOrder = createCommunity1PendingReviewOrder("ORD_SEG_ADMIN_01");
        mockMvc.perform(put("/api/v1/orders/" + adminOrder.getId() + "/review")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "reviewPass", true,
                                "reviewRemark", "管理员审核通过"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        mockMvc.perform(post("/api/v1/orders/" + adminOrder.getId() + "/dispatch")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "staffId", 1L,
                                "scheduleId", 4L
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        mockMvc.perform(post("/api/v1/elders")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(buildElderPayload(1L, "管理员建档长者"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
    }

    @Test
    @DisplayName("3. 空登录上下文调用 StaffIdentityGuard 应抛出 401 UNAUTHORIZED")
    void nullLoginUserShouldThrowUnauthorized() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> staffIdentityGuard.assertSchedulerOnly(null));
        assertEquals(ResultCode.UNAUTHORIZED.getCode(), ex.getCode());
    }

    @Nested
    @NestedTestConfiguration(EnclosingConfiguration.OVERRIDE)
    @SpringBootTest(properties = "app.security.segregate-worker-permissions=false")
    @AutoConfigureMockMvc
    @DisplayName("4. 回退开关验证：app.security.segregate-worker-permissions=false 时放行")
    class SegregationSwitchOffTest {

        @Autowired
        private MockMvc switchOffMockMvc;

        @Autowired
        private ObjectMapper switchOffObjectMapper;

        @Autowired
        private ServiceOrderMapper switchOffOrderMapper;

        @Test
        @Transactional
        @DisplayName("关闭开关后 worker01 调审核返回 200 且订单状态推进为 PENDING_DISPATCH")
        void worker01ReviewShouldPassWhenSegregationDisabled() throws Exception {
            ServiceOrder pendingOrder = new ServiceOrder();
            pendingOrder.setOrderNo("ORD_SEG_SWITCH_OFF");
            pendingOrder.setCommunityId(1L);
            pendingOrder.setElderId(1L);
            pendingOrder.setRequesterUserId(4L);
            pendingOrder.setServiceItemId(1L);
            pendingOrder.setAppointmentDate(LocalDate.of(2026, 12, 9));
            pendingOrder.setAppointmentSlot("MORNING");
            pendingOrder.setServiceAddress("阳光花园1号楼101室");
            pendingOrder.setContactPhone("13800000004");
            pendingOrder.setRemark("任务30回退开关测试订单");
            pendingOrder.setTotalAmount(new BigDecimal("25.00"));
            pendingOrder.setOrderStatus(OrderStatus.PENDING_REVIEW.name());
            pendingOrder.setVersion(0);
            switchOffOrderMapper.insert(pendingOrder);

            MvcResult loginRes = switchOffMockMvc.perform(post("/api/v1/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(switchOffObjectMapper.writeValueAsString(Map.of(
                                    "username", "worker01",
                                    "password", "Yilin@2026"
                            ))))
                    .andExpect(status().isOk())
                    .andReturn();
            String worker01Token = switchOffObjectMapper
                    .readTree(loginRes.getResponse().getContentAsString(StandardCharsets.UTF_8))
                    .path("data").path("token").asText();

            switchOffMockMvc.perform(put("/api/v1/orders/" + pendingOrder.getId() + "/review")
                            .header("Authorization", "Bearer " + worker01Token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(switchOffObjectMapper.writeValueAsString(Map.of(
                                    "reviewPass", true,
                                    "reviewRemark", "开关关闭回退验证"
                            ))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(200));

            ServiceOrder reloaded = switchOffOrderMapper.selectById(pendingOrder.getId());
            assertEquals(OrderStatus.PENDING_DISPATCH.name(), reloaded.getOrderStatus(),
                    "开关置 false 后 worker01 审核应成功将订单推进为 PENDING_DISPATCH");
        }
    }

    private ServiceOrder createCommunity1PendingReviewOrder(String orderNo) {
        ServiceOrder order = new ServiceOrder();
        order.setOrderNo(orderNo);
        order.setCommunityId(1L);
        order.setElderId(1L);
        order.setRequesterUserId(4L);
        order.setServiceItemId(1L);
        order.setAppointmentDate(LocalDate.of(2026, 12, 9));
        order.setAppointmentSlot("MORNING");
        order.setServiceAddress("阳光花园1号楼101室");
        order.setContactPhone("13800000004");
        order.setRemark("任务30权限收口测试订单");
        order.setTotalAmount(new BigDecimal("25.00"));
        order.setOrderStatus(OrderStatus.PENDING_REVIEW.name());
        order.setVersion(0);
        serviceOrderMapper.insert(order);
        return order;
    }

    private Map<String, Object> buildElderPayload(Long communityId, String name) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("communityId", communityId);
        map.put("name", name);
        map.put("gender", 1);
        map.put("birthDate", "1949-05-01");
        map.put("idCardMasked", "320201********4321");
        map.put("phone", "13800006688");
        map.put("address", "阳光社区测试路6号楼201室");
        map.put("livingStatus", "ALONE");
        map.put("careLevel", "MILD");
        map.put("healthTags", "定期随访");
        map.put("emergencyContactName", "应急联系人");
        map.put("emergencyContactPhone", "13800009900");
        map.put("status", 1);
        return map;
    }

    private String uploadValidPng(String token) throws Exception {
        BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.BLUE);
        g.fillRect(0, 0, 16, 16);
        g.dispose();
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "png", baos);

        MockMultipartFile file = new MockMultipartFile(
                "file", "seg-checkin.png", "image/png", baos.toByteArray());
        MvcResult uploadRes = mockMvc.perform(multipart("/api/v1/files/upload")
                        .file(file)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andReturn();
        String fileKey = objectMapper.readTree(uploadRes.getResponse().getContentAsString(StandardCharsets.UTF_8))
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
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        return root.path("data").path("token").asText();
    }
}
