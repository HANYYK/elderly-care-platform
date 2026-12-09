package com.yilin.elderlycare;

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

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 任务23：运营数据流式 CSV 导出集成测试（直连真实 MySQL 8）
 */
@SpringBootTest
@AutoConfigureMockMvc
class ExportIntegrationTest {

    private static final Pattern MOBILE_PHONE_PATTERN = Pattern.compile("(?<!\\d)1[3-9]\\d{9}(?!\\d)");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @Transactional
    @DisplayName("1. admin 导出老人档案 CSV 返回 200、text/csv、.csv 附件名及 UTF-8 BOM 头")
    void adminExportEldersShouldReturnCsvWithUtf8Bom() throws Exception {
        String adminToken = loginAndGetToken("admin", "Yilin@2026");

        MvcResult result = mockMvc.perform(get("/api/v1/elders/export")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", containsString("text/csv")))
                .andExpect(header().string("Content-Disposition", containsString(".csv")))
                .andReturn();

        byte[] bytes = result.getResponse().getContentAsByteArray();
        assertTrue(bytes.length >= 3, "导出响应字节长度应包含 UTF-8 BOM");
        assertEquals((byte) 0xEF, bytes[0]);
        assertEquals((byte) 0xBB, bytes[1]);
        assertEquals((byte) 0xBF, bytes[2]);

        String csvText = decodeCsvWithoutBom(bytes);
        List<List<String>> rows = parseRfc4180Csv(csvText);
        assertTrue(rows.size() >= 4, "应包含表头及 3 条初始化老人档案");
        assertEquals("档案编号", rows.get(0).get(0));
        assertEquals("联系电话(后四位)", rows.get(0).get(4));
    }

    @Test
    @Transactional
    @DisplayName("2. 含逗号、双引号与换行符的特殊字符字段经 RFC-4180 解析后还原一致")
    void specialCharactersShouldBeEscapedByRfc4180() throws Exception {
        String adminToken = loginAndGetToken("admin", "Yilin@2026");
        String specialName = "张,三\"测\"";
        String specialTags = "第一行\n第二行";

        Map<String, Object> createPayload = new LinkedHashMap<>();
        createPayload.put("communityId", 1L);
        createPayload.put("name", specialName);
        createPayload.put("gender", 1);
        createPayload.put("birthDate", "1947-03-10");
        createPayload.put("idCardMasked", "310101********9988");
        createPayload.put("phone", "13800008899");
        createPayload.put("address", "阳光社区测试路9号楼101室");
        createPayload.put("livingStatus", "ALONE");
        createPayload.put("careLevel", "MODERATE");
        createPayload.put("healthTags", specialTags);
        createPayload.put("emergencyContactName", "李四");
        createPayload.put("emergencyContactPhone", "13800007766");
        createPayload.put("status", 1);

        mockMvc.perform(post("/api/v1/elders")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createPayload)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        MvcResult exportRes = mockMvc.perform(get("/api/v1/elders/export")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();

        List<List<String>> rows = parseRfc4180Csv(decodeCsvWithoutBom(exportRes.getResponse().getContentAsByteArray()));
        List<String> matchedRow = rows.stream()
                .skip(1)
                .filter(row -> row.size() >= 13 && specialName.equals(row.get(1)))
                .findFirst()
                .orElse(null);

        assertNotNull(matchedRow, "导出 CSV 中应能解析出含逗号和双引号的姓名记录");
        assertEquals(specialName, matchedRow.get(1));
        assertEquals("****8899", matchedRow.get(4));
        assertEquals(specialTags, matchedRow.get(8));
        assertEquals("****7766", matchedRow.get(10));
    }

    @Test
    @Transactional
    @DisplayName("3. staff02 导出严格隔离社区 2 数据；空绑定家属导出不报错；非法订单状态先拦截返回 400")
    void staffIsolationEmptyFamilyGuardAndPreValidationShouldHold() throws Exception {
        String staff02Token = loginAndGetToken("staff02", "Yilin@2026");
        String family01Token = loginAndGetToken("family01", "Yilin@2026");

        MvcResult elderExportRes = mockMvc.perform(get("/api/v1/elders/export")
                        .header("Authorization", "Bearer " + staff02Token))
                .andExpect(status().isOk())
                .andReturn();
        String elderCsv = decodeCsvWithoutBom(elderExportRes.getResponse().getContentAsByteArray());
        assertTrue(elderCsv.contains("ELD20260002"), "staff02 应导出社区 2 老人 ELD20260002");
        assertFalse(elderCsv.contains("ELD20260001"), "staff02 不应导出社区 1 老人 ELD20260001");
        assertFalse(elderCsv.contains("ELD20260003"), "staff02 不应导出社区 1 老人 ELD20260003");

        MvcResult orderExportRes = mockMvc.perform(get("/api/v1/orders/export")
                        .header("Authorization", "Bearer " + staff02Token))
                .andExpect(status().isOk())
                .andReturn();
        String orderCsv = decodeCsvWithoutBom(orderExportRes.getResponse().getContentAsByteArray());
        assertTrue(orderCsv.contains("ORD202612090002"), "staff02 应导出社区 2 订单 ORD202612090002");
        assertFalse(orderCsv.contains("ORD202612070001"), "staff02 不应导出社区 1 订单 ORD202612070001");

        // 将 family01 的绑定记录临时逻辑删除，验证空 elderIds 不会触发 SQL IN () 500
        jdbcTemplate.update("UPDATE family_relation SET deleted = 1 WHERE family_user_id = 6");
        MvcResult emptyFamilyRes = mockMvc.perform(get("/api/v1/elders/export")
                        .header("Authorization", "Bearer " + family01Token))
                .andExpect(status().isOk())
                .andReturn();
        List<List<String>> emptyRows = parseRfc4180Csv(
                decodeCsvWithoutBom(emptyFamilyRes.getResponse().getContentAsByteArray()));
        assertEquals(1, emptyRows.size(), "无绑定老人的家属导出应仅输出表头行");

        // 参数校验应在写入 CSV 响应头前执行，非法状态返回 JSON 400
        mockMvc.perform(get("/api/v1/orders/export")
                        .param("orderStatus", "INVALID_STATUS")
                        .header("Authorization", "Bearer " + staff02Token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
    }

    @Test
    @Transactional
    @DisplayName("4. 老人与订单导出均不得包含完整11位手机号及身份证号字段")
    void exportedCsvMustMaskPhonesAndExcludeIdCards() throws Exception {
        String adminToken = loginAndGetToken("admin", "Yilin@2026");

        MvcResult elderRes = mockMvc.perform(get("/api/v1/elders/export")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();
        String elderCsv = decodeCsvWithoutBom(elderRes.getResponse().getContentAsByteArray());

        assertFalse(MOBILE_PHONE_PATTERN.matcher(elderCsv).find(), "老人导出不应包含完整11位手机号");
        assertFalse(elderCsv.contains("13800000004"));
        assertFalse(elderCsv.contains("13800000005"));
        assertFalse(elderCsv.contains("13800000006"));
        assertFalse(elderCsv.contains("13800000009"));
        assertFalse(elderCsv.contains("310101"), "老人导出不应包含证件号列或证件号前缀");
        assertTrue(elderCsv.contains("****0004"));
        assertTrue(elderCsv.contains("****0006"));

        MvcResult orderRes = mockMvc.perform(get("/api/v1/orders/export")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();
        String orderCsv = decodeCsvWithoutBom(orderRes.getResponse().getContentAsByteArray());

        assertFalse(MOBILE_PHONE_PATTERN.matcher(orderCsv).find(), "订单导出不应包含完整11位手机号");
        assertFalse(orderCsv.contains("13800000004"));
        assertFalse(orderCsv.contains("13800000005"));
        assertFalse(orderCsv.contains("13800000006"));
        assertFalse(orderCsv.contains("13800000009"));
        assertFalse(orderCsv.contains("310101"), "订单导出不应包含证件号信息");
        assertTrue(orderCsv.contains("****0004"));
        assertTrue(orderCsv.contains("****0006"));
    }

    private String decodeCsvWithoutBom(byte[] bytes) {
        int offset = (bytes.length >= 3
                && bytes[0] == (byte) 0xEF
                && bytes[1] == (byte) 0xBB
                && bytes[2] == (byte) 0xBF) ? 3 : 0;
        return new String(bytes, offset, bytes.length - offset, StandardCharsets.UTF_8);
    }

    /**
     * 标准 RFC-4180 CSV 状态机解析器（用于验证转义逗号、双引号及跨行字段可完整还原）
     */
    private List<List<String>> parseRfc4180Csv(String content) {
        List<List<String>> rows = new ArrayList<>();
        List<String> currentRow = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean inQuotes = false;
        int i = 0;
        int len = content.length();

        while (i < len) {
            char ch = content.charAt(i);
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < len && content.charAt(i + 1) == '"') {
                        cell.append('"');
                        i += 2;
                        continue;
                    }
                    inQuotes = false;
                } else {
                    cell.append(ch);
                }
            } else {
                if (ch == '"') {
                    inQuotes = true;
                } else if (ch == ',') {
                    currentRow.add(cell.toString());
                    cell.setLength(0);
                } else if (ch == '\r') {
                    if (i + 1 < len && content.charAt(i + 1) == '\n') {
                        i++;
                    }
                    currentRow.add(cell.toString());
                    rows.add(currentRow);
                    currentRow = new ArrayList<>();
                    cell.setLength(0);
                } else if (ch == '\n') {
                    currentRow.add(cell.toString());
                    rows.add(currentRow);
                    currentRow = new ArrayList<>();
                    cell.setLength(0);
                } else {
                    cell.append(ch);
                }
            }
            i++;
        }
        if (cell.length() > 0 || !currentRow.isEmpty()) {
            currentRow.add(cell.toString());
            rows.add(currentRow);
        }
        return rows;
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
