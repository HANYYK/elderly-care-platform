package com.yilin.elderlycare;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 任务19：并发派单一致性集成测试（直连真实 MySQL 8）
 * <p>
 * 注意：故意不在类或测试方法上标注 @Transactional，以确保 10 个并发线程各自开启并提交真实独立事务，
 * 并在 finally 中按外键逆序手动清理所有测试数据，恢复 init-data.sql 基线。
 */
@SpringBootTest
@AutoConfigureMockMvc
class ConcurrencyDispatchIntegrationTest {

    private static final Logger log = LoggerFactory.getLogger(ConcurrencyDispatchIntegrationTest.class);
    private static final int THREAD_COUNT = 10;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("10线程并发派单抢占同一max_orders=1排班：仅1笔成功占单，其余9笔409防超卖")
    void concurrentDispatchToSingleCapacityScheduleShouldPreventOverselling() throws Exception {
        Long maxLogIdBeforeTest = jdbcTemplate.queryForObject(
                "SELECT COALESCE(MAX(id), 0) FROM sys_operation_log", Long.class);

        Long staffId = null;
        Long scheduleId = null;
        List<Long> orderIds = new ArrayList<>(THREAD_COUNT);
        ExecutorService pool = Executors.newFixedThreadPool(THREAD_COUNT);

        try {
            String adminToken = loginAndGetToken("admin", "Yilin@2026");
            String staff01Token = loginAndGetToken("staff01", "Yilin@2026");
            LocalDate targetDate = LocalDate.now().plusDays(7);

            // 1. 准备测试用服务人员（社区1）与技能（SKILL_ESCORT, id=4）
            MvcResult staffRes = mockMvc.perform(post("/api/v1/staff")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "communityId", 1L,
                                    "staffName", "并发测试护理员",
                                    "phone", "13900009919",
                                    "jobTitle", "并发陪诊专员",
                                    "workYears", 3
                            ))))
                    .andExpect(status().isOk())
                    .andReturn();
            staffId = objectMapper.readTree(staffRes.getResponse().getContentAsString(StandardCharsets.UTF_8))
                    .path("data").asLong();

            mockMvc.perform(put("/api/v1/staff/" + staffId + "/skills")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "skills", List.of(Map.of("skillId", 4L, "certLevel", "STANDARD"))
                            ))))
                    .andExpect(status().isOk());

            // 2. 创建 max_orders = 1 的单容量排班
            MvcResult scheduleRes = mockMvc.perform(post("/api/v1/staff/schedules")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "staffId", staffId,
                                    "workDate", targetDate.toString(),
                                    "shiftSlot", "MORNING",
                                    "maxOrders", 1
                            ))))
                    .andExpect(status().isOk())
                    .andReturn();
            scheduleId = objectMapper.readTree(scheduleRes.getResponse().getContentAsString(StandardCharsets.UTF_8))
                    .path("data").asLong();

            // 3. 批量创建 10 笔同社区、同服务项目、同时段订单并全部审核通过至 PENDING_DISPATCH
            for (int i = 0; i < THREAD_COUNT; i++) {
                MvcResult orderRes = mockMvc.perform(post("/api/v1/orders")
                                .header("Authorization", "Bearer " + staff01Token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(Map.of(
                                        "elderId", 1L,
                                        "serviceItemId", 4L,
                                        "appointmentDate", targetDate.toString(),
                                        "appointmentSlot", "MORNING",
                                        "serviceAddress", "阳光社区示范路阳光花园1号楼101室",
                                        "contactPhone", "13800000004",
                                        "remark", "并发派单一致性测试-" + i
                                ))))
                        .andExpect(status().isOk())
                        .andReturn();
                long orderId = objectMapper.readTree(orderRes.getResponse().getContentAsString(StandardCharsets.UTF_8))
                        .path("data").asLong();
                orderIds.add(orderId);

                mockMvc.perform(put("/api/v1/orders/" + orderId + "/review")
                                .header("Authorization", "Bearer " + staff01Token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(Map.of(
                                        "reviewPass", true,
                                        "reviewRemark", "并发测试审核通过"
                                ))))
                        .andExpect(status().isOk());
            }

            // 4. 使用 10 个线程同步起跑，同时向同一 (staffId, scheduleId) 发起派单请求
            String dispatchPayload = objectMapper.writeValueAsString(Map.of(
                    "staffId", staffId,
                    "scheduleId", scheduleId
            ));
            CountDownLatch readyLatch = new CountDownLatch(THREAD_COUNT);
            CountDownLatch startLatch = new CountDownLatch(1);
            List<Future<DispatchOutcome>> futures = new ArrayList<>(THREAD_COUNT);

            for (int i = 0; i < THREAD_COUNT; i++) {
                final int threadIndex = i;
                final long orderId = orderIds.get(i);
                futures.add(pool.submit(() -> {
                    readyLatch.countDown();
                    // 阻塞等待所有工作线程就位后同时释放，制造最大程度并发竞争
                    if (!startLatch.await(15, TimeUnit.SECONDS)) {
                        return new DispatchOutcome(threadIndex, orderId, -1, -1, null, null, "",
                                new IllegalStateException("并发起跑门栓等待超时"));
                    }
                    try {
                        MvcResult mvcResult = mockMvc.perform(post("/api/v1/orders/" + orderId + "/dispatch")
                                        .header("Authorization", "Bearer " + staff01Token)
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(dispatchPayload))
                                .andReturn();
                        int httpStatus = mvcResult.getResponse().getStatus();
                        String rawBody = mvcResult.getResponse().getContentAsString(StandardCharsets.UTF_8);
                        JsonNode root = objectMapper.readTree(rawBody);
                        int code = root.path("code").asInt(-1);
                        String message = root.path("message").asText("");
                        String dispatchStatus = root.path("data").path("dispatchStatus").asText(null);
                        return new DispatchOutcome(threadIndex, orderId, httpStatus, code, message, dispatchStatus, rawBody, null);
                    } catch (Throwable ex) {
                        return new DispatchOutcome(threadIndex, orderId, -1, -1, null, null, "", ex);
                    }
                }));
            }

            assertTrue(readyLatch.await(15, TimeUnit.SECONDS), "10个并发线程未能在超时时间内就位");
            startLatch.countDown();

            List<DispatchOutcome> outcomes = new ArrayList<>(THREAD_COUNT);
            for (Future<DispatchOutcome> future : futures) {
                outcomes.add(future.get(30, TimeUnit.SECONDS));
            }

            // 5. 先全量打印 10 个并发线程的响应明细，再逐条严格断言（恰好 1 个 200，9 个 409）
            for (DispatchOutcome outcome : outcomes) {
                log.info("并发派单线程[{}] orderId={} httpStatus={} code={} message={} body={} error={}",
                        outcome.threadIndex(), outcome.orderId(), outcome.httpStatus(),
                        outcome.code(), outcome.message(), outcome.rawBody(),
                        outcome.error() != null ? outcome.error().getMessage() : "none");
            }

            int successCount = 0;
            int conflictCount = 0;
            for (DispatchOutcome outcome : outcomes) {
                assertNull(outcome.error(), "并发线程执行出现未预期异常: " + outcome.error());

                if (outcome.httpStatus() == 200) {
                    successCount++;
                    assertEquals(200, outcome.code(), "成功响应业务码应为 200");
                    assertEquals("PENDING_ACCEPT", outcome.dispatchStatus(), "成功派单状态应为 PENDING_ACCEPT");
                } else if (outcome.httpStatus() == 409) {
                    conflictCount++;
                    assertEquals(409, outcome.code(), "冲突响应业务码应为 409");
                    assertNotNull(outcome.message(), "409 响应应包含提示信息");
                    assertTrue(outcome.message().contains("已满") || outcome.message().contains("冲突"),
                            "409 响应提示应包含'已满'或'冲突'，实际为: " + outcome.message());
                }
            }

            assertEquals(1, successCount, "并发抢占 max_orders=1 排班时，成功派单请求必须恰好为 1");
            assertEquals(9, conflictCount, "并发抢占 max_orders=1 排班时，409 冲突拦截请求必须恰好为 9");

            // 6. 直接查库校验真实状态一致性
            Map<String, Object> scheduleRow = jdbcTemplate.queryForMap(
                    "SELECT booked_orders, max_orders, schedule_status FROM staff_schedule WHERE id = ? AND deleted = 0",
                    scheduleId);
            int bookedOrders = ((Number) scheduleRow.get("booked_orders")).intValue();
            int maxOrders = ((Number) scheduleRow.get("max_orders")).intValue();
            String scheduleStatus = String.valueOf(scheduleRow.get("schedule_status"));

            assertEquals(1, maxOrders, "排班 max_orders 应保持为 1");
            assertEquals(1, bookedOrders, "排班 booked_orders 必须恰好等于 1，严禁超卖");
            assertEquals("FULL", scheduleStatus, "排班占满后 schedule_status 必须为 FULL");

            Integer pendingAcceptDispatchCount = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM order_dispatch WHERE schedule_id = ? AND dispatch_status = 'PENDING_ACCEPT' AND deleted = 0",
                    Integer.class, scheduleId);
            assertEquals(1, pendingAcceptDispatchCount, "order_dispatch 中 PENDING_ACCEPT 记录必须恰好为 1 条");

            Integer totalDispatchCount = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM order_dispatch WHERE schedule_id = ? AND deleted = 0",
                    Integer.class, scheduleId);
            assertEquals(1, totalDispatchCount, "该排班下的总派单记录数必须恰好为 1 条");

            String inPlaceholders = String.join(",", Collections.nCopies(orderIds.size(), "?"));
            Integer dispatchedOrderCount = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM service_order WHERE id IN (" + inPlaceholders + ") AND order_status = 'DISPATCHED' AND deleted = 0",
                    Integer.class, orderIds.toArray());
            Integer pendingDispatchOrderCount = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM service_order WHERE id IN (" + inPlaceholders + ") AND order_status = 'PENDING_DISPATCH' AND deleted = 0",
                    Integer.class, orderIds.toArray());

            assertEquals(1, dispatchedOrderCount, "10 笔订单中应恰好有 1 笔进入 DISPATCHED 状态");
            assertEquals(9, pendingDispatchOrderCount, "其余 9 笔订单应保持 PENDING_DISPATCH 状态");
        } finally {
            pool.shutdown();
            if (!pool.awaitTermination(10, TimeUnit.SECONDS)) {
                pool.shutdownNow();
            }
            cleanupTestData(orderIds, scheduleId, staffId, maxLogIdBeforeTest);
        }
    }

    private void cleanupTestData(List<Long> orderIds, Long scheduleId, Long staffId, Long maxLogIdBeforeTest) {
        // 按外键依赖逆序清理：order_dispatch -> service_order -> staff_schedule -> staff_skill_rel -> service_staff -> sys_operation_log
        if (!orderIds.isEmpty()) {
            String inPlaceholders = String.join(",", Collections.nCopies(orderIds.size(), "?"));
            jdbcTemplate.update("DELETE FROM sys_notification WHERE biz_id IN (" + inPlaceholders + ")", orderIds.toArray());
            jdbcTemplate.update("DELETE FROM order_dispatch WHERE order_id IN (" + inPlaceholders + ")", orderIds.toArray());
        }
        if (scheduleId != null) {
            jdbcTemplate.update("DELETE FROM order_dispatch WHERE schedule_id = ?", scheduleId);
        }
        if (staffId != null) {
            jdbcTemplate.update("DELETE FROM order_dispatch WHERE staff_id = ?", staffId);
        }
        if (!orderIds.isEmpty()) {
            String inPlaceholders = String.join(",", Collections.nCopies(orderIds.size(), "?"));
            jdbcTemplate.update("DELETE FROM service_order WHERE id IN (" + inPlaceholders + ")", orderIds.toArray());
        }
        if (scheduleId != null) {
            jdbcTemplate.update("DELETE FROM staff_schedule WHERE id = ?", scheduleId);
        }
        if (staffId != null) {
            jdbcTemplate.update("DELETE FROM staff_schedule WHERE staff_id = ?", staffId);
            jdbcTemplate.update("DELETE FROM staff_skill_rel WHERE staff_id = ?", staffId);
            jdbcTemplate.update("DELETE FROM service_staff WHERE id = ?", staffId);
        }
        if (maxLogIdBeforeTest != null) {
            jdbcTemplate.update("DELETE FROM sys_operation_log WHERE id > ? AND username IN ('admin', 'staff01')",
                    maxLogIdBeforeTest);
        }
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
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("token").asText();
    }

    private record DispatchOutcome(
            int threadIndex,
            long orderId,
            int httpStatus,
            int code,
            String message,
            String dispatchStatus,
            String rawBody,
            Throwable error
    ) {
    }
}
