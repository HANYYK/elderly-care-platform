package com.yilin.elderlycare;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yilin.elderlycare.common.constant.OrderStatus;
import com.yilin.elderlycare.module.order.entity.OrderDispatch;
import com.yilin.elderlycare.module.order.entity.ServiceOrder;
import com.yilin.elderlycare.module.order.mapper.OrderDispatchMapper;
import com.yilin.elderlycare.module.order.mapper.ServiceOrderMapper;
import com.yilin.elderlycare.module.staff.entity.ServiceStaff;
import com.yilin.elderlycare.module.staff.mapper.ServiceStaffMapper;
import com.yilin.elderlycare.module.system.entity.SysUser;
import com.yilin.elderlycare.module.system.mapper.SysUserMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 服务人员移动端后端接口契约与越权防护集成测试（直连 MySQL 8，事务自动回滚）
 */
@SpringBootTest
@AutoConfigureMockMvc
class StaffMobileIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ServiceStaffMapper serviceStaffMapper;

    @Autowired
    private ServiceOrderMapper serviceOrderMapper;

    @Autowired
    private OrderDispatchMapper orderDispatchMapper;

    @Autowired
    private SysUserMapper sysUserMapper;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @Transactional
    @DisplayName("1. worker01 无论是否传 assignedToMe=true 都仅返回派给本人的有效订单")
    void workerShouldOnlySeeOwnActiveDispatchesWithOrWithoutAssignedToMe() throws Exception {
        // 构造一条派给 worker01(staff_id=1) 的待接单订单，以及一条 worker01 已拒单的历史派单订单
        ServiceOrder activeOrder = createTempDispatchedOrder("ORD_MOBILE_W1_ACTIVE", 1L, 1L, 4L, 1L);
        createTempDispatch(activeOrder.getId(), 1L, 2L, "PENDING_ACCEPT");

        ServiceOrder rejectedOrder = createTempDispatchedOrder("ORD_MOBILE_W1_REJECTED", 1L, 1L, 4L, 1L);
        createTempDispatch(rejectedOrder.getId(), 1L, 2L, "REJECTED");

        String worker01Token = loginAndGetToken("worker01", "Yilin@2026");

        // 1.1 传 assignedToMe=true
        MvcResult withParamRes = mockMvc.perform(get("/api/v1/orders")
                        .param("pageNum", "1")
                        .param("pageSize", "50")
                        .param("assignedToMe", "true")
                        .header("Authorization", "Bearer " + worker01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andReturn();

        Set<String> withParamOrderNos = extractOrderNos(withParamRes);
        assertTrue(withParamOrderNos.contains("ORD202612070001"));
        assertTrue(withParamOrderNos.contains("ORD202612080001"));
        assertTrue(withParamOrderNos.contains("ORD_MOBILE_W1_ACTIVE"));
        assertFalse(withParamOrderNos.contains("ORD_MOBILE_W1_REJECTED"), "已拒单历史记录不应出现");
        assertFalse(withParamOrderNos.contains("ORD202612080002"), "worker01 不应看到派给 worker02 的订单");

        // 1.2 不传 assignedToMe 参数，WORKER 仍被强制隔离至本人有效派单
        MvcResult withoutParamRes = mockMvc.perform(get("/api/v1/orders")
                        .param("pageNum", "1")
                        .param("pageSize", "50")
                        .header("Authorization", "Bearer " + worker01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andReturn();

        Set<String> withoutParamOrderNos = extractOrderNos(withoutParamRes);
        assertEquals(withParamOrderNos, withoutParamOrderNos, "WORKER 不传 assignedToMe 时也必须仅见本人有效派单");
    }

    @Test
    @Transactional
    @DisplayName("2. worker02、staff01(DISPATCHER)、elder01、admin 调用 worker01 订单 accept 均返回 403")
    void nonTargetWorkerDispatcherElderAndAdminAcceptShouldReturn403() throws Exception {
        ServiceOrder worker01Order = createTempDispatchedOrder("ORD_MOBILE_W1_ACCEPT", 1L, 1L, 4L, 1L);
        createTempDispatch(worker01Order.getId(), 1L, 2L, "PENDING_ACCEPT");

        String worker02Token = loginAndGetToken("worker02", "Yilin@2026");
        String staff01Token = loginAndGetToken("staff01", "Yilin@2026");
        String elder01Token = loginAndGetToken("elder01", "Yilin@2026");
        String adminToken = loginAndGetToken("admin", "Yilin@2026");

        for (String token : new String[]{worker02Token, staff01Token, elder01Token, adminToken}) {
            mockMvc.perform(post("/api/v1/orders/{id}/dispatch/accept", worker01Order.getId())
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value(403));
        }

        // 数据库中该订单状态必须保持 DISPATCHED 未被篡改
        ServiceOrder reloaded = serviceOrderMapper.selectById(worker01Order.getId());
        assertEquals(OrderStatus.DISPATCHED.name(), reloaded.getOrderStatus());
    }

    @Test
    @Transactional
    @DisplayName("3. WORKER 仅可查询本人排班与本人服务档案，忽略越权筛选参数且未绑定 WORKER 安全返回空集")
    void workerScheduleAndProfileShouldBeScopedToSelf() throws Exception {
        String worker01Token = loginAndGetToken("worker01", "Yilin@2026");

        // 3.1 WORKER 即使传入 staffId=2 与 communityId=2，也仅返回自己(staff_id=1)的排班
        mockMvc.perform(get("/api/v1/staff/schedules")
                        .param("pageNum", "1")
                        .param("pageSize", "50")
                        .param("staffId", "2")
                        .param("communityId", "2")
                        .header("Authorization", "Bearer " + worker01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.total").value(3))
                .andExpect(jsonPath("$.data.records[*].staffId", everyItem(is(1))));

        // 3.2 WORKER 查询 GET /api/v1/staff 仅返回本人档案，查他人详情返回 403
        mockMvc.perform(get("/api/v1/staff")
                        .param("communityId", "2")
                        .header("Authorization", "Bearer " + worker01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].staffCode").value("STF202601"));

        mockMvc.perform(get("/api/v1/staff/1")
                        .header("Authorization", "Bearer " + worker01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.staffCode").value("STF202601"));

        mockMvc.perform(get("/api/v1/staff/2")
                        .header("Authorization", "Bearer " + worker01Token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        // 3.3 未绑定 service_staff 档案的 WORKER 账号查订单与排班安全返回空列表
        Long workerRoleId = jdbcTemplate.queryForObject(
                "SELECT id FROM sys_role WHERE role_code = 'WORKER' AND deleted = 0 LIMIT 1",
                Long.class);
        assertNotNull(workerRoleId);
        SysUser unboundWorker = new SysUser();
        unboundWorker.setUsername("worker_unbound");
        unboundWorker.setPasswordHash(passwordEncoder.encode("Yilin@2026"));
        unboundWorker.setRealName("未绑定服务人员");
        unboundWorker.setPhone("13900001234");
        unboundWorker.setGender(1);
        unboundWorker.setCommunityId(1L);
        unboundWorker.setUserType("WORKER");
        unboundWorker.setStatus(1);
        sysUserMapper.insert(unboundWorker);
        jdbcTemplate.update("INSERT INTO sys_user_role (user_id, role_id) VALUES (?, ?)", unboundWorker.getId(), workerRoleId);

        String unboundToken = loginAndGetToken("worker_unbound", "Yilin@2026");
        mockMvc.perform(get("/api/v1/orders")
                        .header("Authorization", "Bearer " + unboundToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0))
                .andExpect(jsonPath("$.data.records").isEmpty());

        mockMvc.perform(get("/api/v1/staff/schedules")
                        .header("Authorization", "Bearer " + unboundToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0))
                .andExpect(jsonPath("$.data.records").isEmpty());
    }

    private ServiceStaff createTempStaffForUser(Long userId, Long communityId, String code, String name) {
        ServiceStaff staff = new ServiceStaff();
        staff.setUserId(userId);
        staff.setCommunityId(communityId);
        staff.setStaffCode(code);
        staff.setStaffName(name);
        staff.setPhone("13800000002");
        staff.setGender(2);
        staff.setJobTitle("社区居家护理员");
        staff.setWorkYears(4);
        staff.setAvgRating(new BigDecimal("4.95"));
        staff.setServiceStatus("ACTIVE");
        serviceStaffMapper.insert(staff);
        return staff;
    }

    private ServiceOrder createTempDispatchedOrder(String orderNo,
                                                   Long communityId,
                                                   Long elderId,
                                                   Long requesterUserId,
                                                   Long serviceItemId) {
        ServiceOrder order = new ServiceOrder();
        order.setOrderNo(orderNo);
        order.setCommunityId(communityId);
        order.setElderId(elderId);
        order.setRequesterUserId(requesterUserId);
        order.setServiceItemId(serviceItemId);
        order.setAppointmentDate(LocalDate.now().plusDays(1));
        order.setAppointmentSlot("MORNING");
        order.setServiceAddress("阳光花园1号楼101室");
        order.setContactPhone("13800000004");
        order.setRemark("移动端服务人员契约测试订单");
        order.setTotalAmount(new BigDecimal("25.00"));
        order.setOrderStatus(OrderStatus.DISPATCHED.name());
        order.setVersion(1);
        serviceOrderMapper.insert(order);
        return order;
    }

    private void createTempDispatch(Long orderId, Long staffId, Long dispatcherUserId, String status) {
        OrderDispatch dispatch = new OrderDispatch();
        dispatch.setOrderId(orderId);
        dispatch.setStaffId(staffId);
        dispatch.setScheduleId(null);
        dispatch.setDispatcherUserId(dispatcherUserId);
        dispatch.setRecommendScore(new BigDecimal("95.00"));
        dispatch.setDispatchStatus(status);
        dispatch.setDispatchedAt(LocalDateTime.now().minusMinutes(10));
        if (!"PENDING_ACCEPT".equals(status)) {
            dispatch.setRespondedAt(LocalDateTime.now().minusMinutes(5));
        }
        orderDispatchMapper.insert(dispatch);
    }

    private Set<String> extractOrderNos(MvcResult result) throws Exception {
        JsonNode records = objectMapper
                .readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data")
                .path("records");
        Set<String> orderNos = new HashSet<>();
        for (JsonNode item : records) {
            orderNos.add(item.path("orderNo").asText());
        }
        return orderNos;
    }

    private String loginAndGetToken(String username, String password) throws Exception {
        String body = objectMapper.writeValueAsString(Map.of(
                "username", username,
                "password", password
        ));
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data")
                .path("token")
                .asText();
    }
}
