package org.sasee.nmc;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.sasee.nmc.model.ApiModels.ApiResponse;
import org.sasee.nmc.service.MediaCenterService;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MediaCenterApplication {

    private static final Pattern TASK_STATUS_PATH = Pattern.compile("^/api/tasks/(\\d+)/status$");
    private static final Pattern WORK_HOUR_REVIEW_PATH = Pattern.compile("^/api/workhours/(\\d+)/review$");
    private static final Pattern WORK_HOUR_PATH = Pattern.compile("^/api/workhours/(\\d+)$");
    private static final Pattern USER_PERMISSIONS_PATH = Pattern.compile("^/api/users/(\\d+)/permissions$");

    private final MediaCenterService mediaCenterService = new MediaCenterService();

    public static void main(String[] args) throws IOException {
        new MediaCenterApplication().start();
    }

    private void start() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(8080), 0);
        server.createContext("/api", this::handleApi);
        server.setExecutor(Executors.newFixedThreadPool(8));
        server.start();
        System.out.println("Media Center API is running at http://localhost:8080");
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

            if (matches(exchange, method, path, "GET", "/api/dashboard/overview")) {
                sendJson(exchange, 200, ApiResponse.ok(mediaCenterService.getDashboardOverview()));
                return;
            }
            if (matches(exchange, method, path, "GET", "/api/dashboard/bootstrap")) {
                sendJson(exchange, 200, ApiResponse.ok(mediaCenterService.getBootstrapPayload()));
                return;
            }
            if (matches(exchange, method, path, "GET", "/api/organizations/tree")) {
                sendJson(exchange, 200, ApiResponse.ok(mediaCenterService.getOrganizationPayload()));
                return;
            }
            if (matches(exchange, method, path, "GET", "/api/activities")) {
                sendJson(exchange, 200, ApiResponse.ok(mediaCenterService.getActivities()));
                return;
            }
            if (matches(exchange, method, path, "GET", "/api/calendar")) {
                sendJson(exchange, 200, ApiResponse.ok(mediaCenterService.getCalendarEntries()));
                return;
            }
            if (matches(exchange, method, path, "GET", "/api/tasks")) {
                sendJson(exchange, 200, ApiResponse.ok(mediaCenterService.getTasks()));
                return;
            }
            if (matches(exchange, method, path, "GET", "/api/workhours")) {
                sendJson(exchange, 200, ApiResponse.ok(mediaCenterService.getWorkHours()));
                return;
            }
            if (matches(exchange, method, path, "GET", "/api/settings/workflow-states")) {
                sendJson(exchange, 200, ApiResponse.ok(mediaCenterService.getWorkflowStates()));
                return;
            }
            if (matches(exchange, method, path, "GET", "/api/reports/summary")) {
                sendJson(exchange, 200, ApiResponse.ok(mediaCenterService.getReportsPayload()));
                return;
            }
            if (matches(exchange, method, path, "POST", "/api/auth/login")) {
                String body = readBody(exchange.getRequestBody());
                String account = extractString(body, "account");
                String password = extractString(body, "password");
                sendJson(exchange, 200, ApiResponse.ok(mediaCenterService.login(account, password)));
                return;
            }
            if (matches(exchange, method, path, "POST", "/api/tasks/publish")) {
                String body = readBody(exchange.getRequestBody());
                sendJson(exchange, 200, ApiResponse.ok(mediaCenterService.publishTask(
                    extractLong(body, "activityId"),
                    extractString(body, "publishDate"),
                    extractString(body, "taskName"),
                    extractString(body, "taskType"),
                    extractString(body, "groupName"),
                    extractString(body, "assigneeName"),
                    extractString(body, "reviewerName"),
                    extractString(body, "deadline"),
                    extractString(body, "priority"),
                    extractLong(body, "operatorId")
                )));
                return;
            }

            Matcher taskMatcher = TASK_STATUS_PATH.matcher(path);
            if ("PATCH".equalsIgnoreCase(method) && taskMatcher.matches()) {
                String body = readBody(exchange.getRequestBody());
                String status = extractString(body, "status");
                long taskId = Long.parseLong(taskMatcher.group(1));
                sendJson(exchange, 200, ApiResponse.ok(mediaCenterService.updateTaskStatus(taskId, status)));
                return;
            }

            Matcher workHourMatcher = WORK_HOUR_REVIEW_PATH.matcher(path);
            if ("PATCH".equalsIgnoreCase(method) && workHourMatcher.matches()) {
                String body = readBody(exchange.getRequestBody());
                String status = extractString(body, "status");
                String comment = extractString(body, "comment");
                long workHourId = Long.parseLong(workHourMatcher.group(1));
                sendJson(exchange, 200, ApiResponse.ok(mediaCenterService.reviewWorkHour(workHourId, status, comment)));
                return;
            }

            Matcher workHourEditMatcher = WORK_HOUR_PATH.matcher(path);
            if ("PATCH".equalsIgnoreCase(method) && workHourEditMatcher.matches()) {
                String body = readBody(exchange.getRequestBody());
                long workHourId = Long.parseLong(workHourEditMatcher.group(1));
                sendJson(exchange, 200, ApiResponse.ok(mediaCenterService.updateWorkHour(
                    workHourId,
                    extractDouble(body, "hours"),
                    extractString(body, "comment")
                )));
                return;
            }

            Matcher userPermissionsMatcher = USER_PERMISSIONS_PATH.matcher(path);
            if ("PATCH".equalsIgnoreCase(method) && userPermissionsMatcher.matches()) {
                String body = readBody(exchange.getRequestBody());
                long userId = Long.parseLong(userPermissionsMatcher.group(1));
                sendJson(exchange, 200, ApiResponse.ok(mediaCenterService.updateUserMenuPermissions(
                    userId,
                    extractString(body, "permissionCodes"),
                    extractLong(body, "operatorId")
                )));
                return;
            }

            sendJson(exchange, 404, ApiResponse.fail(Map.of("message", "未找到接口: " + path)));
        } catch (SecurityException exception) {
            sendJson(exchange, 403, ApiResponse.fail(Map.of("message", exception.getMessage())));
        } catch (IllegalArgumentException exception) {
            sendJson(exchange, 400, ApiResponse.fail(Map.of("message", exception.getMessage())));
        } catch (Exception exception) {
            sendJson(exchange, 500, ApiResponse.fail(Map.of("message", "服务内部错误", "detail", exception.getMessage())));
        }
    }

    private boolean matches(HttpExchange exchange, String method, String path, String expectedMethod, String expectedPath) {
        return expectedMethod.equalsIgnoreCase(method) && expectedPath.equals(path);
    }

    private void applyCors(Headers headers) {
        headers.add("Access-Control-Allow-Origin", "*");
        headers.add("Access-Control-Allow-Methods", "GET,POST,PATCH,OPTIONS");
        headers.add("Access-Control-Allow-Headers", "Content-Type");
        headers.add("Content-Type", "application/json; charset=UTF-8");
    }

    private String readBody(InputStream inputStream) throws IOException {
        return new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
    }

    private String extractString(String json, String key) {
        if (json == null || json.isBlank()) {
            return "";
        }
        Pattern pattern = Pattern.compile("\"" + Pattern.quote(key) + "\"\\s*:\\s*\"([^\"]*)\"");
        Matcher matcher = pattern.matcher(json);
        return matcher.find() ? matcher.group(1) : "";
    }

    private double extractDouble(String json, String key) {
        String value = extractString(json, key);
        if (value.isBlank()) {
            return 0;
        }
        return Double.parseDouble(value);
    }

    private long extractLong(String json, String key) {
        if (json == null || json.isBlank()) {
            return 0;
        }
        Pattern pattern = Pattern.compile(
            "\"" + Pattern.quote(key) + "\"\\s*:\\s*(?:\"(\\d+)\"|(\\d+))"
        );
        Matcher matcher = pattern.matcher(json);
        if (!matcher.find()) {
            return 0;
        }
        String value = matcher.group(1) != null ? matcher.group(1) : matcher.group(2);
        return Long.parseLong(value);
    }

    private void sendJson(HttpExchange exchange, int statusCode, Object payload) throws IOException {
        byte[] bytes = JsonUtil.toJson(payload).getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(statusCode, bytes.length);
        try (OutputStream outputStream = exchange.getResponseBody()) {
            outputStream.write(bytes);
        }
    }
}
