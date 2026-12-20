package com.yilin.elderlycare;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yilin.elderlycare.module.elder.entity.ElderProfile;
import com.yilin.elderlycare.module.elder.mapper.ElderProfileMapper;
import com.yilin.elderlycare.module.file.service.FileStorageService;
import com.yilin.elderlycare.module.staff.entity.ServiceStaff;
import com.yilin.elderlycare.module.staff.mapper.ServiceStaffMapper;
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
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 任务42：登录账号与老人档案 / 服务人员档案绑定、解绑及业务闭环集成测试
 */
@SpringBootTest
@AutoConfigureMockMvc
class AccountProfileBindingIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ElderProfileMapper elderProfileMapper;

    @Autowired
    private ServiceStaffMapper serviceStaffMapper;

    @Autowired
    private FileStorageService fileStorageService;

    private final List<Path> createdFiles = new ArrayList<>();

    @AfterEach
    void cleanupFiles() {
        for (Path p : createdFiles) {
            try {
                Files.deleteIfExists(p);
            } catch (Exception ignored) {
                // ignore
            }
        }
        createdFiles.clear();
    }

    @Test
    @Transactional
    @DisplayName("1. 调度员建 ELDER 账号 → 绑老人档案 → 下单与紧急求助成功 → clearUserId 解绑生效")
    void createElderUserBindProfileBookAndUnbindShouldWork() throws Exception {
        String staff01Token = loginAndGetToken("staff01", "Yilin@2026");
        long elderRoleId = findRoleIdByCode(staff01Token, "ELDER");

        // 1. 调度员新建 ELDER 登录账号
        MvcResult createUserRes = mockMvc.perform(post("/api/v1/system/users")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "elder_bind_t42",
                                "password", "Test@2026",
                                "realName", "李明德",
                                "phone", "13910004201",
                                "gender", 1,
                                "communityId", 1L,
                                "userType", "ELDER",
                                "roleIds", List.of(elderRoleId)
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andReturn();
        long newElderUserId = readDataLong(createUserRes);

        // 2. 创建老人档案并直接绑定该 ELDER 账号
        Map<String, Object> elderReq = new LinkedHashMap<>();
        elderReq.put("userId", newElderUserId);
        elderReq.put("name", "李明德");
        elderReq.put("gender", 1);
        elderReq.put("birthDate", "1946-05-12");
        elderReq.put("phone", "13910004201");
        elderReq.put("address", "阳光社区测试楼2号102室");
        elderReq.put("livingStatus", "ALONE");
        elderReq.put("careLevel", "SELF_CARE");
        elderReq.put("status", 1);

        MvcResult createElderRes = mockMvc.perform(post("/api/v1/elders")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(elderReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andReturn();
        long elderProfileId = readDataLong(createElderRes);

        ElderProfile savedElder = elderProfileMapper.selectById(elderProfileId);
        assertNotNull(savedElder);
        assertEquals(newElderUserId, savedElder.getUserId());

        // 3. 新老人账号登录，可查本人档案、提交预约、发起紧急求助
        String newElderToken = loginAndGetToken("elder_bind_t42", "Test@2026");

        mockMvc.perform(get("/api/v1/elders")
                        .header("Authorization", "Bearer " + newElderToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].id").value(elderProfileId));

        mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", "Bearer " + newElderToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "elderId", elderProfileId,
                                "serviceItemId", 1L,
                                "appointmentDate", LocalDate.now().plusDays(2).toString(),
                                "appointmentSlot", "MORNING",
                                "serviceAddress", "阳光社区测试楼2号102室",
                                "contactPhone", "13910004201"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        mockMvc.perform(post("/api/v1/emergencies")
                        .header("Authorization", "Bearer " + newElderToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "elderId", elderProfileId,
                                "eventType", "DISCOMFORT",
                                "severityLevel", "MEDIUM",
                                "locationText", "阳光社区测试楼2号102室客厅",
                                "description", "测试新绑定老人账号上报紧急求助"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        // 4. 通过 clearUserId=true 显式解绑登录账号，确认数据库 user_id 置空
        Map<String, Object> unbindReq = new LinkedHashMap<>();
        unbindReq.put("userId", null);
        unbindReq.put("clearUserId", true);
        unbindReq.put("name", "李明德");
        unbindReq.put("gender", 1);
        unbindReq.put("phone", "13910004201");
        unbindReq.put("address", "阳光社区测试楼2号102室");
        unbindReq.put("livingStatus", "ALONE");
        unbindReq.put("careLevel", "SELF_CARE");
        unbindReq.put("status", 1);

        mockMvc.perform(put("/api/v1/elders/" + elderProfileId)
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(unbindReq)))
                .andExpect(status().isOk());

        ElderProfile unbound = elderProfileMapper.selectById(elderProfileId);
        assertNull(unbound.getUserId());
    }

    @Test
    @Transactional
    @DisplayName("2. 调度员建 WORKER 账号 → 绑服务人员档案 → 排班派单 → 新人员接单出发签到闭环成功")
    void createWorkerUserBindStaffAndExecuteOrderShouldWork() throws Exception {
        String staff01Token = loginAndGetToken("staff01", "Yilin@2026");
        long workerRoleId = findRoleIdByCode(staff01Token, "WORKER");

        // 1. 新建 WORKER 登录账号
        MvcResult createUserRes = mockMvc.perform(post("/api/v1/system/users")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "worker_bind_t42",
                                "password", "Test@2026",
                                "realName", "张小芳",
                                "phone", "13910004202",
                                "gender", 2,
                                "communityId", 1L,
                                "userType", "WORKER",
                                "roleIds", List.of(workerRoleId)
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        long newWorkerUserId = readDataLong(createUserRes);

        // 2. 新建服务人员档案并绑定该 WORKER 账号
        MvcResult createStaffRes = mockMvc.perform(post("/api/v1/staff")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "userId", newWorkerUserId,
                                "staffName", "张小芳",
                                "phone", "13910004202",
                                "gender", 2,
                                "jobTitle", "养老护理员",
                                "workYears", 3,
                                "serviceStatus", "ACTIVE"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        long staffId = readDataLong(createStaffRes);

        ServiceStaff savedStaff = serviceStaffMapper.selectById(staffId);
        assertNotNull(savedStaff);
        assertEquals(newWorkerUserId, savedStaff.getUserId());

        // 3. 给该服务人员排班并派一笔新单
        String targetDate = LocalDate.now().plusDays(3).toString();
        MvcResult schedRes = mockMvc.perform(post("/api/v1/staff/schedules")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "staffId", staffId,
                                "workDate", targetDate,
                                "shiftSlot", "AFTERNOON",
                                "maxOrders", 2
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        long scheduleId = readDataLong(schedRes);

        String elder01Token = loginAndGetToken("elder01", "Yilin@2026");
        MvcResult orderRes = mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", "Bearer " + elder01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "elderId", 1L,
                                "serviceItemId", 6L,
                                "appointmentDate", targetDate,
                                "appointmentSlot", "AFTERNOON",
                                "serviceAddress", "阳光花园1号楼101室",
                                "contactPhone", "13800000004"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        long orderId = readDataLong(orderRes);

        mockMvc.perform(put("/api/v1/orders/" + orderId + "/review")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("reviewPass", true))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/orders/" + orderId + "/dispatch")
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "staffId", staffId,
                                "scheduleId", scheduleId
                        ))))
                .andExpect(status().isOk());

        // 4. 新 WORKER 登录，成功接单、出发并拍照签到
        String newWorkerToken = loginAndGetToken("worker_bind_t42", "Test@2026");

        mockMvc.perform(post("/api/v1/orders/" + orderId + "/dispatch/accept")
                        .header("Authorization", "Bearer " + newWorkerToken))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/orders/" + orderId + "/depart")
                        .header("Authorization", "Bearer " + newWorkerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk());

        String photoKey = uploadPng(newWorkerToken);
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/execution/check-in")
                        .header("Authorization", "Bearer " + newWorkerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("checkInPhotoKey", photoKey))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.staffId").value(staffId));

        // 5. 不传 clearUserId 局部更新仍保留 userId；传 clearUserId=true 显式解绑
        mockMvc.perform(put("/api/v1/staff/" + staffId)
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "staffName", "张小芳",
                                "phone", "13910004202",
                                "jobTitle", "高级护理员"
                        ))))
                .andExpect(status().isOk());
        assertEquals(newWorkerUserId, serviceStaffMapper.selectById(staffId).getUserId());

        Map<String, Object> unbindStaffReq = new LinkedHashMap<>();
        unbindStaffReq.put("userId", null);
        unbindStaffReq.put("clearUserId", true);
        unbindStaffReq.put("staffName", "张小芳");
        unbindStaffReq.put("phone", "13910004202");
        unbindStaffReq.put("jobTitle", "高级护理员");
        mockMvc.perform(put("/api/v1/staff/" + staffId)
                        .header("Authorization", "Bearer " + staff01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(unbindStaffReq)))
                .andExpect(status().isOk());
        assertNull(serviceStaffMapper.selectById(staffId).getUserId());
    }

    private long findRoleIdByCode(String token, String roleCode) throws Exception {
        MvcResult res = mockMvc.perform(get("/api/v1/system/roles")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode arr = objectMapper.readTree(res.getResponse().getContentAsString()).path("data");
        for (JsonNode item : arr) {
            if (roleCode.equals(item.path("roleCode").asText())) {
                return item.path("id").asLong();
            }
        }
        throw new IllegalStateException("Role not found: " + roleCode);
    }

    private String uploadPng(String token) throws Exception {
        BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.CYAN);
        g.fillRect(0, 0, 16, 16);
        g.dispose();
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "png", baos);

        MockMultipartFile file = new MockMultipartFile(
                "file", "checkin.png", "image/png", baos.toByteArray());
        MvcResult res = mockMvc.perform(multipart("/api/v1/files/upload")
                        .file(file)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        String fileKey = objectMapper.readTree(res.getResponse().getContentAsString())
                .path("data").path("fileKey").asText();
        Path stored = fileStorageService.locateStoredFile(fileKey);
        if (stored != null) {
            createdFiles.add(stored);
        }
        return fileKey;
    }

    private long readDataLong(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString()).path("data").asLong();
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
