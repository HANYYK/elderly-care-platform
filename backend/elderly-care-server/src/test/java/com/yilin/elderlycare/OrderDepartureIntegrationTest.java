package com.yilin.elderlycare;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yilin.elderlycare.common.constant.OrderStatus;
import com.yilin.elderlycare.module.elder.entity.FamilyRelation;
import com.yilin.elderlycare.module.elder.mapper.FamilyRelationMapper;
import com.yilin.elderlycare.module.file.service.FileStorageService;
import com.yilin.elderlycare.module.order.entity.OrderDispatch;
import com.yilin.elderlycare.module.order.entity.ServiceOrder;
import com.yilin.elderlycare.module.order.mapper.OrderDispatchMapper;
import com.yilin.elderlycare.module.order.mapper.ServiceOrderMapper;
import com.yilin.elderlycare.module.order.service.ExecutionRecordService;
import com.yilin.elderlycare.module.system.entity.SysNotification;
import com.yilin.elderlycare.module.system.entity.SysUser;
import com.yilin.elderlycare.module.system.mapper.SysNotificationMapper;
import com.yilin.elderlycare.module.system.mapper.SysUserMapper;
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
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 任务33：服务人员出发与到达留痕、幂等性、路程耗时与节点通知集成测试（直连 MySQL 8，事务自动回滚）
 */
