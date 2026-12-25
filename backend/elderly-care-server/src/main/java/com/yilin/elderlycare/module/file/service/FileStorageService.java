package com.yilin.elderlycare.module.file.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yilin.elderlycare.common.api.ResultCode;
import com.yilin.elderlycare.common.constant.RoleCode;
import com.yilin.elderlycare.common.exception.BusinessException;
import com.yilin.elderlycare.common.security.SecurityScopeUtils;
import com.yilin.elderlycare.module.file.config.FileStorageProperties;
import com.yilin.elderlycare.module.file.dto.FileUploadResponse;
import com.yilin.elderlycare.module.file.entity.SysFileUpload;
import com.yilin.elderlycare.module.file.mapper.SysFileUploadMapper;
import com.yilin.elderlycare.module.order.entity.ServiceExecutionRecord;
import com.yilin.elderlycare.module.order.entity.ServiceOrder;
import com.yilin.elderlycare.module.order.mapper.ServiceExecutionRecordMapper;
import com.yilin.elderlycare.module.order.mapper.ServiceOrderMapper;
import com.yilin.elderlycare.module.staff.entity.ServiceStaff;
import com.yilin.elderlycare.module.staff.mapper.ServiceStaffMapper;
import com.yilin.elderlycare.security.LoginUser;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * 本地安全文件存储与鉴权读取服务（禁止静态目录裸暴露）
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FileStorageService {

    public static final long MAX_FILE_SIZE_BYTES = 5L * 1024 * 1024;
    public static final String FILE_URL_PREFIX = "/api/v1/files/";
    private static final int MAX_IMAGE_DIMENSION = 4096;
    private static final long MAX_IMAGE_PIXELS = 16_000_000L;

    private static final Set<String> ALLOWED_EXTENSIONS = Set.of("jpg", "jpeg", "png", "webp");
    private static final Set<String> ALLOWED_IMAGEIO_FORMATS = Set.of("jpeg", "jpg", "png", "webp");
    private static final Pattern UUID_KEY_PATTERN = Pattern.compile("^[0-9a-f]{32}$");
    private static final Pattern DATE_DIR_PATTERN = Pattern.compile("^\\d{8}$");
    private static final DateTimeFormatter DATE_DIR_FMT = DateTimeFormatter.BASIC_ISO_DATE;
    private static final String BIZ_TYPE_CHECKIN = "EXECUTION_CHECKIN";

    private final FileStorageProperties properties;
    private final SysFileUploadMapper sysFileUploadMapper;
    private final ServiceExecutionRecordMapper executionRecordMapper;
    private final ServiceOrderMapper serviceOrderMapper;
    private final ServiceStaffMapper serviceStaffMapper;

    public FileUploadResponse uploadImage(MultipartFile file, LoginUser loginUser) {
        if (loginUser == null || loginUser.getUserId() == null) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, "请先登录后再上传文件");
        }
        if (file == null || file.isEmpty()) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "上传文件不能为空");
        }
        if (file.getSize() > MAX_FILE_SIZE_BYTES) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "上传文件大小不能超过 5MB");
        }

        // 仅提取原始文件名的纯扩展名，绝不使用客户端文件名落盘（防 ../ 路径穿越）
        String ext = extractAllowedExtension(file.getOriginalFilename());

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException ex) {
            log.error("读取上传文件字节失败", ex);
            throw new BusinessException(ResultCode.BAD_REQUEST, "读取上传文件失败");
        }
        if (bytes.length == 0 || bytes.length > MAX_FILE_SIZE_BYTES) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "上传文件大小非法（上限 5MB）");
        }

        // 真实图片格式校验（双白名单第二道防线：拒绝文本改名、SVG 等非真实位图）
        validateRealImageContent(bytes, ext);

        String fileKey = UUID.randomUUID().toString().replace("-", "");
        String dateDirName = LocalDate.now().format(DATE_DIR_FMT);
        Path uploadRoot = resolveUploadRoot();
        Path targetDir = uploadRoot.resolve(dateDirName).normalize();
        Path targetFile = targetDir.resolve(fileKey + "." + ext).normalize();

        // 强制断言规范化后的最终路径仍在 uploadDir 之下
        if (!targetDir.startsWith(uploadRoot) || !targetFile.startsWith(uploadRoot)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "非法存储路径");
        }

        try {
            Files.createDirectories(targetDir);
            Files.write(targetFile, bytes);
        } catch (IOException ex) {
            log.error("保存上传图片失败: {}", targetFile, ex);
            throw new BusinessException(ResultCode.INTERNAL_ERROR, "保存上传文件失败");
        }

        // 将文件元数据与上传者归属持久化落库（若落库失败立即清理磁盘文件防止孤儿文件泄漏）
        SysFileUpload uploadRecord = new SysFileUpload();
        uploadRecord.setFileKey(fileKey);
        uploadRecord.setUploaderUserId(loginUser.getUserId());
        uploadRecord.setRelativePath(dateDirName + "/" + fileKey + "." + ext);
        uploadRecord.setContentType(resolveContentType(ext));
        uploadRecord.setFileSize((long) bytes.length);
        uploadRecord.setBizType(BIZ_TYPE_CHECKIN);
        try {
            sysFileUploadMapper.insert(uploadRecord);
        } catch (Exception ex) {
            try {
                Files.deleteIfExists(targetFile);
            } catch (IOException cleanupEx) {
                log.warn("清理落盘失败文件异常: {}", targetFile, cleanupEx);
            }
            throw ex;
        }

        return new FileUploadResponse(fileKey);
    }

    /**
     * 校验用户权限后加载图片文件（未登录由 Security 拦截 401，无权访问抛 403）
     */
    public AuthorizedFile loadAuthorizedFile(String fileKey, LoginUser loginUser) {
        if (loginUser == null || loginUser.getUserId() == null) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, "请先登录");
        }
        String normalizedKey = normalizeAndValidateFileKey(fileKey);
        Path filePath = locateStoredFile(normalizedKey);
        if (filePath == null || !Files.isRegularFile(filePath)) {
            throw new BusinessException(ResultCode.NOT_FOUND, "请求的图片不存在");
        }

        checkFileReadPermission(normalizedKey, loginUser);

        String ext = extractExtensionQuietly(filePath.getFileName().toString());
        return new AuthorizedFile(filePath, resolveContentType(ext));
    }

    /**
     * 校验签到传入的 fileKey 格式合法、文件存在于磁盘、归属当前上传者且尚未绑定其他订单
     */
    public String requireExistingFileKey(String rawFileKey, Long uploaderUserId) {
        String normalizedKey = normalizeAndValidateFileKey(rawFileKey);
        Path located = locateStoredFile(normalizedKey);
        if (located == null || !Files.isRegularFile(located)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "签到照片不存在或已失效，请重新上传");
        }
        SysFileUpload uploadRecord = sysFileUploadMapper.selectOne(
                new LambdaQueryWrapper<SysFileUpload>()
                        .eq(SysFileUpload::getFileKey, normalizedKey)
                        .last("LIMIT 1"));
        if (uploadRecord == null || !Objects.equals(uploadRecord.getUploaderUserId(), uploaderUserId)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "无权使用该签到照片，请使用本人上传的凭证");
        }
        if (uploadRecord.getBizId() != null) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "该签到照片已绑定到其他订单，请重新拍照上传");
        }
        return normalizedKey;
    }

    /**
     * 签到落库时将上传凭证原子单次关联至对应服务订单 ID
     */
    public void bindFileToOrder(String fileKey, Long orderId, Long uploaderUserId) {
        String normalizedKey = normalizeAndValidateFileKey(fileKey);
        int updated = sysFileUploadMapper.bindFileToOrderAtomically(normalizedKey, orderId, uploaderUserId);
        if (updated != 1) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "签到照片不存在、无权使用或已被绑定到其他订单");
        }
    }

    /**
     * 查找已落盘文件的规范路径（优先走持久化元数据 O(1) 定位，并校验路径边界绝不越出 uploadDir）
     */
    public Path locateStoredFile(String fileKey) {
        if (!StringUtils.hasText(fileKey) || !UUID_KEY_PATTERN.matcher(fileKey).matches()) {
            return null;
        }
        Path uploadRoot = resolveUploadRoot();
        SysFileUpload uploadRecord = sysFileUploadMapper.selectOne(
                new LambdaQueryWrapper<SysFileUpload>()
                        .eq(SysFileUpload::getFileKey, fileKey)
                        .last("LIMIT 1"));
        if (uploadRecord != null && StringUtils.hasText(uploadRecord.getRelativePath())) {
            Path candidate = uploadRoot.resolve(uploadRecord.getRelativePath()).normalize();
            if (candidate.startsWith(uploadRoot) && Files.isRegularFile(candidate)) {
                return candidate;
            }
        }
        if (!Files.isDirectory(uploadRoot)) {
            return null;
        }
        try (Stream<Path> dirs = Files.list(uploadRoot)) {
            List<Path> dateDirs = dirs
                    .filter(Files::isDirectory)
                    .filter(p -> DATE_DIR_PATTERN.matcher(p.getFileName().toString()).matches())
                    .sorted((a, b) -> b.getFileName().toString().compareTo(a.getFileName().toString()))
                    .toList();
            for (Path dir : dateDirs) {
                for (String ext : ALLOWED_EXTENSIONS) {
                    Path candidate = dir.resolve(fileKey + "." + ext).normalize();
                    if (candidate.startsWith(uploadRoot) && Files.isRegularFile(candidate)) {
                        return candidate;
                    }
                }
            }
        } catch (IOException ex) {
            log.warn("扫描上传目录失败", ex);
        }
        return null;
    }

    public Path resolveUploadRoot() {
        return Paths.get(properties.getDir()).toAbsolutePath().normalize();
    }

    private void checkFileReadPermission(String fileKey, LoginUser loginUser) {
        // 优先通过 sys_file_upload 元数据（uk_file_upload_key O(1)）直接定位绑定订单
        SysFileUpload uploadRecord = sysFileUploadMapper.selectOne(
                new LambdaQueryWrapper<SysFileUpload>()
                        .eq(SysFileUpload::getFileKey, fileKey)
                        .last("LIMIT 1"));

        ServiceOrder order = null;
        ServiceExecutionRecord record = null;
        if (uploadRecord != null) {
            if (uploadRecord.getBizId() == null) {
                if (Objects.equals(uploadRecord.getUploaderUserId(), loginUser.getUserId())) {
                    return;
                }
                throw new BusinessException(ResultCode.FORBIDDEN, "无权查看该服务凭证照片");
            }
            order = serviceOrderMapper.selectById(uploadRecord.getBizId());
            if (order != null) {
                record = executionRecordMapper.selectOne(
                        new LambdaQueryWrapper<ServiceExecutionRecord>()
                                .eq(ServiceExecutionRecord::getOrderId, order.getId())
                                .last("LIMIT 1"));
            }
        } else {
            String photoUrl = FILE_URL_PREFIX + fileKey;
            record = executionRecordMapper.selectOne(
                    new LambdaQueryWrapper<ServiceExecutionRecord>()
                            .eq(ServiceExecutionRecord::getCheckInPhotoUrl, photoUrl)
                            .last("LIMIT 1"));
            if (record != null) {
                order = serviceOrderMapper.selectById(record.getOrderId());
            }
        }

        if (order == null) {
            throw new BusinessException(ResultCode.FORBIDDEN, "无权查看该服务凭证照片");
        }

        if (hasRole(loginUser, RoleCode.AREA_ADMIN)) {
            SecurityScopeUtils.assertCommunityAllowed(loginUser, order.getCommunityId());
            return;
        }

        if (hasRole(loginUser, RoleCode.DISPATCHER)) {
            if (loginUser.getCommunityId() != null && Objects.equals(order.getCommunityId(), loginUser.getCommunityId())) {
                return;
            }
            throw new BusinessException(ResultCode.FORBIDDEN, "无权查看其他社区的服务凭证照片");
        }

        if (hasRole(loginUser, RoleCode.WORKER)) {
            ServiceStaff selfStaff = serviceStaffMapper.selectOne(
                    new LambdaQueryWrapper<ServiceStaff>()
                            .eq(ServiceStaff::getUserId, loginUser.getUserId())
                            .last("LIMIT 1"));
            if ("IN_SERVICE".equals(order.getOrderStatus()) && selfStaff != null && record != null && Objects.equals(record.getStaffId(), selfStaff.getId())) {
                return;
            }
            throw new BusinessException(ResultCode.FORBIDDEN, "无权查看其他服务人员的服务凭证照片");
        }

        if (hasRole(loginUser, RoleCode.ELDER)) {
            Long selfElderId = serviceOrderMapper.selectElderIdByUserId(loginUser.getUserId());
            boolean allowed = Objects.equals(order.getRequesterUserId(), loginUser.getUserId())
                    || (selfElderId != null && Objects.equals(order.getElderId(), selfElderId));
            if (allowed) {
                return;
            }
            throw new BusinessException(ResultCode.FORBIDDEN, "无权查看他人订单的服务凭证照片");
        }

        if (hasRole(loginUser, RoleCode.FAMILY)) {
            List<Long> boundElderIds = serviceOrderMapper.selectApprovedElderIdsByFamilyUserId(loginUser.getUserId());
            if (boundElderIds.contains(order.getElderId())) {
                return;
            }
            throw new BusinessException(ResultCode.FORBIDDEN, "无权查看未绑定老人的服务凭证照片");
        }

        throw new BusinessException(ResultCode.FORBIDDEN, "无权查看该服务凭证照片");
    }

    private String normalizeAndValidateFileKey(String rawKey) {
        if (!StringUtils.hasText(rawKey)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "文件标识不能为空");
        }
        String trimmed = rawKey.trim();
        if (trimmed.startsWith(FILE_URL_PREFIX)) {
            trimmed = trimmed.substring(FILE_URL_PREFIX.length());
        }
        if (!UUID_KEY_PATTERN.matcher(trimmed).matches()) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "非法的图片文件标识");
        }
        return trimmed;
    }

    private String extractAllowedExtension(String originalFilename) {
        if (!StringUtils.hasText(originalFilename)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "缺少有效图片扩展名");
        }
        String name = originalFilename.trim();
        int slashIdx = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        if (slashIdx >= 0) {
            name = name.substring(slashIdx + 1);
        }
        int dotIdx = name.lastIndexOf('.');
        if (dotIdx <= 0 || dotIdx == name.length() - 1) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "仅支持 jpg、jpeg、png、webp 图片格式");
        }
        String ext = name.substring(dotIdx + 1).toLowerCase(Locale.ROOT);
        if (!ALLOWED_EXTENSIONS.contains(ext)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "不支持的文件格式，仅允许 jpg、jpeg、png、webp");
        }
        return ext;
    }

    private void validateRealImageContent(byte[] bytes, String ext) {
        try (ImageInputStream iis = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            if (iis != null) {
                Iterator<ImageReader> readers = ImageIO.getImageReaders(iis);
                if (readers.hasNext()) {
                    ImageReader reader = readers.next();
                    try {
                        String detectedFormat = reader.getFormatName().toLowerCase(Locale.ROOT);
                        if (!ALLOWED_IMAGEIO_FORMATS.contains(detectedFormat) || !isFormatMatchingExtension(ext, detectedFormat)) {
                            throw new BusinessException(ResultCode.BAD_REQUEST, "文件扩展名与真实图片格式不匹配");
                        }
                        reader.setInput(iis, true, true);
                        int width = reader.getWidth(0);
                        int height = reader.getHeight(0);
                        if (width <= 0 || height <= 0 || width > MAX_IMAGE_DIMENSION || height > MAX_IMAGE_DIMENSION
                                || (long) width * height > MAX_IMAGE_PIXELS) {
                            throw new BusinessException(ResultCode.BAD_REQUEST, "图片尺寸超限（最大支持 4096x4096 且总像素不超过 1600 万）");
                        }
                        BufferedImage decoded = reader.read(0);
                        if (decoded == null || decoded.getWidth() <= 0 || decoded.getHeight() <= 0) {
                            throw new BusinessException(ResultCode.BAD_REQUEST, "无法解析图片内容，请上传有效图片");
                        }
                        return;
                    } finally {
                        reader.dispose();
                    }
                }
            }
        } catch (BusinessException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "图片文件损坏或格式非法");
        }

        // JDK 17 标准 ImageIO 默认未内置 WebP 解码插件，对 .webp 额外做严格 RIFF/WEBP 魔数与长度校验
        if ("webp".equals(ext) && isValidWebpContainer(bytes)) {
            return;
        }
        throw new BusinessException(ResultCode.BAD_REQUEST, "文件内容不是有效的图片，已拒绝上传");
    }

    private boolean isFormatMatchingExtension(String ext, String detectedFormat) {
        return switch (ext) {
            case "jpg", "jpeg" -> "jpeg".equals(detectedFormat) || "jpg".equals(detectedFormat);
            case "png" -> "png".equals(detectedFormat);
            case "webp" -> "webp".equals(detectedFormat);
            default -> false;
        };
    }

    private boolean isValidWebpContainer(byte[] bytes) {
        if (bytes.length < 16) {
            return false;
        }
        String riff = new String(bytes, 0, 4, StandardCharsets.US_ASCII);
        String webp = new String(bytes, 8, 4, StandardCharsets.US_ASCII);
        String chunk = new String(bytes, 12, 4, StandardCharsets.US_ASCII);
        if (!"RIFF".equals(riff) || !"WEBP".equals(webp)
                || (!"VP8 ".equals(chunk) && !"VP8L".equals(chunk) && !"VP8X".equals(chunk))) {
            return false;
        }
        long riffChunkSize = Integer.toUnsignedLong(
                (bytes[4] & 0xFF)
                        | ((bytes[5] & 0xFF) << 8)
                        | ((bytes[6] & 0xFF) << 16)
                        | ((bytes[7] & 0xFF) << 24));
        return riffChunkSize + 8L == bytes.length;
    }

    private String extractExtensionQuietly(String fileName) {
        int idx = fileName.lastIndexOf('.');
        return idx >= 0 ? fileName.substring(idx + 1).toLowerCase(Locale.ROOT) : "";
    }

    private String resolveContentType(String ext) {
        return switch (ext) {
            case "png" -> "image/png";
            case "webp" -> "image/webp";
            default -> "image/jpeg";
        };
    }

    private boolean hasRole(LoginUser loginUser, String roleCode) {
        return loginUser != null && loginUser.getRoles() != null && loginUser.getRoles().contains(roleCode);
    }

    public record AuthorizedFile(Path path, String contentType) {
    }
}
