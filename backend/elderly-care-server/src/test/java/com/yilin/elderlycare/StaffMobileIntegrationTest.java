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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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

    @Test
    @Transactional
    @DisplayName("1. staff01 与 worker01 查询 assignedToMe=true 仅返回派给本人的有效订单")
    void assignedToMeShouldOnlyReturnOwnActiveDispatches() throws Exception {
        // 在事务内为 staff01(user_id=2, community_id=1) 绑定临时服务人员档案，测试结束自动回滚
        ServiceStaff staff01Profile = createTempStaffForUser(2L, 1L, "STF_TEST_STAFF01", "陈晨");

        // 构造一条派给 staff01 的待接单订单，以及一条 staff01 已拒单的历史派单订单
        ServiceOrder activeOrder = createTempDispatchedOrder("ORD_MOBILE_S1_ACTIVE", 1L, 1L, 4L, 1L);
        createTempDispatch(activeOrder.getId(), staff01Profile.getId(), 2L, "PENDING_ACCEPT");

        ServiceOrder rejectedOrder = createTempDispatchedOrder("ORD_MOBILE_S1_REJECTED", 1L, 1L, 4L, 1L);
        createTempDispatch(rejectedOrder.getId(), staff01Profile.getId(), 2L, "REJECTED");

        String staff01Token = loginAndGetToken("staff01", "Yilin@2026");

        MvcResult staff01Res = mockMvc.perform(get("/api/v1/orders")
                        .param("pageNum", "1")
                        .param("pageSize", "50")
                        .param("assignedToMe", "true")
                        .header("Authorization", "Bearer " + staff01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andReturn();

        Set<String> staff01OrderNos = extractOrderNos(staff01Res);
        assertEquals(1, staff01OrderNos.size(), "staff01 仅应看到派给自己的 1 条有效订单");
        assertTrue(staff01OrderNos.contains("ORD_MOBILE_S1_ACTIVE"), "应包含派给 staff01 的有效订单");
        assertFalse(staff01OrderNos.contains("ORD_MOBILE_S1_REJECTED"), "已拒单历史记录不应出现在 assignedToMe 结果中");
        assertFalse(staff01OrderNos.contains("ORD202612080002"), "不应包含同社区其他护理员(worker02)的订单");

        // 校验已有绑定档案 worker01(staff_id=1) 仅返回自己的订单，不包含 worker02 的 ORD202612080002
        String worker01Token = loginAndGetToken("worker01", "Yilin@2026");
        MvcResult worker01Res = mockMvc.perform(get("/api/v1/orders")
                        .param("pageNum", "1")
                        .param("pageSize", "50")
                        .param("assignedToMe", "true")
                        .header("Authorization", "Bearer " + worker01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andReturn();

        Set<String> worker01OrderNos = extractOrderNos(worker01Res);
        assertTrue(worker01OrderNos.contains("ORD202612070001"));
        assertTrue(worker01OrderNos.contains("ORD202612080001"));
        assertFalse(worker01OrderNos.contains("ORD202612080002"), "worker01 不应看到派给 worker02 的订单");
        assertFalse(worker01OrderNos.contains("ORD_MOBILE_S1_ACTIVE"), "worker01 不应看到派给 staff01 的订单");
    }

    @Test
    @Transactional
    @DisplayName("2. staff02 跨社区及同社区非本人服务人员调用 staff01 订单 accept 均返回 403")
    void staff02AndOtherWorkerAcceptStaff01OrderShouldReturn403() throws Exception {
        ServiceStaff staff01Profile = createTempStaffForUser(2L, 1L, "STF_TEST_STAFF01_B", "陈晨");
        ServiceOrder staff01Order = createTempDispatchedOrder("ORD_MOBILE_S1_ACCEPT", 1L, 1L, 4L, 1L);
        createTempDispatch(staff01Order.getId(), staff01Profile.getId(), 2L, "PENDING_ACCEPT");

        // staff02 属于社区 2，调用社区 1 staff01 订单的 accept 必须返回 403
        String staff02Token = loginAndGetToken("staff02", "Yilin@2026");
        mockMvc.perform(post("/api/v1/orders/{id}/dispatch/accept", staff01Order.getId())
                        .header("Authorization", "Bearer " + staff02Token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        // 同社区其他绑定服务人员 worker02 调用非本人派单的 accept 也必须返回 403
        String worker02Token = loginAndGetToken("worker02", "Yilin@2026");
        mockMvc.perform(post("/api/v1/orders/{id}/dispatch/accept", staff01Order.getId())
                        .header("Authorization", "Bearer " + worker02Token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        // 数据库中该订单状态必须保持 DISPATCHED 未被篡改
        ServiceOrder reloaded = serviceOrderMapper.selectById(staff01Order.getId());
        assertEquals(OrderStatus.DISPATCHED.name(), reloaded.getOrderStatus());
    }

    @Test
    @Transactional
    @DisplayName("3. elder01 调用 accept 返回 403 且未绑定护理档案的 STAFF 查 assignedToMe 安全返回空列表")
    void elder01AcceptShouldReturn403AndUnboundStaffReturnsEmpty() throws Exception {
        ServiceStaff staff01Profile = createTempStaffForUser(2L, 1L, "STF_TEST_STAFF01_C", "陈晨");
        ServiceOrder staff01Order = createTempDispatchedOrder("ORD_MOBILE_S1_ELDER", 1L, 1L, 4L, 1L);
        createTempDispatch(staff01Order.getId(), staff01Profile.getId(), 2L, "PENDING_ACCEPT");

        String elder01Token = loginAndGetToken("elder01", "Yilin@2026");
        mockMvc.perform(post("/api/v1/orders/{id}/dispatch/accept", staff01Order.getId())
                        .header("Authorization", "Bearer " + elder01Token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        // staff02 未绑定 service_staff 档案，查 assignedToMe=true 必须安全返回空集
        String staff02Token = loginAndGetToken("staff02", "Yilin@2026");
        mockMvc.perform(get("/api/v1/orders")
                        .param("pageNum", "1")
                        .param("pageSize", "20")
                        .param("assignedToMe", "true")
                        .header("Authorization", "Bearer " + staff02Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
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
