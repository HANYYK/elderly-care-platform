package com.yilin.elderlycare;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.hamcrest.Matchers.hasItem;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 任务13：家属绑定申请、社区审核、第一联系人切换与解绑集成测试（直连 MySQL 8，事务回滚）
 */
@SpringBootTest
@AutoConfigureMockMvc
class FamilyBindIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private SysUserMapper sysUserMapper;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    @Transactional
    @DisplayName("1. family01 申请绑定→PENDING→staff01 审核通过→APPROVED→family01 成功为该老人下单")
    void applyApproveAndPlaceOrderFullFlow() throws Exception {
        String adminToken = loginAndGetToken("admin", "Yilin@2026");
        String staff01Token = loginAndGetToken("staff01", "Yilin@2026");
        String family01Token = loginAndGetToken("family01", "Yilin@2026");

        // 在社区 1 新建一名老人档案并读取服务端生成的 elderCode
        ElderCreated created = createTestElder(adminToken, 1L, "绑定测试老人甲");

        // 1.1 family01 提交绑定申请 -> PENDING
        MvcResult applyRes = mockMvc.perform(post("/api/v1/family-bindings")
                        .header("Authorization", "Bearer " + family01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "elderCode", created.elderCode(),
                                "relationType", "SON",
                                "isPrimary", 1
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andReturn();
        long bindingId = readDataAsLong(applyRes);

        String statusAfterApply = jdbcTemplate.queryForObject(
                "SELECT bind_status FROM family_relation WHERE id = ?", String.class, bindingId);
        assertEquals("PENDING", statusAfterApply);

        // 1.2 重复申请同一老人 -> 409 CONFLICT
        mockMvc.perform(post("/api/v1/family-bindings")
                        .header("Authorization", "Bearer " + family01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "elderCode", created.elderCode(),
                                "relationType", "SON",
                                "isPrimary", 0
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409));

        // 1.3 我的绑定列表应包含该条 PENDING 记录
        mockMvc.perform(get("/api/v1/family-bindings/mine")
                        .header("Authorization", "Bearer " + family01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].elderCode", hasItem(created.elderCode())));

        // 1.4 staff01 审核通过 -> APPROVED
        mockMvc.perform(put("/api/v1/family-bindings/" + bindingId + "/review")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "pass", true,
                                "reviewRemark", "已核对家属关系，同意绑定"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        String statusAfterApprove = jdbcTemplate.queryForObject(
                "SELECT bind_status FROM family_relation WHERE id = ?", String.class, bindingId);
        assertEquals("APPROVED", statusAfterApprove);

        // 1.5 审核通过后 family01 立即为该老人预约下单成功 -> PENDING_REVIEW
        MvcResult orderRes = mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", "Bearer " + family01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "elderId", created.elderId(),
                                "serviceItemId", 1L,
                                "appointmentDate", LocalDate.now().plusDays(1).toString(),
                                "appointmentSlot", "MORNING",
                                "serviceAddress", "阳光花园测试地址",
                                "contactPhone", "13800000006",
                                "remark", "绑定通过后代约测试"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andReturn();
        long orderId = readDataAsLong(orderRes);

        String orderStatus = jdbcTemplate.queryForObject(
                "SELECT order_status FROM service_order WHERE id = ?", String.class, orderId);
        assertEquals("PENDING_REVIEW", orderStatus);
    }

    @Test
    @Transactional
    @DisplayName("2. 驳回未填备注返回 400；跨社区 DISPATCHER 审核返回 403；重复审核返回 409")
    void rejectValidationAndCrossCommunityBoundary() throws Exception {
        String adminToken = loginAndGetToken("admin", "Yilin@2026");
        String staff01Token = loginAndGetToken("staff01", "Yilin@2026");
        String staff02Token = loginAndGetToken("staff02", "Yilin@2026");
        String family01Token = loginAndGetToken("family01", "Yilin@2026");

        ElderCreated created = createTestElder(adminToken, 1L, "绑定测试老人乙");

        MvcResult applyRes = mockMvc.perform(post("/api/v1/family-bindings")
                        .header("Authorization", "Bearer " + family01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "elderCode", created.elderCode(),
                                "relationType", "OTHER"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        long bindingId = readDataAsLong(applyRes);

        // 2.1 staff02（社区2）越权审核社区 1 的申请 -> 403
        mockMvc.perform(put("/api/v1/family-bindings/" + bindingId + "/review")
                        .header("Authorization", "Bearer " + staff02Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "pass", true,
                                "reviewRemark", "越权审核"
                        ))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        // 2.2 驳回未填备注 -> 400
        mockMvc.perform(put("/api/v1/family-bindings/" + bindingId + "/review")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "pass", false,
                                "reviewRemark", "   "
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        // 2.3 填写备注驳回成功 -> REJECTED
        mockMvc.perform(put("/api/v1/family-bindings/" + bindingId + "/review")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "pass", false,
                                "reviewRemark", "亲属证明材料未核实"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        String rejectedStatus = jdbcTemplate.queryForObject(
                "SELECT bind_status FROM family_relation WHERE id = ?", String.class, bindingId);
        assertEquals("REJECTED", rejectedStatus);

        // 2.4 对非 PENDING 记录再次审核 -> 409
        mockMvc.perform(put("/api/v1/family-bindings/" + bindingId + "/review")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "pass", true,
                                "reviewRemark", "重复审核"
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409));
    }

    @Test
    @Transactional
    @DisplayName("3. 第一联系人唯一切换与解除绑定边界验证")
    void primaryContactUniquenessAndUnbindFlow() throws Exception {
        String staff01Token = loginAndGetToken("staff01", "Yilin@2026");
        String family01Token = loginAndGetToken("family01", "Yilin@2026");

        // 在事务内创建第二个家属账号 family_test_02（role_id=4 FAMILY）
        SysUser family2 = new SysUser();
        family2.setUsername("family_test_02");
        family2.setPasswordHash(passwordEncoder.encode("Yilin@2026"));
        family2.setRealName("周子琪");
        family2.setPhone("13966668888");
        family2.setGender(2);
        family2.setCommunityId(1L);
        family2.setUserType("FAMILY");
        family2.setStatus(1);
        sysUserMapper.insert(family2);
        jdbcTemplate.update("INSERT INTO sys_user_role (user_id, role_id) VALUES (?, ?)", family2.getId(), 4L);

        String family02Token = loginAndGetToken("family_test_02", "Yilin@2026");

        // 老人 1（ELD20260001）已有 family01 作为第一联系人(id=1, is_primary=1)
        MvcResult apply2 = mockMvc.perform(post("/api/v1/family-bindings")
                        .header("Authorization", "Bearer " + family02Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "elderCode", "ELD20260001",
                                "relationType", "DAUGHTER",
                                "isPrimary", 1
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        long binding2Id = readDataAsLong(apply2);

        // PENDING 状态不允许解除绑定 -> 409
        mockMvc.perform(delete("/api/v1/family-bindings/" + binding2Id)
                        .header("Authorization", "Bearer " + family02Token))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409));

        // 审核通过后，新记录成为第一联系人，原记录(id=1)自动清零
        mockMvc.perform(put("/api/v1/family-bindings/" + binding2Id + "/review")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "pass", true,
                                "reviewRemark", "更换第一联系人"
                        ))))
                .andExpect(status().isOk());

        Integer oldPrimary = jdbcTemplate.queryForObject(
                "SELECT is_primary FROM family_relation WHERE id = 1", Integer.class);
        Integer newPrimary = jdbcTemplate.queryForObject(
                "SELECT is_primary FROM family_relation WHERE id = ?", Integer.class, binding2Id);
        assertEquals(0, oldPrimary);
        assertEquals(1, newPrimary);

        // family01 越权解除 family02 的绑定 -> 403
        mockMvc.perform(delete("/api/v1/family-bindings/" + binding2Id)
                        .header("Authorization", "Bearer " + family01Token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        // family02 本人解除自己的 APPROVED 绑定 -> 200 且库中 deleted = 1
        mockMvc.perform(delete("/api/v1/family-bindings/" + binding2Id)
                        .header("Authorization", "Bearer " + family02Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        Integer deletedFlag = jdbcTemplate.queryForObject(
                "SELECT deleted FROM family_relation WHERE id = ?", Integer.class, binding2Id);
        assertEquals(1, deletedFlag);
    }

    private ElderCreated createTestElder(String adminToken, long communityId, String name) throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("communityId", communityId);
        payload.put("name", name);
        payload.put("gender", 1);
        payload.put("birthDate", "1945-06-01");
        payload.put("idCardMasked", "310101********9988");
        payload.put("phone", "13911112222");
        payload.put("address", "阳光社区测试楼101室");
        payload.put("livingStatus", "ALONE");
        payload.put("careLevel", "MILD");

        MvcResult createRes = mockMvc.perform(post("/api/v1/elders")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isOk())
                .andReturn();
        long elderId = readDataAsLong(createRes);

        MvcResult detailRes = mockMvc.perform(get("/api/v1/elders/" + elderId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();
        String elderCode = objectMapper.readTree(detailRes.getResponse().getContentAsString())
                .get("data").get("elderCode").asText();
        assertNotNull(elderCode);
        return new ElderCreated(elderId, elderCode);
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

    private long readDataAsLong(MvcResult result) throws Exception {
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
        return root.get("data").asLong();
    }

    private record ElderCreated(long elderId, String elderCode) {
    }
}
