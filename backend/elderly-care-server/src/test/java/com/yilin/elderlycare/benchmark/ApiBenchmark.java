package com.yilin.elderlycare.benchmark;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.ConnectException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 任务11：关键接口并发性能基线压测工具（基于 JDK 自带 HttpClient + CompletableFuture）。
 *
 * <p>默认标注 {@code @Disabled}，不参与常规 {@code mvn test} 执行。
 * 压测前置条件：本地后端服务已启动（默认 {@code http://127.0.0.1:8080}，保持 Hikari 默认 maximum-pool-size=15）。
 *
 * <p>运行方式一（独立 Java main 入口，推荐）：
 * <pre>
 * mvn -q test-compile
 * java "-Dfile.encoding=UTF-8" -cp "target/test-classes;target/classes" com.yilin.elderlycare.benchmark.ApiBenchmark
 * </pre>
 *
 * <p>运行方式二（Maven + JUnit5 临时启用 Disabled 测试）：
 * <pre>
 * mvn test "-Dtest=ApiBenchmark" "-Djunit.jupiter.conditions.deactivate=org.junit.jupiter.engine.extension.DisabledCondition"
 * </pre>
 */
@Disabled("关键接口并发性能压测，不参与常规 mvn test 构建；运行方式见类 Javadoc")
public class ApiBenchmark {

    private static final String DEFAULT_BASE_URL = "http://127.0.0.1:8080";
    private static final String DEFAULT_CSV_FILE = "api-benchmark.csv";
    private static final String ADMIN_LOGIN_JSON = "{\"username\":\"admin\",\"password\":\"Yilin@2026\"}";
    private static final int[] CONCURRENCY_LEVELS = {50, 100, 200};
    private static final int READ_REQUEST_COUNT = 2000;
    private static final int LOGIN_REQUEST_COUNT = 500;
    private static final int WARMUP_REQUEST_COUNT = 10;
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(15);

    private static final Pattern TOKEN_PATTERN = Pattern.compile("\"token\"\\s*:\\s*\"([^\"]+)\"");
    private static final Pattern FIRST_ID_PATTERN = Pattern.compile("\"id\"\\s*:\\s*(\\d+)");

    public static void main(String[] args) throws Exception {
        String baseUrl = (args != null && args.length > 0 && !args[0].isBlank())
                ? args[0].trim()
                : DEFAULT_BASE_URL;
        String csvFileName = (args != null && args.length > 1 && !args[1].isBlank())
                ? args[1].trim()
                : DEFAULT_CSV_FILE;
        new ApiBenchmark().executeBenchmark(baseUrl, csvFileName);
    }

    @Test
    void runBenchmark() throws Exception {
        BenchmarkReport report = executeBenchmark(DEFAULT_BASE_URL, DEFAULT_CSV_FILE);
        assertEquals(9, report.results().size());
        assertTrue(Files.exists(report.csvPath()));
    }

    BenchmarkReport executeBenchmark(String baseUrl) throws Exception {
        return executeBenchmark(baseUrl, DEFAULT_CSV_FILE);
    }

    BenchmarkReport executeBenchmark(String baseUrl, String csvFileName) throws Exception {
        String normalizedBase = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;

        HttpClient client = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(CONNECT_TIMEOUT)
                .build();

        // 1. 压测前先以 admin 账号登录一次获取 Token 并全程复用
        String adminToken = loginAndExtractToken(client, normalizedBase);
        long pendingDispatchOrderId = findPendingDispatchOrderId(client, normalizedBase, adminToken);

        System.out.println("=== 安颐云关键接口并发性能基线压测 ===");
        System.out.println("目标服务: " + normalizedBase);
        System.out.println("推荐派单目标订单ID: " + pendingDispatchOrderId + " (PENDING_DISPATCH)");

        List<EndpointSpec> endpoints = List.of(
                new EndpointSpec(
                        "GET /api/v1/orders",
                        () -> HttpRequest.newBuilder()
                                .uri(URI.create(normalizedBase + "/api/v1/orders?pageNum=1&pageSize=10"))
                                .timeout(REQUEST_TIMEOUT)
                                .header("Authorization", "Bearer " + adminToken)
                                .GET()
                                .build(),
                        READ_REQUEST_COUNT
                ),
                new EndpointSpec(
                        "GET /api/v1/orders/{id}/recommend-staff",
                        () -> HttpRequest.newBuilder()
                                .uri(URI.create(normalizedBase + "/api/v1/orders/" + pendingDispatchOrderId + "/recommend-staff"))
                                .timeout(REQUEST_TIMEOUT)
                                .header("Authorization", "Bearer " + adminToken)
                                .GET()
                                .build(),
                        READ_REQUEST_COUNT
                ),
                new EndpointSpec(
                        "POST /api/v1/auth/login",
                        () -> HttpRequest.newBuilder()
                                .uri(URI.create(normalizedBase + "/api/v1/auth/login"))
                                .timeout(REQUEST_TIMEOUT)
                                .header("Content-Type", "application/json")
                                .POST(HttpRequest.BodyPublishers.ofString(ADMIN_LOGIN_JSON, StandardCharsets.UTF_8))
                                .build(),
                        LOGIN_REQUEST_COUNT
                )
        );

        // 2. 轻量预热（不计入正式统计，避免 JIT 与连接池首次初始化抖动）
        for (EndpointSpec spec : endpoints) {
            for (int i = 0; i < WARMUP_REQUEST_COUNT; i++) {
                try {
                    client.send(spec.requestFactory().create(), HttpResponse.BodyHandlers.discarding());
                } catch (Exception ignored) {
                    // 预热异常不中断，交由正式压测如实记录
                }
            }
        }

        // 3. 逐接口、逐并发档位执行真实并发压测
        List<BenchmarkRow> results = new ArrayList<>(endpoints.size() * CONCURRENCY_LEVELS.length);
        for (EndpointSpec spec : endpoints) {
            for (int concurrency : CONCURRENCY_LEVELS) {
                BenchmarkRow row = runSingleStage(client, spec, concurrency);
                results.add(row);
                printStageSummary(row);
            }
        }

        Path csvPath = resolveCsvOutputPath(csvFileName);
        writeCsv(csvPath, results);
        System.out.println("\nCSV 已输出: " + csvPath);

        return new BenchmarkReport(csvPath, results);
    }

    private BenchmarkRow runSingleStage(HttpClient client, EndpointSpec spec, int concurrency) {
        int totalRequests = spec.requestCount();
        double[] latenciesMs = new double[totalRequests];
        AtomicInteger cursor = new AtomicInteger(0);
        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger errorCount = new AtomicInteger(0);
        ConcurrentHashMap<String, AtomicInteger> errorTypes = new ConcurrentHashMap<>();

        ExecutorService pool = Executors.newFixedThreadPool(concurrency);
        long stageStartNanos = System.nanoTime();
        try {
            CompletableFuture<?>[] workers = new CompletableFuture<?>[concurrency];
            for (int w = 0; w < concurrency; w++) {
                workers[w] = CompletableFuture.runAsync(() -> {
                    while (true) {
                        int idx = cursor.getAndIncrement();
                        if (idx >= totalRequests) {
                            break;
                        }
                        long reqStart = System.nanoTime();
                        try {
                            HttpResponse<String> resp = client.send(
                                    spec.requestFactory().create(),
                                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
                            );
                            long reqElapsed = System.nanoTime() - reqStart;
                            latenciesMs[idx] = reqElapsed / 1_000_000.0;

                            int status = resp.statusCode();
                            String body = resp.body();
                            if (status == 200 && body != null && body.contains("\"code\":200")) {
                                successCount.incrementAndGet();
                            } else {
                                errorCount.incrementAndGet();
                                String errKey;
                                if (status >= 500) {
                                    errKey = "HTTP_5XX(" + status + ")";
                                } else if (status >= 400) {
                                    errKey = "HTTP_4XX(" + status + ")";
                                } else {
                                    errKey = "BIZ_ERROR(" + status + ")";
                                }
                                errorTypes.computeIfAbsent(errKey, k -> new AtomicInteger(0)).incrementAndGet();
                            }
                        } catch (Exception ex) {
                            long reqElapsed = System.nanoTime() - reqStart;
                            latenciesMs[idx] = reqElapsed / 1_000_000.0;
                            errorCount.incrementAndGet();
                            String errKey = classifyException(ex);
                            errorTypes.computeIfAbsent(errKey, k -> new AtomicInteger(0)).incrementAndGet();
                        }
                    }
                }, pool);
            }
            CompletableFuture.allOf(workers).join();
        } finally {
            pool.shutdown();
        }
        long stageElapsedNanos = System.nanoTime() - stageStartNanos;

        Arrays.sort(latenciesMs);
        double p50 = percentile(latenciesMs, 50.0);
        double p95 = percentile(latenciesMs, 95.0);
        double p99 = percentile(latenciesMs, 99.0);
        double elapsedSec = Math.max(stageElapsedNanos / 1_000_000_000.0, 0.0001);
        double throughput = totalRequests / elapsedSec;
        double errorRate = (double) errorCount.get() / totalRequests;

        String errorSummary = formatErrorSummary(errorTypes);

        return new BenchmarkRow(
                spec.endpointLabel(),
                concurrency,
                totalRequests,
                successCount.get(),
                errorCount.get(),
                errorRate,
                p50,
                p95,
                p99,
                throughput,
                errorSummary
        );
    }

    private String loginAndExtractToken(HttpClient client, String baseUrl) throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/auth/login"))
                .timeout(REQUEST_TIMEOUT)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(ADMIN_LOGIN_JSON, StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (resp.statusCode() != 200) {
            throw new IllegalStateException("压测初始化 admin 登录失败，HTTP=" + resp.statusCode() + ", body=" + resp.body());
        }
        Matcher matcher = TOKEN_PATTERN.matcher(resp.body());
        if (!matcher.find()) {
            throw new IllegalStateException("未能从登录响应中解析 token: " + resp.body());
        }
        return matcher.group(1);
    }

    private long findPendingDispatchOrderId(HttpClient client, String baseUrl, String token) {
        try {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/api/v1/orders?orderStatus=PENDING_DISPATCH&pageNum=1&pageSize=1"))
                    .timeout(REQUEST_TIMEOUT)
                    .header("Authorization", "Bearer " + token)
                    .GET()
                    .build();
            HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (resp.statusCode() == 200 && resp.body() != null) {
                Matcher matcher = FIRST_ID_PATTERN.matcher(resp.body());
                if (matcher.find()) {
                    return Long.parseLong(matcher.group(1));
                }
            }
        } catch (Exception ignored) {
            // 回退到 init-data.sql 默认待派单订单 ID=4
        }
        return 4L;
    }

    private static String classifyException(Exception ex) {
        Throwable cause = ex;
        while (cause != null) {
            if (cause instanceof HttpTimeoutException) {
                return "TIMEOUT";
            }
            if (cause instanceof ConnectException) {
                return "CONNECT_REFUSED";
            }
            cause = cause.getCause();
        }
        if (ex instanceof IOException) {
            return "IO_ERROR(" + ex.getClass().getSimpleName() + ")";
        }
        return ex.getClass().getSimpleName();
    }

    private static double percentile(double[] sorted, double p) {
        if (sorted.length == 0) {
            return 0.0;
        }
        int rank = (int) Math.ceil((p / 100.0) * sorted.length) - 1;
        int clamped = Math.max(0, Math.min(rank, sorted.length - 1));
        return sorted[clamped];
    }

    private static String formatErrorSummary(Map<String, AtomicInteger> errorTypes) {
        if (errorTypes.isEmpty()) {
            return "NONE";
        }
        return new TreeMap<>(errorTypes).entrySet().stream()
                .map(e -> e.getKey() + "=" + e.getValue().get())
                .collect(Collectors.joining(";"));
    }

    private void printStageSummary(BenchmarkRow row) {
        System.out.printf(Locale.ROOT,
                "%-38s | c=%3d | n=%4d | ok=%4d | err=%4d (%.2f%%) | P50=%7.2fms | P95=%7.2fms | P99=%7.2fms | %.2f req/s | errDetail=%s%n",
                row.endpoint(), row.concurrency(), row.requests(), row.successCount(),
                row.errorCount(), row.errorRate() * 100.0,
                row.p50Ms(), row.p95Ms(), row.p99Ms(), row.throughputReqPerSec(), row.errorSummary());
        if (row.errorRate() > 0.01) {
            System.out.printf(Locale.ROOT,
                    "  [告警] %s 并发 %d 错误率 %.2f%% 超过 1%%，如实记录错误分布：%s%n",
                    row.endpoint(), row.concurrency(), row.errorRate() * 100.0, row.errorSummary());
        }
    }

    private Path resolveCsvOutputPath(String csvFileName) {
        Path current = Paths.get("").toAbsolutePath().normalize();
        for (int depth = 0; depth < 6 && current != null; depth++) {
            if (Files.isDirectory(current.resolve("docs"))) {
                return current.resolve("docs").resolve("data").resolve(csvFileName);
            }
            current = current.getParent();
        }
        throw new IllegalStateException("未能定位包含 docs 目录的项目根目录");
    }

    private void writeCsv(Path csvPath, List<BenchmarkRow> rows) throws IOException {
        Files.createDirectories(csvPath.getParent());
        StringBuilder sb = new StringBuilder();
        sb.append("endpoint,concurrency,requests,successCount,errorCount,errorRate,p50Ms,p95Ms,p99Ms,throughputReqPerSec,errorSummary\n");
        for (BenchmarkRow r : rows) {
            sb.append(r.endpoint()).append(',')
                    .append(r.concurrency()).append(',')
                    .append(r.requests()).append(',')
                    .append(r.successCount()).append(',')
                    .append(r.errorCount()).append(',')
                    .append(String.format(Locale.ROOT, "%.4f", r.errorRate())).append(',')
                    .append(String.format(Locale.ROOT, "%.2f", r.p50Ms())).append(',')
                    .append(String.format(Locale.ROOT, "%.2f", r.p95Ms())).append(',')
                    .append(String.format(Locale.ROOT, "%.2f", r.p99Ms())).append(',')
                    .append(String.format(Locale.ROOT, "%.2f", r.throughputReqPerSec())).append(',')
                    .append(r.errorSummary()).append('\n');
        }
        Files.writeString(csvPath, sb.toString(), StandardCharsets.UTF_8);
    }

    @FunctionalInterface
    interface RequestFactory {
        HttpRequest create();
    }

    record EndpointSpec(String endpointLabel, RequestFactory requestFactory, int requestCount) {
    }

    record BenchmarkRow(
            String endpoint,
            int concurrency,
            int requests,
            int successCount,
            int errorCount,
            double errorRate,
            double p50Ms,
            double p95Ms,
            double p99Ms,
            double throughputReqPerSec,
            String errorSummary
    ) {
    }

    record BenchmarkReport(Path csvPath, List<BenchmarkRow> results) {
    }
}