@SpringBootTest
@AutoConfigureMockMvc
class OrderDepartureIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ServiceOrderMapper serviceOrderMapper;

    @Autowired
    private OrderDispatchMapper orderDispatchMapper;

    @Autowired
    private FamilyRelationMapper familyRelationMapper;

    @Autowired
    private SysUserMapper sysUserMapper;

    @Autowired
    private SysNotificationMapper sysNotificationMapper;

    @Autowired
    private FileStorageService fileStorageService;

    private final List<Path> createdFiles = new ArrayList<>();

    @AfterEach
    void cleanupUploadedFiles() {
        for (Path p : createdFiles) {
            try {
                Files.deleteIfExists(p);
            } catch (Exception ignored) {
                // 测试临时图片清理兜底
            }
        }
        createdFiles.clear();
    }

    @Test
    @Transactional
    @DisplayName("1. 状态与归属校验：未接单409、非被指派人员(staff02/worker02)403、越界经纬度400")
    void guardsForStatusOwnershipAndCoordinatesShouldWork() throws Exception {
        String worker01Token = loginAndGetToken("worker01", "Yilin@2026");
        String worker02Token = loginAndGetToken("worker02", "Yilin@2026");
        String staff02Token = loginAndGetToken("staff02", "Yilin@2026");

        // 1) 未接单（种子订单 id=4 为 PENDING_DISPATCH）出发 → 409 CONFLICT
        mockMvc.perform(post("/api/v1/orders/4/depart")
                        .header("Authorization", "Bearer " + worker01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409));

        // 构造已由 worker01(staff_id=1) 接单的社区 1 订单
        ServiceOrder acceptedOrder = createAcceptedOrderForStaff1("ORD_DEP_GUARD_01", 6L);

        // 2) staff02（跨社区，且非被指派人员）对社区 1 订单出发 → 403
        mockMvc.perform(post("/api/v1/orders/" + acceptedOrder.getId() + "/depart")
                        .header("Authorization", "Bearer " + staff02Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        // 同社区非被指派护理员 worker02 出发 → 403
        mockMvc.perform(post("/api/v1/orders/" + acceptedOrder.getId() + "/depart")
                        .header("Authorization", "Bearer " + worker02Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        // 3) 经纬度越界（传 200）→ 400 BAD_REQUEST
        mockMvc.perform(post("/api/v1/orders/" + acceptedOrder.getId() + "/depart")
                        .header("Authorization", "Bearer " + worker01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "lng", new BigDecimal("200"),
                                "lat", new BigDecimal("31.5")
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        mockMvc.perform(post("/api/v1/orders/" + acceptedOrder.getId() + "/depart")
                        .header("Authorization", "Bearer " + worker01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "lng", new BigDecimal("120.3"),
                                "lat", new BigDecimal("200")
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        // 校验失败后 depart_time 仍为 null
        ServiceOrder untouched = serviceOrderMapper.selectById(acceptedOrder.getId());
        assertNull(untouched.getDepartTime(), "越权或非法参数不得写入 depart_time");
    }

    @Test
    @Transactional
    @DisplayName("2. 出发幂等、路程耗时计算与精准通知分发（老人+已审批家属去重，未审批家属不收）")
    void departIdempotencyTravelMinutesAndNotificationsShouldWork() throws Exception {
        // 为老人 1(user_id=4, 已有已审批家属 family01 user_id=6) 额外构造 1 位已审批家属与 1 位待审核家属
        SysUser approvedFamily2 = createTempFamilyUser("fam_dep_ok");
        SysUser pendingFamily = createTempFamilyUser("fam_dep_pend");
        createFamilyRelation(1L, approvedFamily2.getId(), "APPROVED");
        createFamilyRelation(1L, pendingFamily.getId(), "PENDING");

        // 由 family01(user_id=6) 代下并已由 worker01(staff_id=1) 接单
        ServiceOrder order = createAcceptedOrderForStaff1("ORD_DEP_LOOP_01", 6L);
        String worker01Token = loginAndGetToken("worker01", "Yilin@2026");
        String family01Token = loginAndGetToken("family01", "Yilin@2026");

        // 1) 被指派人员带坐标出发 → 200，departTime 非空
        MvcResult firstDepart = mockMvc.perform(post("/api/v1/orders/" + order.getId() + "/depart")
                        .header("Authorization", "Bearer " + worker01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "lng", new BigDecimal("120.3012345"),
                                "lat", new BigDecimal("31.4812345")
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.departTime", notNullValue()))
                .andReturn();

        String firstDepartTime = objectMapper
                .readTree(firstDepart.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("departTime").asText();
        assertNotNull(firstDepartTime);

        ServiceOrder afterDepart = serviceOrderMapper.selectById(order.getId());
        assertNotNull(afterDepart.getDepartTime());
        assertEquals(0, new BigDecimal("120.3012345").compareTo(afterDepart.getDepartLng()));
        assertEquals(0, new BigDecimal("31.4812345").compareTo(afterDepart.getDepartLat()));

        // 2) 重复出发 → 200 且 departTime 不变（幂等）
        MvcResult secondDepart = mockMvc.perform(post("/api/v1/orders/" + order.getId() + "/depart")
                        .header("Authorization", "Bearer " + worker01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andReturn();
        String secondDepartTime = objectMapper
                .readTree(secondDepart.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("departTime").asText();
        assertEquals(firstDepartTime, secondDepartTime, "重复出发必须幂等返回原始 departTime");

        // 3) 校验出发通知：elder01(4)=1、family01(6)=1(去重)、approvedFamily2=1、pendingFamily=0
        assertEquals(1L, countOrderNotifications(4L, order.getId(), ExecutionRecordService.DEPART_NOTIFY_CONTENT));
        assertEquals(1L, countOrderNotifications(6L, order.getId(), ExecutionRecordService.DEPART_NOTIFY_CONTENT));
        assertEquals(1L, countOrderNotifications(approvedFamily2.getId(), order.getId(), ExecutionRecordService.DEPART_NOTIFY_CONTENT));
        assertEquals(0L, countOrderNotifications(pendingFamily.getId(), order.getId(), ExecutionRecordService.DEPART_NOTIFY_CONTENT));

        // 4) 出发后查订单详情 → departTime 非空、checkInTime 为 null、travelMinutes 为 null
        mockMvc.perform(get("/api/v1/orders/" + order.getId())
                        .header("Authorization", "Bearer " + family01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.departTime", notNullValue()))
                .andExpect(jsonPath("$.data.checkInTime", nullValue()))
                .andExpect(jsonPath("$.data.travelMinutes", nullValue()));

        // 5) 签到后查订单详情 → checkInTime 非空、travelMinutes >= 0，且推送到达通知
        String photoKey = uploadValidPng(worker01Token);
        mockMvc.perform(post("/api/v1/orders/" + order.getId() + "/execution/check-in")
                        .header("Authorization", "Bearer " + worker01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "checkInPhotoKey", photoKey,
                                "lng", new BigDecimal("120.3119100"),
                                "lat", new BigDecimal("31.4911700")
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        mockMvc.perform(get("/api/v1/orders/" + order.getId())
                        .header("Authorization", "Bearer " + family01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.departTime", notNullValue()))
                .andExpect(jsonPath("$.data.checkInTime", notNullValue()))
                .andExpect(jsonPath("$.data.travelMinutes", greaterThanOrEqualTo(0)));

        // 校验到达通知：老人与已审批家属各 1 条，未审批家属 0 条
        assertEquals(1L, countOrderNotifications(4L, order.getId(), ExecutionRecordService.ARRIVE_NOTIFY_CONTENT));
        assertEquals(1L, countOrderNotifications(6L, order.getId(), ExecutionRecordService.ARRIVE_NOTIFY_CONTENT));
        assertEquals(1L, countOrderNotifications(approvedFamily2.getId(), order.getId(), ExecutionRecordService.ARRIVE_NOTIFY_CONTENT));
        assertEquals(0L, countOrderNotifications(pendingFamily.getId(), order.getId(), ExecutionRecordService.ARRIVE_NOTIFY_CONTENT));
    }

    @Test
    @Transactional
    @DisplayName("3. 不传经纬度（定位被拒/空请求体）仍可正常出发留痕")
    void departWithoutCoordinatesShouldSucceed() throws Exception {
        ServiceOrder order = createAcceptedOrderForStaff1("ORD_DEP_NOGEO_01", 4L);
        String worker01Token = loginAndGetToken("worker01", "Yilin@2026");

        mockMvc.perform(post("/api/v1/orders/" + order.getId() + "/depart")
                        .header("Authorization", "Bearer " + worker01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.departTime", notNullValue()))
                .andExpect(jsonPath("$.data.departLng", nullValue()))
                .andExpect(jsonPath("$.data.departLat", nullValue()));

        ServiceOrder saved = serviceOrderMapper.selectById(order.getId());
        assertNotNull(saved.getDepartTime());
        assertNull(saved.getDepartLng());
        assertNull(saved.getDepartLat());
    }

    private ServiceOrder createAcceptedOrderForStaff1(String orderNo, Long requesterUserId) {
        ServiceOrder order = new ServiceOrder();
        order.setOrderNo(orderNo);
        order.setCommunityId(1L);
        order.setElderId(1L);
        order.setRequesterUserId(requesterUserId);
        order.setServiceItemId(1L);
        order.setAppointmentDate(LocalDate.of(2026, 12, 10));
        order.setAppointmentSlot("MORNING");
        order.setServiceAddress("阳光花园1号楼101室");
        order.setContactPhone("13800000004");
        order.setRemark("任务33出发留痕测试订单");
        order.setTotalAmount(new BigDecimal("25.00"));
        order.setOrderStatus(OrderStatus.ACCEPTED.name());
        order.setVersion(1);
        serviceOrderMapper.insert(order);

        OrderDispatch dispatch = new OrderDispatch();
        dispatch.setOrderId(order.getId());
        dispatch.setStaffId(1L);
        dispatch.setScheduleId(4L);
        dispatch.setDispatcherUserId(2L);
        dispatch.setRecommendScore(new BigDecimal("96.00"));
        dispatch.setDispatchStatus("ACCEPTED");
        dispatch.setDispatchedAt(LocalDateTime.now().minusMinutes(20));
        dispatch.setRespondedAt(LocalDateTime.now().minusMinutes(15));
        orderDispatchMapper.insert(dispatch);

        return order;
    }

    private SysUser createTempFamilyUser(String username) {
        SysUser user = new SysUser();
        user.setUsername(username);
        user.setPasswordHash("$2a$10$AU3lY/AbaC0d0cnJm3OeJe.RFfW80Lo6yLZzfvyqH5PQf3UdhDH0C");
        user.setRealName("测试家属-" + username);
        user.setPhone("13900001111");
        user.setGender(1);
        user.setCommunityId(1L);
        user.setUserType("FAMILY");
        user.setStatus(1);
        sysUserMapper.insert(user);
        return user;
    }

    private void createFamilyRelation(Long elderId, Long familyUserId, String bindStatus) {
        FamilyRelation rel = new FamilyRelation();
        rel.setElderId(elderId);
        rel.setFamilyUserId(familyUserId);
        rel.setRelationType("DAUGHTER");
        rel.setIsPrimary(0);
        rel.setBindStatus(bindStatus);
        familyRelationMapper.insert(rel);
    }

    private long countOrderNotifications(Long receiverUserId, Long orderId, String content) {
        return sysNotificationMapper.selectCount(
                new LambdaQueryWrapper<SysNotification>()
                        .eq(SysNotification::getReceiverUserId, receiverUserId)
                        .eq(SysNotification::getNotifyType, "ORDER")
                        .eq(SysNotification::getBizId, orderId)
                        .eq(SysNotification::getContent, content));
    }

    private String uploadValidPng(String token) throws Exception {
        BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.GREEN);
        g.fillRect(0, 0, 16, 16);
        g.dispose();
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "png", baos);

        MockMultipartFile file = new MockMultipartFile(
                "file", "depart-checkin.png", "image/png", baos.toByteArray());
        MvcResult res = mockMvc.perform(multipart("/api/v1/files/upload")
                        .file(file)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andReturn();
        String fileKey = objectMapper.readTree(res.getResponse().getContentAsString(StandardCharsets.UTF_8))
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
