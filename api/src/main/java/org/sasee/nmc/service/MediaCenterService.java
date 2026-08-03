package org.sasee.nmc.service;

import org.sasee.nmc.model.ApiModels.Activity;
import org.sasee.nmc.model.ApiModels.BootstrapPayload;
import org.sasee.nmc.model.ApiModels.CalendarEntry;
import org.sasee.nmc.model.ApiModels.DashboardMetric;
import org.sasee.nmc.model.ApiModels.DashboardOverview;
import org.sasee.nmc.model.ApiModels.LoginResponse;
import org.sasee.nmc.model.ApiModels.OrganizationPayload;
import org.sasee.nmc.model.ApiModels.OrganizationSummary;
import org.sasee.nmc.model.ApiModels.PublishTaskResult;
import org.sasee.nmc.model.ApiModels.ReportItem;
import org.sasee.nmc.model.ApiModels.ReportsPayload;
import org.sasee.nmc.model.ApiModels.RoleMatrixRow;
import org.sasee.nmc.model.ApiModels.Submission;
import org.sasee.nmc.model.ApiModels.Task;
import org.sasee.nmc.model.ApiModels.UserSummary;
import org.sasee.nmc.model.ApiModels.WorkGroup;
import org.sasee.nmc.model.ApiModels.WorkHour;
import org.sasee.nmc.model.ApiModels.WorkflowState;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public class MediaCenterService {

    private static final Path SQLITE_DB_PATH = Path.of(
        System.getenv().getOrDefault(
            "SASEE_NMC_DB_PATH",
            Path.of("api", "database", "sqlite", "media_center.db").toString()
        )
    );
    private static final Path SCHEMA_SQL_PATH = Path.of("api", "database", "schema.sql");
    private static final Path USERS_PERMISSIONS_SQL_PATH = Path.of("api", "database", "seeds", "users_permissions.sql");
    private static final Path CALENDAR_SEED_SQL_PATH = Path.of("api", "database", "seeds", "calendar_entries.sql");
    private static final List<String> WORK_GROUP_ORDER = List.of("机动组");
    private static final List<String> MENU_PERMISSION_ORDER = List.of(
        "ORGANIZATION",
        "ACTIVITIES",
        "CALENDAR",
        "PUBLISH_TASK",
        "TASKS",
        "WORKHOURS",
        "REPORTS",
        "SETTINGS"
    );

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

    public MediaCenterService() {
        ensureDatabase();
        refreshIdentityData();
        this.activities = new ArrayList<>(buildActivities());
        this.tasks = new ArrayList<>(buildTasks());
        this.submissions = new ArrayList<>(buildSubmissions());
        this.workHours = new ArrayList<>(buildWorkHours());
        this.workflowStates = List.of(
            new WorkflowState("待分配", "宣传日历创建，等待分派执行人"),
            new WorkflowState("进行中", "任务已分配给执行人，正在推进中"),
            new WorkflowState("审核修改中", "任务正在审核或按意见修改中"),
            new WorkflowState("待填报工时", "任务内容已完成，等待填报工时"),
            new WorkflowState("待整理归档", "工时已填报，等待上传发布链接"),
            new WorkflowState("已完成", "归档整理完成，可供辅导员下载和统计")
        );
        this.organizations = List.of(
            new OrganizationSummary(
                "本科学生会",
                "当前录入 7 个真实测试账号。主席和部长按组织统筹，魏猛宇负责机动组，贾溪湍参加机动组。",
                List.of("学生会主席", "宣传一部部长", "宣传二部部长")
            )
        );
        this.roleMatrix = List.of(
            new RoleMatrixRow("辅导员", "学院老师", "全部组织、全部任务、全部工时", "组织配置、权限分发、导出统计、终审把关"),
            new RoleMatrixRow("主席和部长", "学生会主席、宣传一部部长、宣传二部部长", "本组织任务与人员，不参加工作组", "任务统筹、工作组分配、工时审核、归档整理"),
            new RoleMatrixRow("组长", "机动组组长", "负责的工作组和本人负责任务", "骨干分配、进度跟进、本人执行和工时填报"),
            new RoleMatrixRow("骨干", "机动组骨干", "本人参加工作组及参与任务", "提交成果、更新进度、填报工时")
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

    /** 从 SQLite 读取宣传日历条目，供所有角色查看。 */
    public List<CalendarEntry> getCalendarEntries() {
        return loadCalendarEntriesFromDb();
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
            return new LoginResponse(false, "请输入账号（学号或工号）。", null);
        }
        if (normalizedPassword.isEmpty()) {
            return new LoginResponse(false, "请输入密码。", null);
        }

        IdentityAccount matchedAccount = identityAccounts.stream()
            .filter(item -> item.matchesAccount(normalizedAccount))
            .findFirst()
            .orElse(null);

        if (matchedAccount == null) {
            return new LoginResponse(false, "未找到该账号，请核对学号或工号。", null);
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

    /** 审核前允许主席部长修正工时数与说明，工时状态保持不变。 */
    public WorkHour updateWorkHour(Long workHourId, double hours, String comment) {
        int index = findWorkHourIndex(workHourId);
        WorkHour current = workHours.get(index);
        WorkHour updated = new WorkHour(
            current.id(),
            current.taskId(),
            current.userName(),
            hours > 0 ? hours : current.hours(),
            current.workDate(),
            current.reviewStatus(),
            safeTrim(comment).isEmpty() ? current.reviewComment() : safeTrim(comment)
        );
        workHours.set(index, updated);
        return updated;
    }

    /** 发布一条任务，并在同一次业务操作中生成共享宣传日历投影。 */
    public PublishTaskResult publishTask(
        Long activityId,
        String publishDate,
        String taskName,
        String taskType,
        String groupName,
        String assigneeName,
        String reviewerName,
        String deadline,
        String priority,
        Long operatorId
    ) {
        IdentityAccount operator = requireOperatorWithPermission(operatorId, "PUBLISH_TASK");
        Activity activity = activities.stream()
            .filter(item -> Objects.equals(item.id(), activityId))
            .findFirst()
            .orElseThrow(() -> new IllegalArgumentException("未找到所属活动: " + activityId));

        String normalizedGroup = requiredValue(groupName, "工作组");
        boolean groupExists = workGroups.stream().anyMatch(item -> item.name().equals(normalizedGroup));
        if (!groupExists) {
            throw new IllegalArgumentException("未找到工作组: " + normalizedGroup);
        }

        long nextTaskId = tasks.stream().mapToLong(Task::id).max().orElse(200L) + 1;
        Task task = new Task(
            nextTaskId,
            activity.id(),
            requiredValue(taskName, "任务名称"),
            requiredValue(taskType, "任务类型"),
            normalizedGroup,
            requiredValue(assigneeName, "执行人"),
            requiredValue(reviewerName, "负责人"),
            "待分配",
            requiredValue(deadline, "截止时间"),
            true,
            requiredValue(priority, "优先级"),
            null,
            null
        );

        CalendarEntry calendarEntry = insertCalendarEntry(
            publishDate,
            activity.title(),
            task.taskName(),
            task.groupName(),
            task.reviewerName(),
            task.assigneeName(),
            task.status(),
            operator.name(),
            operator.role()
        );
        tasks.addFirst(task);
        return new PublishTaskResult(task, calendarEntry);
    }

    /** 辅导员为学生配置可见菜单；宣传日历始终保留。 */
    public UserSummary updateUserMenuPermissions(Long userId, String permissionCodes, Long operatorId) {
        IdentityAccount operator = findIdentityAccount(operatorId);
        if (!"COUNSELOR".equals(operator.role())) {
            throw new SecurityException("只有辅导员可以配置学生权限。");
        }

        IdentityAccount target = findIdentityAccount(userId);
        if ("COUNSELOR".equals(target.role())) {
            throw new IllegalArgumentException("不能修改辅导员账号的权限。");
        }

        Set<String> requestedCodes = new LinkedHashSet<>(splitPipeValues(permissionCodes));
        requestedCodes.add("CALENDAR");
        List<String> invalidCodes = requestedCodes.stream()
            .filter(code -> !MENU_PERMISSION_ORDER.contains(code))
            .toList();
        if (!invalidCodes.isEmpty()) {
            throw new IllegalArgumentException("包含无效权限码: " + String.join("、", invalidCodes));
        }

        List<String> orderedCodes = MENU_PERMISSION_ORDER.stream()
            .filter(requestedCodes::contains)
            .toList();
        String valuesSql = orderedCodes.stream()
            .map(code -> "(%d, '%s')".formatted(userId, escapeSql(code)))
            .reduce((left, right) -> left + "," + System.lineSeparator() + right)
            .orElseThrow();

        applySqlScript("""
            .bail on
            PRAGMA foreign_keys = ON;
            BEGIN IMMEDIATE;
            DELETE FROM user_menu_permissions WHERE user_id = %d;
            INSERT INTO user_menu_permissions (user_id, permission_code) VALUES
            %s;
            COMMIT;
            """.formatted(userId, valuesSql));
        refreshIdentityData();
        return users.stream()
            .filter(user -> Objects.equals(user.id(), userId))
            .findFirst()
            .orElseThrow(() -> new IllegalArgumentException("未找到成员: " + userId));
    }

    /** 写入单条宣传日历记录。 */
    private CalendarEntry insertCalendarEntry(
        String publishDate,
        String activityTitle,
        String taskName,
        String groupName,
        String ownerName,
        String assigneeName,
        String status,
        String operatorName,
        String operatorRole
    ) {
        long nextId = Long.parseLong(runScalarQuery("SELECT COALESCE(MAX(id), 1000) + 1 FROM calendar_entries;"));
        String now = currentTimestamp();
        String sql = """
            INSERT INTO calendar_entries (
                id, publish_date, activity_title, task_name, group_name, owner_name, assignee_name, status,
                published_by, published_by_role, updated_by, updated_at
            ) VALUES (
                %d, '%s', '%s', '%s', '%s', '%s', '%s', '%s',
                '%s', '%s', '%s', '%s'
            );
            """.formatted(
            nextId,
            escapeSql(requiredValue(publishDate, "预计发布时间")),
            escapeSql(requiredValue(activityTitle, "所属活动")),
            escapeSql(requiredValue(taskName, "工作任务")),
            escapeSql(requiredValue(groupName, "工作组")),
            escapeSql(requiredValue(ownerName, "负责人")),
            escapeSql(requiredValue(assigneeName, "执行人")),
            escapeSql(requiredValue(status, "当前阶段")),
            escapeSql(requiredValue(operatorName, "发布人")),
            escapeSql(operatorRole),
            escapeSql(requiredValue(operatorName, "维护人")),
            escapeSql(now)
        );
        applySqlScript(sql);
        return findCalendarEntryById(nextId);
    }

    public BootstrapPayload getBootstrapPayload() {
        refreshIdentityData();
        return new BootstrapPayload(
            getCurrentUser(),
            users,
            getActivities(),
            getCalendarEntries(),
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

    /** 初始化 SQLite 目录与表结构；初始数据只在数据库第一次创建时写入。 */
    private void ensureDatabase() {
        try {
            Files.createDirectories(SQLITE_DB_PATH.getParent());
            boolean hasExistingPersistentSchema = hasExistingPersistentSchema();
            if (!hasExistingPersistentSchema) {
                initializeNewDatabase();
                return;
            }

            applySqlFile(SCHEMA_SQL_PATH);
            ensureUserIdentityTagColumn();
            ensureDefaultMenuPermissions();
            markInitialSeedApplied();
        } catch (IOException exception) {
            throw new IllegalStateException("初始化 SQLite 数据库失败", exception);
        }
    }

    /** 只要数据库已有任一业务表，就进入持续维护模式，空表也不会触发自动回填。 */
    private boolean hasExistingPersistentSchema() {
        if (!Files.exists(SQLITE_DB_PATH)) {
            return false;
        }
        String tableCount = runScalarQuery("""
            SELECT COUNT(*)
            FROM sqlite_master
            WHERE type = 'table'
              AND name NOT LIKE 'sqlite_%';
            """);
        return !"0".equals(tableCount);
    }

    /** 在一个事务中创建全新数据库并导入首次使用所需的初始数据。 */
    private void initializeNewDatabase() throws IOException {
        String initializationSql = """
            .bail on
            .timeout 5000
            PRAGMA foreign_keys = ON;
            BEGIN IMMEDIATE;
            """
            + Files.readString(SCHEMA_SQL_PATH, StandardCharsets.UTF_8)
            + System.lineSeparator()
            + Files.readString(USERS_PERMISSIONS_SQL_PATH, StandardCharsets.UTF_8)
            + System.lineSeparator()
            + Files.readString(CALENDAR_SEED_SQL_PATH, StandardCharsets.UTF_8)
            + System.lineSeparator()
            + """
            INSERT OR REPLACE INTO system_metadata (metadata_key, metadata_value, updated_at)
            VALUES ('initial_seed_version', '1', CURRENT_TIMESTAMP);
            COMMIT;
            """;
        applySqlScript(initializationSql);
    }

    /** 为旧版数据库补充初始化标记；已有标记和时间不作修改。 */
    private void markInitialSeedApplied() {
        applySqlScript("""
            INSERT OR IGNORE INTO system_metadata (metadata_key, metadata_value, updated_at)
            VALUES ('initial_seed_version', '1', CURRENT_TIMESTAMP);
            """);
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
                u.identity_tag,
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
                ), '') AS group_ids,
                COALESCE((
                    SELECT group_concat(permission_code, '|')
                    FROM (
                        SELECT permission_code
                        FROM user_menu_permissions
                        WHERE user_id = u.id
                        ORDER BY CASE permission_code
                            WHEN 'ORGANIZATION' THEN 1
                            WHEN 'ACTIVITIES' THEN 2
                            WHEN 'CALENDAR' THEN 3
                            WHEN 'PUBLISH_TASK' THEN 4
                            WHEN 'TASKS' THEN 5
                            WHEN 'WORKHOURS' THEN 6
                            WHEN 'REPORTS' THEN 7
                            WHEN 'SETTINGS' THEN 8
                            ELSE 99
                        END
                    )
                ), '') AS menu_permissions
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
                columns[9],
                splitPipeValues(columns[10]),
                splitPipeLongs(columns[11]),
                splitPipeValues(columns[12])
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
                    .filter(user -> "MINISTER".equals(user.role()) && columns[2].equals(user.organization()))
                    .sorted((left, right) -> Boolean.compare(
                        !"主席".equals(left.identityTag()),
                        !"主席".equals(right.identityTag())
                    ))
                    .map(UserSummary::name)
                    .toList();
                String leaderName = userSummaries.stream()
                    .filter(user -> "LEADER".equals(user.role()) && user.managedGroups().contains(groupName))
                    .map(UserSummary::name)
                    .findFirst()
                    .orElse("待补充");
                int memberCount = (int) userSummaries.stream()
                    .filter(user -> "CORE_MEMBER".equals(user.role()) && user.groupIds().contains(groupId))
                    .count();
                return new WorkGroup(groupId, groupName, columns[2], managerNames, leaderName, memberCount);
            })
            .toList();
    }

    /** 从 SQLite 加载宣传日历条目。 */
    private List<CalendarEntry> loadCalendarEntriesFromDb() {
        String sql = """
            SELECT id, publish_date, activity_title, task_name, group_name, owner_name, assignee_name, status,
                   published_by, published_by_role, updated_by, updated_at
            FROM calendar_entries
            ORDER BY publish_date ASC, id ASC;
            """;
        return runQuery(sql).stream()
            .map(line -> line.split("\t", -1))
            .map(columns -> new CalendarEntry(
                Long.parseLong(columns[0]),
                columns[1],
                columns[2],
                columns[3],
                columns[4],
                columns[5],
                columns[6],
                columns[7],
                columns[8],
                columns[9],
                columns[10],
                columns[11]
            ))
            .toList();
    }

    /** 为旧版数据库一次性增加身份标签字段并回填默认值。 */
    private void ensureUserIdentityTagColumn() {
        String hasColumn = runScalarQuery("SELECT COUNT(*) FROM pragma_table_info('users') WHERE name = 'identity_tag';");
        if ("1".equals(hasColumn)) {
            return;
        }

        applySqlScript("""
            ALTER TABLE users ADD COLUMN identity_tag TEXT NOT NULL DEFAULT '';
            UPDATE users
            SET identity_tag = CASE
                WHEN role = 'COUNSELOR' THEN '辅导员'
                WHEN role = 'MINISTER' AND post_name LIKE '%主席%' THEN '主席'
                WHEN role = 'MINISTER' THEN '部长'
                WHEN role = 'LEADER' THEN '组长'
                ELSE '骨干'
            END
            WHERE identity_tag = '';
            """);
    }

    /** 为升级前的数据库一次性补齐角色默认菜单；已有个人配置绝不覆盖。 */
    private void ensureDefaultMenuPermissions() {
        applySqlScript("""
            WITH default_permissions(role, permission_code) AS (
                VALUES
                    ('COUNSELOR', 'ORGANIZATION'),
                    ('COUNSELOR', 'ACTIVITIES'),
                    ('COUNSELOR', 'CALENDAR'),
                    ('COUNSELOR', 'PUBLISH_TASK'),
                    ('COUNSELOR', 'TASKS'),
                    ('COUNSELOR', 'WORKHOURS'),
                    ('COUNSELOR', 'REPORTS'),
                    ('COUNSELOR', 'SETTINGS'),
                    ('MINISTER', 'ORGANIZATION'),
                    ('MINISTER', 'ACTIVITIES'),
                    ('MINISTER', 'CALENDAR'),
                    ('MINISTER', 'TASKS'),
                    ('MINISTER', 'WORKHOURS'),
                    ('MINISTER', 'REPORTS'),
                    ('LEADER', 'CALENDAR'),
                    ('LEADER', 'TASKS'),
                    ('LEADER', 'WORKHOURS'),
                    ('CORE_MEMBER', 'CALENDAR'),
                    ('CORE_MEMBER', 'TASKS'),
                    ('CORE_MEMBER', 'WORKHOURS')
            )
            INSERT OR IGNORE INTO user_menu_permissions (user_id, permission_code)
            SELECT users.id, default_permissions.permission_code
            FROM users
            JOIN default_permissions ON default_permissions.role = users.role
            WHERE NOT EXISTS (
                SELECT 1
                FROM user_menu_permissions existing
                WHERE existing.user_id = users.id
            );
            """);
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
                "刘佳",
                "由辅导员确认宣传日历、主席统筹、组长拆解任务，机动组骨干按任务安排推进。"
            ),
            new Activity(
                102L,
                "新生季专题推送",
                "本科学生会",
                "迎新专题",
                "待发布",
                "2026-09-23 18:30",
                null,
                "刘佳",
                "主席统一发布计划，组长向机动组骨干分派任务并回收工时。"
            ),
            new Activity(
                103L,
                "学院专栏月度归档",
                "本科学生会",
                "专栏汇编",
                "已归档",
                "2026-09-10 12:00",
                "2026-09-10 12:05",
                "刘佳",
                "组长收齐成果与发布链接后归档，辅导员最终查看完整留痕与工时记录。"
            )
        );
    }

    private List<Task> buildTasks() {
        return List.of(
            new Task(201L, 101L, "学院品牌活动新闻稿统稿", "新闻稿", "机动组", "贾溪湍", "魏猛宇", "进行中", "2026-09-18 18:00", true, "高", null, null),
            new Task(202L, 101L, "活动摄影直播图整理", "摄影", "机动组", "贾溪湍", "魏猛宇", "审核修改中", "2026-09-18 21:00", true, "高", "https://photo.example.edu.cn/activity-live", "摄影直播图发布页"),
            new Task(203L, 102L, "迎新主题海报版式设计", "设计", "机动组", "贾溪湍", "魏猛宇", "待填报工时", "2026-09-23 16:00", true, "中", null, null),
            new Task(204L, 103L, "学院专栏月度归档整理", "新闻稿", "机动组", "贾溪湍", "刘佳", "已完成", "2026-09-11 18:00", true, "低", "https://news.example.edu.cn/column-archive", "专栏归档下载页"),
            new Task(205L, 101L, "校庆推文头图补字", "设计", "机动组", "贾溪湍", "魏猛宇", "已完成", "2026-09-16 18:00", true, "低", "https://mp.weixin.qq.com/s/example-cover-finish", "校庆推文头图终版"),
            new Task(206L, 103L, "学院人物采访提纲整理", "采访", "机动组", "贾溪湍", "魏猛宇", "进行中", "2026-09-21 20:00", true, "中", null, null),
            new Task(207L, 102L, "新生手册封面尺寸适配", "设计", "机动组", "贾溪湍", "魏猛宇", "待填报工时", "2026-09-23 18:00", true, "中", null, null),
            new Task(208L, 101L, "讲座现场补拍选图", "摄影", "机动组", "贾溪湍", "魏猛宇", "待整理归档", "2026-09-24 21:30", true, "高", null, null),
            new Task(209L, 102L, "活动快讯推文排版复核", "推文", "机动组", "贾溪湍", "魏猛宇", "进行中", "2026-09-24 12:00", true, "中", null, null),
            new Task(210L, 102L, "宣传图文封面复核", "设计", "机动组", "贾溪湍", "刘佳", "审核修改中", "2026-09-25 18:30", true, "高", null, null),
            new Task(211L, 101L, "讲座速记整理与校对", "新闻稿", "机动组", "贾溪湍", "魏猛宇", "进行中", "2026-09-25 12:00", true, "中", null, null)
        );
    }

    private List<Submission> buildSubmissions() {
        return List.of(
            new Submission(301L, 202L, "贾溪湍", "摄影图集", "2026-09-18 20:40", "待审核", "活动摄影精选-第一版.zip"),
            new Submission(303L, 204L, "贾溪湍", "专栏归档", "2026-09-11 17:40", "已通过", "学院专栏归档包.zip"),
            new Submission(304L, 205L, "贾溪湍", "推文头图", "2026-09-16 17:10", "已通过", "校庆推文头图终版.png"),
            new Submission(305L, 208L, "贾溪湍", "讲座摄影补拍", "2026-09-24 20:35", "待审核", "讲座现场补拍精选-v1.zip"),
            new Submission(306L, 210L, "贾溪湍", "宣传图文封面", "2026-09-25 17:50", "待审核", "宣传图文封面-v2.png")
        );
    }

    private List<WorkHour> buildWorkHours() {
        return List.of(
            new WorkHour(401L, 204L, "贾溪湍", 2.0, "2026-09-11", "已通过", "归档完整，可计入月度汇总。"),
            new WorkHour(402L, 201L, "贾溪湍", 2.5, "2026-09-18", "已通过", "完成新闻稿首版统稿。"),
            new WorkHour(403L, 202L, "贾溪湍", 3.0, "2026-09-18", "待审核", "完成摄影直播图初版。"),
            new WorkHour(404L, 205L, "贾溪湍", 1.0, "2026-09-16", "已通过", "完成头图最终补字和导出。"),
            new WorkHour(405L, 203L, "贾溪湍", 2.0, "2026-09-23", "待审核", "已完成迎新主题海报版式设计，等待登记工时。"),
            new WorkHour(406L, 207L, "贾溪湍", 2.0, "2026-09-23", "待审核", "已完成新生手册封面尺寸适配，等待登记工时。"),
            new WorkHour(407L, 208L, "贾溪湍", 2.5, "2026-09-24", "待审核", "完成讲座现场补拍和首轮选图，待负责人复核。"),
            new WorkHour(408L, 210L, "贾溪湍", 1.5, "2026-09-25", "待审核", "宣传图文封面已按主席意见修改到第二版。")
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

    /** 读取指定 SQL 文件并写入当前 SQLite 数据库。 */
    private void applySqlFile(Path sqlFilePath) throws IOException {
        applySqlScript(Files.readString(sqlFilePath, StandardCharsets.UTF_8));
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

    private IdentityAccount findIdentityAccount(Long userId) {
        refreshIdentityData();
        return identityAccounts.stream()
            .filter(item -> Objects.equals(item.id(), userId))
            .findFirst()
            .orElseThrow(() -> new IllegalArgumentException("未找到成员: " + userId));
    }

    private IdentityAccount requireOperatorWithPermission(Long operatorId, String permissionCode) {
        IdentityAccount operator = findIdentityAccount(operatorId);
        if (!operator.menuPermissions().contains(permissionCode)) {
            throw new SecurityException("当前账号没有“" + permissionCode + "”菜单权限。");
        }
        return operator;
    }

    /** 根据编号查找单条宣传日历记录。 */
    private CalendarEntry findCalendarEntryById(Long entryId) {
        return loadCalendarEntriesFromDb().stream()
            .filter(item -> Objects.equals(item.id(), entryId))
            .findFirst()
            .orElseThrow(() -> new IllegalArgumentException("未找到宣传日历条目: " + entryId));
    }

    /** 返回宣传日历写入时需要的非空字段值。 */
    private String requiredValue(String value, String label) {
        String normalized = safeTrim(value);
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException(label + "不能为空。");
        }
        return normalized;
    }

    /** 对 SQLite 字符串做最小转义，避免单引号破坏脚本。 */
    private String escapeSql(String value) {
        return safeTrim(value).replace("'", "''");
    }

    /** 生成宣传日历维护时间戳。 */
    private String currentTimestamp() {
        return LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));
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
        String identityTag,
        String organization,
        List<String> managedGroups,
        List<Long> groupIds,
        List<String> menuPermissions
    ) {
        private boolean matchesAccount(String account) {
            String normalized = account.trim();
            return normalized.equalsIgnoreCase(loginName) || normalized.equalsIgnoreCase(studentNo);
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
                identityTag,
                organization,
                managedGroups,
                groupIds,
                menuPermissions
            );
        }
    }
}
