package com.yilin.elderlycare.module.file.task;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yilin.elderlycare.module.file.entity.SysFileUpload;
import com.yilin.elderlycare.module.file.mapper.SysFileUploadMapper;
import com.yilin.elderlycare.module.file.service.FileStorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 孤儿上传文件清理任务：清理超过 24 小时仍未绑定业务的临时上传凭证
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "app.schedule", name = "enabled", havingValue = "true", matchIfMissing = true)
public class OrphanFileCleanupTask {

    private static final int BATCH_LIMIT = 200;
    private static final int MAX_BATCHES_PER_RUN = 50;

    private final SysFileUploadMapper sysFileUploadMapper;
    private final FileStorageService fileStorageService;

    @Scheduled(cron = "${app.schedule.orphan-file-cleanup-cron:0 0 3 * * ?}")
    public void cleanupOrphanFiles() {
        LocalDateTime cutoff = LocalDateTime.now().minusHours(24);
        Path uploadRoot = fileStorageService.resolveUploadRoot();
        int totalDeleted = 0;
        long lastId = 0L;

        for (int batch = 0; batch < MAX_BATCHES_PER_RUN; batch++) {
            List<SysFileUpload> orphans = sysFileUploadMapper.selectList(
                    new LambdaQueryWrapper<SysFileUpload>()
                            .isNull(SysFileUpload::getBizId)
                            .lt(SysFileUpload::getCreateTime, cutoff)
                            .gt(SysFileUpload::getId, lastId)
                            .orderByAsc(SysFileUpload::getId)
                            .last("LIMIT " + BATCH_LIMIT));
            if (orphans.isEmpty()) {
                break;
            }
            lastId = orphans.get(orphans.size() - 1).getId();
            for (SysFileUpload record : orphans) {
                try {
                    if (record.getRelativePath() != null) {
                        Path filePath = uploadRoot.resolve(record.getRelativePath()).normalize();
                        if (filePath.startsWith(uploadRoot)) {
                            Files.deleteIfExists(filePath);
                        }
                    }
                    sysFileUploadMapper.deleteById(record.getId());
                    totalDeleted++;
                } catch (Exception ex) {
                    log.warn("[定时任务] 清理孤儿文件失败 id={}, fileKey={}: {}",
                            record.getId(), record.getFileKey(), ex.getMessage());
                }
            }
            if (orphans.size() < BATCH_LIMIT) {
                break;
            }
        }
        if (totalDeleted > 0) {
            log.info("[定时任务] 已清理未绑定孤儿上传文件数量={}", totalDeleted);
        }
    }
}
