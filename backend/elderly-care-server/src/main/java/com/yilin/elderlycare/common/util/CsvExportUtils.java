package com.yilin.elderlycare.common.util;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.io.OutputStream;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 运营数据流式 CSV 导出工具类（UTF-8 BOM + RFC-4180 转义 + 公式注入防护 + 手机号后四位脱敏）
 */
public final class CsvExportUtils {

    private static final byte[] UTF8_BOM = new byte[]{(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
    private static final DateTimeFormatter FILE_DATE_FMT = DateTimeFormatter.BASIC_ISO_DATE;
    private static final DateTimeFormatter DATETIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final Pattern PURE_NUMBER_PATTERN = Pattern.compile("^[+-]?\\d+(\\.\\d+)?$");

    private CsvExportUtils() {
    }

    /**
     * 设置流式 CSV 下载响应头（必须在参数与权限校验全部通过后调用）
     */
    public static void prepareCsvResponse(HttpServletResponse response, String filenamePrefix) {
        String filename = filenamePrefix + "_" + LocalDate.now().format(FILE_DATE_FMT) + ".csv";
        response.setContentType("text/csv;charset=UTF-8");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setHeader("Content-Disposition", "attachment; filename=\"" + filename + "\"");
    }

    /**
     * 写入 UTF-8 BOM 头，确保 Windows Excel 直接打开不产生中文乱码
     */
    public static void writeBom(OutputStream out) throws IOException {
        out.write(UTF8_BOM);
    }

    /**
     * 按 RFC-4180 标准转义单个单元格，并对潜在 Excel 公式注入前缀前置单引号
     */
    public static String escapeCell(Object value) {
        String text = value == null ? "" : String.valueOf(value);
        if (!text.isEmpty()) {
            char rawFirst = text.charAt(0);
            String stripped = text.stripLeading();
            char leadFirst = stripped.isEmpty() ? '\0' : stripped.charAt(0);
            boolean formulaTrigger = rawFirst == '\t' || rawFirst == '\r'
                    || leadFirst == '=' || leadFirst == '+' || leadFirst == '-' || leadFirst == '@';
            if (formulaTrigger && !PURE_NUMBER_PATTERN.matcher(stripped).matches()) {
                text = "'" + text;
            }
        }
        return "\"" + text.replace("\"", "\"\"") + "\"";
    }

    /**
     * 写入一行 CSV 记录（使用标准 CRLF 换行）
     */
    public static void writeRow(Writer writer, List<?> cells) throws IOException {
        for (int i = 0; i < cells.size(); i++) {
            if (i > 0) {
                writer.write(',');
            }
            writer.write(escapeCell(cells.get(i)));
        }
        writer.write("\r\n");
    }

    /**
     * 手机号脱敏：仅保留后四位（****1234），空白返回空字符串
     */
    public static String maskPhoneLast4(String phone) {
        if (!StringUtils.hasText(phone)) {
            return "";
        }
        String trimmed = phone.trim();
        if (trimmed.length() <= 4) {
            return trimmed;
        }
        return "****" + trimmed.substring(trimmed.length() - 4);
    }

    /**
     * 格式化日期时间为 yyyy-MM-dd HH:mm:ss，空值返回空字符串
     */
    public static String formatDateTime(LocalDateTime dateTime) {
        return dateTime == null ? "" : dateTime.format(DATETIME_FMT);
    }
}
