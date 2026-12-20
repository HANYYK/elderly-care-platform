package com.yilin.elderlycare;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yilin.elderlycare.common.api.ResultCode;
import com.yilin.elderlycare.common.constant.OrderStatus;
import com.yilin.elderlycare.common.constant.RoleCode;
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
import com.yilin.elderlycare.module.staff.entity.ServiceStaff;
import com.yilin.elderlycare.module.staff.mapper.ServiceStaffMapper;
import com.yilin.elderlycare.security.LoginUser;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 角色拆分（DISPATCHER / WORKER）与 ADMIN 权限收口集成测试（直连 MySQL 8，事务自动回滚）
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
    private ServiceStaffMapper serviceStaffMapper;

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
    @DisplayName("1. WORKER(worker01) 越权调用审核、派单、老人建档/改档、排班及应急受理均返回 403 且数据未被篡改")
    void worker01ShouldBeBlockedFromSchedulerAndManagementOperations() throws Exception {
        ServiceOrder pendingOrder = createCommunity1PendingReviewOrder("ORD_SEG_BLOCK_01");
        String worker01Token = loginAndGetToken("worker01", "Yilin@2026");

        // 1) 审核 → 403
        mockMvc.perform(put("/api/v1/orders/" + pendingOrder.getId() + "/review")
                        .header("Authorization", "Bearer " + worker01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "reviewPass", true,
                                "reviewRemark", "护理员尝试越权审核"
                        ))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        assertEquals(OrderStatus.PENDING_REVIEW.name(),
                serviceOrderMapper.selectById(pendingOrder.getId()).getOrderStatus(),
                "被拦截后订单状态必须保持 PENDING_REVIEW");

        // 2) 派单 → 403
        mockMvc.perform(post("/api/v1/orders/4/dispatch")
                        .header("Authorization", "Bearer " + worker01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "staffId", 1L,
                                "scheduleId", 4L
                        ))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        assertEquals(OrderStatus.PENDING_DISPATCH.name(),
                serviceOrderMapper.selectById(4L).getOrderStatus(),
                "被拦截后订单 4 状态必须保持 PENDING_DISPATCH");

        // 3) 新增老人档案 → 403
        mockMvc.perform(post("/api/v1/elders")
                        .header("Authorization", "Bearer " + worker01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(buildElderPayload(1L, "越权建档长者"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        // 4) 修改老人档案 → 403 且姓名未被篡改
        ElderProfile elderBefore = elderProfileMapper.selectById(1L);
        mockMvc.perform(put("/api/v1/elders/1")
                        .header("Authorization", "Bearer " + worker01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(buildElderPayload(1L, "越权篡改姓名"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        assertEquals(elderBefore.getName(), elderProfileMapper.selectById(1L).getName(),
                "被拦截后老人档案姓名不得变更");

        // 5) 新增排班 → 403
        mockMvc.perform(post("/api/v1/staff/schedules")
                        .header("Authorization", "Bearer " + worker01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "staffId", 1L,
                                "workDate", "2026-12-28",
                                "shiftSlot", "MORNING",
                                "maxOrders", 2
                        ))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        // 6) 受理紧急事件 → 403
        mockMvc.perform(put("/api/v1/emergencies/2/handle")
                        .header("Authorization", "Bearer " + worker01Token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));
    }

    @Test
    @Transactional
    @DisplayName("2. DISPATCHER(staff01) 正常审核/派单/建档/代确认完工，但执行与评价返回 403；WORKER(worker01) 接单签到正常")
    void dispatcherBoundariesAndWorkerExecutionShouldWork() throws Exception {
        ServiceOrder community1Order = createCommunity1PendingReviewOrder("ORD_SEG_PASS_01");
        String staff01Token = loginAndGetToken("staff01", "Yilin@2026");
        String worker01Token = loginAndGetToken("worker01", "Yilin@2026");

        // 1) staff01 审核与派单 → 200
        mockMvc.perform(put("/api/v1/orders/" + community1Order.getId() + "/review")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "reviewPass", true,
                                "reviewRemark", "调度员审核通过"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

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

        OrderDispatch dispatch = orderDispatchMapper.selectOne(
                new LambdaQueryWrapper<OrderDispatch>()
                        .eq(OrderDispatch::getOrderId, community1Order.getId())
                        .last("LIMIT 1"));
        assertNotNull(dispatch, "staff01 派单后应真实落库 order_dispatch 记录");

        // 2) staff01 无权代替服务人员接单（此时订单处于 DISPATCHED）→ 403
        mockMvc.perform(post("/api/v1/orders/" + community1Order.getId() + "/dispatch/accept")
                        .header("Authorization", "Bearer " + staff01Token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        // 3) worker01 接单、签到、提交完工 → 200
        mockMvc.perform(post("/api/v1/orders/" + community1Order.getId() + "/dispatch/accept")
                        .header("Authorization", "Bearer " + worker01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        String photoKey = uploadValidPng(worker01Token);
        // staff01 无权调用签到 → 403
        mockMvc.perform(post("/api/v1/orders/" + community1Order.getId() + "/execution/check-in")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("checkInPhotoKey", photoKey))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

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

        ServiceExecutionRecord execRecord = executionRecordMapper.selectOne(
                new LambdaQueryWrapper<ServiceExecutionRecord>()
                        .eq(ServiceExecutionRecord::getOrderId, community1Order.getId())
                        .last("LIMIT 1"));
        assertNotNull(execRecord, "worker01 签到后应真实写入 service_execution_record");

        // staff01 无权提交完工 → 403
        mockMvc.perform(post("/api/v1/orders/" + community1Order.getId() + "/execution/submit")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "serviceSummary", "调度员尝试越权提交完工总结"
                        ))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        mockMvc.perform(post("/api/v1/orders/" + community1Order.getId() + "/execution/submit")
                        .header("Authorization", "Bearer " + worker01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "serviceSummary", "已完成助餐配送并协助老人核对餐品温度"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        // 4) staff01(DISPATCHER) 代确认本社区完工订单 → 200，但无权评价 → 403
        mockMvc.perform(post("/api/v1/orders/" + community1Order.getId() + "/confirm")
                        .header("Authorization", "Bearer " + staff01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        mockMvc.perform(post("/api/v1/orders/" + community1Order.getId() + "/evaluation")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "overallScore", 5,
                                "punctualityScore", 5,
                                "attitudeScore", 5
                        ))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        // 5) staff01 新增与修改老人档案 → 200
        MvcResult staffElderRes = mockMvc.perform(post("/api/v1/elders")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(buildElderPayload(1L, "调度员建档长者"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andReturn();
        long staffElderId = objectMapper.readTree(staffElderRes.getResponse().getContentAsString())
                .path("data").asLong();

        mockMvc.perform(put("/api/v1/elders/" + staffElderId)
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(buildElderPayload(1L, "调度员更新长者"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        assertEquals("调度员更新长者", elderProfileMapper.selectById(staffElderId).getName());
    }

    @Test
    @Transactional
    @DisplayName("3. ADMIN 保留审核/派单/建档管理权限，但一线执行与居民侧操作全部返回 403")
    void adminPrivilegeReductionShouldAllowManagementAndBlockExecutionAndResidentActions() throws Exception {
        String adminToken = loginAndGetToken("admin", "Yilin@2026");

        // 3.1 保留的管理权限：审核、派单、老人建档 → 200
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

        // 3.2 收口的一线执行与居民侧权限（全部必须返回 403 FORBIDDEN）：
        // (a) order:create
        mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "elderId", 1L,
                                "serviceItemId", 1L,
                                "appointmentDate", LocalDate.now().plusDays(1).toString(),
                                "appointmentSlot", "MORNING",
                                "serviceAddress", "阳光花园1号楼101室",
                                "contactPhone", "13800000001"
                        ))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        // (b) order:cancel
        mockMvc.perform(post("/api/v1/orders/4/cancel")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("cancelReason", "管理员越权取消"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        // (c) order:execute - accept
        mockMvc.perform(post("/api/v1/orders/3/dispatch/accept")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        // (d) order:execute - check-in
        mockMvc.perform(post("/api/v1/orders/2/execution/check-in")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        // (e) order:confirm
        mockMvc.perform(post("/api/v1/orders/2/confirm")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        // (f) order:evaluate
        mockMvc.perform(post("/api/v1/orders/2/evaluation")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "overallScore", 5,
                                "punctualityScore", 5,
                                "attitudeScore", 5
                        ))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        // (g) elder:family:apply
        mockMvc.perform(post("/api/v1/family-bindings")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "elderCode", "ELD20260001",
                                "relationType", "OTHER",
                                "isPrimary", 0
                        ))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        // (h) emergency:report
        mockMvc.perform(post("/api/v1/emergencies")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "elderId", 1L,
                                "eventType", "OTHER",
                                "locationText", "阳光花园1号楼101室",
                                "description", "管理员越权发起求助"
                        ))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));
    }

    @Test
    @Transactional
    @DisplayName("4. StaffIdentityGuard 防线校验：null→401、ADMIN+WORKER 双角色→403、绑定档案的调度员→403")
    void staffIdentityGuardDefenseInDepthShouldHold() throws Exception {
        // 4.1 空登录上下文 → 401
        BusinessException nullEx = assertThrows(BusinessException.class,
                () -> staffIdentityGuard.assertSchedulerOnly(null));
        assertEquals(ResultCode.UNAUTHORIZED.getCode(), nullEx.getCode());

        // 4.2 同时持有 AREA_ADMIN 与 WORKER 双角色（即使未绑定 service_staff）也必须先被 WORKER 拦截 → 403
        LoginUser dualRoleUser = new LoginUser(
                9999L, "dual_role", "hash", "双角色", "13800009999",
                1L, "测试社区", "WORKER", true,
                List.of(RoleCode.AREA_ADMIN, RoleCode.WORKER), List.of("order:review"));
        BusinessException workerEx = assertThrows(BusinessException.class,
                () -> staffIdentityGuard.assertSchedulerOnly(dualRoleUser));
        assertEquals(ResultCode.FORBIDDEN.getCode(), workerEx.getCode());

        // 4.3 DISPATCHER(staff01) 若在数据库误绑定了 service_staff 行，默认开启隔离开关时审核返回 403
        bindTempStaffProfileForStaff01("STF_GUARD_ON");
        ServiceOrder pendingOrder = createCommunity1PendingReviewOrder("ORD_SEG_GUARD_ON");
        String staff01Token = loginAndGetToken("staff01", "Yilin@2026");

        mockMvc.perform(put("/api/v1/orders/" + pendingOrder.getId() + "/review")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "reviewPass", true,
                                "reviewRemark", "开关开启时绑定service_staff应拦截"
                        ))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));
    }

    @Nested
    @NestedTestConfiguration(EnclosingConfiguration.OVERRIDE)
    @SpringBootTest(properties = "app.security.segregate-worker-permissions=false")
    @AutoConfigureMockMvc
    @DisplayName("5. 回退开关验证：app.security.segregate-worker-permissions=false 时放行")
    class SegregationSwitchOffTest {

        @Autowired
        private MockMvc switchOffMockMvc;

        @Autowired
        private ObjectMapper switchOffObjectMapper;

        @Autowired
        private ServiceOrderMapper switchOffOrderMapper;

        @Autowired
        private ServiceStaffMapper switchOffStaffMapper;

        @Test
        @Transactional
        @DisplayName("关闭开关后绑定 service_staff 的 DISPATCHER(staff01) 调审核返回 200 且订单推进为 PENDING_DISPATCH")
        void boundDispatcherReviewShouldPassWhenSegregationDisabled() throws Exception {
            ServiceStaff tempStaff = new ServiceStaff();
            tempStaff.setUserId(2L);
            tempStaff.setCommunityId(1L);
            tempStaff.setStaffCode("STF_SWITCH_OFF");
            tempStaff.setStaffName("陈晨-临时兼岗");
            tempStaff.setPhone("13800000002");
            tempStaff.setGender(2);
            tempStaff.setJobTitle("兼岗调度员");
            tempStaff.setWorkYears(3);
            tempStaff.setAvgRating(new BigDecimal("5.00"));
            tempStaff.setServiceStatus("ACTIVE");
            switchOffStaffMapper.insert(tempStaff);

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
            pendingOrder.setRemark("回退开关测试订单");
            pendingOrder.setTotalAmount(new BigDecimal("25.00"));
            pendingOrder.setOrderStatus(OrderStatus.PENDING_REVIEW.name());
            pendingOrder.setVersion(0);
            switchOffOrderMapper.insert(pendingOrder);

            MvcResult loginRes = switchOffMockMvc.perform(post("/api/v1/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(switchOffObjectMapper.writeValueAsString(Map.of(
                                    "username", "staff01",
                                    "password", "Yilin@2026"
                            ))))
                    .andExpect(status().isOk())
                    .andReturn();
            String staff01Token = switchOffObjectMapper
                    .readTree(loginRes.getResponse().getContentAsString(StandardCharsets.UTF_8))
                    .path("data").path("token").asText();

            switchOffMockMvc.perform(put("/api/v1/orders/" + pendingOrder.getId() + "/review")
                            .header("Authorization", "Bearer " + staff01Token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(switchOffObjectMapper.writeValueAsString(Map.of(
                                    "reviewPass", true,
                                    "reviewRemark", "开关关闭回退验证"
                            ))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(200));

            ServiceOrder reloaded = switchOffOrderMapper.selectById(pendingOrder.getId());
            assertEquals(OrderStatus.PENDING_DISPATCH.name(), reloaded.getOrderStatus(),
                    "开关置 false 后绑定了 service_staff 的调度员审核应成功将订单推进为 PENDING_DISPATCH");
        }
    }

    private void bindTempStaffProfileForStaff01(String staffCode) {
        ServiceStaff staff = new ServiceStaff();
        staff.setUserId(2L);
        staff.setCommunityId(1L);
        staff.setStaffCode(staffCode);
        staff.setStaffName("陈晨-兼岗");
        staff.setPhone("13800000002");
        staff.setGender(2);
        staff.setJobTitle("兼岗调度员");
        staff.setWorkYears(3);
        staff.setAvgRating(new BigDecimal("5.00"));
        staff.setServiceStatus("ACTIVE");
        serviceStaffMapper.insert(staff);
    }

    private ServiceOrder createCommunity1PendingReviewOrder(String orderNo) {
        ServiceOrder order = new ServiceOrder();
        order.setOrderNo(orderNo);
        order.setCommunityId(1L);
        order.setElderId(1L);
        order.setRequesterUserId(4L);
        order.setServiceItemId(1L);
        order.setAppointmentDate(LocalDate.now().plusDays(1));
        order.setAppointmentSlot("MORNING");
        order.setServiceAddress("阳光花园1号楼101室");
        order.setContactPhone("13800000004");
        order.setRemark("角色权限收口测试订单");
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
