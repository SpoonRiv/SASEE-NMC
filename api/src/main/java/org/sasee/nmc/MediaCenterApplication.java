package org.sasee.nmc;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.sasee.nmc.model.ApiModels.ApiResponse;
import org.sasee.nmc.model.ApiModels.CreateCalendarPlanResult;
import org.sasee.nmc.model.ApiModels.PublishTaskResult;
import org.sasee.nmc.service.MediaCenterService;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MediaCenterApplication {

    private static final int MAX_REQUEST_BYTES = 64 * 1024;
    private static final int MAX_PERSONNEL_IMPORT_BYTES = 2 * 1024 * 1024;
    private static final String XLSX_CONTENT_TYPE =
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    private static final Pattern TASK_STATUS_PATH = Pattern.compile("^/api/tasks/(\\d+)/status$");
    private static final Pattern TASK_ASSIGNMENT_PATH = Pattern.compile("^/api/tasks/(\\d+)/assignment$");
    private static final Pattern TASK_SUBMISSION_PATH = Pattern.compile("^/api/tasks/(\\d+)/submissions$");
    private static final Pattern TASK_ARCHIVE_PATH = Pattern.compile("^/api/tasks/(\\d+)/archive$");
    private static final Pattern TASK_REOPEN_PATH = Pattern.compile("^/api/tasks/(\\d+)/reopen$");
    private static final Pattern TASK_PUBLISH_PATH = Pattern.compile("^/api/tasks/(\\d+)/publish$");
    private static final Pattern SUBMISSION_REVIEW_PATH = Pattern.compile("^/api/submissions/(\\d+)/review$");
    private static final Pattern CALENDAR_ENTRY_PATH = Pattern.compile("^/api/calendar/(\\d+)$");
    private static final Pattern CALENDAR_SPAWN_PATH = Pattern.compile("^/api/calendar/(\\d+)/spawn$");
    private static final Pattern CALENDAR_PLAN_PATH = Pattern.compile("^/api/calendar/plans$");
    private static final Pattern CALENDAR_PLAN_BATCH_PATH = Pattern.compile("^/api/calendar/plans/batch$");
    private static final Pattern WORK_HOUR_REVIEW_PATH = Pattern.compile("^/api/workhours/(\\d+)/review$");
    private static final Pattern WORK_HOUR_EMERGENCY_EDIT_PATH = Pattern.compile("^/api/workhours/(\\d+)/emergency-edit$");
    private static final Pattern WORK_HOUR_APPEAL_PATH = Pattern.compile("^/api/workhours/(\\d+)/appeals$");
    private static final Pattern WORK_HOUR_APPEAL_REVIEW_PATH = Pattern.compile("^/api/workhour-appeals/(\\d+)/review$");
    private static final Pattern NOTIFICATION_READ_PATH = Pattern.compile("^/api/notifications/(\\d+)/read$");
    private static final Pattern ACTIVITY_PATH = Pattern.compile("^/api/activities/(\\d+)$");
    private static final Pattern ROLE_PERMISSIONS_PATH = Pattern.compile("^/api/roles/([A-Z_]+)/permissions$");

    private final MediaCenterService mediaCenterService = new MediaCenterService();

    public static void main(String[] args) throws IOException {
        new MediaCenterApplication().start();
    }

    private void start() throws IOException {
        int port = resolvePort();
        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
        server.createContext("/api", this::handleApi);
        server.createContext("/", this::handleStatic);
        server.setExecutor(Executors.newFixedThreadPool(8));
        server.start();
        System.out.println("Media Center is running at http://0.0.0.0:" + port);
    }

    private int resolvePort() {
        // 平台注入的 PORT 优先，其次兼容本地 SASEE_NMC_PORT，默认 8080。
        String raw = System.getenv().getOrDefault("PORT", System.getenv().getOrDefault("SASEE_NMC_PORT", "8080")).trim();
        try {
            int port = Integer.parseInt(raw);
            if (port < 1 || port > 65535) {
                throw new NumberFormatException();
            }
            return port;
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("PORT 必须是 1 到 65535 的整数。");
        }
    }

    /** 静态资源根目录，默认 dist，可通过 SASEE_NMC_STATIC_DIR 覆盖。 */
    private static final Path STATIC_ROOT = Path.of(
        System.getenv().getOrDefault("SASEE_NMC_STATIC_DIR", "dist")
    );

    private void handleStatic(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())
            && !"HEAD".equalsIgnoreCase(exchange.getRequestMethod())) {
            exchange.sendResponseHeaders(405, -1);
            exchange.close();
            return;
        }
        String requestPath = exchange.getRequestURI().getPath();
        String relativePath = "/".equals(requestPath) ? "index.html" : requestPath.substring(1);
        Path target = STATIC_ROOT.resolve(relativePath).normalize();
        // 防止路径穿越，并作为 SPA 回退到 index.html。
        if (!target.startsWith(STATIC_ROOT) || !Files.isRegularFile(target)) {
            target = STATIC_ROOT.resolve("index.html");
        }
        byte[] bytes = Files.readAllBytes(target);
        Headers headers = exchange.getResponseHeaders();
        headers.set("Content-Type", staticContentType(target.getFileName().toString()));
        if ("HEAD".equalsIgnoreCase(exchange.getRequestMethod())) {
            exchange.sendResponseHeaders(200, -1);
        } else {
            exchange.sendResponseHeaders(200, bytes.length);
        }
        try (OutputStream outputStream = exchange.getResponseBody()) {
            if (!"HEAD".equalsIgnoreCase(exchange.getRequestMethod())) {
                outputStream.write(bytes);
            }
        }
    }

    private String staticContentType(String fileName) {
        if (fileName.endsWith(".html")) {
            return "text/html; charset=UTF-8";
        }
        if (fileName.endsWith(".js")) {
            return "application/javascript; charset=UTF-8";
        }
        if (fileName.endsWith(".css")) {
            return "text/css; charset=UTF-8";
        }
        if (fileName.endsWith(".png")) {
            return "image/png";
        }
        if (fileName.endsWith(".svg")) {
            return "image/svg+xml";
        }
        if (fileName.endsWith(".jpg") || fileName.endsWith(".jpeg")) {
            return "image/jpeg";
        }
        if (fileName.endsWith(".ico")) {
            return "image/x-icon";
        }
        if (fileName.endsWith(".woff2")) {
            return "font/woff2";
        }
        if (fileName.endsWith(".json")) {
            return "application/json; charset=UTF-8";
        }
        if (fileName.endsWith(".xlsx")) {
            return "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
        }
        return "application/octet-stream";
    }

    private void handleApi(HttpExchange exchange) throws IOException {
        applyCors(exchange.getResponseHeaders());
        if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
            return;
        }

        try {
            String path = exchange.getRequestURI().getPath();
            String method = exchange.getRequestMethod();

            if (matches(method, path, "GET", "/api/dashboard/overview")) {
                sendJson(exchange, 200, ApiResponse.ok(mediaCenterService.getDashboardOverview()));
                return;
            }
            if (matches(method, path, "GET", "/api/dashboard/bootstrap")) {
                sendJson(exchange, 200, ApiResponse.ok(mediaCenterService.getBootstrapPayload()));
                return;
            }
            if (matches(method, path, "GET", "/api/organizations/tree")) {
                sendJson(exchange, 200, ApiResponse.ok(mediaCenterService.getOrganizationPayload()));
                return;
            }
            if (matches(method, path, "POST", "/api/organizations/personnel/import")) {
                requireXlsxContentType(exchange);
                long operatorId = queryLong(exchange, "operatorId");
                byte[] workbook = readBodyBytes(
                    exchange.getRequestBody(), MAX_PERSONNEL_IMPORT_BYTES,
                    "人员名册文件不能超过 2 MiB。"
                );
                sendJson(exchange, 200, ApiResponse.ok(
                    mediaCenterService.importPersonnelWorkbook(operatorId, workbook)
                ));
                return;
            }
            if (matches(method, path, "GET", "/api/activities")) {
                sendJson(exchange, 200, ApiResponse.ok(mediaCenterService.getActivities()));
                return;
            }
            if (matches(method, path, "GET", "/api/calendar")) {
                sendJson(exchange, 200, ApiResponse.ok(mediaCenterService.getCalendarEntries()));
                return;
            }
            if (matches(method, path, "GET", "/api/tasks")) {
                sendJson(exchange, 200, ApiResponse.ok(mediaCenterService.getTasks()));
                return;
            }
            if (matches(method, path, "GET", "/api/workhours")) {
                sendJson(exchange, 200, ApiResponse.ok(mediaCenterService.getWorkHours()));
                return;
            }
            if (matches(method, path, "GET", "/api/work-points/export")) {
                long operatorId = queryLong(exchange, "operatorId");
                sendCsv(exchange, 200, "SASEE-NMC_工作积分.csv",
                    mediaCenterService.exportManagedGroupWorkPoints(operatorId));
                return;
            }
            if (matches(method, path, "GET", "/api/workhour-appeals")) {
                sendJson(exchange, 200, ApiResponse.ok(mediaCenterService.getWorkHourAppeals()));
                return;
            }
            if (matches(method, path, "GET", "/api/notifications")) {
                sendJson(exchange, 200, ApiResponse.ok(mediaCenterService.getNotifications()));
                return;
            }
            if (matches(method, path, "GET", "/api/settings/workflow-states")) {
                sendJson(exchange, 200, ApiResponse.ok(mediaCenterService.getWorkflowStates()));
                return;
            }
            if (matches(method, path, "GET", "/api/reports/summary")) {
                sendJson(exchange, 200, ApiResponse.ok(mediaCenterService.getReportsPayload()));
                return;
            }

            if (matches(method, path, "POST", "/api/auth/login")) {
                RequestBody body = requestBody(exchange);
                sendJson(exchange, 200, ApiResponse.ok(mediaCenterService.login(body.string("account"), body.string("password"))));
                return;
            }

            if (matches(method, path, "POST", "/api/activities")) {
                RequestBody body = requestBody(exchange);
                sendJson(exchange, 200, ApiResponse.ok(mediaCenterService.createActivity(
                    body.string("title"), body.string("organization"), body.string("columnName"), body.string("status"),
                    body.string("publishDate"), body.string("ownerName"), body.string("summary"), body.longValue("operatorId")
                )));
                return;
            }

            Matcher activityMatcher = ACTIVITY_PATH.matcher(path);
            if ("PATCH".equalsIgnoreCase(method) && activityMatcher.matches()) {
                RequestBody body = requestBody(exchange);
                sendJson(exchange, 200, ApiResponse.ok(mediaCenterService.updateActivity(
                    Long.parseLong(activityMatcher.group(1)), body.string("title"), body.string("organization"),
                    body.string("columnName"), body.string("status"), body.string("publishDate"),
                    body.string("ownerName"), body.string("summary"), body.longValue("operatorId")
                )));
                return;
            }

            if (matches(method, path, "POST", "/api/calendar/plans")) {
                RequestBody body = requestBody(exchange);
                CreateCalendarPlanResult result = mediaCenterService.createCalendarPlan(
                    body.longValue("activityId"), body.string("publishDate"), body.string("taskName"),
                    body.string("description"), body.string("taskType"), body.string("groupName"),
                    body.longValue("operatorId")
                );
                sendJson(exchange, 200, ApiResponse.ok(result));
                return;
            }

            if (matches(method, path, "POST", "/api/calendar/plans/batch")) {
                RequestBody body = requestBody(exchange);
                sendJson(exchange, 200, ApiResponse.ok(mediaCenterService.createCalendarPlanBatch(
                    body.longValue("activityId"), body.string("publishDate"), body.string("taskName"),
                    body.string("description"), body.string("taskType"), body.string("groupSpec"),
                    body.longValue("operatorId")
                )));
                return;
            }

            Matcher calendarSpawnMatcher = CALENDAR_SPAWN_PATH.matcher(path);
            if ("POST".equalsIgnoreCase(method) && calendarSpawnMatcher.matches()) {
                RequestBody body = requestBody(exchange);
                sendJson(exchange, 200, ApiResponse.ok(mediaCenterService.spawnTaskFromCalendar(
                    Long.parseLong(calendarSpawnMatcher.group(1)), body.longValue("operatorId")
                )));
                return;
            }

            if (matches(method, path, "POST", "/api/tasks/drafts/batch")) {
                RequestBody body = requestBody(exchange);
                sendJson(exchange, 200, ApiResponse.ok(mediaCenterService.createDraftBatch(
                    body.longValue("activityId"), body.string("publishDate"), body.string("taskName"),
                    body.string("description"), body.string("taskType"), body.string("groupSpec"),
                    body.string("deadline"), body.string("priority"),
                    body.doubleValue("performanceWeight", 1.0), body.longValue("operatorId")
                )));
                return;
            }

            if (matches(method, path, "POST", "/api/tasks/drafts")) {
                RequestBody body = requestBody(exchange);
                var task = mediaCenterService.createDraft(
                    body.longValue("activityId"), body.string("publishDate"), body.string("taskName"),
                    body.string("description"), body.string("taskType"), body.string("groupName"),
                    body.string("participantSpec"), body.longValue("primaryAssigneeId"), body.string("deadline"),
                    body.string("priority"), body.doubleValue("performanceWeight", 1.0), body.longValue("operatorId")
                );
                sendJson(exchange, 200, ApiResponse.ok(new PublishTaskResult(task, null)));
                return;
            }

            if (matches(method, path, "POST", "/api/tasks/publish")) {
                RequestBody body = requestBody(exchange);
                sendJson(exchange, 200, ApiResponse.ok(mediaCenterService.publishTask(
                    body.longValue("activityId"), body.string("publishDate"), body.string("taskName"),
                    body.string("description"), body.string("taskType"), body.string("groupName"),
                    body.string("participantSpec"), body.longValue("primaryAssigneeId"), body.string("assigneeName"),
                    body.string("deadline"), body.string("priority"),
                    body.doubleValue("performanceWeight", 1.0), body.longValue("operatorId")
                )));
                return;
            }

            Matcher taskPublishMatcher = TASK_PUBLISH_PATH.matcher(path);
            if ("POST".equalsIgnoreCase(method) && taskPublishMatcher.matches()) {
                RequestBody body = requestBody(exchange);
                sendJson(exchange, 200, ApiResponse.ok(mediaCenterService.publishDraft(
                    Long.parseLong(taskPublishMatcher.group(1)), body.string("publishDate"), body.longValue("operatorId")
                )));
                return;
            }

            Matcher taskAssignmentMatcher = TASK_ASSIGNMENT_PATH.matcher(path);
            if ("PATCH".equalsIgnoreCase(method) && taskAssignmentMatcher.matches()) {
                RequestBody body = requestBody(exchange);
                long taskId = Long.parseLong(taskAssignmentMatcher.group(1));
                sendJson(exchange, 200, ApiResponse.ok(mediaCenterService.updateTaskAssignment(
                    taskId, body.string("groupName"), body.string("participantSpec"),
                    body.longValue("primaryAssigneeId"), body.longValue("operatorId")
                )));
                return;
            }

            Matcher taskSubmissionMatcher = TASK_SUBMISSION_PATH.matcher(path);
            if ("POST".equalsIgnoreCase(method) && taskSubmissionMatcher.matches()) {
                RequestBody body = requestBody(exchange);
                sendJson(exchange, 200, ApiResponse.ok(mediaCenterService.submitTaskResult(
                    Long.parseLong(taskSubmissionMatcher.group(1)), body.string("type"), body.string("fileName"),
                    body.string("link"), body.longValue("operatorId")
                )));
                return;
            }

            Matcher submissionReviewMatcher = SUBMISSION_REVIEW_PATH.matcher(path);
            if ("PATCH".equalsIgnoreCase(method) && submissionReviewMatcher.matches()) {
                RequestBody body = requestBody(exchange);
                String decision = body.string("decision").isBlank() ? body.string("status") : body.string("decision");
                sendJson(exchange, 200, ApiResponse.ok(mediaCenterService.reviewSubmission(
                    Long.parseLong(submissionReviewMatcher.group(1)), decision, body.string("comment"),
                    body.longValue("operatorId")
                )));
                return;
            }

            Matcher calendarEntryMatcher = CALENDAR_ENTRY_PATH.matcher(path);
            if ("PATCH".equalsIgnoreCase(method) && calendarEntryMatcher.matches()) {
                RequestBody body = requestBody(exchange);
                sendJson(exchange, 200, ApiResponse.ok(mediaCenterService.updateCalendarPublishDate(
                    Long.parseLong(calendarEntryMatcher.group(1)), body.string("publishDate"), body.longValue("operatorId")
                )));
                return;
            }

            Matcher taskArchiveMatcher = TASK_ARCHIVE_PATH.matcher(path);
            if ("POST".equalsIgnoreCase(method) && taskArchiveMatcher.matches()) {
                RequestBody body = requestBody(exchange);
                sendJson(exchange, 200, ApiResponse.ok(mediaCenterService.archiveTask(
                    Long.parseLong(taskArchiveMatcher.group(1)), body.string("archiveLink"),
                    body.string("archiveTitle"), body.longValue("operatorId")
                )));
                return;
            }

            Matcher taskReopenMatcher = TASK_REOPEN_PATH.matcher(path);
            if ("POST".equalsIgnoreCase(method) && taskReopenMatcher.matches()) {
                RequestBody body = requestBody(exchange);
                sendJson(exchange, 200, ApiResponse.ok(mediaCenterService.reopenTask(
                    Long.parseLong(taskReopenMatcher.group(1)), body.string("reason"), body.longValue("operatorId")
                )));
                return;
            }

            Matcher taskStatusMatcher = TASK_STATUS_PATH.matcher(path);
            if ("PATCH".equalsIgnoreCase(method) && taskStatusMatcher.matches()) {
                RequestBody body = requestBody(exchange);
                sendJson(exchange, 200, ApiResponse.ok(mediaCenterService.updateTaskStatus(
                    Long.parseLong(taskStatusMatcher.group(1)), body.string("status"), body.longValue("operatorId")
                )));
                return;
            }

            if (matches(method, path, "POST", "/api/workhours")) {
                RequestBody body = requestBody(exchange);
                sendJson(exchange, 200, ApiResponse.ok(mediaCenterService.submitWorkHour(
                    body.longValue("taskId"), body.string("workDate"), body.doubleValue("hours"),
                    body.string("description"), body.longValue("operatorId")
                )));
                return;
            }

            Matcher workHourReviewMatcher = WORK_HOUR_REVIEW_PATH.matcher(path);
            if ("PATCH".equalsIgnoreCase(method) && workHourReviewMatcher.matches()) {
                RequestBody body = requestBody(exchange);
                sendJson(exchange, 200, ApiResponse.ok(mediaCenterService.reviewWorkHour(
                    Long.parseLong(workHourReviewMatcher.group(1)), body.string("status"), body.string("comment"),
                    body.longValue("operatorId")
                )));
                return;
            }

            Matcher emergencyEditMatcher = WORK_HOUR_EMERGENCY_EDIT_PATH.matcher(path);
            if ("PATCH".equalsIgnoreCase(method) && emergencyEditMatcher.matches()) {
                RequestBody body = requestBody(exchange);
                sendJson(exchange, 200, ApiResponse.ok(mediaCenterService.emergencyEditWorkHour(
                    Long.parseLong(emergencyEditMatcher.group(1)), body.doubleValue("hours"),
                    body.string("description"), body.string("reason"), body.longValue("operatorId")
                )));
                return;
            }

            Matcher workHourAppealMatcher = WORK_HOUR_APPEAL_PATH.matcher(path);
            if ("POST".equalsIgnoreCase(method) && workHourAppealMatcher.matches()) {
                RequestBody body = requestBody(exchange);
                sendJson(exchange, 200, ApiResponse.ok(mediaCenterService.submitWorkHourAppeal(
                    Long.parseLong(workHourAppealMatcher.group(1)), body.doubleValue("requestedHours"),
                    body.string("reason"), body.longValue("operatorId")
                )));
                return;
            }

            Matcher workHourAppealReviewMatcher = WORK_HOUR_APPEAL_REVIEW_PATH.matcher(path);
            if ("PATCH".equalsIgnoreCase(method) && workHourAppealReviewMatcher.matches()) {
                RequestBody body = requestBody(exchange);
                sendJson(exchange, 200, ApiResponse.ok(mediaCenterService.reviewWorkHourAppeal(
                    Long.parseLong(workHourAppealReviewMatcher.group(1)), body.string("status"),
                    body.string("comment"), body.longValue("operatorId")
                )));
                return;
            }

            Matcher notificationMatcher = NOTIFICATION_READ_PATH.matcher(path);
            if ("PATCH".equalsIgnoreCase(method) && notificationMatcher.matches()) {
                RequestBody body = requestBody(exchange);
                sendJson(exchange, 200, ApiResponse.ok(mediaCenterService.markNotificationRead(
                    Long.parseLong(notificationMatcher.group(1)), body.longValue("operatorId")
                )));
                return;
            }

            Matcher rolePermissionsMatcher = ROLE_PERMISSIONS_PATH.matcher(path);
            if ("PATCH".equalsIgnoreCase(method) && rolePermissionsMatcher.matches()) {
                RequestBody body = requestBody(exchange);
                sendJson(exchange, 200, ApiResponse.ok(mediaCenterService.updateRoleMenuPermissions(
                    rolePermissionsMatcher.group(1), body.string("permissionCodes"),
                    body.longValue("operatorId")
                )));
                return;
            }

            sendJson(exchange, 404, ApiResponse.fail(Map.of("message", "未找到接口: " + path)));
        } catch (PayloadTooLargeException exception) {
            sendJson(exchange, 413, ApiResponse.fail(Map.of("message", exception.getMessage())));
        } catch (UnsupportedMediaTypeException exception) {
            sendJson(exchange, 415, ApiResponse.fail(Map.of("message", exception.getMessage())));
        } catch (SecurityException exception) {
            sendJson(exchange, 403, ApiResponse.fail(Map.of("message", exception.getMessage())));
        } catch (IllegalArgumentException exception) {
            sendJson(exchange, 400, ApiResponse.fail(Map.of("message", exception.getMessage())));
        } catch (Exception exception) {
            sendJson(exchange, 500, ApiResponse.fail(Map.of("message", "服务内部错误")));
        }
    }

    private boolean matches(String method, String path, String expectedMethod, String expectedPath) {
        return expectedMethod.equalsIgnoreCase(method) && expectedPath.equals(path);
    }

    private void applyCors(Headers headers) {
        headers.add("Access-Control-Allow-Origin", "*");
        headers.add("Access-Control-Allow-Methods", "GET,POST,PATCH,OPTIONS");
        headers.add("Access-Control-Allow-Headers", "Content-Type");
        headers.add("Access-Control-Expose-Headers", "Content-Disposition");
        headers.add("Content-Type", "application/json; charset=UTF-8");
    }

    private RequestBody requestBody(HttpExchange exchange) throws IOException {
        return new RequestBody(FlatJsonParser.parse(readBody(exchange.getRequestBody())));
    }

    private String readBody(InputStream inputStream) throws IOException {
        byte[] bytes = readBodyBytes(inputStream, MAX_REQUEST_BYTES, "请求内容不能超过 64 KiB。");
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private byte[] readBodyBytes(InputStream inputStream, int limit, String limitMessage) throws IOException {
        byte[] bytes = inputStream.readNBytes(limit + 1);
        if (bytes.length > limit) {
            throw new PayloadTooLargeException(limitMessage);
        }
        return bytes;
    }

    private void requireXlsxContentType(HttpExchange exchange) {
        String contentType = exchange.getRequestHeaders().getFirst("Content-Type");
        String mediaType = contentType == null ? "" : contentType.split(";", 2)[0].trim();
        if (!XLSX_CONTENT_TYPE.equalsIgnoreCase(mediaType)) {
            throw new UnsupportedMediaTypeException("人员名册必须使用 .xlsx 文件格式。");
        }
    }

    private long queryLong(HttpExchange exchange, String key) {
        String rawQuery = exchange.getRequestURI().getRawQuery();
        if (rawQuery == null || rawQuery.isBlank()) {
            throw new IllegalArgumentException("查询参数 " + key + " 不能为空。");
        }
        String rawValue = null;
        for (String pair : rawQuery.split("&")) {
            String[] parts = pair.split("=", 2);
            String candidateKey = URLDecoder.decode(parts[0], StandardCharsets.UTF_8);
            if (!key.equals(candidateKey)) {
                continue;
            }
            if (rawValue != null) {
                throw new IllegalArgumentException("查询参数 " + key + " 不能重复。");
            }
            rawValue = URLDecoder.decode(parts.length == 2 ? parts[1] : "", StandardCharsets.UTF_8);
        }
        if (rawValue == null || rawValue.isBlank()) {
            throw new IllegalArgumentException("查询参数 " + key + " 不能为空。");
        }
        try {
            long value = Long.parseLong(rawValue);
            if (value < 1) {
                throw new NumberFormatException();
            }
            return value;
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("查询参数 " + key + " 必须是正整数。");
        }
    }

    private void sendJson(HttpExchange exchange, int statusCode, Object payload) throws IOException {
        byte[] bytes = JsonUtil.toJson(payload).getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(statusCode, bytes.length);
        try (OutputStream outputStream = exchange.getResponseBody()) {
            outputStream.write(bytes);
        }
    }

    private void sendCsv(HttpExchange exchange, int statusCode, String filename, String csv) throws IOException {
        Headers headers = exchange.getResponseHeaders();
        headers.set("Content-Type", "text/csv; charset=UTF-8");
        headers.set("Content-Disposition", "attachment; filename=\"SASEE-NMC_work-points.csv\"; filename*=UTF-8''"
            + java.net.URLEncoder.encode(filename, StandardCharsets.UTF_8).replace("+", "%20"));
        byte[] bytes = csv.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(statusCode, bytes.length);
        try (OutputStream outputStream = exchange.getResponseBody()) {
            outputStream.write(bytes);
        }
    }

    private record RequestBody(Map<String, Object> values) {
        private String string(String key) {
            Object value = values.get(key);
            return value == null ? "" : String.valueOf(value);
        }

        private long longValue(String key) {
            Object value = values.get(key);
            if (value instanceof Number number) {
                return number.longValue();
            }
            String raw = string(key).trim();
            if (raw.isEmpty()) {
                return 0;
            }
            try {
                return Long.parseLong(raw);
            } catch (NumberFormatException exception) {
                throw new IllegalArgumentException(key + " 必须是整数。");
            }
        }

        private double doubleValue(String key) {
            Object value = values.get(key);
            if (value instanceof Number number) {
                return number.doubleValue();
            }
            String raw = string(key).trim();
            if (raw.isEmpty()) {
                return 0;
            }
            try {
                double parsed = Double.parseDouble(raw);
                if (!Double.isFinite(parsed)) {
                    throw new NumberFormatException();
                }
                return parsed;
            } catch (NumberFormatException exception) {
                throw new IllegalArgumentException(key + " 必须是有限数字。");
            }
        }

        private double doubleValue(String key, double fallback) {
            return values.containsKey(key) ? doubleValue(key) : fallback;
        }

        private boolean booleanValue(String key, boolean fallback) {
            Object value = values.get(key);
            if (value == null) {
                return fallback;
            }
            if (value instanceof Boolean booleanValue) {
                return booleanValue;
            }
            return switch (String.valueOf(value).trim().toLowerCase()) {
                case "true", "1" -> true;
                case "false", "0" -> false;
                default -> throw new IllegalArgumentException(key + " 必须是布尔值。");
            };
        }
    }

    /** 仅解析 V1 请求所需的扁平 JSON 对象，并正确处理字符串转义。 */
    private static final class FlatJsonParser {
        private final String source;
        private int index;

        private FlatJsonParser(String source) {
            this.source = source == null ? "" : source;
        }

        private static Map<String, Object> parse(String source) {
            FlatJsonParser parser = new FlatJsonParser(source);
            parser.skipWhitespace();
            parser.expect('{');
            Map<String, Object> values = new LinkedHashMap<>();
            parser.skipWhitespace();
            if (parser.peek('}')) {
                parser.index++;
                parser.ensureEnd();
                return values;
            }
            while (true) {
                parser.skipWhitespace();
                String key = parser.parseString();
                if (values.containsKey(key)) {
                    throw parser.error("JSON 字段不能重复: " + key);
                }
                parser.skipWhitespace();
                parser.expect(':');
                parser.skipWhitespace();
                values.put(key, parser.parseValue());
                parser.skipWhitespace();
                if (parser.peek('}')) {
                    parser.index++;
                    parser.ensureEnd();
                    return values;
                }
                parser.expect(',');
            }
        }

        private Object parseValue() {
            if (peek('"')) {
                return parseString();
            }
            if (consumeLiteral("true")) {
                return true;
            }
            if (consumeLiteral("false")) {
                return false;
            }
            if (consumeLiteral("null")) {
                return null;
            }
            if (index < source.length() && (source.charAt(index) == '-' || Character.isDigit(source.charAt(index)))) {
                return parseNumber();
            }
            throw error("只支持扁平 JSON 的字符串、数字、布尔值和 null。");
        }

        private Number parseNumber() {
            int start = index;
            if (peek('-')) {
                index++;
            }
            readDigits();
            boolean decimal = false;
            if (peek('.')) {
                decimal = true;
                index++;
                readDigits();
            }
            if (peek('e') || peek('E')) {
                decimal = true;
                index++;
                if (peek('+') || peek('-')) {
                    index++;
                }
                readDigits();
            }
            String raw = source.substring(start, index);
            try {
                return decimal ? Double.parseDouble(raw) : Long.parseLong(raw);
            } catch (NumberFormatException exception) {
                throw error("JSON 数字格式错误。");
            }
        }

        private void readDigits() {
            int start = index;
            while (index < source.length() && Character.isDigit(source.charAt(index))) {
                index++;
            }
            if (start == index) {
                throw error("JSON 数字格式错误。");
            }
        }

        private String parseString() {
            expect('"');
            StringBuilder result = new StringBuilder();
            while (index < source.length()) {
                char current = source.charAt(index++);
                if (current == '"') {
                    return result.toString();
                }
                if (current < 0x20) {
                    throw error("JSON 字符串包含非法控制字符。");
                }
                if (current != '\\') {
                    result.append(current);
                    continue;
                }
                if (index >= source.length()) {
                    throw error("JSON 字符串转义不完整。");
                }
                char escaped = source.charAt(index++);
                switch (escaped) {
                    case '"', '\\', '/' -> result.append(escaped);
                    case 'b' -> result.append('\b');
                    case 'f' -> result.append('\f');
                    case 'n' -> result.append('\n');
                    case 'r' -> result.append('\r');
                    case 't' -> result.append('\t');
                    case 'u' -> result.append(parseUnicode());
                    default -> throw error("不支持的 JSON 转义: \\" + escaped);
                }
            }
            throw error("JSON 字符串缺少结束引号。");
        }

        private char parseUnicode() {
            if (index + 4 > source.length()) {
                throw error("Unicode 转义不完整。");
            }
            String hex = source.substring(index, index + 4);
            index += 4;
            try {
                return (char) Integer.parseInt(hex, 16);
            } catch (NumberFormatException exception) {
                throw error("Unicode 转义格式错误。");
            }
        }

        private boolean consumeLiteral(String literal) {
            if (source.startsWith(literal, index)) {
                index += literal.length();
                return true;
            }
            return false;
        }

        private void ensureEnd() {
            skipWhitespace();
            if (index != source.length()) {
                throw error("JSON 对象后存在多余内容。");
            }
        }

        private void expect(char expected) {
            if (index >= source.length() || source.charAt(index) != expected) {
                throw error("JSON 格式错误，缺少 " + expected + "。");
            }
            index++;
        }

        private boolean peek(char value) {
            return index < source.length() && source.charAt(index) == value;
        }

        private void skipWhitespace() {
            while (index < source.length() && Character.isWhitespace(source.charAt(index))) {
                index++;
            }
        }

        private IllegalArgumentException error(String message) {
            return new IllegalArgumentException(message + "（位置 " + index + "）");
        }
    }

    private static final class PayloadTooLargeException extends IllegalArgumentException {
        private PayloadTooLargeException(String message) {
            super(message);
        }
    }

    private static final class UnsupportedMediaTypeException extends IllegalArgumentException {
        private UnsupportedMediaTypeException(String message) {
            super(message);
        }
    }
}
