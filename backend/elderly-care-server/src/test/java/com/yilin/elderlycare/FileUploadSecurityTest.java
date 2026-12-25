package com.yilin.elderlycare;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yilin.elderlycare.common.constant.OrderStatus;
import com.yilin.elderlycare.module.file.controller.FileController;
import com.yilin.elderlycare.module.file.entity.SysFileUpload;
import com.yilin.elderlycare.module.file.mapper.SysFileUploadMapper;
import com.yilin.elderlycare.module.file.service.FileStorageService;
import com.yilin.elderlycare.module.order.entity.OrderDispatch;
import com.yilin.elderlycare.module.order.entity.ServiceOrder;
import com.yilin.elderlycare.module.order.mapper.OrderDispatchMapper;
import com.yilin.elderlycare.module.order.mapper.ServiceOrderMapper;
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

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 任务28：文件上传安全校验、鉴权读取与签到凭证集成测试（直连 MySQL 8，事务自动回滚）
 */
@SpringBootTest
@AutoConfigureMockMvc
class FileUploadSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private FileStorageService fileStorageService;

    @Autowired
    private FileController fileController;

    @Autowired
    private SysFileUploadMapper sysFileUploadMapper;

    @Autowired
    private ServiceOrderMapper serviceOrderMapper;

    @Autowired
    private OrderDispatchMapper orderDispatchMapper;

    private final List<Path> createdFiles = new ArrayList<>();

    @AfterEach
    void cleanupUploadedTestFiles() {
        for (Path p : createdFiles) {
            try {
                Files.deleteIfExists(p);
            } catch (Exception ignored) {
                // 测试临时文件清理兜底
            }
        }
        createdFiles.clear();
    }

    @Test
    @Transactional
    @DisplayName("1. 上传真实 jpg 成功返回 fileKey；伪造 jpg/svg/超5MB 均返回 400；路径穿越文件名被服务端安全重写")
    void uploadValidationAndPathTraversalGuards() throws Exception {
        String worker01Token = loginAndGetToken("worker01", "Yilin@2026");
        byte[] realJpgBytes = createRealImageBytes("jpg");

        // 1) 上传真实 .jpg 图片 → 200 返回 fileKey
        MockMultipartFile validJpg = new MockMultipartFile("file", "checkin.jpg", "image/jpeg", realJpgBytes);
        MvcResult okRes = mockMvc.perform(multipart("/api/v1/files/upload")
                        .file(validJpg)
                        .header("Authorization", "Bearer " + worker01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andReturn();
        String fileKey = extractFileKey(okRes);
        assertTrue(fileKey.matches("^[0-9a-f]{32}$"), "fileKey 应为不可枚举的 32 位 UUID");
        Path storedValid = fileStorageService.locateStoredFile(fileKey);
        assertNotNull(storedValid, "上传后的文件应真实落盘");
        createdFiles.add(storedValid);
        assertTrue(storedValid.startsWith(fileStorageService.resolveUploadRoot()), "落盘路径必须在 uploadDir 之内");

        // 校验上传者归属已持久化至 sys_file_upload（非内存态）
        SysFileUpload savedMeta = sysFileUploadMapper.selectOne(
                new LambdaQueryWrapper<SysFileUpload>().eq(SysFileUpload::getFileKey, fileKey).last("LIMIT 1"));
        assertNotNull(savedMeta, "上传记录必须持久化写入 sys_file_upload 表");
        assertEquals(7L, savedMeta.getUploaderUserId(), "uploader_user_id 应精确记录为 worker01(id=7)");
        assertFalse(savedMeta.getRelativePath().contains(".."), "相对路径不得包含路径穿越片段");

        // 未绑定订单前：上传者本人可读 200，非上传者(elder02)读 403
        String elder02Token = loginAndGetToken("elder02", "Yilin@2026");
        mockMvc.perform(get("/api/v1/files/{key}", fileKey)
                        .header("Authorization", "Bearer " + worker01Token))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/files/{key}", fileKey)
                        .header("Authorization", "Bearer " + elder02Token))
                .andExpect(status().isForbidden());

        // 2) 上传 .txt 改名为 .jpg（内容非图片）→ 400
        MockMultipartFile fakeJpg = new MockMultipartFile(
                "file", "fake.jpg", "image/jpeg", "this is plain text not jpeg".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/api/v1/files/upload")
                        .file(fakeJpg)
                        .header("Authorization", "Bearer " + worker01Token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        // 3) 上传 .svg → 400
        MockMultipartFile svgFile = new MockMultipartFile(
                "file", "xss.svg", "image/svg+xml",
                "<svg xmlns='http://www.w3.org/2000/svg'><script>alert(1)</script></svg>".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/api/v1/files/upload")
                        .file(svgFile)
                        .header("Authorization", "Bearer " + worker01Token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        // 4) 上传超过 5MB → 400
        byte[] oversized = new byte[(int) FileStorageService.MAX_FILE_SIZE_BYTES + 1024];
        System.arraycopy(realJpgBytes, 0, oversized, 0, Math.min(realJpgBytes.length, oversized.length));
        MockMultipartFile bigFile = new MockMultipartFile("file", "oversized.jpg", "image/jpeg", oversized);
        mockMvc.perform(multipart("/api/v1/files/upload")
                        .file(bigFile)
                        .header("Authorization", "Bearer " + worker01Token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        // 5) 文件名传 ../../evil.jpg → 服务端生成 UUID 文件名不含路径成分，落盘仍在 uploadDir 内
        MockMultipartFile traversalFile = new MockMultipartFile("file", "../../evil.jpg", "image/jpeg", realJpgBytes);
        MvcResult traversalRes = mockMvc.perform(multipart("/api/v1/files/upload")
                        .file(traversalFile)
                        .header("Authorization", "Bearer " + worker01Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andReturn();
        String safeKey = extractFileKey(traversalRes);
        assertFalse(safeKey.contains("..") || safeKey.contains("/") || safeKey.contains("\\") || safeKey.contains("evil"));
        Path storedSafe = fileStorageService.locateStoredFile(safeKey);
        assertNotNull(storedSafe);
        createdFiles.add(storedSafe);
        assertTrue(storedSafe.normalize().startsWith(fileStorageService.resolveUploadRoot()),
                "路径穿越攻击文件名必须被忽略，最终文件严格落在 uploadDir 内");
        assertFalse(storedSafe.getFileName().toString().contains("evil"));
    }

    @Test
    @Transactional
    @DisplayName("2. 签到不传照片400、经纬度越界400；签到成功后未登录401、elder02越权403、所属老人/家属/本社区DISPATCHER可200读取")
    void checkInProofValidationAndAuthorizedFileAccess() throws Exception {
        String worker01Token = loginAndGetToken("worker01", "Yilin@2026");
        String elder01Token = loginAndGetToken("elder01", "Yilin@2026");
        String elder02Token = loginAndGetToken("elder02", "Yilin@2026");
        String family01Token = loginAndGetToken("family01", "Yilin@2026");
        String staff01Token = loginAndGetToken("staff01", "Yilin@2026");
        String staff02Token = loginAndGetToken("staff02", "Yilin@2026");

        // 构造一条已由 worker01(staff_id=1) 接单的社区1老人1(elder01)订单，用于验证签到与图片访问权限
        ServiceOrder order = new ServiceOrder();
        order.setOrderNo("ORD_PROOF_TEST_01");
        order.setCommunityId(1L);
        order.setElderId(1L);
        order.setRequesterUserId(6L);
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
        dispatch.setDispatcherUserId(2L);
        dispatch.setRecommendScore(new BigDecimal("96.00"));
        dispatch.setDispatchStatus("ACCEPTED");
        dispatch.setDispatchedAt(LocalDateTime.now().minusMinutes(20));
        dispatch.setRespondedAt(LocalDateTime.now().minusMinutes(10));
        orderDispatchMapper.insert(dispatch);

        // 1) 签到不传照片 → 400
        mockMvc.perform(post("/api/v1/orders/{id}/execution/check-in", order.getId())
                        .header("Authorization", "Bearer " + worker01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message", containsString("请上传签到照片")));

        // 上传真实照片
        byte[] jpgBytes = createRealImageBytes("jpg");
        MvcResult uploadRes = mockMvc.perform(multipart("/api/v1/files/upload")
                        .file(new MockMultipartFile("file", "proof.jpg", "image/jpeg", jpgBytes))
                        .header("Authorization", "Bearer " + worker01Token))
                .andExpect(status().isOk())
                .andReturn();
        String fileKey = extractFileKey(uploadRes);
        Path stored = fileStorageService.locateStoredFile(fileKey);
        assertNotNull(stored);
        createdFiles.add(stored);

        // 2) 经纬度越界 → 400
        mockMvc.perform(post("/api/v1/orders/{id}/execution/check-in", order.getId())
                        .header("Authorization", "Bearer " + worker01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "checkInPhotoKey", fileKey,
                                "lng", 200.123,
                                "lat", 31.2304
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        // 3) 传入合法照片与经纬度签到成功，字段落库并返回
        mockMvc.perform(post("/api/v1/orders/{id}/execution/check-in", order.getId())
                        .header("Authorization", "Bearer " + worker01Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "checkInPhotoKey", fileKey,
                                "lng", 121.473701,
                                "lat", 31.230416
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.checkInPhotoKey").value(fileKey))
                .andExpect(jsonPath("$.data.checkInPhotoUrl").value("/api/v1/files/" + fileKey))
                .andExpect(jsonPath("$.data.checkInLng").value(121.473701))
                .andExpect(jsonPath("$.data.checkInLat").value(31.230416));

        // 校验签到后 sys_file_upload.biz_id 已持久化回填为该订单 ID
        SysFileUpload boundMeta = sysFileUploadMapper.selectOne(
                new LambdaQueryWrapper<SysFileUpload>().eq(SysFileUpload::getFileKey, fileKey).last("LIMIT 1"));
        assertNotNull(boundMeta);
        assertEquals(order.getId(), boundMeta.getBizId(), "签到成功后 sys_file_upload.biz_id 应回填为订单 ID");

        // 4) 未登录访问 /api/v1/files/{key} → 401
        mockMvc.perform(get("/api/v1/files/{key}", fileKey))
                .andExpect(status().isUnauthorized());

        // 5) elder02（非订单所属老人）与 staff02（跨社区）访问 → 403
        mockMvc.perform(get("/api/v1/files/{key}", fileKey)
                        .header("Authorization", "Bearer " + elder02Token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        mockMvc.perform(get("/api/v1/files/{key}", fileKey)
                        .header("Authorization", "Bearer " + staff02Token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        // 6) 订单关联的 elder01、family01、本社区 staff01 均可正常读取真实图片字节
        for (String token : List.of(elder01Token, family01Token, staff01Token)) {
            MvcResult imgRes = mockMvc.perform(get("/api/v1/files/{key}", fileKey)
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andReturn();
            assertEquals("image/jpeg", imgRes.getResponse().getContentType());
            assertTrue(imgRes.getResponse().getContentAsByteArray().length > 100);
        }
    }

    @Test
    @Transactional
    @DisplayName("3. 上传限流窗口在过期后可被清理，避免空闲条目长期驻留内存")
    void expiredUploadRateLimitEntriesShouldBeEvicted() throws Exception {
        String worker01Token = loginAndGetToken("worker01", "Yilin@2026");
        byte[] jpgBytes = createRealImageBytes("jpg");

        MvcResult uploadRes = mockMvc.perform(multipart("/api/v1/files/upload")
                        .file(new MockMultipartFile("file", "rate-clean.jpg", "image/jpeg", jpgBytes))
                        .header("Authorization", "Bearer " + worker01Token))
                .andExpect(status().isOk())
                .andReturn();
        String fileKey = extractFileKey(uploadRes);
        Path stored = fileStorageService.locateStoredFile(fileKey);
        if (stored != null) {
            createdFiles.add(stored);
        }

        assertTrue(fileController.getUploadWindowSize() >= 1, "上传后限流 Map 应记录当前用户窗口");
        long futureSec = java.time.Instant.now().getEpochSecond() + 120L;
        int removed = fileController.evictExpiredUploadWindows(futureSec);
        assertTrue(removed >= 1, "窗口过期后应成功清理空闲用户条目");
        assertEquals(0, fileController.getUploadWindowSize(), "全部过期条目应被移除");
    }

    private String extractFileKey(MvcResult result) throws Exception {
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        return root.path("data").path("fileKey").asText();
    }

    private byte[] createRealImageBytes(String format) throws Exception {
        BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(new Color(15, 118, 110));
        g.fillRect(0, 0, 16, 16);
        g.dispose();
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(img, format, baos));
        return baos.toByteArray();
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
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data")
                .path("token")
                .asText();
    }
}
