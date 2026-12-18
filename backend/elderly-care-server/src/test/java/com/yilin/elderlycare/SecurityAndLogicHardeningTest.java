package com.yilin.elderlycare;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yilin.elderlycare.common.constant.OrderStatus;
import com.yilin.elderlycare.common.util.CsvExportUtils;
import com.yilin.elderlycare.module.file.service.FileStorageService;
import com.yilin.elderlycare.module.order.entity.OrderDispatch;
import com.yilin.elderlycare.module.order.entity.ServiceOrder;
import com.yilin.elderlycare.module.order.mapper.OrderDispatchMapper;
import com.yilin.elderlycare.module.order.mapper.ServiceOrderMapper;
import com.yilin.elderlycare.module.order.task.OrderTimeoutScheduledTask;
import com.yilin.elderlycare.module.staff.entity.StaffSchedule;
import com.yilin.elderlycare.module.staff.mapper.StaffScheduleMapper;
import com.yilin.elderlycare.security.LoginRateLimiter;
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
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 安全加固与并发逻辑回归集成测试（直连真实 MySQL 8，事务自动回滚）
 */
@SpringBootTest
@AutoConfigureMockMvc
class SecurityAndLogicHardeningTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private LoginRateLimiter loginRateLimiter;

    @Autowired
    private FileStorageService fileStorageService;

    @Autowired
    private ServiceOrderMapper serviceOrderMapper;

    @Autowired
    private OrderDispatchMapper orderDispatchMapper;

    @Autowired
    private StaffScheduleMapper staffScheduleMapper;

    @Autowired
    private OrderTimeoutScheduledTask orderTimeoutScheduledTask;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final List<Path> uploadedTempFiles = new ArrayList<>();

    @AfterEach
    void cleanupState() {
        loginRateLimiter.clearAll();
        for (Path path : uploadedTempFiles) {
            try {
                Files.deleteIfExists(path);
            } catch (Exception ignored) {
                // 清理临时测试文件兜底
            }
        }
        uploadedTempFiles.clear();
    }

    @Test
    @Transactional
    @DisplayName("1. token_version 全局吊销：改密、管理员重置密码及禁用账号应使既有 JWT 立即失效")
    void tokenVersionGlobalRevocationShouldInvalidateOldTokens() throws Exception {
        // 1.1 自助改密使多端已有 Token 全部失效
        String elderTokenA = loginAndGetToken("elder01", "Yilin@2026");
        String elderTokenB = loginAndGetToken("elder01", "Yilin@2026");

        mockMvc.perform(post("/api/v1/auth/password")
                        .header("Authorization", "Bearer " + elderTokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "oldPassword", "Yilin@2026",
                                "newPassword", "NewPass2026A",
                                "confirmPassword", "NewPass2026A"
                        ))))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + elderTokenA))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + elderTokenB))
                .andExpect(status().isUnauthorized());

        // 1.2 所属社区调度员重置密码或禁用社区成员账号均递增值 version，使已签发 Token 失效
        String staff01Token = loginAndGetToken("staff01", "Yilin@2026");
        String elderNewToken = loginAndGetToken("elder01", "NewPass2026A");

        mockMvc.perform(put("/api/v1/system/users/4")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "realName", "周长青",
                                "phone", "13800000004",
                                "gender", 1,
                                "communityId", 1,
                                "userType", "ELDER",
                                "status", 1,
                                "password", "AdminReset2026",
                                "roleIds", List.of(3)
                        ))))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + elderNewToken))
                .andExpect(status().isUnauthorized());

        String familyToken = loginAndGetToken("family01", "Yilin@2026");
        mockMvc.perform(patch("/api/v1/system/users/6/status")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", 0))))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + familyToken))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("2. 登录防暴破限流：连续失败 5 次后第 6 次返回 429")
    void loginRateLimitShouldReturn429AfterFiveFailures() throws Exception {
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(post("/api/v1/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "username", "elder02",
                                    "password", "WrongPass99"
                            ))))
                    .andExpect(status().isUnauthorized());
        }

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "elder02",
                                "password", "Yilin@2026"
                        ))))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value(429))
                .andExpect(jsonPath("$.message", containsString("失败次数过多")));
    }

    @Test
    @Transactional
    @DisplayName("3. 权限防提权、内置 admin 防降权保护与非 WORKER/跨社区账号绑定拦截")
    void privilegeEscalationAndUserBindingGuardsShouldHold() throws Exception {
        String staff01Token = loginAndGetToken("staff01", "Yilin@2026");
        String adminToken = loginAndGetToken("admin", "Yilin@2026");

        // DISPATCHER 无权修改系统管理员账号或为社区用户提权
        mockMvc.perform(put("/api/v1/system/users/4")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "realName", "周长青",
                                "gender", 1,
                                "communityId", 1,
                                "userType", "AREA_ADMIN",
                                "status", 1,
                                "roleIds", List.of(1)
                        ))))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/v1/system/roles/2/permissions")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("permissionIds", List.of(100, 102, 109)))))
                .andExpect(status().isForbidden());

        // 即使 AREA_ADMIN 也不能把内置 admin 账号的 AREA_ADMIN 角色移除
        mockMvc.perform(put("/api/v1/system/users/1")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "realName", "区域管理员",
                                "gender", 1,
                                "userType", "AREA_ADMIN",
                                "status", 1,
                                "roleIds", List.of(2)
                        ))))
                .andExpect(status().isBadRequest());

        // 将 ELDER 账号（id=4）或社区 1 账号跨社区绑定到服务人员档案应返回 400
        mockMvc.perform(post("/api/v1/staff")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "communityId", 1,
                                "userId", 4,
                                "staffName", "非法绑定测试",
                                "phone", "13900001234",
                                "gender", 1,
                                "jobTitle", "测试员",
                                "workYears", 1,
                                "serviceStatus", "ACTIVE"
                        ))))
                .andExpect(status().isBadRequest());

        // 将 DISPATCHER 账号（id=2）绑定到老人档案应返回 400
        mockMvc.perform(post("/api/v1/elders")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "communityId", 1,
                                "userId", 2,
                                "name", "测试老人",
                                "gender", 1,
                                "address", "阳光花园测试地址",
                                "livingStatus", "ALONE",
                                "careLevel", "SELF_CARE",
                                "status", 1
                        ))))
                .andExpect(status().isBadRequest());
    }

    @Test
    @Transactional
    @DisplayName("4. 文件上传 RBAC 限制（居民端 403）与 fileKey 单次绑定防盗用（409）")
    void fileUploadRbacAndSingleUseFileKeyAntiHijackShouldWork() throws Exception {
        String elderToken = loginAndGetToken("elder01", "Yilin@2026");
        String familyToken = loginAndGetToken("family01", "Yilin@2026");
        String worker01Token = loginAndGetToken("worker01", "Yilin@2026");

        MockMultipartFile validPng = createPngMultipart("checkin.png");

        mockMvc.perform(multipart("/api/v1/files/upload")
                        .file(validPng)
                        .header("Authorization", "Bearer " + elderToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(multipart("/api/v1/files/upload")
                        .file(validPng)
                        .header("Authorization", "Bearer " + familyToken))
                .andExpect(status().isForbidden());

        // worker01 上传一次并在订单 A 签到绑定后，再用于订单 B 应被拦截 409
        MvcResult uploadRes = mockMvc.perform(multipart("/api/v1/files/upload")
                        .file(validPng)
                        .header("Authorization", "Bearer " + worker01Token))
                .andExpect(status().isOk())
                .andReturn();
        String fileKey = objectMapper.readTree(uploadRes.getResponse().getContentAsString())
                .path("data").path("fileKey").asText();
        Path storedPath = fileStorageService.locateStoredFile(fileKey);
        if (storedPath != null) {
            uploadedTempFiles.add(storedPath);
        }

        ServiceOrder orderA = createAcceptedOrderForStaff1("ORD_SEC_FILE_A");
        ServiceOrder orderB = createAcceptedOrderForStaff1("ORD_SEC_FILE_B");

        mockMvc.perform(post("/api/v1/orders/" + orderA.getId() + "/execution/check-in")
                        .header("Authorization", "Bearer " + worker01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("checkInPhotoKey", fileKey))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/orders/" + orderB.getId() + "/execution/check-in")
                        .header("Authorization", "Bearer " + worker01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("checkInPhotoKey", fileKey))))
                .andExpect(status().isBadRequest());
    }

    @Test
    @Transactional
    @DisplayName("5. 家属解绑立即回收订单访问权，且被驳回绑定支持再次提交申请")
    void familyUnbindRevokesOrderAccessAndRejectedCanReapply() throws Exception {
        String familyToken = loginAndGetToken("family01", "Yilin@2026");
        String staff01Token = loginAndGetToken("staff01", "Yilin@2026");

        // 解绑前可访问老人 1 的历史订单 1
        mockMvc.perform(get("/api/v1/orders/1")
                        .header("Authorization", "Bearer " + familyToken))
                .andExpect(status().isOk());

        // 解除绑定 id=1 后立刻失去订单 1 访问权
        mockMvc.perform(delete("/api/v1/family-bindings/1")
                        .header("Authorization", "Bearer " + familyToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/orders/1")
                        .header("Authorization", "Bearer " + familyToken))
                .andExpect(status().isForbidden());

        // 社区调度员驳回绑定 id=2 (family01 -> elder 3) 后，family01 可重新提交申请
        mockMvc.perform(put("/api/v1/family-bindings/2/review")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "pass", false,
                                "reviewRemark", "资料待补充"
                        ))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/family-bindings")
                        .header("Authorization", "Bearer " + familyToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "elderCode", "ELD20260003",
                                "relationType", "OTHER",
                                "isPrimary", 0
                        ))))
                .andExpect(status().isOk());
    }

    @Test
    @Transactional
    @DisplayName("6. 派单超时原子回退与看板人员在手负载仅统计在途订单")
    void dispatchTimeoutAtomicityAndStaffLoadTopFilterShouldWork() throws Exception {
        // 构造已超时的派单与满额排班
        StaffSchedule schedule = new StaffSchedule();
        schedule.setStaffId(1L);
        schedule.setCommunityId(1L);
        schedule.setWorkDate(LocalDate.now().plusDays(3));
        schedule.setShiftSlot("EVENING");
        schedule.setMaxOrders(1);
        schedule.setBookedOrders(1);
        schedule.setScheduleStatus("FULL");
        schedule.setVersion(0);
        staffScheduleMapper.insert(schedule);

        ServiceOrder order = new ServiceOrder();
        order.setOrderNo("ORD_SEC_TIMEOUT");
        order.setCommunityId(1L);
        order.setElderId(1L);
        order.setRequesterUserId(4L);
        order.setServiceItemId(1L);
        order.setAppointmentDate(schedule.getWorkDate());
        order.setAppointmentSlot("EVENING");
        order.setServiceAddress("阳光花园1号楼101室");
        order.setContactPhone("13800000004");
        order.setTotalAmount(new BigDecimal("25.00"));
        order.setOrderStatus(OrderStatus.DISPATCHED.name());
        order.setVersion(1);
        serviceOrderMapper.insert(order);

        OrderDispatch dispatch = new OrderDispatch();
        dispatch.setOrderId(order.getId());
        dispatch.setStaffId(1L);
        dispatch.setScheduleId(schedule.getId());
        dispatch.setDispatcherUserId(2L);
        dispatch.setRecommendScore(new BigDecimal("90.00"));
        dispatch.setDispatchStatus("PENDING_ACCEPT");
        dispatch.setDispatchedAt(LocalDateTime.now().minusHours(5));
        orderDispatchMapper.insert(dispatch);
        jdbcTemplate.update("UPDATE order_dispatch SET dispatched_at = ? WHERE id = ?",
                LocalDateTime.now().minusHours(5), dispatch.getId());

        int reverted = orderTimeoutScheduledTask.dispatchTimeoutScan();
        assertTrue(reverted >= 1);

        ServiceOrder reloadedOrder = serviceOrderMapper.selectById(order.getId());
        OrderDispatch reloadedDispatch = orderDispatchMapper.selectById(dispatch.getId());
        StaffSchedule reloadedSchedule = staffScheduleMapper.selectById(schedule.getId());

        assertEquals(OrderStatus.PENDING_DISPATCH.name(), reloadedOrder.getOrderStatus());
        assertEquals("REASSIGNED", reloadedDispatch.getDispatchStatus());
        assertEquals(0, reloadedSchedule.getBookedOrders());
        assertEquals("AVAILABLE", reloadedSchedule.getScheduleStatus());

        // 看板 staffLoadTop 仅计入活跃在途订单（赵春梅当前仅 order=2 IN_SERVICE，不包含历史 EVALUATED order=1）
        String adminToken = loginAndGetToken("admin", "Yilin@2026");
        MvcResult dashRes = mockMvc.perform(get("/api/v1/dashboard/business")
                        .param("communityId", "1")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode staffTop = objectMapper.readTree(dashRes.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("staffLoadTop");
        boolean foundZhao = false;
        for (JsonNode item : staffTop) {
            if ("赵春梅".equals(item.path("staffName").asText())) {
                foundZhao = true;
                assertEquals(1L, item.path("orderCount").asLong());
            }
        }
        assertTrue(foundZhao, "看板 staffLoadTop 应包含赵春梅的活跃在途负荷");
    }

    @Test
    @DisplayName("7. CSV 公式注入转义应防护 =+-@\\t 并保留合法有符号数值")
    void csvExportUtilsShouldEscapeFormulasAndKeepSignedNumbers() {
        assertEquals("\"'=CMD()\"", CsvExportUtils.escapeCell("=CMD()"));
        assertEquals("\"'+SUM(1,2)\"", CsvExportUtils.escapeCell("+SUM(1,2)"));
        assertEquals("\"'-1+1\"", CsvExportUtils.escapeCell("-1+1"));
        assertEquals("\"'@SUM(1,1)\"", CsvExportUtils.escapeCell("@SUM(1,1)"));
        assertEquals("\"'\t=1\"", CsvExportUtils.escapeCell("\t=1"));
        assertEquals("\"-12.50\"", CsvExportUtils.escapeCell("-12.50"));
        assertEquals("\"+99\"", CsvExportUtils.escapeCell("+99"));
    }

    @Test
    @Transactional
    @DisplayName("8. 技能字典写仅 ADMIN、已占单排班原子删返回 0、活动订单关联服务项目禁止删除 409")
    void skillAdminOnlyScheduleConcurrentDeleteAndActiveItemDeleteGuardShouldWork() throws Exception {
        String staff01Token = loginAndGetToken("staff01", "Yilin@2026");

        mockMvc.perform(post("/api/v1/staff/skills")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "skillCode", "SKILL_TEST",
                                "skillName", "测试技能"
                        ))))
                .andExpect(status().isForbidden());

        // 排班 id=2 booked_orders=1，原子空闲删除必须返回 0
        StaffSchedule bookedSchedule = staffScheduleMapper.selectById(2L);
        assertEquals(0, staffScheduleMapper.softDeleteIfIdleAtomically(2L, bookedSchedule.getVersion()));
        assertFalse(staffScheduleMapper.selectById(2L) == null);

        // 服务项目 id=3（社区1专属）被活跃 DISPATCHED 订单 3 引用，禁止删除 -> 409
        mockMvc.perform(delete("/api/v1/service-items/3")
                        .header("Authorization", "Bearer " + staff01Token))
                .andExpect(status().isConflict());
    }

    private ServiceOrder createAcceptedOrderForStaff1(String orderNo) {
        ServiceOrder order = new ServiceOrder();
        order.setOrderNo(orderNo);
        order.setCommunityId(1L);
        order.setElderId(1L);
        order.setRequesterUserId(4L);
        order.setServiceItemId(1L);
        order.setAppointmentDate(LocalDate.now());
        order.setAppointmentSlot("MORNING");
        order.setServiceAddress("阳光花园1号楼101室");
        order.setContactPhone("13800000004");
        order.setTotalAmount(new BigDecimal("25.00"));
        order.setOrderStatus(OrderStatus.ACCEPTED.name());
        order.setVersion(1);
        serviceOrderMapper.insert(order);

        OrderDispatch dispatch = new OrderDispatch();
        dispatch.setOrderId(order.getId());
        dispatch.setStaffId(1L);
        dispatch.setScheduleId(2L);
        dispatch.setDispatcherUserId(2L);
        dispatch.setRecommendScore(new BigDecimal("95.00"));
        dispatch.setDispatchStatus("ACCEPTED");
        dispatch.setDispatchedAt(LocalDateTime.now().minusMinutes(10));
        dispatch.setRespondedAt(LocalDateTime.now().minusMinutes(5));
        orderDispatchMapper.insert(dispatch);
        return order;
    }

    private MockMultipartFile createPngMultipart(String filename) throws Exception {
        BufferedImage img = new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(new Color(15, 118, 110));
        g.fillRect(0, 0, 8, 8);
        g.dispose();
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "png", baos);
        return new MockMultipartFile("file", filename, "image/png", baos.toByteArray());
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
