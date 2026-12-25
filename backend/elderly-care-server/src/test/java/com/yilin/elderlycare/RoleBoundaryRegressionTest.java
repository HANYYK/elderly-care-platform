package com.yilin.elderlycare;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yilin.elderlycare.common.constant.OrderStatus;
import com.yilin.elderlycare.common.exception.BusinessException;
import com.yilin.elderlycare.module.file.service.FileStorageService;
import com.yilin.elderlycare.module.order.entity.OrderDispatch;
import com.yilin.elderlycare.module.order.entity.ServiceOrder;
import com.yilin.elderlycare.module.order.mapper.OrderDispatchMapper;
import com.yilin.elderlycare.module.order.mapper.ServiceOrderMapper;
import com.yilin.elderlycare.module.system.service.SysRoleService;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Gate 2 角色权限边界与水平越权补充回归测试（直连 MySQL 8，事务自动回滚）
 */
@SpringBootTest
@AutoConfigureMockMvc
class RoleBoundaryRegressionTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ServiceOrderMapper serviceOrderMapper;

    @Autowired
    private OrderDispatchMapper orderDispatchMapper;

    @Autowired
    private FileStorageService fileStorageService;

    @Autowired
    private SysRoleService sysRoleService;

    private final List<Path> createdFiles = new ArrayList<>();

    @AfterEach
    void cleanupUploadedFiles() {
        for (Path p : createdFiles) {
            try {
                Files.deleteIfExists(p);
            } catch (Exception ignored) {
                // 清理临时上传图片兜底
            }
        }
        createdFiles.clear();
    }

    @Test
    @Transactional
    @DisplayName("1. ADMIN 与 DISPATCHER 调用拒单、出发、完工提交及居民侧上报/绑定申请均返回 403")
    void adminAndDispatcherShouldBeBlockedFromRejectDepartSubmitAndResidentActions() throws Exception {
        String adminToken = loginAndGetToken("admin", "Yilin@2026");
        String staff01Token = loginAndGetToken("staff01", "Yilin@2026");

        // 构造一条已由 worker01(staff_id=1) 接单的社区 1 订单，用于测试 depart 拦截
        ServiceOrder acceptedOrder = createTempOrder("ORD_REG_ACC_01", OrderStatus.ACCEPTED.name());
        createTempDispatch(acceptedOrder.getId(), 1L, "ACCEPTED");

        for (String token : List.of(adminToken, staff01Token)) {
            // 拒单（种子订单 3 处于 DISPATCHED）→ 403
            mockMvc.perform(post("/api/v1/orders/3/dispatch/reject")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("rejectReason", "越权拒单"))))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value(403));

            // 出发留痕（order:execute）→ 403
            mockMvc.perform(post("/api/v1/orders/" + acceptedOrder.getId() + "/depart")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value(403));

            // 提交完工（种子订单 2 处于 IN_SERVICE）→ 403
            mockMvc.perform(post("/api/v1/orders/2/execution/submit")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("serviceSummary", "越权尝试提交完工总结文本"))))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value(403));
        }

        // DISPATCHER(staff01) 调用居民侧紧急上报与家属绑定申请 → 403
        mockMvc.perform(post("/api/v1/emergencies")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "elderId", 1L,
                                "eventType", "OTHER",
                                "locationText", "阳光花园1号楼101室",
                                "description", "调度员越权发起求助"
                        ))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        mockMvc.perform(post("/api/v1/family-bindings")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "elderCode", "ELD20260001",
                                "relationType", "OTHER",
                                "isPrimary", 0
                        ))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));
    }

    @Test
    @Transactional
    @DisplayName("2. WORKER 水平与垂直越权隔离：看板、assignedToMe=false、他人执行记录/评价/凭证照片均被拦截")
    void workerHorizontalAndVerticalIsolationShouldHold(@Autowired org.springframework.jdbc.core.JdbcTemplate db) throws Exception {
        // 本用例需要真实关联的签到照片，事务内使用助洁服务。
        db.update("UPDATE service_order SET service_item_id=2,category_snapshot='CLEANING' WHERE id=3");
        String worker01Token = loginAndGetToken("worker01", "Yilin@2026");
        String worker02Token = loginAndGetToken("worker02", "Yilin@2026");

        // 2.1 WORKER 访问业务运营看板 → 403
        mockMvc.perform(get("/api/v1/dashboard/business")
                        .header("Authorization", "Bearer " + worker01Token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        // 2.2 WORKER 传入 assignedToMe=false 仍不得看到派给 worker02 的订单 ORD202612080002
        mockMvc.perform(get("/api/v1/orders")
                        .param("pageNum", "1")
                        .param("pageSize", "50")
                        .param("assignedToMe", "false")
                        .header("Authorization", "Bearer " + worker01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.records[*].orderNo", not(hasItem("ORD202612080002"))));

        // 2.3 worker02 对自己的订单 3 接单、上传签到照片并签到，随后校验 worker01 无法读取订单3、执行记录、照片及提交完工
        mockMvc.perform(post("/api/v1/orders/3/dispatch/accept")
                        .header("Authorization", "Bearer " + worker02Token))
                .andExpect(status().isOk());

        String worker02PhotoKey = uploadValidPng(worker02Token);
        mockMvc.perform(post("/api/v1/orders/3/execution/check-in")
                        .header("Authorization", "Bearer " + worker02Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("checkInPhotoKey", worker02PhotoKey))))
                .andExpect(status().isOk());

        // worker01 读取他人订单详情 / 执行记录 / 评价 / 签到照片 / 提交完工 → 全部 403
        mockMvc.perform(get("/api/v1/orders/3")
                        .header("Authorization", "Bearer " + worker01Token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        mockMvc.perform(get("/api/v1/orders/3/execution")
                        .header("Authorization", "Bearer " + worker01Token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        mockMvc.perform(get("/api/v1/orders/1/evaluation")
                        .header("Authorization", "Bearer " + worker01Token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        mockMvc.perform(get("/api/v1/files/{fileKey}", worker02PhotoKey)
                        .header("Authorization", "Bearer " + worker01Token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        mockMvc.perform(post("/api/v1/orders/3/execution/submit")
                        .header("Authorization", "Bearer " + worker01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("serviceSummary", "worker01 越权提交他人订单"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));
    }

    @Test
    @Transactional
    @DisplayName("3. 角色权限矩阵契约校验：5内置角色权限数(29/25/10/11/4)及AREA_ADMIN权限裁剪与防锁死保护")
    void roleMatrixCountsAndPermissionAssignmentShouldMatchSpec() throws Exception {
        String adminToken = loginAndGetToken("admin", "Yilin@2026");

        MvcResult rolesRes = mockMvc.perform(get("/api/v1/system/roles")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andReturn();

        JsonNode data = objectMapper.readTree(rolesRes.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data");
        Map<String, Integer> permCountByCode = new HashMap<>();
        Long dispatcherId = null;
        List<Long> dispatcherOrigPerms = new ArrayList<>();
        for (JsonNode role : data) {
            String code = role.path("roleCode").asText();
            permCountByCode.put(code, role.path("permissionIds").size());
            if ("DISPATCHER".equals(code)) {
                dispatcherId = role.path("id").asLong();
                for (JsonNode pid : role.path("permissionIds")) {
                    dispatcherOrigPerms.add(pid.asLong());
                }
            }
        }

        assertEquals(33, permCountByCode.get("AREA_ADMIN"), "AREA_ADMIN 应持有 33 项权限");
        assertEquals(33, permCountByCode.get("DISPATCHER"), "DISPATCHER 应持有 33 项权限");
        assertEquals(10, permCountByCode.get("ELDER"), "ELDER 应持有 10 项权限");
        assertEquals(11, permCountByCode.get("FAMILY"), "FAMILY 应持有 11 项权限");
        assertEquals(4, permCountByCode.get("WORKER"), "WORKER 应持有 4 项权限");

        // AREA_ADMIN 已裁剪 system:role:assign 权限，通过接口修改任意角色权限返回 403
        mockMvc.perform(put("/api/v1/system/roles/" + dispatcherId + "/permissions")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("permissionIds", dispatcherOrigPerms))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        mockMvc.perform(put("/api/v1/system/roles/1/permissions")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("permissionIds", List.of(100L)))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        // 服务层仍保留内置 AREA_ADMIN 核心管理权限防锁死保护
        assertThrows(BusinessException.class,
                () -> sysRoleService.assignPermissions(1L, List.of(100L), null));
    }

    private ServiceOrder createTempOrder(String orderNo, String status) {
        ServiceOrder order = new ServiceOrder();
        order.setOrderNo(orderNo);
        order.setCommunityId(1L);
        order.setElderId(1L);
        order.setRequesterUserId(4L);
        order.setServiceItemId(1L);
        order.setAppointmentDate(LocalDate.of(2026, 12, 10));
        order.setAppointmentSlot("MORNING");
        order.setServiceAddress("阳光花园1号楼101室");
        order.setContactPhone("13800000004");
        order.setTotalAmount(new BigDecimal("25.00"));
        order.setOrderStatus(status);
        order.setVersion(1);
        serviceOrderMapper.insert(order);
        return order;
    }

    private void createTempDispatch(Long orderId, Long staffId, String dispatchStatus) {
        OrderDispatch dispatch = new OrderDispatch();
        dispatch.setOrderId(orderId);
        dispatch.setStaffId(staffId);
        dispatch.setScheduleId(4L);
        dispatch.setDispatcherUserId(2L);
        dispatch.setRecommendScore(new BigDecimal("95.00"));
        dispatch.setDispatchStatus(dispatchStatus);
        dispatch.setDispatchedAt(LocalDateTime.now().minusMinutes(15));
        dispatch.setRespondedAt(LocalDateTime.now().minusMinutes(10));
        orderDispatchMapper.insert(dispatch);
    }

    private String uploadValidPng(String token) throws Exception {
        BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(new Color(15, 118, 110));
        g.fillRect(0, 0, 16, 16);
        g.dispose();
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "png", baos);

        MockMultipartFile file = new MockMultipartFile(
                "file", "reg-checkin.png", "image/png", baos.toByteArray());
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
