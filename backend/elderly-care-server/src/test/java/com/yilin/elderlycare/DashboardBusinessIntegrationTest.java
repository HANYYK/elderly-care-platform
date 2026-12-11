package com.yilin.elderlycare;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 任务9：养老业务运营看板集成测试（直连本地 MySQL 8，不配 H2、不 Mock Mapper）
 */
@SpringBootTest
@AutoConfigureMockMvc
class DashboardBusinessIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("1. ADMIN 请求返回全部聚合板块且 avgSatisfaction 与数据库直查完全一致")
    void adminShouldReceiveCompleteBusinessDashboardAndMatchDbAvgSatisfaction() throws Exception {
        String adminToken = loginAndGetToken("admin", "Yilin@2026");

        MvcResult result = mockMvc.perform(get("/api/v1/dashboard/business")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.kpi").exists())
                .andExpect(jsonPath("$.data.orderTrend", hasSize(30)))
                .andExpect(jsonPath("$.data.categoryDistribution", notNullValue()))
                .andExpect(jsonPath("$.data.staffLoadTop", notNullValue()))
                .andExpect(jsonPath("$.data.satisfactionDistribution", hasSize(5)))
                .andExpect(jsonPath("$.data.communityComparison", notNullValue()))
                .andExpect(jsonPath("$.data.pendingPreview.reviews", notNullValue()))
                .andExpect(jsonPath("$.data.pendingPreview.dispatches", notNullValue()))
                .andReturn();

        JsonNode dataNode = objectMapper.readTree(result.getResponse().getContentAsString()).get("data");
        assertTrue(dataNode.get("orderTrend").isArray());
        assertTrue(dataNode.get("categoryDistribution").isArray());
        assertTrue(dataNode.get("staffLoadTop").isArray());
        assertTrue(dataNode.get("satisfactionDistribution").isArray());
        assertTrue(dataNode.get("communityComparison").isArray());

        // 用 jdbcTemplate 直查本月评价均值并与接口返回精确比对
        LocalDateTime monthStart = LocalDate.now().withDayOfMonth(1).atStartOfDay();
        LocalDateTime nextMonthStart = monthStart.plusMonths(1);
        BigDecimal dbAvg = jdbcTemplate.queryForObject("""
                SELECT AVG(e.overall_score)
                FROM service_evaluation e
                INNER JOIN service_order o ON e.order_id = o.id AND o.deleted = 0
                WHERE e.deleted = 0
                  AND e.create_time >= ?
                  AND e.create_time < ?
                """, BigDecimal.class, Timestamp.valueOf(monthStart), Timestamp.valueOf(nextMonthStart));

        JsonNode apiAvgNode = dataNode.get("kpi").get("avgSatisfaction");
        if (dbAvg == null) {
            assertTrue(apiAvgNode.isNull());
        } else {
            assertFalse(apiAvgNode.isNull());
            assertEquals(dbAvg.setScale(2, RoundingMode.HALF_UP),
                    apiAvgNode.decimalValue().setScale(2, RoundingMode.HALF_UP));
        }
    }

    @Test
    @DisplayName("2. DISPATCHER 返回体不出现 communityComparison 且两社区 monthOrderCount 隔离生效")
    void staffShouldBeScopedToOwnCommunityAndHideCommunityComparison() throws Exception {
        String staff01Token = loginAndGetToken("staff01", "Yilin@2026");
        String staff02Token = loginAndGetToken("staff02", "Yilin@2026");

        MvcResult res01 = mockMvc.perform(get("/api/v1/dashboard/business")
                        .header("Authorization", "Bearer " + staff01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.communityComparison").doesNotExist())
                .andExpect(jsonPath("$.data.orderTrend", hasSize(30)))
                .andExpect(jsonPath("$.data.satisfactionDistribution", hasSize(5)))
                .andReturn();

        MvcResult res02 = mockMvc.perform(get("/api/v1/dashboard/business")
                        .header("Authorization", "Bearer " + staff02Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.communityComparison").doesNotExist())
                .andReturn();

        JsonNode data01 = objectMapper.readTree(res01.getResponse().getContentAsString()).get("data");
        JsonNode data02 = objectMapper.readTree(res02.getResponse().getContentAsString()).get("data");
        assertFalse(data01.has("communityComparison"));
        assertFalse(data02.has("communityComparison"));

        long staff01MonthCount = data01.get("kpi").get("monthOrderCount").asLong();
        long staff02MonthCount = data02.get("kpi").get("monthOrderCount").asLong();
        assertNotEquals(staff01MonthCount, staff02MonthCount);

        LocalDateTime monthStart = LocalDate.now().withDayOfMonth(1).atStartOfDay();
        LocalDateTime nextMonthStart = monthStart.plusMonths(1);

        Long dbComm1Count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM service_order
                WHERE deleted = 0 AND community_id = 1 AND create_time >= ? AND create_time < ?
                """, Long.class, Timestamp.valueOf(monthStart), Timestamp.valueOf(nextMonthStart));
        Long dbComm2Count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM service_order
                WHERE deleted = 0 AND community_id = 2 AND create_time >= ? AND create_time < ?
                """, Long.class, Timestamp.valueOf(monthStart), Timestamp.valueOf(nextMonthStart));
        assertEquals(dbComm1Count, staff01MonthCount);
        assertEquals(dbComm2Count, staff02MonthCount);

        // 同时比对社区 1 的 avgSatisfaction 与直查结果一致
        BigDecimal dbComm1Avg = jdbcTemplate.queryForObject("""
                SELECT AVG(e.overall_score)
                FROM service_evaluation e
                INNER JOIN service_order o ON e.order_id = o.id AND o.deleted = 0
                WHERE e.deleted = 0 AND o.community_id = 1 AND e.create_time >= ? AND e.create_time < ?
                """, BigDecimal.class, Timestamp.valueOf(monthStart), Timestamp.valueOf(nextMonthStart));
        JsonNode comm1ApiAvg = data01.get("kpi").get("avgSatisfaction");
        if (dbComm1Avg == null) {
            assertTrue(comm1ApiAvg.isNull());
        } else {
            assertEquals(dbComm1Avg.setScale(2, RoundingMode.HALF_UP),
                    comm1ApiAvg.decimalValue().setScale(2, RoundingMode.HALF_UP));
        }
    }

    @Test
    @DisplayName("3. elder01 无权访问业务运营看板返回 403")
    void elderShouldBeForbiddenFromBusinessDashboard() throws Exception {
        String elderToken = loginAndGetToken("elder01", "Yilin@2026");

        mockMvc.perform(get("/api/v1/dashboard/business")
                        .header("Authorization", "Bearer " + elderToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));
    }

    @Test
    @Transactional
    @DisplayName("4. 事务内验证环比增长率、多样本满意度均值与待办预览计算精度")
    void complexMetricsCalculationShouldBeExactWithinTransaction() throws Exception {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime monthStart = LocalDate.now().withDayOfMonth(1).atStartOfDay();
        LocalDateTime lastMonthDay = monthStart.minusDays(5);

        // 插入 2 条上月订单（属社区 2，用于验证上月非零时的环比计算）
        jdbcTemplate.update("""
                INSERT INTO service_order
                (order_no, community_id, elder_id, requester_user_id, service_item_id, appointment_date, appointment_slot,
                 service_address, contact_phone, total_amount, order_status, version, create_time, update_time, deleted)
                VALUES (?, 2, 2, 5, 5, ?, 'MORNING', '翠湖测试地址1', '13800000005', 130.00, 'COMPLETED', 0, ?, ?, 0)
                """, "ORD_TEST_LAST_01", lastMonthDay.toLocalDate(),
                Timestamp.valueOf(lastMonthDay), Timestamp.valueOf(lastMonthDay));
        jdbcTemplate.update("""
                INSERT INTO service_order
                (order_no, community_id, elder_id, requester_user_id, service_item_id, appointment_date, appointment_slot,
                 service_address, contact_phone, total_amount, order_status, version, create_time, update_time, deleted)
                VALUES (?, 2, 2, 5, 5, ?, 'AFTERNOON', '翠湖测试地址2', '13800000005', 130.00, 'EVALUATED', 0, ?, ?, 0)
                """, "ORD_TEST_LAST_02", lastMonthDay.toLocalDate(),
                Timestamp.valueOf(lastMonthDay), Timestamp.valueOf(lastMonthDay));

        // 插入 2 条本月社区 2 已评价订单（分别打 3 分与 4 分）以及 1 条最新待派单
        LocalDateTime evalTime = now.minusMinutes(10);
        jdbcTemplate.update("""
                INSERT INTO service_order
                (order_no, community_id, elder_id, requester_user_id, service_item_id, appointment_date, appointment_slot,
                 service_address, contact_phone, total_amount, order_status, version, create_time, update_time, deleted)
                VALUES (?, 2, 2, 5, 5, ?, 'MORNING', '翠湖测试地址3', '13800000005', 130.00, 'EVALUATED', 0, ?, ?, 0)
                """, "ORD_TEST_CUR_01", now.toLocalDate(),
                Timestamp.valueOf(evalTime), Timestamp.valueOf(evalTime));
        Long ordCur1 = jdbcTemplate.queryForObject(
                "SELECT id FROM service_order WHERE order_no = 'ORD_TEST_CUR_01'", Long.class);

        jdbcTemplate.update("""
                INSERT INTO service_order
                (order_no, community_id, elder_id, requester_user_id, service_item_id, appointment_date, appointment_slot,
                 service_address, contact_phone, total_amount, order_status, version, create_time, update_time, deleted)
                VALUES (?, 2, 2, 5, 5, ?, 'AFTERNOON', '翠湖测试地址4', '13800000005', 130.00, 'EVALUATED', 0, ?, ?, 0)
                """, "ORD_TEST_CUR_02", now.toLocalDate(),
                Timestamp.valueOf(evalTime), Timestamp.valueOf(evalTime));
        Long ordCur2 = jdbcTemplate.queryForObject(
                "SELECT id FROM service_order WHERE order_no = 'ORD_TEST_CUR_02'", Long.class);

        LocalDateTime futureCreate = now.plusSeconds(5);
        jdbcTemplate.update("""
                INSERT INTO service_order
                (order_no, community_id, elder_id, requester_user_id, service_item_id, appointment_date, appointment_slot,
                 service_address, contact_phone, total_amount, order_status, version, create_time, update_time, deleted)
                VALUES (?, 2, 2, 5, 5, ?, 'EVENING', '翠湖测试地址5', '13800000005', 130.00, 'PENDING_DISPATCH', 0, ?, ?, 0)
                """, "ORD_TEST_PEND_DISP", now.toLocalDate().plusDays(1),
                Timestamp.valueOf(futureCreate), Timestamp.valueOf(futureCreate));

        jdbcTemplate.update("""
                INSERT INTO service_evaluation
                (order_id, elder_id, staff_id, evaluator_user_id, overall_score, punctuality_score, attitude_score,
                 comment_text, create_time, update_time, deleted)
                VALUES (?, 2, 3, 5, 3, 3, 4, '测试评价3分', ?, ?, 0)
                """, ordCur1, Timestamp.valueOf(evalTime), Timestamp.valueOf(evalTime));
        jdbcTemplate.update("""
                INSERT INTO service_evaluation
                (order_id, elder_id, staff_id, evaluator_user_id, overall_score, punctuality_score, attitude_score,
                 comment_text, create_time, update_time, deleted)
                VALUES (?, 2, 3, 5, 4, 4, 5, '测试评价4分', ?, ?, 0)
                """, ordCur2, Timestamp.valueOf(evalTime), Timestamp.valueOf(evalTime));

        String staff02Token = loginAndGetToken("staff02", "Yilin@2026");
        MvcResult result = mockMvc.perform(get("/api/v1/dashboard/business")
                        .header("Authorization", "Bearer " + staff02Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pendingPreview.dispatches[0].orderNo").value("ORD_TEST_PEND_DISP"))
                .andReturn();

        JsonNode dataNode = objectMapper.readTree(result.getResponse().getContentAsString()).get("data");
        JsonNode kpi = dataNode.get("kpi");

        // 用 jdbcTemplate 计算期望环比与期望满意度并与接口比对
        LocalDateTime nextMonthStart = monthStart.plusMonths(1);
        Long curMonthCnt = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM service_order
                WHERE deleted = 0 AND community_id = 2 AND create_time >= ? AND create_time < ?
                """, Long.class, Timestamp.valueOf(monthStart), Timestamp.valueOf(nextMonthStart));
        Long lastMonthCnt = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM service_order
                WHERE deleted = 0 AND community_id = 2 AND create_time >= ? AND create_time < ?
                """, Long.class, Timestamp.valueOf(monthStart.minusMonths(1)), Timestamp.valueOf(monthStart));

        BigDecimal expectedGrowth = BigDecimal.valueOf(curMonthCnt - lastMonthCnt)
                .multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(lastMonthCnt), 1, RoundingMode.HALF_UP);
        assertEquals(expectedGrowth, kpi.get("orderGrowthRate").decimalValue().setScale(1, RoundingMode.HALF_UP));

        BigDecimal expectedAvg = jdbcTemplate.queryForObject("""
                SELECT AVG(e.overall_score)
                FROM service_evaluation e
                INNER JOIN service_order o ON e.order_id = o.id AND o.deleted = 0
                WHERE e.deleted = 0 AND o.community_id = 2 AND e.create_time >= ? AND e.create_time < ?
                """, BigDecimal.class, Timestamp.valueOf(monthStart), Timestamp.valueOf(nextMonthStart));
        assertEquals(expectedAvg.setScale(2, RoundingMode.HALF_UP),
                kpi.get("avgSatisfaction").decimalValue().setScale(2, RoundingMode.HALF_UP));

        // 验证 5 个满意度桶中 3 分与 4 分均至少有 1 条
        JsonNode dist = dataNode.get("satisfactionDistribution");
        assertEquals(5, dist.size());
        assertTrue(dist.get(2).get("count").asLong() >= 1);
        assertTrue(dist.get(3).get("count").asLong() >= 1);
    }

    private String loginAndGetToken(String username, String password) throws Exception {
        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("username", username, "password", password))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andReturn();
        JsonNode root = objectMapper.readTree(loginResult.getResponse().getContentAsString());
        return root.get("data").get("token").asText();
    }
}
