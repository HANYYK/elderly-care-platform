package com.yilin.elderlycare.module.file.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yilin.elderlycare.common.api.ResultCode;
import com.yilin.elderlycare.common.constant.RoleCode;
import com.yilin.elderlycare.common.exception.BusinessException;
import com.yilin.elderlycare.module.file.config.FileStorageProperties;
import com.yilin.elderlycare.module.file.dto.FileUploadResponse;
import com.yilin.elderlycare.module.order.entity.ServiceExecutionRecord;
import com.yilin.elderlycare.module.order.entity.ServiceOrder;
import com.yilin.elderlycare.module.order.mapper.ServiceExecutionRecordMapper;
import com.yilin.elderlycare.module.order.mapper.ServiceOrderMapper;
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
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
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

    private static final Set<String> ALLOWED_EXTENSIONS = Set.of("jpg", "jpeg", "png", "webp");
    private static final Set<String> ALLOWED_IMAGEIO_FORMATS = Set.of("jpeg", "jpg", "png", "webp");
    private static final Pattern UUID_KEY_PATTERN = Pattern.compile("^[0-9a-f]{32}$");
    private static final Pattern DATE_DIR_PATTERN = Pattern.compile("^\\d{8}$");
    private static final DateTimeFormatter DATE_DIR_FMT = DateTimeFormatter.BASIC_ISO_DATE;

    /** 记录尚未绑定订单时的临时上传者 ID，用于上传后签到前的鉴权隔离 */
    private final Map<String, Long> uploaderMap = new ConcurrentHashMap<>();

    private final FileStorageProperties properties;
    private final ServiceExecutionRecordMapper executionRecordMapper;
    private final ServiceOrderMapper serviceOrderMapper;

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

        uploaderMap.put(fileKey, loginUser.getUserId());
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
     * 校验签到传入的 fileKey 格式合法且对应文件确实存在于服务端上传目录
     */
    public String requireExistingFileKey(String rawFileKey) {
        String normalizedKey = normalizeAndValidateFileKey(rawFileKey);
        Path located = locateStoredFile(normalizedKey);
        if (located == null || !Files.isRegularFile(located)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "签到照片不存在或已失效，请重新上传");
        }
        return normalizedKey;
    }

    /**
     * 查找已落盘文件的规范路径（供服务端内部校验与安全测试核验落盘边界，绝不透出给 HTTP 响应）
     */
    public Path locateStoredFile(String fileKey) {
        if (!StringUtils.hasText(fileKey) || !UUID_KEY_PATTERN.matcher(fileKey).matches()) {
            return null;
        }
        Path uploadRoot = resolveUploadRoot();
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
        if (hasRole(loginUser, RoleCode.ADMIN)) {
            return;
        }

        String photoUrl = FILE_URL_PREFIX + fileKey;
        ServiceExecutionRecord record = executionRecordMapper.selectOne(
                new LambdaQueryWrapper<ServiceExecutionRecord>()
                        .eq(ServiceExecutionRecord::getCheckInPhotoUrl, photoUrl)
                        .last("LIMIT 1"));

        if (record == null) {
            // 尚未关联订单时，仅允许原上传者本人（或 ADMIN）访问，禁止他人探测读取
            Long uploaderId = uploaderMap.get(fileKey);
            if (uploaderId != null && Objects.equals(uploaderId, loginUser.getUserId())) {
                return;
            }
            throw new BusinessException(ResultCode.FORBIDDEN, "无权查看该服务凭证照片");
        }

        ServiceOrder order = serviceOrderMapper.selectById(record.getOrderId());
        if (order == null) {
            throw new BusinessException(ResultCode.FORBIDDEN, "无权查看该服务凭证照片");
        }

        if (hasRole(loginUser, RoleCode.STAFF)) {
            if (loginUser.getCommunityId() != null && Objects.equals(order.getCommunityId(), loginUser.getCommunityId())) {
                return;
            }
            throw new BusinessException(ResultCode.FORBIDDEN, "无权查看其他社区的服务凭证照片");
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
            boolean allowed = Objects.equals(order.getRequesterUserId(), loginUser.getUserId())
                    || boundElderIds.contains(order.getElderId());
            if (allowed) {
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
                    String detectedFormat = readers.next().getFormatName().toLowerCase(Locale.ROOT);
                    if (!ALLOWED_IMAGEIO_FORMATS.contains(detectedFormat)) {
                        throw new BusinessException(ResultCode.BAD_REQUEST, "文件内容不是允许的图片格式");
                    }
                    BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(bytes));
                    if (decoded == null || decoded.getWidth() <= 0 || decoded.getHeight() <= 0) {
                        throw new BusinessException(ResultCode.BAD_REQUEST, "无法解析图片内容，请上传有效图片");
                    }
                    return;
                }
            }
        } catch (BusinessException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "图片文件损坏或格式非法");
        }

        // JDK 17 标准 ImageIO 默认未内置 WebP 解码插件，对 .webp 额外做严格 RIFF/WEBP 魔数头校验
        if ("webp".equals(ext) && isValidWebpContainer(bytes)) {
            return;
        }
        throw new BusinessException(ResultCode.BAD_REQUEST, "文件内容不是有效的图片，已拒绝上传");
    }

    private boolean isValidWebpContainer(byte[] bytes) {
        if (bytes.length < 16) {
            return false;
        }
        String riff = new String(bytes, 0, 4, StandardCharsets.US_ASCII);
        String webp = new String(bytes, 8, 4, StandardCharsets.US_ASCII);
        String chunk = new String(bytes, 12, 4, StandardCharsets.US_ASCII);
        return "RIFF".equals(riff)
                && "WEBP".equals(webp)
                && ("VP8 ".equals(chunk) || "VP8L".equals(chunk) || "VP8X".equals(chunk));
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
