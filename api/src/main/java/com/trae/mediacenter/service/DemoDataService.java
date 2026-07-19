package com.trae.mediacenter.service;

import com.trae.mediacenter.model.ApiModels.Activity;
import com.trae.mediacenter.model.ApiModels.BootstrapPayload;
import com.trae.mediacenter.model.ApiModels.DashboardMetric;
import com.trae.mediacenter.model.ApiModels.DashboardOverview;
import com.trae.mediacenter.model.ApiModels.LoginResponse;
import com.trae.mediacenter.model.ApiModels.OrganizationPayload;
import com.trae.mediacenter.model.ApiModels.OrganizationSummary;
import com.trae.mediacenter.model.ApiModels.ReportItem;
import com.trae.mediacenter.model.ApiModels.ReportsPayload;
import com.trae.mediacenter.model.ApiModels.RoleMatrixRow;
import com.trae.mediacenter.model.ApiModels.Submission;
import com.trae.mediacenter.model.ApiModels.Task;
import com.trae.mediacenter.model.ApiModels.UserSummary;
import com.trae.mediacenter.model.ApiModels.WorkGroup;
import com.trae.mediacenter.model.ApiModels.WorkHour;
import com.trae.mediacenter.model.ApiModels.WorkflowState;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public class DemoDataService {

    private static final Path SQLITE_DB_PATH = Path.of("api", "data", "media_center.db");
    private static final Path INIT_SQL_PATH = Path.of("api", "data", "init_media_center.sql");
    private static final List<String> WORK_GROUP_ORDER = List.of("新闻组", "摄影组", "节庆组", "机动组", "专栏组", "设计组");

    private List<IdentityAccount> identityAccounts = List.of();
    private List<UserSummary> users = List.of();
    private List<WorkGroup> workGroups = List.of();
    private final List<Activity> activities;
    private final List<Task> tasks;
    private final List<Submission> submissions;
    private final List<WorkHour> workHours;
    private final List<WorkflowState> workflowStates;
    private final List<OrganizationSummary> organizations;
    private final List<RoleMatrixRow> roleMatrix;

    public DemoDataService() {
        ensureDatabase();
        refreshIdentityData();
        this.activities = new ArrayList<>(buildActivities());
        this.tasks = new ArrayList<>(buildTasks());
        this.submissions = new ArrayList<>(buildSubmissions());
        this.workHours = new ArrayList<>(buildWorkHours());
        this.workflowStates = List.of(
            new WorkflowState("待分配", "任务已创建，等待分派执行人"),
            new WorkflowState("进行中", "任务已分配给执行人，正在推进中"),
            new WorkflowState("审核修改中", "任务正在审核或按意见修改中"),
            new WorkflowState("待填报工时", "任务内容已完成，等待填报工时"),
            new WorkflowState("待整理归档", "工时已填报，等待上传发布链接或归档材料"),
            new WorkflowState("已完成", "归档整理完成，可供辅导员下载和统计")
        );
        this.organizations = List.of(
            new OrganizationSummary(
                "本科学生会",
                "根据脱敏后的演示数据初始化到 SQLite 数据库，当前覆盖主席职务、部长、组长和骨干成员，并按新闻、摄影、节庆、机动、专栏、设计 6 个工作组维护。",
                List.of("主席职务", "宣传一部部长", "宣传二部负责人")
            )
        );
        this.roleMatrix = List.of(
            new RoleMatrixRow("辅导员", "学院老师", "全部组织、全部任务、全部工时", "组织配置、权限分发、导出统计、终审把关"),
            new RoleMatrixRow("主席和部长", "主席职务、宣传一部部长、宣传二部负责人", "分管部门与工作组", "任务统筹、工作组分配、工时审核、归档整理"),
            new RoleMatrixRow("组长", "宣传一部副部长、宣传二部副部长", "本组和本人负责任务", "骨干分配、进度跟进、本人执行和工时填报"),
            new RoleMatrixRow("骨干", "宣传一部、宣传二部成员", "本人参与任务", "提交成果、更新进度、填报工时")
        );
    }

    public DashboardOverview getDashboardOverview() {
        UserSummary currentUser = getCurrentUser();
        return new DashboardOverview(
            currentUser,
            buildDashboardMetrics(),
            tasks.stream().filter(task -> !"已完成".equals(task.status())).toList(),
            workHours.stream().filter(item -> "待审核".equals(item.reviewStatus())).toList(),
            List.copyOf(submissions),
            buildTaskStatusBoard(),
            buildGroupWorkload()
        );
    }

    public OrganizationPayload getOrganizationPayload() {
        refreshIdentityData();
        return new OrganizationPayload(organizations, workGroups, roleMatrix);
    }

    public ReportsPayload getReportsPayload() {
        return new ReportsPayload(buildTaskStatusBoard(), buildGroupWorkload());
    }

    public List<Activity> getActivities() {
        return List.copyOf(activities);
    }

    public List<Task> getTasks() {
        return List.copyOf(tasks);
    }

    public List<WorkHour> getWorkHours() {
        return List.copyOf(workHours);
    }

    public List<WorkflowState> getWorkflowStates() {
        return workflowStates;
    }

    public List<UserSummary> getUsers() {
        refreshIdentityData();
        return users;
    }

    public UserSummary getCurrentUser() {
        refreshIdentityData();
        return users.stream()
            .filter(user -> "COUNSELOR".equals(user.role()))
            .findFirst()
            .orElseGet(() -> users.getFirst());
    }

    public LoginResponse login(String account, String password) {
        refreshIdentityData();

        String normalizedAccount = safeTrim(account);
        String normalizedPassword = safeTrim(password);
        if (normalizedAccount.isEmpty()) {
            return new LoginResponse(false, "请输入姓名或学号。", null);
        }
        if (normalizedPassword.isEmpty()) {
            return new LoginResponse(false, "请输入密码。", null);
        }

        IdentityAccount matchedAccount = identityAccounts.stream()
            .filter(item -> item.matchesAccount(normalizedAccount))
            .findFirst()
            .orElse(null);

        if (matchedAccount == null) {
            return new LoginResponse(false, "未找到该成员，请核对数据库中的姓名或学号。", null);
        }
        if (!Objects.equals(matchedAccount.passwordHash(), sha256Hex(normalizedPassword))) {
            return new LoginResponse(false, "密码不正确，请联系管理员初始化或重置密码。", null);
        }
        return new LoginResponse(true, "登录成功", matchedAccount.toUserSummary());
    }

    public Task updateTaskStatus(Long taskId, String status) {
        int index = findTaskIndex(taskId);
        Task current = tasks.get(index);
        Task updated = new Task(
            current.id(),
            current.activityId(),
            current.taskName(),
            current.taskType(),
            current.groupName(),
            current.assigneeName(),
            current.reviewerName(),
            safeTrim(status).isEmpty() ? current.status() : status,
            current.deadline(),
            current.needWorkHour(),
            current.priority(),
            current.archiveLink(),
            current.archiveTitle()
        );
        tasks.set(index, updated);
        return updated;
    }

    public WorkHour reviewWorkHour(Long workHourId, String status, String comment) {
        int index = findWorkHourIndex(workHourId);
        WorkHour current = workHours.get(index);
        WorkHour updated = new WorkHour(
            current.id(),
            current.taskId(),
            current.userName(),
            current.hours(),
            current.workDate(),
            safeTrim(status).isEmpty() ? current.reviewStatus() : status,
            safeTrim(comment)
        );
        workHours.set(index, updated);
        return updated;
    }

    public BootstrapPayload getBootstrapPayload() {
        refreshIdentityData();
        return new BootstrapPayload(
            getCurrentUser(),
            users,
            getActivities(),
            getTasks(),
            List.copyOf(submissions),
            getWorkHours(),
            workGroups,
            workflowStates,
            getDashboardOverview(),
            getOrganizationPayload(),
            getReportsPayload()
        );
    }

    private void ensureDatabase() {
        try {
            Files.createDirectories(SQLITE_DB_PATH.getParent());
            boolean needsInit = !Files.exists(SQLITE_DB_PATH);
            if (!needsInit) {
                String tableCount = runScalarQuery("SELECT COUNT(*) FROM sqlite_master WHERE type='table' AND name='users';");
                needsInit = !"1".equals(tableCount);
            }
            if (!needsInit) {
                String userCount = runScalarQuery("SELECT COUNT(*) FROM users;");
                needsInit = "0".equals(userCount);
            }
            if (needsInit) {
                applySqlScript(Files.readString(INIT_SQL_PATH, StandardCharsets.UTF_8));
            }
        } catch (IOException exception) {
            throw new IllegalStateException("初始化 SQLite 数据库失败", exception);
        }
    }

    private void refreshIdentityData() {
        this.identityAccounts = loadIdentityAccountsFromDb();
        this.users = identityAccounts.stream().map(IdentityAccount::toUserSummary).toList();
        this.workGroups = loadWorkGroupsFromDb(users);
    }

    private List<IdentityAccount> loadIdentityAccountsFromDb() {
        String sql = """
            SELECT
                u.id,
                u.name,
                u.student_no,
                u.login_name,
                u.password_hash,
                u.phone,
                u.role,
                u.post_name,
                u.organization,
                COALESCE((
                    SELECT group_concat(group_name, '|')
                    FROM (
                        SELECT group_name
                        FROM managed_groups
                        WHERE user_id = u.id
                        ORDER BY sort_order
                    )
                ), '') AS managed_groups,
                COALESCE((
                    SELECT group_concat(group_id, '|')
                    FROM (
                        SELECT group_id
                        FROM user_groups
                        WHERE user_id = u.id
                        ORDER BY group_id
                    )
                ), '') AS group_ids
            FROM users u
            WHERE u.status = 'ACTIVE'
            ORDER BY u.id;
            """;

        return runQuery(sql).stream()
            .map(line -> line.split("\t", -1))
            .map(columns -> new IdentityAccount(
                Long.parseLong(columns[0]),
                columns[1],
                columns[2],
                columns[3],
                columns[4],
                columns[5],
                columns[6],
                columns[7],
                columns[8],
                splitPipeValues(columns[9]),
                splitPipeLongs(columns[10])
            ))
            .toList();
    }

    private List<WorkGroup> loadWorkGroupsFromDb(List<UserSummary> userSummaries) {
        String sql = """
            SELECT id, name, organization
            FROM work_groups
            ORDER BY id;
            """;

        return runQuery(sql).stream()
            .map(line -> line.split("\t", -1))
            .map(columns -> {
                long groupId = Long.parseLong(columns[0]);
                String groupName = columns[1];
                List<String> managerNames = userSummaries.stream()
                    .filter(user -> "MINISTER".equals(user.role()) && user.managedGroups().contains(groupName))
                    .map(UserSummary::name)
                    .toList();
                String leaderName = userSummaries.stream()
                    .filter(user -> "LEADER".equals(user.role()) && user.groupIds().contains(groupId))
                    .map(UserSummary::name)
                    .findFirst()
                    .orElse("待补充");
                int memberCount = (int) userSummaries.stream()
                    .filter(user -> user.groupIds().contains(groupId))
                    .count();
                return new WorkGroup(groupId, groupName, columns[2], managerNames, leaderName, memberCount);
            })
            .toList();
    }

    private List<Activity> buildActivities() {
        return List.of(
            new Activity(
                101L,
                "学院品牌活动专题宣传",
                "本科学生会",
                "学院重点活动",
                "推进中",
                "2026-09-18 19:00",
                "2026-09-18 20:10",
                "演示主席",
                "围绕学院重点活动统筹新闻稿、摄影图集、设计物料和归档链接整理。"
            ),
            new Activity(
                102L,
                "新生季专题推送",
                "本科学生会",
                "迎新专题",
                "待发布",
                "2026-09-22 18:30",
                null,
                "演示部长A",
                "宣传一部统筹稿件、专栏和节庆内容，宣传二部支援设计和摄影素材。"
            ),
            new Activity(
                103L,
                "学院专栏月度归档",
                "本科学生会",
                "专栏汇编",
                "已归档",
                "2026-09-10 12:00",
                "2026-09-10 12:05",
                "演示组长02",
                "整理本月专栏成果包、发布链接和工时记录，便于辅导员统一下载。"
            )
        );
    }

    private List<Task> buildTasks() {
        return List.of(
            new Task(201L, 101L, "学院品牌活动新闻稿统稿", "新闻稿", "新闻组", "演示成员04", "演示部长A", "进行中", "2026-09-17 23:00", true, "高", "https://mp.weixin.qq.com/s/example-news", "新闻稿预览链接"),
            new Task(202L, 101L, "活动摄影直播图整理", "摄影", "摄影组", "演示成员01", "演示部长B", "审核修改中", "2026-09-18 21:00", true, "高", "https://photo.example.edu.cn/activity-live", "摄影直播图发布页"),
            new Task(203L, 102L, "迎新主题海报版式设计", "设计", "设计组", "演示成员18", "演示部长C", "待分配", "2026-09-22 16:00", true, "中", null, null),
            new Task(204L, 103L, "学院专栏月度归档整理", "专栏", "专栏组", "演示成员03", "演示组长02", "已完成", "2026-09-11 18:00", true, "低", "https://news.example.edu.cn/column-archive", "专栏归档下载页"),
            new Task(205L, 101L, "活动现场机动保障排班", "机动", "机动组", "演示成员06", "演示主席", "审核修改中", "2026-09-18 22:00", true, "中", "https://docs.example.edu.cn/activity-support", "机动保障记录"),
            new Task(206L, 101L, "节庆活动工时补录", "工时收尾", "节庆组", "演示组长03", "演示部长A", "待填报工时", "2026-09-19 12:00", true, "中", null, null)
        );
    }

    private List<Submission> buildSubmissions() {
        return List.of(
            new Submission(301L, 202L, "演示成员01", "摄影图集", "2026-09-18 20:40", "待审核", "活动摄影精选-第一版.zip"),
            new Submission(302L, 205L, "演示成员06", "机动记录", "2026-09-18 21:25", "打回修改", "活动现场保障清单-v2.xlsx"),
            new Submission(303L, 204L, "演示成员03", "专栏归档", "2026-09-11 17:40", "已通过", "学院专栏归档包.zip")
        );
    }

    private List<WorkHour> buildWorkHours() {
        return List.of(
            new WorkHour(401L, 206L, "演示组长03", 3.5, "2026-09-18", "待审核", ""),
            new WorkHour(402L, 204L, "演示成员03", 2.0, "2026-09-11", "已通过", "归档完整，可计入月度汇总。"),
            new WorkHour(403L, 205L, "演示成员06", 1.5, "2026-09-18", "已驳回", "请补充现场保障记录说明后重新提交。"),
            new WorkHour(404L, 201L, "演示成员04", 2.5, "2026-09-17", "已通过", "完成新闻稿首版统稿。"),
            new WorkHour(405L, 201L, "演示成员01", 1.5, "2026-09-17", "已通过", "补充新闻稿配图和现场素材。"),
            new WorkHour(406L, 202L, "演示成员01", 3.0, "2026-09-18", "待审核", "完成摄影直播图初版。"),
            new WorkHour(407L, 202L, "演示成员15", 1.0, "2026-09-18", "待审核", "协助整理相册版式和图组选片。")
        );
    }

    private List<DashboardMetric> buildDashboardMetrics() {
        long inProgress = tasks.stream().filter(task -> "进行中".equals(task.status())).count();
        long waitingArchive = tasks.stream().filter(task -> "待整理归档".equals(task.status())).count();
        long pendingReview = workHours.stream().filter(item -> "待审核".equals(item.reviewStatus())).count();
        return List.of(
            new DashboardMetric("全部任务", String.valueOf(tasks.size()), "覆盖当前活动周期内的全部任务"),
            new DashboardMetric("进行中任务", String.valueOf(inProgress), "正在由工作组和成员推进"),
            new DashboardMetric("待整理归档", String.valueOf(waitingArchive), "等待补齐发布链接或成果材料"),
            new DashboardMetric("待审工时", String.valueOf(pendingReview), "审核后纳入成员工作量统计")
        );
    }

    private List<ReportItem> buildTaskStatusBoard() {
        List<String> order = List.of("待分配", "进行中", "审核修改中", "待填报工时", "待整理归档", "已完成");
        return order.stream()
            .map(status -> new ReportItem(status, (int) tasks.stream().filter(task -> status.equals(task.status())).count()))
            .toList();
    }

    private List<ReportItem> buildGroupWorkload() {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (String groupName : WORK_GROUP_ORDER) {
            counts.put(groupName, 0);
        }
        for (Task task : tasks) {
            counts.computeIfPresent(task.groupName(), (key, value) -> value + 1);
        }
        return counts.entrySet().stream()
            .map(entry -> new ReportItem(entry.getKey(), entry.getValue()))
            .toList();
    }

    private int findTaskIndex(Long taskId) {
        for (int index = 0; index < tasks.size(); index++) {
            if (Objects.equals(tasks.get(index).id(), taskId)) {
                return index;
            }
        }
        throw new IllegalArgumentException("未找到任务: " + taskId);
    }

    private int findWorkHourIndex(Long workHourId) {
        for (int index = 0; index < workHours.size(); index++) {
            if (Objects.equals(workHours.get(index).id(), workHourId)) {
                return index;
            }
        }
        throw new IllegalArgumentException("未找到工时记录: " + workHourId);
    }

    private void applySqlScript(String sql) {
        ProcessBuilder builder = new ProcessBuilder("sqlite3", SQLITE_DB_PATH.toString());
        builder.redirectErrorStream(true);
        try {
            Process process = builder.start();
            try (OutputStream outputStream = process.getOutputStream()) {
                outputStream.write(sql.getBytes(StandardCharsets.UTF_8));
            }
            String output = readAll(process.getInputStream());
            int exitCode = process.waitFor();
            if (exitCode != 0) {
                throw new IllegalStateException("执行 SQLite 初始化脚本失败: " + output);
            }
        } catch (IOException | InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("执行 SQLite 初始化脚本失败", exception);
        }
    }

    private List<String> runQuery(String sql) {
        ProcessBuilder builder = new ProcessBuilder(
            "sqlite3",
            "-noheader",
            "-separator",
            "\t",
            SQLITE_DB_PATH.toString(),
            sql
        );
        builder.redirectErrorStream(true);
        try {
            Process process = builder.start();
            String output = readAll(process.getInputStream());
            int exitCode = process.waitFor();
            if (exitCode != 0) {
                throw new IllegalStateException("执行 SQLite 查询失败: " + output);
            }
            return output.isBlank() ? List.of() : output.lines().toList();
        } catch (IOException | InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("执行 SQLite 查询失败", exception);
        }
    }

    private String runScalarQuery(String sql) {
        List<String> rows = runQuery(sql);
        return rows.isEmpty() ? "" : rows.getFirst().trim();
    }

    private String readAll(InputStream inputStream) throws IOException {
        return new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
    }

    private List<String> splitPipeValues(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        return List.of(raw.split("\\|"));
    }

    private List<Long> splitPipeLongs(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        return List.of(raw.split("\\|")).stream()
            .filter(value -> !value.isBlank())
            .map(Long::parseLong)
            .toList();
    }

    private String safeTrim(String value) {
        return value == null ? "" : value.trim();
    }

    private String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(bytes);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("当前环境不支持 SHA-256", exception);
        }
    }

    private record IdentityAccount(
        long id,
        String name,
        String studentNo,
        String loginName,
        String passwordHash,
        String phone,
        String role,
        String postName,
        String organization,
        List<String> managedGroups,
        List<Long> groupIds
    ) {
        private boolean matchesAccount(String account) {
            String normalized = account.trim();
            return normalized.equals(loginName) || normalized.equals(studentNo) || normalized.equals(name);
        }

        private UserSummary toUserSummary() {
            return new UserSummary(
                id,
                loginName,
                name,
                studentNo,
                phone,
                role,
                postName,
                organization,
                managedGroups,
                groupIds
            );
        }
    }
}
