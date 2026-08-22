package org.sasee.nmc.service;

import org.sasee.nmc.model.ApiModels.Activity;
import org.sasee.nmc.model.ApiModels.BootstrapPayload;
import org.sasee.nmc.model.ApiModels.BusinessMetrics;
import org.sasee.nmc.model.ApiModels.CalendarEntry;
import org.sasee.nmc.model.ApiModels.CreateCalendarPlanResult;
import org.sasee.nmc.model.ApiModels.DashboardMetric;
import org.sasee.nmc.model.ApiModels.DashboardOverview;
import org.sasee.nmc.model.ApiModels.LoginResponse;
import org.sasee.nmc.model.ApiModels.Notification;
import org.sasee.nmc.model.ApiModels.OrganizationPayload;
import org.sasee.nmc.model.ApiModels.OrganizationSummary;
import org.sasee.nmc.model.ApiModels.PersonnelImportResult;
import org.sasee.nmc.model.ApiModels.PublishTaskResult;
import org.sasee.nmc.model.ApiModels.PerformanceItem;
import org.sasee.nmc.model.ApiModels.ReportItem;
import org.sasee.nmc.model.ApiModels.ReportsPayload;
import org.sasee.nmc.model.ApiModels.RoleMatrixRow;
import org.sasee.nmc.model.ApiModels.RolePermission;
import org.sasee.nmc.model.ApiModels.Submission;
import org.sasee.nmc.model.ApiModels.SubmissionReview;
import org.sasee.nmc.model.ApiModels.Task;
import org.sasee.nmc.model.ApiModels.TaskParticipant;
import org.sasee.nmc.model.ApiModels.UserSummary;
import org.sasee.nmc.model.ApiModels.WorkGroup;
import org.sasee.nmc.model.ApiModels.WorkHour;
import org.sasee.nmc.model.ApiModels.WorkHourAppeal;
import org.sasee.nmc.model.ApiModels.WorkflowState;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * V1 零依赖 SQLite 业务服务。
 *
 * <p>账号、日历以及 V1 的活动、任务、成果、工作积分、申诉、通知和审计记录均持续保存在 SQLite。
 * 初始业务样例只会在所有 V1 业务表均为空时插入，后续启动绝不覆盖已有记录。</p>
 */
public class MediaCenterService {

    private static final Path SQLITE_DB_PATH = Path.of(
        System.getenv().getOrDefault(
            "SASEE_NMC_DB_PATH",
            Path.of("api", "database", "sqlite", "media_center.db").toString()
        )
    );
    private static final Path SCHEMA_SQL_PATH = Path.of("api", "database", "schema.sql");
    private static final Path USERS_PERMISSIONS_SQL_PATH = Path.of("api", "database", "seeds", "users_permissions.sql");
    private static final Path PERSONNEL_ROSTER_SQL_PATH = Path.of("api", "database", "seeds", "personnel_roster.sql");
    private static final Path LEGACY_PERSONNEL_REDIRECT_SQL_PATH = Path.of(
        "api", "database", "seeds", "known_legacy_personnel_redirect.sql"
    );
    private static final Path CALENDAR_SEED_SQL_PATH = Path.of("api", "database", "seeds", "calendar_entries.sql");
    private static final List<String> WORK_GROUP_ORDER = List.of("新闻组", "摄影组", "设计组", "专栏组", "节庆组", "机动组");
    private static final List<String> ROLE_ORDER = List.of("COUNSELOR", "MINISTER", "LEADER", "CORE_MEMBER");
    private static final List<String> MENU_PERMISSION_ORDER = List.of(
        "ORGANIZATION", "ACTIVITIES", "CALENDAR", "PUBLISH_TASK",
        "TASKS", "WORKHOURS", "REPORTS", "SETTINGS"
    );
    private static final Set<String> USER_EDITABLE_TASK_STATUSES = Set.of("待分配", "进行中", "待填报工时", "待整理归档");
    private static final DateTimeFormatter DATE_TIME_FORMAT = DateTimeFormatter
        .ofPattern("uuuu-MM-dd HH:mm").withResolverStyle(ResolverStyle.STRICT);

    private List<IdentityAccount> identityAccounts = List.of();
    private List<UserSummary> users = List.of();
    private List<WorkGroup> workGroups = List.of();

    private final List<WorkflowState> workflowStates = List.of(
        new WorkflowState("待分配", "任务已创建，等待分配工作组和执行人"),
        new WorkflowState("进行中", "任务已分配，参与人正在推进"),
        new WorkflowState("审核修改中", "成果正在两级审核，或已退回等待参与人提交新版本"),
        new WorkflowState("待填报工时", "任务执行已完成，等待所有参与人补齐并通过工作积分审核"),
        new WorkflowState("待整理归档", "任务执行已完成且所需工作积分均已通过，等待主席或部长归档"),
        new WorkflowState("已完成", "已填写正式发布链接并完成归档")
    );
    private final List<OrganizationSummary> organizations = List.of(
        new OrganizationSummary(
            "本科学生会",
            "本科学生组织，包含主席团、宣传一部、宣传二部及所属工作组。",
            List.of("主席团", "宣传一部", "宣传二部")
        ),
        new OrganizationSummary(
            "研究生会",
            "研究生学生组织，成员与岗位按所属部门和工作组维护。",
            List.of("主席团", "宣传部门")
        )
    );
    private final List<RoleMatrixRow> roleMatrix = List.of(
        new RoleMatrixRow("辅导员", "学院老师", "宣传需求、全部工作积分与统计", "登记需求、权限配置、工作积分审核与申诉"),
        new RoleMatrixRow("主席部长", "副主席、部长、负责人", "本科学生会组织范围", "拆解需求、发布任务、维护日历、成果审核与归档"),
        new RoleMatrixRow("组长", "各工作组组长", "负责的工作组", "分配本组骨干、进度跟进、本人参与任务"),
        new RoleMatrixRow("骨干", "本科学生会骨干", "本人参与的任务", "更新进度、填报工作积分")
    );

    public MediaCenterService() {
        ensureDatabase();
        refreshIdentityData();
    }

    public DashboardOverview getDashboardOverview() {
        List<Task> tasks = getDispatchedTasks();
        List<WorkHour> workHours = getWorkHours();
        List<Submission> submissions = getSubmissions();
        return new DashboardOverview(
            getCurrentUser(),
            buildDashboardMetrics(tasks, workHours),
            tasks.stream().filter(task -> !"已完成".equals(task.status())).toList(),
            workHours.stream().filter(item -> "待审核".equals(item.reviewStatus())).toList(),
            submissions,
            buildTaskStatusBoard(tasks),
            buildGroupWorkload(tasks)
        );
    }

    public OrganizationPayload getOrganizationPayload() {
        refreshIdentityData();
        return new OrganizationPayload(organizations, workGroups, roleMatrix, getRolePermissions());
    }

    public synchronized PersonnelImportResult importPersonnelWorkbook(Long operatorId, byte[] workbookBytes) {
        IdentityAccount operator = requireRole(operatorId, "COUNSELOR");
        PersonnelWorkbookParser.ParsedWorkbook workbook = PersonnelWorkbookParser.parse(workbookBytes);
        validatePersonnelImportConflicts(workbook);

        Map<String, Integer> roleCounts = new LinkedHashMap<>();
        roleCounts.put("MINISTER", 0);
        roleCounts.put("LEADER", 0);
        roleCounts.put("CORE_MEMBER", 0);
        workbook.rows().forEach(row -> roleCounts.compute(row.role(), (role, count) -> count == null ? 1 : count + 1));

        StringBuilder values = new StringBuilder();
        for (int index = 0; index < workbook.rows().size(); index++) {
            PersonnelWorkbookParser.PersonnelRow row = workbook.rows().get(index);
            if (index > 0) {
                values.append(",\n");
            }
            values.append("(")
                .append(index + 1).append(",'").append(escapeSql(row.name())).append("','")
                .append(escapeSql(row.studentNo())).append("','").append(escapeSql(row.volunteerNo())).append("','")
                .append(escapeSql(row.phone())).append("','")
                .append(escapeSql(row.department())).append("','").append(escapeSql(row.role())).append("','")
                .append(escapeSql(row.identityTag())).append("','").append(escapeSql(row.groupOne())).append("','")
                .append(escapeSql(row.groupTwo())).append("')");
        }

        String importVersion = "xlsx-import-" + currentTimestamp();
        String sql = """
            .bail on
            .timeout 5000
            PRAGMA foreign_keys=ON;
            BEGIN IMMEDIATE;

            CREATE TEMP TABLE personnel_import (
                sort_order INTEGER PRIMARY KEY,
                name TEXT NOT NULL,
                student_no TEXT NOT NULL UNIQUE,
                volunteer_no TEXT NOT NULL DEFAULT '' CHECK(length(volunteer_no)<=64),
                phone TEXT NOT NULL,
                department TEXT NOT NULL,
                role TEXT NOT NULL,
                identity_tag TEXT NOT NULL,
                group_one TEXT NOT NULL DEFAULT '',
                group_two TEXT NOT NULL DEFAULT ''
            );
            INSERT INTO personnel_import (
                sort_order,name,student_no,volunteer_no,phone,department,role,identity_tag,group_one,group_two
            ) VALUES
            """ + values + ";\n" + """
            CREATE UNIQUE INDEX personnel_import_volunteer_no_unique
            ON personnel_import(volunteer_no) WHERE volunteer_no<>'';

            CREATE TEMP TABLE personnel_import_guard (
                conflict_count INTEGER NOT NULL CHECK (conflict_count=0)
            );
            INSERT INTO personnel_import_guard
            SELECT COUNT(*)
            FROM users existing
            JOIN personnel_import imported
              ON existing.student_no=imported.student_no
              OR existing.login_name=imported.student_no
              OR existing.name=imported.name
              OR (imported.volunteer_no<>'' AND existing.volunteer_no=imported.volunteer_no)
            WHERE (existing.student_no=imported.student_no
                      AND (existing.role='COUNSELOR' OR existing.organization<>'本科学生会'))
               OR (existing.login_name=imported.student_no AND existing.student_no<>imported.student_no)
               OR (existing.name=imported.name AND existing.status='ACTIVE'
                      AND (existing.role='COUNSELOR' OR existing.organization<>'本科学生会'))
               OR (imported.volunteer_no<>'' AND existing.volunteer_no=imported.volunteer_no
                      AND existing.student_no<>imported.student_no);
            INSERT INTO personnel_import_guard
            SELECT COUNT(*)
            FROM work_groups existing
            JOIN (
                SELECT group_one AS group_name FROM personnel_import
                WHERE role='LEADER' AND group_one<>''
                UNION
                SELECT group_one FROM personnel_import WHERE role='CORE_MEMBER' AND group_one<>''
                UNION
                SELECT group_two FROM personnel_import WHERE role='CORE_MEMBER' AND group_two<>''
            ) imported_groups ON imported_groups.group_name=existing.name
            WHERE existing.organization<>'本科学生会';

            CREATE TEMP TABLE personnel_import_stats AS
            SELECT
                (SELECT COUNT(*) FROM personnel_import imported
                 WHERE NOT EXISTS (SELECT 1 FROM users existing WHERE existing.student_no=imported.student_no))
                    AS inserted_count,
                (SELECT COUNT(*) FROM personnel_import imported
                 WHERE EXISTS (SELECT 1 FROM users existing WHERE existing.student_no=imported.student_no))
                    AS updated_count,
                (SELECT COUNT(*) FROM users existing
                 WHERE existing.organization='本科学生会' AND existing.role<>'COUNSELOR'
                   AND existing.status='ACTIVE'
                   AND NOT EXISTS (
                       SELECT 1 FROM personnel_import imported WHERE imported.student_no=existing.student_no
                   )) AS deactivated_count;

            INSERT INTO work_groups(name,organization)
            SELECT group_name,'本科学生会'
            FROM (
                SELECT group_one AS group_name FROM personnel_import
                WHERE role='LEADER' AND group_one<>''
                UNION
                SELECT group_one FROM personnel_import WHERE role='CORE_MEMBER' AND group_one<>''
                UNION
                SELECT group_two FROM personnel_import WHERE role='CORE_MEMBER' AND group_two<>''
            )
            WHERE group_name<>''
            ON CONFLICT(name) DO UPDATE SET organization=excluded.organization;

            UPDATE users
            SET name=(SELECT imported.name FROM personnel_import imported WHERE imported.student_no=users.student_no),
                login_name=student_no,
                volunteer_no=(SELECT imported.volunteer_no FROM personnel_import imported WHERE imported.student_no=users.student_no),
                phone=(SELECT imported.phone FROM personnel_import imported WHERE imported.student_no=users.student_no),
                role=(SELECT imported.role FROM personnel_import imported WHERE imported.student_no=users.student_no),
                post_name=(SELECT imported.department FROM personnel_import imported WHERE imported.student_no=users.student_no),
                identity_tag=(SELECT CASE imported.role WHEN 'MINISTER' THEN '主席部长' WHEN 'LEADER' THEN '组长' ELSE '骨干' END
                              FROM personnel_import imported WHERE imported.student_no=users.student_no),
                organization='本科学生会',
                status='ACTIVE'
            WHERE EXISTS (SELECT 1 FROM personnel_import imported WHERE imported.student_no=users.student_no);

            INSERT INTO users (
                name,student_no,volunteer_no,login_name,password_hash,phone,role,post_name,identity_tag,organization,status
            )
            SELECT imported.name,imported.student_no,imported.volunteer_no,imported.student_no,
                   '8d969eef6ecad3c29a3a629280e686cf0c3f5d5a86aff3ca12020c923adc6c92',
                   imported.phone,imported.role,imported.department,
                   CASE imported.role WHEN 'MINISTER' THEN '主席部长' WHEN 'LEADER' THEN '组长' ELSE '骨干' END,
                   '本科学生会','ACTIVE'
            FROM personnel_import imported
            WHERE NOT EXISTS (SELECT 1 FROM users existing WHERE existing.student_no=imported.student_no)
            ORDER BY imported.sort_order;

            UPDATE users
            SET status='INACTIVE'
            WHERE organization='本科学生会' AND role<>'COUNSELOR' AND status='ACTIVE'
              AND NOT EXISTS (
                  SELECT 1 FROM personnel_import imported WHERE imported.student_no=users.student_no
              );

            DELETE FROM managed_groups
            WHERE user_id IN (
                SELECT users.id FROM users JOIN personnel_import ON personnel_import.student_no=users.student_no
                UNION
                SELECT id FROM users WHERE organization='本科学生会' AND status='INACTIVE'
            );
            DELETE FROM user_groups
            WHERE user_id IN (
                SELECT users.id FROM users JOIN personnel_import ON personnel_import.student_no=users.student_no
                UNION
                SELECT id FROM users WHERE organization='本科学生会' AND status='INACTIVE'
            );
            DELETE FROM user_menu_permissions
            WHERE user_id IN (
                SELECT users.id FROM users JOIN personnel_import ON personnel_import.student_no=users.student_no
                UNION
                SELECT id FROM users WHERE organization='本科学生会' AND status='INACTIVE'
            );

            INSERT INTO managed_groups(user_id,group_name,sort_order)
            SELECT users.id,imported.group_one,1
            FROM personnel_import imported JOIN users ON users.student_no=imported.student_no
            WHERE imported.role='LEADER' AND imported.group_one<>'';

            INSERT INTO user_groups(user_id,group_id)
            SELECT users.id,work_groups.id
            FROM personnel_import imported
            JOIN users ON users.student_no=imported.student_no
            JOIN work_groups ON work_groups.name=imported.group_one
            WHERE imported.role='CORE_MEMBER' AND imported.group_one<>''
            UNION
            SELECT users.id,work_groups.id
            FROM personnel_import imported
            JOIN users ON users.student_no=imported.student_no
            JOIN work_groups ON work_groups.name=imported.group_two
            WHERE imported.role='CORE_MEMBER' AND imported.group_two<>'';

            INSERT OR REPLACE INTO system_metadata(metadata_key,metadata_value,updated_at)
            VALUES
                ('personnel_roster_source','xlsx-import',CURRENT_TIMESTAMP),
                ('personnel_roster_version','""" + escapeSql(importVersion) + "',CURRENT_TIMESTAMP),\n"
            + "    ('personnel_roster_imported_by_id','" + operator.id() + "',CURRENT_TIMESTAMP),\n"
            + "    ('personnel_roster_imported_by_name','" + escapeSql(operator.name()) + "',CURRENT_TIMESTAMP);\n" + """

            SELECT '__PERSONNEL_IMPORT_RESULT__|'
                || inserted_count || '|' || updated_count || '|' || deactivated_count
            FROM personnel_import_stats;
            DROP TABLE personnel_import_stats;
            DROP TABLE personnel_import_guard;
            DROP TABLE personnel_import;
            COMMIT;
            """;

        String output = applySqlScriptWithOutput(sql);
        String resultLine = output.lines().filter(line -> line.startsWith("__PERSONNEL_IMPORT_RESULT__|"))
            .findFirst().orElseThrow(() -> new IllegalStateException("人员名册导入未返回统计结果。"));
        String[] counts = resultLine.split("\\|", -1);
        if (counts.length != 4) {
            throw new IllegalStateException("人员名册导入统计结果格式无效。");
        }
        // 名册覆盖会清理兼容表中的旧用户权限；立即恢复不可移除的身份权限，
        // 避免必须等到下次服务启动后 user_menu_permissions 才重新对齐。
        ensureMandatoryMenuPermissions();
        refreshIdentityData();
        return new PersonnelImportResult(
            workbook.rows().size(), Integer.parseInt(counts[1]), Integer.parseInt(counts[2]),
            Integer.parseInt(counts[3]), Map.copyOf(roleCounts), workbook.groupNames(), workbook.warnings()
        );
    }

    public ReportsPayload getReportsPayload() {
        List<Task> tasks = getDispatchedTasks();
        return new ReportsPayload(
            buildTaskStatusBoard(tasks), buildGroupWorkload(tasks), buildBusinessMetrics(), buildPerformanceItems()
        );
    }

    public List<Activity> getActivities() {
        String sql = """
            SELECT a.id, a.title, a.organization, a.column_name, a.status,
                   COALESCE(substr(a.publish_date, 1, 10), ''), '新闻媒体中心', a.owner_user_id, a.created_by, a.summary
            FROM activities a
            ORDER BY a.id;
            """;
        return runQuery(sql).stream().map(line -> line.split("\t", -1)).map(columns -> new Activity(
            Long.parseLong(columns[0]), columns[1], columns[2], columns[3], columns[4],
            emptyToNull(columns[5]), columns[6], Long.parseLong(columns[7]), Long.parseLong(columns[8]), columns[9]
        )).toList();
    }

    public List<CalendarEntry> getCalendarEntries() {
        String sql = """
            SELECT id, COALESCE(task_id,0), activity_id, publish_date, activity_title, task_name, group_name,
                   owner_name, assignee_name, status,
                   CASE WHEN COALESCE(task_id,0)=0 THEN '计划中' ELSE '已执行' END AS plan_status,
                   published_by, published_by_role, updated_by, updated_at
            FROM calendar_entries
            ORDER BY publish_date ASC, id ASC;
            """;
        return runQuery(sql).stream().map(line -> line.split("\t", -1)).map(columns -> new CalendarEntry(
            Long.parseLong(columns[0]), parseLongOrNull(columns[1]), Long.parseLong(columns[2]),
            columns[3], columns[4], columns[5], columns[6], columns[7], columns[8], columns[9], columns[10],
            columns[11], columns[12], columns[13], columns[14]
        )).toList();
    }

    public synchronized CalendarEntry updateCalendarPublishDate(
        Long calendarEntryId, String publishDate, Long operatorId
    ) {
        IdentityAccount operator = requireRole(operatorId, "MINISTER");
        String taskIdValue = runScalarQuery(
            "SELECT COALESCE(task_id,0) FROM calendar_entries WHERE id=" + calendarEntryId + ";"
        );
        if (taskIdValue.isEmpty()) {
            throw new IllegalArgumentException("未找到宣传日历记录: " + calendarEntryId);
        }
        if ("0".equals(taskIdValue)) {
            throw new IllegalArgumentException("该日历记录尚未关联任务，不能单独修改。");
        }
        long taskId = Long.parseLong(taskIdValue);
        requireOrganizationScope(operator, taskContext(taskId).organization());
        String normalizedDate = activityDate(publishDate, "发布日期", true);
        applySqlScript(transactionSql("""
            UPDATE tasks SET publish_date='%s',updated_at=CURRENT_TIMESTAMP WHERE id=%d;
            UPDATE calendar_entries SET publish_date='%s',updated_by='%s',updated_at='%s' WHERE id=%d;
            UPDATE activities SET publish_date='%s',updated_at=CURRENT_TIMESTAMP
            WHERE id=(SELECT activity_id FROM tasks WHERE id=%d);
            %s
            """.formatted(escapeSql(normalizedDate), taskId, escapeSql(normalizedDate), escapeSql(operator.name()),
            escapeSql(currentTimestamp()), calendarEntryId, escapeSql(normalizedDate), taskId,
            auditSql(taskId, operator.id(), "维护宣传日历", "发布日期=" + normalizedDate))));
        return findCalendarEntry(calendarEntryId);
    }

    public List<Task> getTasks() {
        String sql = """
            SELECT t.id, t.activity_id, t.task_name, t.description, t.task_type,
                   COALESCE(g.name, ''), COALESCE(primary_user.name, ''),
                   COALESCE((
                       SELECT leader.name
                       FROM managed_groups mg
                       JOIN users leader ON leader.id = mg.user_id
                       WHERE mg.group_name = g.name AND leader.role = 'LEADER'
                       ORDER BY mg.sort_order, leader.id LIMIT 1
                   ), ''),
                   t.status, t.deadline, 1, t.priority, t.performance_weight,
                   COALESCE(t.archive_link, ''), COALESCE(t.archive_title, ''),
                   t.publication_status, t.review_stage, creator.name,
                   COALESCE(t.reopen_reason, ''), t.updated_at
            FROM tasks t
            JOIN users creator ON creator.id = t.created_by
            LEFT JOIN work_groups g ON g.id = t.group_id
            LEFT JOIN users primary_user ON primary_user.id = t.primary_assignee_id
            ORDER BY t.id;
            """;
        return runQuery(sql).stream().map(line -> line.split("\t", -1)).map(columns -> {
            long taskId = Long.parseLong(columns[0]);
            return new Task(
                taskId, Long.parseLong(columns[1]), columns[2], columns[3], columns[4],
                columns[5], columns[6], columns[7], columns[8], columns[9], "1".equals(columns[10]),
                columns[11], Double.parseDouble(columns[12]), emptyToNull(columns[13]), emptyToNull(columns[14]), columns[15],
                loadTaskParticipants(taskId), columns[16], columns[17], emptyToNull(columns[18]), columns[19]
            );
        }).toList();
    }

    private List<Task> getDispatchedTasks() {
        return getTasks().stream()
            .filter(task -> !"草稿".equals(task.publicationStatus()))
            .toList();
    }

    public List<Submission> getSubmissions() {
        String sql = """
            SELECT s.id, s.task_id, submitter.name, s.type, s.submitted_at, s.status,
                   s.file_name, s.version_no, s.link, s.review_stage, s.review_comment,
                   COALESCE(reviewer.name, ''), s.counselor_decision, s.counselor_comment,
                   COALESCE(counselor.name, ''), COALESCE(s.counselor_reviewed_at, '')
            FROM submissions s
            JOIN users submitter ON submitter.id = s.submitter_user_id
            LEFT JOIN users reviewer ON reviewer.id = s.reviewed_by
            LEFT JOIN users counselor ON counselor.id = s.counselor_reviewed_by
            ORDER BY s.task_id, s.version_no;
            """;
        return runQuery(sql).stream().map(line -> line.split("\t", -1)).map(columns -> {
            long submissionId = Long.parseLong(columns[0]);
            return new Submission(
            submissionId, Long.parseLong(columns[1]), columns[2], columns[3], columns[4],
            columns[5], columns[6], Integer.parseInt(columns[7]), columns[8], columns[9], columns[10], columns[11],
            columns[12], columns[13], columns[14], emptyToNull(columns[15]), loadSubmissionReviews(submissionId)
            );
        }).toList();
    }

    private List<SubmissionReview> loadSubmissionReviews(Long submissionId) {
        String sql = """
            SELECT r.id,r.stage,r.reviewer_id,u.name,r.decision,r.comment,r.reviewed_at
            FROM submission_reviews r JOIN users u ON u.id=r.reviewer_id
            WHERE r.submission_id=%d ORDER BY r.reviewed_at,r.id;
            """.formatted(submissionId);
        return runQuery(sql).stream().map(line -> line.split("\t", -1)).map(columns -> new SubmissionReview(
            Long.parseLong(columns[0]), columns[1], Long.parseLong(columns[2]), columns[3],
            columns[4], columns[5], columns[6]
        )).toList();
    }

    public List<WorkHour> getWorkHours() {
        String sql = """
            SELECT w.id, w.task_id, owner.id, owner.name, owner.student_no, owner.volunteer_no,
                   owner.organization, owner.post_name, w.hours, w.work_date, w.review_status,
                   w.review_comment, w.description, COALESCE(editor.id, 0), COALESCE(editor.name, ''),
                   COALESCE(editor.student_no, ''), COALESCE(editor.volunteer_no, ''),
                   COALESCE(editor.organization, ''), COALESCE(editor.post_name, ''), w.edit_reason,
                   w.credited_hours, w.editor_credited_hours
            FROM work_hours w
            JOIN users owner ON owner.id = w.user_id
            LEFT JOIN users editor ON editor.id = w.edited_by
            ORDER BY w.work_date, w.id;
            """;
        return runQuery(sql).stream().map(line -> line.split("\t", -1)).map(columns -> new WorkHour(
            Long.parseLong(columns[0]), Long.parseLong(columns[1]), Long.parseLong(columns[2]),
            columns[3], columns[4], columns[5], columns[6], columns[7], Double.parseDouble(columns[8]),
            columns[9], columns[10], columns[11], columns[12],
            "0".equals(columns[13]) ? null : Long.parseLong(columns[13]),
            columns[14], columns[15], columns[16], columns[17], columns[18], columns[19],
            Double.parseDouble(columns[20]), Double.parseDouble(columns[21])
        )).toList();
    }

    /**
     * 导出组长负责的全部工作组中，当前仍在册成员的工作积分。
     *
     * <p>组员范围以 ACTIVE CORE_MEMBER 与 user_groups 的当前关系为准；积分仅统计对应工作组任务下
     * 该成员本人的记录。审核通过记录按 credited_hours 计有效积分，不把代改人的
     * editor_credited_hours 计入组员。</p>
     */
    public String exportManagedGroupWorkPoints(Long operatorId) {
        IdentityAccount operator = requireRole(operatorId, "LEADER");
        String managedGroupCount = runScalarQuery("""
            SELECT COUNT(*) FROM managed_groups mg
            JOIN work_groups g ON g.name=mg.group_name
            WHERE mg.user_id=%d;
            """.formatted(operator.id()));
        if ("0".equals(managedGroupCount)) {
            throw new IllegalArgumentException("当前组长尚未配置负责的工作组，无法导出工作积分。");
        }

        String sql = """
            WITH managed(group_id,group_name,sort_order) AS (
                SELECT g.id,g.name,mg.sort_order
                FROM managed_groups mg
                JOIN work_groups g ON g.name=mg.group_name
                WHERE mg.user_id=%d
            ),
            current_members AS (
                SELECT managed.group_id,managed.group_name,managed.sort_order,
                       u.id AS user_id,u.volunteer_no,u.name,u.student_no,u.organization,u.post_name
                FROM managed
                JOIN user_groups ug ON ug.group_id=managed.group_id
                JOIN users u ON u.id=ug.user_id
                WHERE u.status='ACTIVE' AND u.role='CORE_MEMBER'
            )
            SELECT cm.group_name,cm.volunteer_no,cm.user_id,cm.name,cm.student_no,cm.organization,cm.post_name,
                   COALESCE(SUM(w.hours),0),
                   COALESCE(SUM(CASE WHEN w.review_status='已通过' THEN w.credited_hours ELSE 0 END),0),
                   COALESCE(SUM(CASE WHEN w.review_status='待审核' THEN w.hours ELSE 0 END),0),
                   COALESCE(SUM(CASE WHEN w.review_status='已驳回' THEN w.hours ELSE 0 END),0),
                   COUNT(w.id),COUNT(DISTINCT w.task_id)
            FROM current_members cm
            LEFT JOIN tasks t ON t.group_id=cm.group_id
            LEFT JOIN work_hours w ON w.task_id=t.id AND w.user_id=cm.user_id
            GROUP BY cm.group_id,cm.group_name,cm.sort_order,cm.user_id,cm.volunteer_no,cm.name,
                     cm.student_no,cm.organization,cm.post_name
            ORDER BY cm.sort_order,cm.group_name,cm.student_no,cm.user_id;
            """.formatted(operator.id());

        StringBuilder csv = new StringBuilder("\uFEFF");
        appendCsvRow(csv, "工作组", "志愿者编号", "姓名", "学号/工号", "组织", "岗位",
            "累计填报工作积分", "累计有效工作积分", "待审核工作积分", "已驳回工作积分", "记录数", "参与任务数");
        for (String line : runQuery(sql)) {
            String[] columns = line.split("\\t", -1);
            appendCsvRow(csv,
                columns[0], columns[1], columns[3], columns[4], columns[5], columns[6],
                csvDecimal(columns[7]), csvDecimal(columns[8]), csvDecimal(columns[9]), csvDecimal(columns[10]),
                columns[11], columns[12]
            );
        }
        return csv.toString();
    }

    public List<WorkHourAppeal> getWorkHourAppeals() {
        String sql = """
            SELECT a.id, a.work_hour_id, w.task_id, a.applicant_id, applicant.name,
                   a.original_hours, a.requested_hours, a.reason, a.status, a.review_comment,
                   COALESCE(reviewer.name, ''), a.created_at, COALESCE(a.reviewed_at, '')
            FROM work_hour_appeals a
            JOIN work_hours w ON w.id = a.work_hour_id
            JOIN users applicant ON applicant.id = a.applicant_id
            LEFT JOIN users reviewer ON reviewer.id = a.reviewed_by
            ORDER BY a.created_at DESC, a.id DESC;
            """;
        return runQuery(sql).stream().map(line -> line.split("\t", -1)).map(columns -> new WorkHourAppeal(
            Long.parseLong(columns[0]), Long.parseLong(columns[1]), Long.parseLong(columns[2]),
            Long.parseLong(columns[3]), columns[4], Double.parseDouble(columns[5]), Double.parseDouble(columns[6]),
            columns[7], columns[8], columns[9], columns[10], columns[11], emptyToNull(columns[12])
        )).toList();
    }

    public List<Notification> getNotifications() {
        ensureDeadlineNotifications();
        String sql = """
            SELECT id, user_id, COALESCE(task_id, 0), type, title, message, is_read, created_at
            FROM notifications ORDER BY created_at DESC, id DESC;
            """;
        return runQuery(sql).stream().map(line -> line.split("\t", -1)).map(columns -> new Notification(
            Long.parseLong(columns[0]), Long.parseLong(columns[1]), "0".equals(columns[2]) ? null : Long.parseLong(columns[2]),
            columns[3], columns[4], columns[5], "1".equals(columns[6]), columns[7]
        )).toList();
    }

    public synchronized Notification markNotificationRead(Long notificationId, Long operatorId) {
        IdentityAccount operator = findIdentityAccount(operatorId);
        Notification current = findNotification(notificationId);
        if (current.userId() != operator.id() && !"COUNSELOR".equals(operator.role())) {
            throw new SecurityException("只能处理发给本人的通知。");
        }
        applySqlScript("UPDATE notifications SET is_read=1 WHERE id=" + notificationId + ";");
        return findNotification(notificationId);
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
        return users.stream().filter(user -> "COUNSELOR".equals(user.role())).findFirst()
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
        IdentityAccount matched = identityAccounts.stream().filter(item -> item.matchesAccount(normalizedAccount))
            .findFirst().orElse(null);
        if (matched == null) {
            return new LoginResponse(false, "未找到该账号，请核对学号或工号。", null);
        }
        if (!Objects.equals(matched.passwordHash(), sha256Hex(normalizedPassword))) {
            return new LoginResponse(false, "密码不正确，请联系管理员初始化或重置密码。", null);
        }
        return new LoginResponse(true, "登录成功", matched.toUserSummary());
    }

    public synchronized Activity createActivity(
        String title, String organization, String columnName, String status,
        String publishDate, String ownerName, String summary, Long operatorId
    ) {
        IdentityAccount operator = requireRole(operatorId, "COUNSELOR", "MINISTER");
        String targetOrganization = requiredValue(organization, "所属组织");
        requireOrganizationScope(operator, targetOrganization);
        boolean counselorRequest = "COUNSELOR".equals(operator.role());
        if (counselorRequest && !safeTrim(ownerName).isEmpty() && !operator.name().equals(safeTrim(ownerName))) {
            throw new SecurityException("辅导员登记宣传需求时，需求方只能填写本人。");
        }
        IdentityAccount owner = counselorRequest
            ? operator
            : findIdentityAccountByName(requiredValue(ownerName, "负责人"));
        if (!"COUNSELOR".equals(owner.role())) {
            throw new SecurityException("宣传需求的需求方必须是辅导员。");
        }
        String normalizedPublishDate = activityDate(publishDate, "发布日期", true);
        long id = nextId("activities", 100);
        applySqlScript(transactionSql("""
            INSERT INTO activities (
                id, title, organization, column_name, status, publish_date,
                owner_user_id, summary, created_by, created_at, updated_at
            ) VALUES (%d, '%s', '%s', '%s', '%s', %s, %d, '%s', %d, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);
            """.formatted(
            id, escapeSql(requiredValue(title, "活动名称")), escapeSql(targetOrganization),
            escapeSql(requiredValue(columnName, "所属栏目")),
            escapeSql(counselorRequest ? "待处理" : defaultValue(status, "筹备中")),
            nullableSql(normalizedPublishDate), owner.id(), escapeSql(safeTrim(summary)), operator.id()
        )));
        return findActivity(id);
    }

    public synchronized Activity updateActivity(
        Long activityId, String title, String organization, String columnName, String status,
        String publishDate, String ownerName, String summary, Long operatorId
    ) {
        Activity current = findActivity(activityId);
        IdentityAccount operator = requireRole(operatorId, "COUNSELOR", "MINISTER");
        requireOrganizationScope(operator, current.organization());
        boolean counselorRequest = "COUNSELOR".equals(operator.role());
        if (counselorRequest) {
            String createdBy = runScalarQuery("SELECT created_by FROM activities WHERE id=" + activityId + ";");
            if (createdBy.isEmpty() || Long.parseLong(createdBy) != operator.id()) {
                throw new SecurityException("辅导员只能修改本人发起的宣传需求。");
            }
            boolean hasCompletedTask = !"0".equals(runScalarQuery(
                "SELECT COUNT(*) FROM tasks WHERE activity_id=" + activityId + " AND status='已完成';"
            ));
            if (hasCompletedTask && publishDate != null && !publishDate.equals(current.publishDate())) {
                throw new SecurityException("任务完结后，实际发布日期只能由整理归档角色维护。");
            }
        }
        String targetOrganization = defaultValue(organization, current.organization());
        requireOrganizationScope(operator, targetOrganization);
        IdentityAccount owner = counselorRequest || safeTrim(ownerName).isEmpty()
            ? findIdentityAccount(current.ownerUserId())
            : findIdentityAccountByName(ownerName);
        if (!"COUNSELOR".equals(owner.role())) {
            throw new SecurityException("宣传需求的需求方必须是辅导员。");
        }
        String normalizedPublishDate = activityDate(
            defaultValue(publishDate, current.publishDate()), "发布日期", true
        );
        applySqlScript(transactionSql("""
            UPDATE activities SET title = '%s', organization = '%s', column_name = '%s', status = '%s',
                publish_date = %s, owner_user_id = %d, summary = '%s',
                updated_at = CURRENT_TIMESTAMP
            WHERE id = %d;
            UPDATE calendar_entries SET activity_title = '%s', updated_by = '%s', updated_at = '%s'
            WHERE task_id IN (SELECT id FROM tasks WHERE activity_id = %d) AND %d = 0;
            """.formatted(
            escapeSql(defaultValue(title, current.title())), escapeSql(targetOrganization),
            escapeSql(defaultValue(columnName, current.columnName())),
            escapeSql(counselorRequest ? current.status() : defaultValue(status, current.status())),
            nullableSql(normalizedPublishDate), owner.id(), escapeSql(defaultValue(summary, current.summary())), activityId,
            escapeSql(defaultValue(title, current.title())), escapeSql(operator.name()), escapeSql(currentTimestamp()), activityId,
            counselorRequest ? 1 : 0
        )));
        return findActivity(activityId);
    }

    public synchronized Task createDraft(
        Long activityId, String publishDate, String taskName, String description, String taskType, String groupName,
        String participantSpec, Long primaryAssigneeId, String deadline,
        String priority, double performanceWeight, Long operatorId
    ) {
        IdentityAccount operator = requireRoleWithPermission(operatorId, "PUBLISH_TASK", "MINISTER");
        Activity activity = findActivity(activityId);
        requireOrganizationScope(operator, activity.organization());
        return createTask(false, activity, activityDate(publishDate, "预计发布时间", true), taskName, description, taskType, groupName, participantSpec,
            primaryAssigneeId, deadline, priority, performanceWeight, operator);
    }

    /**
     * 为多个工作组原子创建相互独立的任务草稿。
     *
     * <p>批量草稿不预设参与人或主要负责人，后续可分别分配、发布和推进各组子任务。</p>
     */
    public synchronized List<Task> createDraftBatch(
        Long activityId, String publishDate, String taskName, String description, String taskType, String groupSpec,
        String deadline, String priority, double performanceWeight, Long operatorId
    ) {
        IdentityAccount operator = requireRoleWithPermission(operatorId, "PUBLISH_TASK", "MINISTER");
        Activity activity = findActivity(activityId);
        requireOrganizationScope(operator, activity.organization());

        String normalizedTaskName = requiredValue(taskName, "任务名称");
        String normalizedDescription = requiredValue(description, "任务内容");
        String normalizedTaskType = requiredValue(taskType, "任务类型");
        String normalizedPublishDate = activityDate(publishDate, "预计发布时间", true);
        String normalizedDeadline = deadlineDateTime(deadline, "截止时间");
        String normalizedPriority = defaultValue(priority, "中");
        validatePerformanceWeight(performanceWeight);

        Set<String> uniqueGroupNames = new LinkedHashSet<>();
        for (String groupName : splitPipeValues(groupSpec)) {
            String normalizedGroupName = safeTrim(groupName);
            if (!normalizedGroupName.isEmpty()) {
                uniqueGroupNames.add(normalizedGroupName);
            }
        }
        if (uniqueGroupNames.size() < 2) {
            throw new IllegalArgumentException("批量创建草稿至少需要两个不同的工作组。");
        }

        List<WorkGroup> groups = new ArrayList<>();
        for (String groupName : uniqueGroupNames) {
            WorkGroup group = findWorkGroup(groupName);
            if (!activity.organization().equals(group.organization())) {
                throw new IllegalArgumentException("工作组必须与任务所属活动属于同一组织。");
            }
            groups.add(group);
        }

        long firstId = nextId("tasks", 200);
        List<Long> taskIds = new ArrayList<>();
        StringBuilder inserts = new StringBuilder();
        for (int index = 0; index < groups.size(); index++) {
            long taskId = firstId + index;
            WorkGroup group = groups.get(index);
            taskIds.add(taskId);
            inserts.append("""
                INSERT INTO tasks (
                    id, activity_id, task_name, description, task_type, group_id, status, publication_status,
                    publish_date, deadline, need_work_hour, priority, performance_weight, review_stage,
                    created_by, primary_assignee_id, created_at, updated_at
                ) VALUES (%d, %d, '%s', '%s', '%s', %d, '待分配', '草稿', '%s', '%s', %d, '%s', %s,
                    '待提交', %d, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);
                %s
                """.formatted(
                taskId, activity.id(), escapeSql(normalizedTaskName), escapeSql(normalizedDescription),
                escapeSql(normalizedTaskType), group.id(), escapeSql(normalizedPublishDate),
                escapeSql(normalizedDeadline), 1, escapeSql(normalizedPriority),
                decimal(performanceWeight), operator.id(),
                auditSql(taskId, operator.id(), "创建草稿", normalizedTaskName)
            ));
        }
        applySqlScript(transactionSql(inserts.toString()));
        return taskIds.stream().map(this::findTask).toList();
    }

    public synchronized PublishTaskResult publishTask(
        Long activityId, String publishDate, String taskName, String description, String taskType,
        String groupName, String participantSpec, Long primaryAssigneeId, String assigneeName,
        String deadline, String priority, double performanceWeight, Long operatorId
    ) {
        requireRoleWithPermission(operatorId, "PUBLISH_TASK", "MINISTER");
        throw new IllegalArgumentException("正式任务必须先创建并完成草稿分配，再由主席或部长发布草稿。");
    }

    public synchronized PublishTaskResult publishDraft(Long taskId, String publishDate, Long operatorId) {
        IdentityAccount operator = requireRoleWithPermission(operatorId, "PUBLISH_TASK", "MINISTER");
        Task task = findTask(taskId);
        requireOrganizationScope(operator, taskContext(taskId).organization());
        if ("已发布".equals(task.publicationStatus())) {
            throw new IllegalArgumentException("该任务已经正式发布。");
        }
        if (safeTrim(task.groupName()).isEmpty()) {
            throw new IllegalArgumentException("任务下发前必须分配工作组。");
        }
        boolean assignmentReady = !task.participants().isEmpty() &&
            task.participants().stream().anyMatch(TaskParticipant::isPrimary);
        String storedDate = runScalarQuery("SELECT COALESCE(publish_date,'') FROM tasks WHERE id=" + taskId + ";");
        String date = defaultValue(publishDate, storedDate);
        date = activityDate(date, "预计发布时间", true);
        applySqlScript(transactionSql("""
            UPDATE tasks SET publication_status = '已发布', publish_date = '%s', status = '%s', updated_at = CURRENT_TIMESTAMP WHERE id = %d;
            UPDATE activities SET status = '已转任务', updated_at = CURRENT_TIMESTAMP
            WHERE id = %d AND status IN ('待处理', '已受理');
            %s
            %s
            """.formatted(escapeSql(date), assignmentReady ? "进行中" : "待分配", taskId, task.activityId(),
            calendarInsertSql(taskId, date, operator), auditSql(taskId, operator.id(), "任务下发", "主席或部长完成任务下发"))));
        notifyTaskParticipants(taskId, "TASK_PUBLISHED", "任务已下发", task.taskName());
        return new PublishTaskResult(findTask(taskId), findCalendarEntryByTaskId(taskId));
    }

    public synchronized CreateCalendarPlanResult createCalendarPlan(
        Long activityId, String publishDate, String taskName, String description, String taskType,
        String groupName, Long operatorId
    ) {
        IdentityAccount operator = requireRoleWithPermission(operatorId, "PUBLISH_TASK", "MINISTER");
        Activity activity = findActivity(activityId);
        requireOrganizationScope(operator, activity.organization());
        WorkGroup group = safeTrim(groupName).isEmpty() ? null : findWorkGroup(groupName);
        if (group != null && !activity.organization().equals(group.organization())) {
            throw new IllegalArgumentException("工作组必须与需求所属组织属于同一组织。");
        }
        String normalizedTaskName = requiredValue(taskName, "任务名称");
        String normalizedDescription = requiredValue(description, "任务内容");
        String normalizedTaskType = requiredValue(taskType, "任务类型");
        String normalizedDate = activityDate(publishDate, "预计发布时间", true);
        long entryId = nextId("calendar_entries", 100);
        String ownerName = group == null ? operator.name() : defaultValue(group.leaderName(), operator.name());
        String groupNameValue = group == null ? "" : group.name();
        applySqlScript(transactionSql("""
            INSERT INTO calendar_entries (
                id, task_id, activity_id, publish_date, activity_title, task_name, group_name,
                owner_name, assignee_name, status, published_by, published_by_role, updated_by, updated_at
            ) VALUES (%d, NULL, %d, '%s', '%s', '%s', '%s', '%s', '%s', '待分配', '%s', '%s', '%s', '%s');
            UPDATE activities SET status = '已转任务', updated_at = CURRENT_TIMESTAMP
            WHERE id = %d AND status IN ('待处理', '已受理');
            %s
            """.formatted(
                entryId, activity.id(), escapeSql(normalizedDate), escapeSql(activity.title()),
                escapeSql(normalizedTaskName), escapeSql(groupNameValue), escapeSql(ownerName),
                escapeSql(ownerName), escapeSql(operator.name()), escapeSql(operator.role()),
                escapeSql(operator.name()), escapeSql(currentTimestamp()), activity.id(),
                auditSql(entryId, operator.id(), "制定计划", "主席或部长完成宣传计划制定: " + normalizedTaskName)
            )));
        return new CreateCalendarPlanResult(findCalendarEntry(entryId), activity.id());
    }

    public synchronized List<CreateCalendarPlanResult> createCalendarPlanBatch(
        Long activityId, String publishDate, String taskName, String description, String taskType,
        String groupSpec, Long operatorId
    ) {
        IdentityAccount operator = requireRoleWithPermission(operatorId, "PUBLISH_TASK", "MINISTER");
        Activity activity = findActivity(activityId);
        requireOrganizationScope(operator, activity.organization());
        String normalizedTaskName = requiredValue(taskName, "任务名称");
        String normalizedDescription = requiredValue(description, "任务内容");
        String normalizedTaskType = requiredValue(taskType, "任务类型");
        String normalizedDate = activityDate(publishDate, "预计发布时间", true);
        Set<String> uniqueGroupNames = new LinkedHashSet<>();
        for (String name : splitPipeValues(groupSpec)) {
            String normalized = safeTrim(name);
            if (!normalized.isEmpty()) {
                uniqueGroupNames.add(normalized);
            }
        }
        if (uniqueGroupNames.size() < 2) {
            throw new IllegalArgumentException("批量制定计划至少需要选择两个工作组。");
        }
        List<WorkGroup> groups = new ArrayList<>();
        for (String name : uniqueGroupNames) {
            WorkGroup group = findWorkGroup(name);
            if (!activity.organization().equals(group.organization())) {
                throw new IllegalArgumentException("工作组必须与需求所属组织属于同一组织。");
            }
            groups.add(group);
        }
        long firstId = nextId("calendar_entries", 100);
        StringBuilder inserts = new StringBuilder();
        for (int index = 0; index < groups.size(); index++) {
            long entryId = firstId + index;
            WorkGroup group = groups.get(index);
            inserts.append("""
                INSERT INTO calendar_entries (
                    id, task_id, activity_id, publish_date, activity_title, task_name, group_name,
                    owner_name, assignee_name, status, published_by, published_by_role, updated_by, updated_at
                ) VALUES (%d, NULL, %d, '%s', '%s', '%s', '%s', '%s', '%s', '待分配', '%s', '%s', '%s', '%s');
                """.formatted(
                    entryId, activity.id(), escapeSql(normalizedDate), escapeSql(activity.title()),
                    escapeSql(normalizedTaskName), escapeSql(group.name()), escapeSql(group.leaderName()),
                    escapeSql(group.leaderName()), escapeSql(operator.name()), escapeSql(operator.role()),
                    escapeSql(operator.name()), escapeSql(currentTimestamp())
                ));
        }
        applySqlScript(transactionSql(inserts +
            "UPDATE activities SET status = '已转任务', updated_at = CURRENT_TIMESTAMP " +
            "WHERE id = " + activity.id() + " AND status IN ('待处理', '已受理');\n" +
            auditSql(firstId, operator.id(), "批量制定计划", "主席或部长完成多组宣传计划制定: " + normalizedTaskName)));
        return groups.stream().map(group -> {
            long entryId = firstId + groups.indexOf(group);
            return new CreateCalendarPlanResult(findCalendarEntry(entryId), activity.id());
        }).toList();
    }

    public synchronized Task spawnTaskFromCalendar(Long calendarEntryId, Long operatorId) {
        IdentityAccount operator = requireRoleWithPermission(operatorId, "PUBLISH_TASK", "MINISTER");
        CalendarEntry entry = findCalendarEntry(calendarEntryId);
        if (entry.taskId() != null) {
            throw new IllegalArgumentException("该计划已生成执行任务。");
        }
        Activity activity = findActivity(entry.activityId());
        requireOrganizationScope(operator, activity.organization());
        WorkGroup group = safeTrim(entry.groupName()).isEmpty() ? null : findWorkGroup(entry.groupName());
        long taskId = nextId("tasks", 200);
        String deadline = defaultValue(entry.publishDate(), currentTimestamp().substring(0, 10) + " 23:59");
        if (deadline.length() <= 10) {
            deadline = deadline + " 23:59";
        }
        applySqlScript(transactionSql("""
            INSERT INTO tasks (
                id, activity_id, task_name, description, task_type, group_id, status, publication_status,
                publish_date, deadline, need_work_hour, priority, performance_weight, review_stage,
                created_by, primary_assignee_id, created_at, updated_at
            ) VALUES (%d, %d, '%s', '%s', '%s', %s, '待分配', '已发布', '%s', '%s', 1, '中', 1.0, '待提交', %d, NULL,
                CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);
            UPDATE calendar_entries SET task_id = %d, status = '待分配', updated_by = '%s', updated_at = '%s'
            WHERE id = %d;
            %s
            """.formatted(
                taskId, activity.id(), escapeSql(entry.taskName()), escapeSql(activity.summary()),
                escapeSql(entry.taskName()), group == null ? "NULL" : group.id().toString(),
                escapeSql(entry.publishDate()), escapeSql(deadlineDateTime(deadline, "截止时间")), operator.id(),
                taskId, escapeSql(operator.name()), escapeSql(currentTimestamp()), calendarEntryId,
                auditSql(taskId, operator.id(), "生成执行任务", "主席或部长从宣传计划生成任务: " + entry.taskName())
            )));
        return findTask(taskId);
    }

    public synchronized Task assignTaskGroup(Long taskId, String groupName, Long operatorId) {
        IdentityAccount operator = requireRole(operatorId, "MINISTER");
        TaskContext context = taskContext(taskId);
        requireOrganizationScope(operator, context.organization());
        requireAssignmentEditable(context);
        WorkGroup group = findWorkGroup(requiredValue(groupName, "工作组"));
        if (!context.organization().equals(group.organization())) {
            throw new IllegalArgumentException("工作组必须与任务所属活动属于同一组织。");
        }
        applySqlScript(transactionSql("""
            UPDATE tasks SET group_id = %d, updated_at = CURRENT_TIMESTAMP WHERE id = %d;
            %s
            """.formatted(group.id(), taskId, auditSql(taskId, operator.id(), "分配工作组", group.name()))));
        syncCalendarProjection(taskId, operator.name());
        return findTask(taskId);
    }

    /** 主席部长可原子更新本组织工作组和参与人；组长只改本组参与人。 */
    public synchronized Task updateTaskAssignment(
        Long taskId, String groupName, String participantSpec, Long primaryAssigneeId, Long operatorId
    ) {
        IdentityAccount operator = requireRole(operatorId, "MINISTER", "LEADER");
        TaskContext current = taskContext(taskId);
        requireOrganizationScope(operator, current.organization());
        requireAssignmentEditable(current);
        if ("LEADER".equals(operator.role())) {
            if (!safeTrim(groupName).isEmpty() && !current.groupName().equals(safeTrim(groupName))) {
                throw new SecurityException("组长不能更换任务所属工作组。");
            }
            return assignTaskParticipants(taskId, participantSpec, primaryAssigneeId, operatorId);
        }

        WorkGroup targetGroup = findWorkGroup(requiredValue(groupName, "工作组"));
        if (!current.organization().equals(targetGroup.organization())) {
            throw new IllegalArgumentException("工作组必须与任务所属活动属于同一组织。");
        }
        List<ParticipantInput> participants = parseParticipants(participantSpec, primaryAssigneeId);
        TaskContext target = new TaskContext(
            current.taskId(), current.taskName(), current.organization(), targetGroup.id(), targetGroup.name(),
            current.publicationStatus(), current.status(), primaryAssigneeId, true, current.reviewStage()
        );
        validateParticipantsForGroup(participants, target, operator);
        preventRemovingParticipantsWithRecords(taskId, participants);

        StringBuilder inserts = new StringBuilder();
        for (ParticipantInput participant : participants) {
            inserts.append("INSERT INTO task_participants (task_id,user_id,division,is_primary,assigned_by) VALUES (")
                .append(taskId).append(',').append(participant.userId()).append(",'")
                .append(escapeSql(participant.division())).append("',")
                .append(participant.primary() ? 1 : 0).append(',').append(operator.id()).append(");\n");
        }
        applySqlScript(transactionSql("""
            DELETE FROM task_participants WHERE task_id=%d;
            %s
            UPDATE tasks SET group_id=%d, primary_assignee_id=%d,
                status=CASE WHEN publication_status='已发布' AND status='待分配' THEN '进行中' ELSE status END,
                updated_at=CURRENT_TIMESTAMP WHERE id=%d;
            %s
            """.formatted(taskId, inserts, targetGroup.id(), primaryAssigneeId, taskId,
            auditSql(taskId, operator.id(), "更新任务分配", targetGroup.name() + "，参与人数=" + participants.size()))));
        for (ParticipantInput participant : participants) {
            createNotification(participant.userId(), taskId, "TASK_ASSIGNED", "收到任务分配", current.taskName());
        }
        syncCalendarProjection(taskId, operator.name());
        return findTask(taskId);
    }

    public synchronized Task assignTaskParticipants(Long taskId, String participantSpec, Long primaryAssigneeId, Long operatorId) {
        IdentityAccount operator = requireRole(operatorId, "MINISTER", "LEADER");
        TaskContext context = taskContext(taskId);
        requireAssignmentEditable(context);
        if (context.groupId() == null) {
            throw new IllegalArgumentException("请先为任务分配工作组。");
        }
        if ("LEADER".equals(operator.role()) && !operator.managedGroups().contains(context.groupName())) {
            throw new SecurityException("组长只能分配本人负责工作组的任务。");
        }
        List<ParticipantInput> participants = parseParticipants(participantSpec, primaryAssigneeId);
        validateParticipantsForGroup(participants, context, operator);
        preventRemovingParticipantsWithRecords(taskId, participants);
        StringBuilder inserts = new StringBuilder();
        for (ParticipantInput participant : participants) {
            inserts.append("INSERT INTO task_participants (task_id, user_id, division, is_primary, assigned_by) VALUES (")
                .append(taskId).append(',').append(participant.userId()).append(",'")
                .append(escapeSql(participant.division())).append("',")
                .append(participant.primary() ? 1 : 0).append(',').append(operator.id()).append(");\n");
        }
        applySqlScript(transactionSql("""
            DELETE FROM task_participants WHERE task_id = %d;
            %s
            UPDATE tasks SET primary_assignee_id = %d,
                status = CASE WHEN publication_status = '已发布' AND status = '待分配' THEN '进行中' ELSE status END,
                updated_at = CURRENT_TIMESTAMP WHERE id = %d;
            %s
            """.formatted(taskId, inserts, primaryAssigneeId, taskId,
            auditSql(taskId, operator.id(), "分配执行人", "参与人数=" + participants.size()))));
        for (ParticipantInput participant : participants) {
            createNotification(participant.userId(), taskId, "TASK_ASSIGNED", "收到任务分配", context.taskName());
        }
        syncCalendarProjection(taskId, operator.name());
        return findTask(taskId);
    }

    public synchronized Submission submitTaskResult(
        Long taskId, String type, String fileName, String link, Long operatorId
    ) {
        IdentityAccount operator = findIdentityAccount(operatorId);
        TaskContext context = taskContext(taskId);
        requirePublishedOpenTask(context);
        if (!Set.of("待提交", "退回修改").contains(context.reviewStage())) {
            throw new IllegalArgumentException("当前成果正在审核或已经通过，不能重复提交新版本。");
        }
        if (!isTaskParticipant(taskId, operator.id())) {
            throw new SecurityException("只有任务参与人可以提交成果。");
        }
        if (safeTrim(fileName).isEmpty() && safeTrim(link).isEmpty()) {
            throw new IllegalArgumentException("成果文件和成果链接至少填写一项。");
        }
        long submissionId = nextId("submissions", 300);
        int versionNo = Integer.parseInt(runScalarQuery(
            "SELECT COALESCE(MAX(version_no),0)+1 FROM submissions WHERE task_id=" + taskId + ";"
        ));
        applySqlScript(transactionSql("""
            INSERT INTO submissions (
                id,task_id,submitter_user_id,version_no,type,submitted_at,status,
                file_name,link,review_stage,review_comment,created_at
            ) VALUES (%d,%d,%d,%d,'%s',CURRENT_TIMESTAMP,'待部长初审','%s','%s','部长初审','',CURRENT_TIMESTAMP);
            UPDATE tasks SET status='审核修改中',review_stage='部长初审',updated_at=CURRENT_TIMESTAMP WHERE id=%d;
            %s
            """.formatted(
            submissionId, taskId, operator.id(), versionNo, escapeSql(requiredValue(type, "成果类型")),
            escapeSql(safeTrim(fileName)), escapeSql(safeTrim(link)), taskId,
            auditSql(taskId, operator.id(), "提交成果", "版本=" + versionNo)
        )));
        notifyInitialSubmissionReviewers(context);
        syncCalendarProjection(taskId, operator.name());
        return findSubmission(submissionId);
    }

    public synchronized Submission reviewSubmission(
        Long submissionId, String decision, String comment, Long operatorId
    ) {
        IdentityAccount operator = requireRole(operatorId, "MINISTER");
        Submission submission = findSubmission(submissionId);
        TaskContext context = taskContext(submission.taskId());
        int latestVersion = Integer.parseInt(runScalarQuery(
            "SELECT MAX(version_no) FROM submissions WHERE task_id=" + submission.taskId() + ";"
        ));
        if (submission.versionNo() != latestVersion) {
            throw new IllegalArgumentException("旧版本成果只能查看，不能继续审核。");
        }
        String stage = submission.reviewStage();
        if (!Objects.equals(stage, context.reviewStage())) {
            throw new IllegalArgumentException("成果版本与任务审核阶段不一致，请刷新后重试。");
        }
        authorizeSubmissionReview(operator, context, submissionId, stage);
        String normalizedDecision = normalizeReviewDecision(decision);
        if ("退回".equals(normalizedDecision) && safeTrim(comment).isEmpty()) {
            throw new IllegalArgumentException("退回修改必须填写审核意见。");
        }

        long reviewId = nextId("submission_reviews", 1000);
        String nextStage;
        String nextStatus;
        String taskStatus;
        if ("退回".equals(normalizedDecision)) {
            nextStage = "退回修改";
            nextStatus = "退回修改";
            taskStatus = "审核修改中";
        } else if (Set.of("部长初审", "组长初审").contains(stage)) {
            nextStage = "主席部长复审";
            nextStatus = "待主席部长复审";
            taskStatus = "审核修改中";
        } else if ("主席部长复审".equals(stage)) {
            nextStage = "已通过";
            nextStatus = "已通过";
            taskStatus = "待填报工时";
        } else {
            throw new IllegalArgumentException("当前成果不在部长审核节点。");
        }

        applySqlScript(transactionSql("""
            INSERT INTO submission_reviews(id,submission_id,stage,reviewer_id,decision,comment)
            VALUES(%d,%d,'%s',%d,'%s','%s');
            UPDATE submissions SET status='%s',review_stage='%s',review_comment='%s',reviewed_by=%d
            WHERE id=%d;
            UPDATE tasks SET status='%s',review_stage='%s',updated_at=CURRENT_TIMESTAMP WHERE id=%d;
            %s
            """.formatted(
            reviewId, submissionId, escapeSql(stage), operator.id(), escapeSql(normalizedDecision),
            escapeSql(safeTrim(comment)), escapeSql(nextStatus), escapeSql(nextStage), escapeSql(safeTrim(comment)),
            operator.id(), submissionId, escapeSql(taskStatus), escapeSql(nextStage), submission.taskId(),
            auditSql(submission.taskId(), operator.id(), "成果审核", stage + "=" + normalizedDecision)
        )));
        sendSubmissionReviewNotification(context, submission, nextStage, normalizedDecision, comment, operator.id());
        if ("已通过".equals(nextStage)) {
            advanceTaskToArchiveIfReady(submission.taskId(), operator.name());
        }
        syncCalendarProjection(submission.taskId(), operator.name());
        return findSubmission(submissionId);
    }

    public synchronized WorkHour submitWorkHour(
        Long taskId, String workDate, double hours, String description, Long operatorId
    ) {
        IdentityAccount operator = findIdentityAccount(operatorId);
        TaskContext context = taskContext(taskId);
        requirePublishedOpenTask(context);
        if (!hasPassedLatestSubmission(taskId)) {
            throw new IllegalArgumentException("成果完成部长初审和另一名主席或部长复审后才能填报工作积分。");
        }
        if (!isTaskParticipant(taskId, operator.id())) {
            throw new SecurityException("只能为本人参与的任务填报工作积分。");
        }
        validateHours(hours);
        String normalizedWorkDate = activityDate(workDate, "工作日期", true);
        List<String> existingRows = runQuery("SELECT id,review_status FROM work_hours WHERE task_id = " + taskId
            + " AND user_id = " + operator.id() + " AND work_date = '" + escapeSql(normalizedWorkDate) + "';");
        if (!existingRows.isEmpty()) {
            String[] existing = existingRows.getFirst().split("\t", -1);
            if (!"已驳回".equals(existing[1]) && !"退回修改".equals(existing[1])) {
                throw new IllegalArgumentException("同一任务同一天已有待审核或已通过的工作积分记录。");
            }
            long existingId = Long.parseLong(existing[0]);
            applySqlScript(transactionSql("""
                UPDATE work_hours SET hours=%s, description='%s', review_status='待审核', review_comment='',
                    reviewed_by=NULL, edited_by=NULL, edit_reason='', credited_hours=%s,
                    editor_credited_hours=0, updated_at=CURRENT_TIMESTAMP WHERE id=%d;
                UPDATE tasks SET status=CASE WHEN status='待整理归档' THEN '待填报工时' ELSE status END,
                    updated_at=CURRENT_TIMESTAMP WHERE id=%d;
                %s
                """.formatted(decimal(hours), escapeSql(requiredValue(description, "工作说明")), decimal(hours),
                existingId, taskId, auditSql(taskId, operator.id(), "重新提交工作积分", "工作积分=" + decimal(hours)))));
            notifyHourReviewers(context, "WORKHOUR_REVIEW", "有工作积分重新提交审核", operator.name());
            syncCalendarProjection(taskId, operator.name());
            return findWorkHour(existingId);
        }
        long id = nextId("work_hours", 400);
        applySqlScript(transactionSql("""
            INSERT INTO work_hours (
                id, task_id, user_id, hours, work_date, description, review_status,
                credited_hours, editor_credited_hours, created_at, updated_at
            ) VALUES (%d, %d, %d, %s, '%s', '%s', '待审核', %s, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);
            UPDATE tasks SET status=CASE WHEN status='待整理归档' THEN '待填报工时' ELSE status END,
                updated_at=CURRENT_TIMESTAMP WHERE id=%d;
            %s
            """.formatted(id, taskId, operator.id(), decimal(hours), escapeSql(normalizedWorkDate),
            escapeSql(requiredValue(description, "工作说明")), decimal(hours), taskId,
            auditSql(taskId, operator.id(), "填报工作积分", "工作积分=" + decimal(hours)))));
        notifyHourReviewers(context, "WORKHOUR_REVIEW", "有工作积分等待审核", operator.name());
        syncCalendarProjection(taskId, operator.name());
        return findWorkHour(id);
    }

    public synchronized WorkHour reviewWorkHour(Long workHourId, String status, String comment, Long operatorId) {
        IdentityAccount operator = requireRole(operatorId, "COUNSELOR", "MINISTER");
        WorkHourRow row = workHourRow(workHourId);
        TaskContext context = taskContext(row.taskId());
        requireOrganizationScope(operator, context.organization());
        if (!"待审核".equals(row.reviewStatus())) {
            throw new IllegalArgumentException("只有待审核工作积分可以执行审核。");
        }
        if (row.userId() == operator.id()) {
            throw new SecurityException("审核人不能审核自己的工作积分。");
        }
        if (Objects.equals(row.editedBy(), operator.id())) {
            throw new SecurityException("紧急代改人不能审核自己代改的工作积分。");
        }
        String normalizedStatus = normalizeWorkHourStatus(status);
        if ("已驳回".equals(normalizedStatus) && safeTrim(comment).isEmpty()) {
            throw new IllegalArgumentException("退回工作积分必须填写原因。");
        }
        double ownerCredit = row.editedBy() == null ? row.hours() : row.hours() / 2.0;
        double editorCredit = row.editedBy() == null ? 0 : row.hours() / 2.0;
        applySqlScript(transactionSql("""
            UPDATE work_hours SET review_status = '%s', review_comment = '%s', reviewed_by = %d,
                credited_hours = %s, editor_credited_hours = %s, updated_at = CURRENT_TIMESTAMP
            WHERE id = %d;
            %s
            """.formatted(escapeSql(normalizedStatus), escapeSql(safeTrim(comment)), operator.id(),
            decimal(ownerCredit), decimal(editorCredit), workHourId,
            auditSql(row.taskId(), operator.id(), "审核工作积分", normalizedStatus))));
        createNotification(row.userId(), row.taskId(), "WORKHOUR_REVIEWED", "工作积分审核" + normalizedStatus, safeTrim(comment));
        advanceTaskToArchiveIfReady(row.taskId(), operator.name());
        return findWorkHour(workHourId);
    }

    public synchronized WorkHour emergencyEditWorkHour(
        Long workHourId, double hours, String description, String editReason, Long operatorId
    ) {
        IdentityAccount operator = requireRole(operatorId, "MINISTER");
        WorkHourRow row = workHourRow(workHourId);
        TaskContext context = taskContext(row.taskId());
        requireOrganizationScope(operator, context.organization());
        if (row.userId() == operator.id()) {
            throw new SecurityException("紧急代改仅用于替他人处理，不能代改自己的工作积分。");
        }
        if ("已通过".equals(row.reviewStatus())) {
            throw new IllegalArgumentException("已审核通过的工作积分不能直接代改，请先按流程退回。");
        }
        validateHours(hours);
        String reason = requiredValue(editReason, "代改原因");
        String newDescription = requiredValue(description, "工作说明");
        long editId = nextId("work_hour_edit_logs", 0);
        applySqlScript(transactionSql("""
            INSERT INTO work_hour_edit_logs (
                id, work_hour_id, editor_id, original_hours, new_hours,
                original_description, new_description, reason
            ) VALUES (%d, %d, %d, %s, %s, '%s', '%s', '%s');
            UPDATE work_hours SET hours = %s, description = '%s', edited_by = %d, edit_reason = '%s',
                credited_hours = %s, editor_credited_hours = %s, updated_at = CURRENT_TIMESTAMP
            WHERE id = %d;
            %s
            """.formatted(
            editId, workHourId, operator.id(), decimal(row.hours()), decimal(hours), escapeSql(row.description()),
            escapeSql(newDescription), escapeSql(reason), decimal(hours), escapeSql(newDescription), operator.id(),
            escapeSql(reason), decimal(hours / 2.0), decimal(hours / 2.0), workHourId,
            auditSql(row.taskId(), operator.id(), "紧急代改工作积分", "原因=" + reason + "，双方各计50%")
        )));
        return findWorkHour(workHourId);
    }

    public synchronized WorkHourAppeal submitWorkHourAppeal(
        Long workHourId, double requestedHours, String reason, Long operatorId
    ) {
        IdentityAccount operator = findIdentityAccount(operatorId);
        WorkHourRow row = workHourRow(workHourId);
        TaskContext context = taskContext(row.taskId());
        if ("已完成".equals(context.status())) {
            throw new IllegalArgumentException("已完成任务不能再发起工作积分申诉，请先重新打开任务。");
        }
        if (row.userId() != operator.id()) {
            throw new SecurityException("只能对本人的工作积分记录发起申诉。");
        }
        if ("待审核".equals(row.reviewStatus())) {
            throw new IllegalArgumentException("工作积分尚未审核，不能发起申诉。");
        }
        validateHours(requestedHours);
        if (Double.compare(row.hours(), requestedHours) == 0) {
            throw new IllegalArgumentException("申请修订工作积分必须与当前工作积分不同。");
        }
        if (!"0".equals(runScalarQuery("SELECT COUNT(*) FROM work_hour_appeals WHERE work_hour_id=" + workHourId
            + " AND applicant_id=" + operator.id() + " AND status='待处理';"))) {
            throw new IllegalArgumentException("该工作积分已有待处理申诉。");
        }
        long appealId = nextId("work_hour_appeals", 0);
        String normalizedReason = requiredValue(reason, "申诉原因");
        String appealAudit = auditSql(row.taskId(), operator.id(), "发起工作积分申诉",
            "当前=" + decimal(row.hours()) + "，申请=" + decimal(requestedHours));
        applySqlScript(transactionSql("""
            INSERT INTO work_hour_appeals(
                id,work_hour_id,applicant_id,original_hours,requested_hours,reason,status,created_at
            ) VALUES(%d,%d,%d,%s,%s,'%s','待处理',CURRENT_TIMESTAMP);
            %s
            """.formatted(appealId, workHourId, operator.id(), decimal(row.hours()), decimal(requestedHours),
            escapeSql(normalizedReason), appealAudit)));
        notifyHourReviewers(taskContext(row.taskId()), "WORKHOUR_APPEAL", "有工作积分申诉待处理", operator.name());
        return findWorkHourAppeal(appealId);
    }

    public synchronized WorkHourAppeal reviewWorkHourAppeal(
        Long appealId, String status, String comment, Long operatorId
    ) {
        IdentityAccount operator = requireRole(operatorId, "COUNSELOR", "MINISTER");
        WorkHourAppeal appeal = findWorkHourAppeal(appealId);
        WorkHourRow row = workHourRow(appeal.workHourId());
        TaskContext context = taskContext(row.taskId());
        requireOrganizationScope(operator, context.organization());
        if (!"待处理".equals(appeal.status())) {
            throw new IllegalArgumentException("该申诉已经处理。");
        }
        if (appeal.applicantId() == operator.id()) {
            throw new SecurityException("不能审批本人发起的工作积分申诉。");
        }
        if (Objects.equals(row.editedBy(), operator.id())) {
            throw new SecurityException("紧急代改人不能审批与自己代改记录相关的申诉。");
        }
        String normalizedStatus = normalizeAppealStatus(status);
        if ("已驳回".equals(normalizedStatus) && safeTrim(comment).isEmpty()) {
            throw new IllegalArgumentException("驳回申诉必须填写原因。");
        }
        String workHourSql = "";
        if ("已通过".equals(normalizedStatus)) {
            double ownerCredit = row.editedBy() == null ? appeal.requestedHours() : appeal.requestedHours() / 2.0;
            double editorCredit = row.editedBy() == null ? 0 : appeal.requestedHours() / 2.0;
            workHourSql = "UPDATE work_hours SET hours=" + decimal(appeal.requestedHours())
                + ",review_status='已通过',review_comment='申诉通过：" + escapeSql(safeTrim(comment))
                + "',reviewed_by=" + operator.id() + ",credited_hours=" + decimal(ownerCredit)
                + ",editor_credited_hours=" + decimal(editorCredit) + ",updated_at=CURRENT_TIMESTAMP WHERE id="
                + appeal.workHourId() + ";";
        }
        String reviewAudit = auditSql(row.taskId(), operator.id(), "审批工作积分申诉",
            normalizedStatus + "，申请=" + decimal(appeal.requestedHours()));
        applySqlScript(transactionSql("""
            UPDATE work_hour_appeals SET status='%s',review_comment='%s',reviewed_by=%d,
                reviewed_at=CURRENT_TIMESTAMP WHERE id=%d;
            %s
            %s
            """.formatted(escapeSql(normalizedStatus), escapeSql(safeTrim(comment)), operator.id(), appealId,
            workHourSql, reviewAudit)));
        createNotification(appeal.applicantId(), row.taskId(), "WORKHOUR_APPEAL_RESULT",
            "工作积分申诉" + normalizedStatus, safeTrim(comment));
        if ("已通过".equals(normalizedStatus)) {
            advanceTaskToArchiveIfReady(row.taskId(), operator.name());
        }
        return findWorkHourAppeal(appealId);
    }

    public synchronized Task updateTaskStatus(Long taskId, String status, Long operatorId) {
        IdentityAccount operator = findIdentityAccount(operatorId);
        TaskContext context = taskContext(taskId);
        requirePublishedOpenTask(context);
        authorizeTaskProgress(operator, context);
        String normalizedStatus = requiredValue(status, "任务状态");
        if (!USER_EDITABLE_TASK_STATUSES.contains(normalizedStatus)) {
            throw new IllegalArgumentException("任务状态只能按执行流程向前更新。");
        }
        String nextStatus = switch (context.status()) {
            case "待分配" -> "进行中";
            case "进行中" -> throw new IllegalArgumentException("请先提交成果并完成两名主席或部长审核，系统会自动进入下一节点。");
            default -> null;
        };
        if (nextStatus == null) {
            throw new IllegalArgumentException("当前任务没有可继续推进的执行节点。");
        }
        if (!nextStatus.equals(normalizedStatus)) {
            throw new IllegalArgumentException("下一执行节点应为“" + nextStatus + "”。");
        }
        applySqlScript(transactionSql("""
            UPDATE tasks SET status = '%s', updated_at = CURRENT_TIMESTAMP WHERE id = %d;
            %s
            """.formatted(escapeSql(nextStatus), taskId,
            auditSql(taskId, operator.id(), "更新任务进度", nextStatus))));
        syncCalendarProjection(taskId, operator.name());
        return findTask(taskId);
    }

    public synchronized Task archiveTask(Long taskId, String archiveLink, String archiveTitle, Long operatorId) {
        IdentityAccount operator = requireRole(operatorId, "MINISTER");
        TaskContext context = taskContext(taskId);
        requireOrganizationScope(operator, context.organization());
        requirePublishedOpenTask(context);
        if (!"待整理归档".equals(context.status())) {
            throw new IllegalArgumentException("任务尚未完成执行或补齐所需工作积分，不能归档。");
        }
        if (!hasPassedLatestSubmission(taskId)) {
            throw new IllegalArgumentException("成果尚未完成部长两级审核，不能归档。");
        }
        if (!allParticipantHoursApproved(taskId)) {
            throw new IllegalArgumentException("所有参与人的所需工作积分均审核通过后才能归档。");
        }
        if (hasPendingWorkHourAppeals(taskId)) {
            throw new IllegalArgumentException("任务仍有待处理工作积分申诉，处理完成后才能归档。");
        }
        applySqlScript(transactionSql("""
            UPDATE tasks SET status = '已完成', archive_link = '%s', archive_title = '%s',
                archived_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP WHERE id = %d;
            %s
            """.formatted(escapeSql(requiredValue(archiveLink, "正式发布链接")),
            escapeSql(requiredValue(archiveTitle, "归档标题")), taskId,
            auditSql(taskId, operator.id(), "完成归档", archiveTitle))));
        syncCalendarProjection(taskId, operator.name());
        return findTask(taskId);
    }

    public synchronized Task reopenTask(Long taskId, String reason, Long operatorId) {
        IdentityAccount operator = findIdentityAccount(operatorId);
        TaskContext context = taskContext(taskId);
        if (!"已完成".equals(context.status())) {
            throw new IllegalArgumentException("只有已完成任务可以重新打开。");
        }
        boolean primary = Objects.equals(context.primaryAssigneeId(), operator.id());
        if (!primary) {
            throw new SecurityException("只有任务主要负责人可以重新打开任务。");
        }
        String normalizedReason = requiredValue(reason, "重新打开原因");
        applySqlScript(transactionSql("""
            UPDATE tasks SET status = '审核修改中', review_stage = '退回修改', reopen_reason = '%s',
                archive_link = NULL, archive_title = NULL, archived_at = NULL,
                updated_at = CURRENT_TIMESTAMP WHERE id = %d;
            %s
            """.formatted(escapeSql(normalizedReason), taskId,
            auditSql(taskId, operator.id(), "重新打开", normalizedReason))));
        syncCalendarProjection(taskId, operator.name());
        return findTask(taskId);
    }

    public synchronized RolePermission updateRoleMenuPermissions(String role, String permissionCodes, Long operatorId) {
        requireRole(operatorId, "COUNSELOR");
        String normalizedRole = safeTrim(role).toUpperCase();
        if (!ROLE_ORDER.contains(normalizedRole)) {
            throw new IllegalArgumentException("无效身份: " + role);
        }
        if ("COUNSELOR".equals(normalizedRole)) {
            throw new IllegalArgumentException("辅导员权限为系统固定配置。");
        }
        Set<String> requestedCodes = new LinkedHashSet<>(splitPipeValues(permissionCodes));
        requestedCodes.add("ORGANIZATION");
        requestedCodes.add("CALENDAR");
        requestedCodes.add("SETTINGS");
        if ("MINISTER".equals(normalizedRole)) {
            requestedCodes.add("PUBLISH_TASK");
        }
        if ("LEADER".equals(normalizedRole)) {
            requestedCodes.add("WORKHOURS");
        }
        List<String> invalidCodes = requestedCodes.stream().filter(code -> !MENU_PERMISSION_ORDER.contains(code)).toList();
        if (!invalidCodes.isEmpty()) {
            throw new IllegalArgumentException("包含无效权限码: " + String.join("、", invalidCodes));
        }
        List<String> orderedCodes = MENU_PERMISSION_ORDER.stream().filter(requestedCodes::contains).toList();
        String values = orderedCodes.stream().map(code -> "('" + escapeSql(normalizedRole) + "', '" + escapeSql(code) + "')")
            .reduce((left, right) -> left + ",\n" + right).orElseThrow();
        applySqlScript(transactionSql("""
            DELETE FROM role_menu_permissions WHERE role = '%s';
            INSERT INTO role_menu_permissions (role, permission_code) VALUES %s;
            """.formatted(escapeSql(normalizedRole), values)));
        refreshIdentityData();
        return getRolePermissions().stream().filter(item -> normalizedRole.equals(item.role())).findFirst()
            .orElseThrow(() -> new IllegalStateException("身份权限保存后未能读取。"));
    }

    public BootstrapPayload getBootstrapPayload() {
        refreshIdentityData();
        List<Task> dispatchedTasks = getTasks().stream()
            .filter(task -> !"草稿".equals(task.publicationStatus()))
            .toList();
        return new BootstrapPayload(
            getCurrentUser(), users, getActivities(), getCalendarEntries(), dispatchedTasks,
            getSubmissions(), getWorkHours(), getWorkHourAppeals(), workGroups, workflowStates,
            getDashboardOverview(), getOrganizationPayload(), getReportsPayload(), getNotifications()
        );
    }

    private Task createTask(
        boolean published, Activity activity, String publishDate, String taskName, String description,
        String taskType, String groupName, String participantSpec, Long primaryAssigneeId,
        String deadline, String priority, double performanceWeight, IdentityAccount operator
    ) {
        String normalizedDescription = requiredValue(description, "任务内容");
        String normalizedPublishDate = activityDate(publishDate, "预计发布时间", true);
        String normalizedDeadline = deadlineDateTime(deadline, "截止时间");
        validatePerformanceWeight(performanceWeight);
        WorkGroup group = safeTrim(groupName).isEmpty() ? null : findWorkGroup(groupName);
        if (group != null && !activity.organization().equals(group.organization())) {
            throw new IllegalArgumentException("工作组必须与任务所属活动属于同一组织。");
        }
        List<ParticipantInput> participants = safeTrim(participantSpec).isEmpty()
            ? List.of() : parseParticipants(participantSpec, primaryAssigneeId);
        if (published && (group == null || participants.isEmpty())) {
            throw new IllegalArgumentException("正式任务必须分配工作组和执行人。");
        }
        if (!participants.isEmpty()) {
            if (group == null) {
                throw new IllegalArgumentException("分配执行人前必须先选择工作组。");
            }
            validateParticipantsForGroup(participants,
                new TaskContext(0, taskName, group.organization(), group.id(), group.name(),
                    published ? "已发布" : "草稿", "待分配", primaryAssigneeId, true, "待提交"), operator);
        }
        long id = nextId("tasks", 200);
        StringBuilder participantSql = new StringBuilder();
        for (ParticipantInput participant : participants) {
            participantSql.append("INSERT INTO task_participants (task_id, user_id, division, is_primary, assigned_by) VALUES (")
                .append(id).append(',').append(participant.userId()).append(",'")
                .append(escapeSql(participant.division())).append("',")
                .append(participant.primary() ? 1 : 0).append(',').append(operator.id()).append(");\n");
        }
        String calendarSql = published ? calendarInsertSql(id, normalizedPublishDate, operator) : "";
        applySqlScript(transactionSql("""
            INSERT INTO tasks (
                id, activity_id, task_name, description, task_type, group_id, status, publication_status,
                publish_date, deadline, need_work_hour, priority, performance_weight, review_stage,
                created_by, primary_assignee_id,
                created_at, updated_at
            ) VALUES (%d, %d, '%s', '%s', '%s', %s, '%s', '%s', '%s', '%s', %d, '%s', %s, '待提交', %d, %s,
                CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);
            %s
            %s
            %s
            """.formatted(
            id, activity.id(), escapeSql(requiredValue(taskName, "任务名称")), escapeSql(normalizedDescription),
            escapeSql(requiredValue(taskType, "任务类型")), group == null ? "NULL" : group.id().toString(),
            published ? "进行中" : "待分配", published ? "已发布" : "草稿", escapeSql(normalizedPublishDate),
            escapeSql(normalizedDeadline), 1,
            escapeSql(defaultValue(priority, "中")), decimal(performanceWeight), operator.id(),
            primaryAssigneeId == null || primaryAssigneeId <= 0 ? "NULL" : primaryAssigneeId.toString(),
            participantSql, calendarSql,
            auditSql(id, operator.id(), published ? "正式发布" : "创建草稿", taskName)
        )));
        return findTask(id);
    }

    private List<TaskParticipant> loadTaskParticipants(long taskId) {
        String sql = """
            SELECT p.user_id, u.name, p.division, p.is_primary
            FROM task_participants p JOIN users u ON u.id = p.user_id
            WHERE p.task_id = %d ORDER BY p.is_primary DESC, p.assigned_at, p.user_id;
            """.formatted(taskId);
        return runQuery(sql).stream().map(line -> line.split("\t", -1)).map(columns -> new TaskParticipant(
            Long.parseLong(columns[0]), columns[1], columns[2], "1".equals(columns[3])
        )).toList();
    }

    private List<ParticipantInput> parseParticipants(String participantSpec, Long primaryAssigneeId) {
        if (primaryAssigneeId == null || primaryAssigneeId <= 0) {
            throw new IllegalArgumentException("必须指定一名主要负责人。");
        }
        Map<Long, ParticipantInput> parsed = new LinkedHashMap<>();
        for (String item : safeTrim(participantSpec).split("\\|")) {
            if (item.isBlank()) {
                continue;
            }
            String[] parts = item.split("~", 2);
            long userId;
            try {
                userId = Long.parseLong(parts[0].trim());
            } catch (NumberFormatException exception) {
                throw new IllegalArgumentException("参与人格式错误: " + item);
            }
            String division = parts.length > 1 ? parts[1].trim() : "";
            if (division.isEmpty()) {
                throw new IllegalArgumentException("每位参与人都必须填写任务分工。");
            }
            if (parsed.putIfAbsent(userId, new ParticipantInput(userId, division, userId == primaryAssigneeId)) != null) {
                throw new IllegalArgumentException("参与人不能重复: " + userId);
            }
        }
        if (!parsed.containsKey(primaryAssigneeId)) {
            throw new IllegalArgumentException("主要负责人必须同时出现在参与人列表中。");
        }
        return List.copyOf(parsed.values());
    }

    private void validateParticipantsForGroup(List<ParticipantInput> participants, TaskContext context, IdentityAccount operator) {
        WorkGroup targetGroup = findWorkGroup(context.groupName());
        for (ParticipantInput item : participants) {
            IdentityAccount user = findIdentityAccount(item.userId());
            if ("COUNSELOR".equals(user.role())) {
                throw new IllegalArgumentException("辅导员不能作为任务执行人。");
            }
            boolean groupMember = user.groupIds().contains(context.groupId());
            boolean groupLeader = "LEADER".equals(user.role()) && user.managedGroups().contains(context.groupName());
            boolean organizationManager = "MINISTER".equals(user.role());
            if (!organizationManager && !targetGroup.organization().equals(user.organization())) {
                throw new SecurityException("参与人不在工作组所属组织内: " + user.name());
            }
            if (!(groupMember || groupLeader || organizationManager)) {
                throw new SecurityException("只能分配本组骨干、组长或本组织主席部长: " + user.name());
            }
            if ("LEADER".equals(operator.role()) && !(groupMember || user.id() == operator.id())) {
                throw new SecurityException("组长只能分配本组骨干或本人。");
            }
        }
    }

    private void preventRemovingParticipantsWithRecords(Long taskId, List<ParticipantInput> participants) {
        String ids = participants.stream().map(item -> Long.toString(item.userId())).reduce((a, b) -> a + "," + b).orElse("0");
        String count = runScalarQuery("""
            SELECT (SELECT COUNT(*) FROM submissions WHERE task_id=%d AND submitter_user_id NOT IN (%s))
                 + (SELECT COUNT(*) FROM work_hours WHERE task_id=%d AND user_id NOT IN (%s));
            """.formatted(taskId, ids, taskId, ids));
        if (!"0".equals(count)) {
            throw new IllegalArgumentException("已有成果或工作积分记录的参与人不能从任务中移除。");
        }
    }

    private void authorizeSubmissionReview(
        IdentityAccount operator, TaskContext context, Long submissionId, String stage
    ) {
        if (Long.toString(operator.id()).equals(runScalarQuery(
            "SELECT submitter_user_id FROM submissions WHERE id=" + submissionId + ";"
        ))) {
            throw new SecurityException("成果提交人不能审核自己提交的成果。");
        }
        if (Set.of("部长初审", "组长初审").contains(stage)) {
            if (!"MINISTER".equals(operator.role()) || !operator.postName().contains("部长")) {
                throw new SecurityException("当前成果需要部长初审。");
            }
            requireOrganizationScope(operator, context.organization());
            return;
        }
        if ("主席部长复审".equals(stage)) {
            if (!"MINISTER".equals(operator.role())) {
                throw new SecurityException("当前成果需要主席或部长复审。");
            }
            requireOrganizationScope(operator, context.organization());
            String initialReviewer = runScalarQuery("SELECT reviewer_id FROM submission_reviews WHERE submission_id="
                + submissionId + " AND stage IN ('部长初审','组长初审') ORDER BY id DESC LIMIT 1;");
            if (!initialReviewer.isEmpty() && Long.parseLong(initialReviewer) == operator.id()) {
                throw new SecurityException("初审和复审必须由两名不同的主席或部长完成。");
            }
            return;
        }
        throw new IllegalArgumentException("当前成果不在可审核节点。");
    }

    private boolean hasPassedLatestSubmission(Long taskId) {
        return "已通过".equals(runScalarQuery(
            "SELECT status FROM submissions WHERE task_id=" + taskId + " ORDER BY version_no DESC LIMIT 1;"
        ));
    }

    private void authorizeTaskProgress(IdentityAccount operator, TaskContext context) {
        if ("MINISTER".equals(operator.role()) && operator.organization().equals(context.organization())) {
            return;
        }
        if ("LEADER".equals(operator.role()) && operator.managedGroups().contains(context.groupName())) {
            return;
        }
        if (!isTaskParticipant(context.taskId(), operator.id())) {
            throw new SecurityException("无权更新该任务进度。");
        }
    }

    private boolean allParticipantHoursApproved(Long taskId) {
        String count = runScalarQuery("""
            SELECT COUNT(*) FROM task_participants p
            WHERE p.task_id = %d AND (
                NOT EXISTS (
                    SELECT 1 FROM work_hours w
                    WHERE w.task_id = p.task_id AND w.user_id = p.user_id AND w.review_status = '已通过'
                ) OR EXISTS (
                    SELECT 1 FROM work_hours w
                    WHERE w.task_id = p.task_id AND w.user_id = p.user_id AND w.review_status <> '已通过'
                )
            );
            """.formatted(taskId));
        return "0".equals(count) && !"0".equals(runScalarQuery("SELECT COUNT(*) FROM task_participants WHERE task_id = " + taskId + ";"));
    }

    private boolean hasPendingWorkHourAppeals(Long taskId) {
        return !"0".equals(runScalarQuery("""
            SELECT COUNT(*) FROM work_hour_appeals a
            JOIN work_hours w ON w.id=a.work_hour_id
            WHERE w.task_id=%d AND a.status='待处理';
            """.formatted(taskId)));
    }

    private void advanceTaskToArchiveIfReady(Long taskId, String operatorName) {
        TaskContext context = taskContext(taskId);
        if (hasPassedLatestSubmission(taskId) && "待填报工时".equals(context.status())
            && allParticipantHoursApproved(taskId) && !hasPendingWorkHourAppeals(taskId)) {
            applySqlScript("UPDATE tasks SET status = '待整理归档', updated_at = CURRENT_TIMESTAMP WHERE id = " + taskId + ";");
            notifyTaskManagers(context, "TASK_ARCHIVE_READY", "任务可以归档", context.taskName());
            syncCalendarProjection(taskId, operatorName);
        }
    }

    private void requirePublishedOpenTask(TaskContext context) {
        if (!"已发布".equals(context.publicationStatus())) {
            throw new IllegalArgumentException("草稿任务尚未正式发布。");
        }
        if ("已完成".equals(context.status())) {
            throw new IllegalArgumentException("已完成任务需要先重新打开。");
        }
    }

    private void requireAssignmentEditable(TaskContext context) {
        if ("已完成".equals(context.status())) {
            throw new IllegalArgumentException("已完成任务不能再调整工作组或参与人。");
        }
    }

    private void syncCalendarProjection(Long taskId, String operatorName) {
        Task task = findTask(taskId);
        if (!"已发布".equals(task.publicationStatus())) {
            return;
        }
        String owner = safeTrim(task.reviewerName()).isEmpty() ? task.createdByName() : task.reviewerName();
        applySqlScript("""
            UPDATE calendar_entries SET
                activity_title = (SELECT title FROM activities WHERE id = %d),
                task_name = '%s', group_name = '%s', owner_name = '%s', assignee_name = '%s',
                status = '%s', updated_by = '%s', updated_at = '%s'
            WHERE task_id = %d;
            """.formatted(task.activityId(), escapeSql(task.taskName()), escapeSql(task.groupName()),
            escapeSql(owner), escapeSql(task.assigneeName()), escapeSql(task.status()),
            escapeSql(operatorName), escapeSql(currentTimestamp()), taskId));
    }

    private String calendarInsertSql(Long taskId, String publishDate, IdentityAccount operator) {
        return """
            INSERT INTO calendar_entries (
                id, task_id, publish_date, activity_title, task_name, group_name, owner_name,
                assignee_name, status, published_by, published_by_role, updated_by, updated_at
            ) SELECT
                (SELECT COALESCE(MAX(id), 1000) + 1 FROM calendar_entries), t.id, '%s', a.title, t.task_name,
                g.name,
                COALESCE((SELECT u.name FROM managed_groups mg JOIN users u ON u.id = mg.user_id
                          WHERE mg.group_name = g.name AND u.role = 'LEADER' ORDER BY mg.sort_order LIMIT 1), '%s'),
                primary_user.name, t.status, '%s', '%s', '%s', '%s'
            FROM tasks t
            JOIN activities a ON a.id = t.activity_id
            JOIN work_groups g ON g.id = t.group_id
            JOIN users primary_user ON primary_user.id = t.primary_assignee_id
            WHERE t.id = %d AND NOT EXISTS (SELECT 1 FROM calendar_entries WHERE task_id = t.id);
            """.formatted(
            escapeSql(publishDate), escapeSql(operator.name()), escapeSql(operator.name()), escapeSql(operator.role()),
            escapeSql(operator.name()), escapeSql(currentTimestamp()), taskId
        );
    }

    private void ensureDeadlineNotifications() {
        applySqlScript("""
            INSERT OR IGNORE INTO notifications(user_id,task_id,type,title,message,is_read,created_at)
            SELECT p.user_id,t.id,
                   CASE WHEN datetime(t.deadline)<datetime('now','localtime') THEN 'TASK_OVERDUE' ELSE 'TASK_DUE_SOON' END,
                   CASE WHEN datetime(t.deadline)<datetime('now','localtime') THEN '任务已逾期' ELSE '任务临近截止' END,
                   t.task_name || '，截止时间：' || t.deadline,0,CURRENT_TIMESTAMP
            FROM tasks t JOIN task_participants p ON p.task_id=t.id
            WHERE t.publication_status='已发布' AND t.status<>'已完成'
              AND datetime(t.deadline)<=datetime('now','localtime','+48 hours')
              AND NOT EXISTS(
                  SELECT 1 FROM notifications n WHERE n.user_id=p.user_id AND n.task_id=t.id
                  AND n.type=CASE WHEN datetime(t.deadline)<datetime('now','localtime')
                                  THEN 'TASK_OVERDUE' ELSE 'TASK_DUE_SOON' END
              );
            """);
    }

    private void createNotification(Long userId, Long taskId, String type, String title, String message) {
        applySqlScript("""
            INSERT INTO notifications(user_id,task_id,type,title,message)
            VALUES(%d,%s,'%s','%s','%s');
            """.formatted(userId, taskId == null ? "NULL" : taskId.toString(), escapeSql(type),
            escapeSql(title), escapeSql(message)));
    }

    private void notifyTaskParticipants(Long taskId, String type, String title, String message) {
        for (String id : runQuery("SELECT user_id FROM task_participants WHERE task_id=" + taskId + ";")) {
            createNotification(Long.parseLong(id), taskId, type, title, message);
        }
    }

    private void notifyInitialSubmissionReviewers(TaskContext context) {
        for (String id : runQuery("SELECT id FROM users WHERE status='ACTIVE' AND role='MINISTER'"
            + " AND post_name LIKE '%部长%' AND organization='" + escapeSql(context.organization()) + "';")) {
            createNotification(Long.parseLong(id), context.taskId(), "RESULT_REVIEW", "有成果等待部长初审", context.taskName());
        }
    }

    private void notifyHourReviewers(TaskContext context, String type, String title, String message) {
        String sql = "SELECT id FROM users WHERE status='ACTIVE' AND (role='COUNSELOR' OR (role='MINISTER' AND organization='"
            + escapeSql(context.organization()) + "'));";
        for (String id : runQuery(sql)) {
            createNotification(Long.parseLong(id), context.taskId(), type, title, message);
        }
    }

    private void notifyTaskManagers(TaskContext context, String type, String title, String message) {
        for (String id : runQuery("SELECT id FROM users WHERE status='ACTIVE' AND role='MINISTER' AND organization='"
            + escapeSql(context.organization()) + "';")) {
            createNotification(Long.parseLong(id), context.taskId(), type, title, message);
        }
    }

    private void sendSubmissionReviewNotification(
        TaskContext context, Submission submission, String nextStage, String decision, String comment, Long reviewerId
    ) {
        if ("退回".equals(decision)) {
            createNotification(submissionSubmitterId(submission.id()), submission.taskId(),
                "RESULT_RETURNED", "成果被退回修改", safeTrim(comment));
        } else if ("主席部长复审".equals(nextStage)) {
            for (String id : runQuery("SELECT id FROM users WHERE status='ACTIVE' AND role='MINISTER' AND id<>"
                + reviewerId + " AND organization='" + escapeSql(context.organization()) + "';")) {
                createNotification(Long.parseLong(id), submission.taskId(), "RESULT_REVIEW",
                    "有成果等待另一名主席或部长复审", context.taskName());
            }
        } else if ("已通过".equals(nextStage)) {
            notifyTaskParticipants(submission.taskId(), "RESULT_PASSED", "成果已默认通过", context.taskName());
            notifyTaskParticipants(submission.taskId(), "TASK_WORKHOUR_PENDING", "成果已通过，请填报工作积分", context.taskName());
        }
    }

    private BusinessMetrics buildBusinessMetrics() {
        double total = scalarDouble("SELECT COUNT(*) FROM tasks WHERE publication_status='已发布';");
        double completed = scalarDouble("SELECT COUNT(*) FROM tasks WHERE publication_status='已发布' AND status='已完成';");
        int overdue = (int) scalarDouble("""
            SELECT COUNT(*) FROM tasks WHERE publication_status='已发布' AND status<>'已完成'
            AND datetime(deadline) < datetime('now','localtime');
            """);
        double effectiveHours = scalarDouble("""
            SELECT COALESCE(SUM(credited_hours + editor_credited_hours),0)
            FROM work_hours WHERE review_status='已通过';
            """);
        double resultTotal = scalarDouble("SELECT COUNT(*) FROM submissions;");
        double resultPassed = scalarDouble("SELECT COUNT(*) FROM submissions WHERE status='已通过';");
        double archived = scalarDouble("""
            SELECT COUNT(*) FROM tasks WHERE publication_status='已发布'
            AND status='已完成' AND archive_link IS NOT NULL AND trim(archive_link)<>'';
            """);
        return new BusinessMetrics(percent(completed, total), overdue, round2(effectiveHours),
            percent(resultPassed, resultTotal), percent(archived, total));
    }

    private List<PerformanceItem> buildPerformanceItems() {
        String sql = """
            WITH contributions(user_id,task_id,effective_hours,weighted_performance) AS (
                SELECT w.user_id,w.task_id,w.credited_hours,w.credited_hours*t.performance_weight
                FROM work_hours w JOIN tasks t ON t.id=w.task_id
                WHERE w.review_status='已通过' AND w.credited_hours>0
                UNION ALL
                SELECT w.edited_by,w.task_id,w.editor_credited_hours,w.editor_credited_hours*t.performance_weight
                FROM work_hours w JOIN tasks t ON t.id=w.task_id
                WHERE w.review_status='已通过' AND w.edited_by IS NOT NULL AND w.editor_credited_hours>0
            )
            SELECT u.id,u.name,COALESCE(SUM(c.effective_hours),0),
                   COALESCE(SUM(c.weighted_performance),0),COUNT(DISTINCT c.task_id)
            FROM users u LEFT JOIN contributions c ON c.user_id=u.id
            WHERE u.status='ACTIVE' AND u.role<>'COUNSELOR'
            GROUP BY u.id,u.name ORDER BY weighted_performance DESC,u.id;
            """;
        return runQuery(sql).stream().map(line -> line.split("\t", -1)).map(columns -> new PerformanceItem(
            Long.parseLong(columns[0]), columns[1], round2(Double.parseDouble(columns[2])),
            round2(Double.parseDouble(columns[3])), Integer.parseInt(columns[4])
        )).toList();
    }

    private List<DashboardMetric> buildDashboardMetrics(List<Task> tasks, List<WorkHour> workHours) {
        long inProgress = tasks.stream().filter(task -> "进行中".equals(task.status())).count();
        long waitingArchive = tasks.stream().filter(task -> "待整理归档".equals(task.status())).count();
        long pendingReview = workHours.stream().filter(item -> "待审核".equals(item.reviewStatus())).count();
        return List.of(
            new DashboardMetric("全部任务", String.valueOf(tasks.size()), "SQLite 持续维护的全部任务"),
            new DashboardMetric("进行中任务", String.valueOf(inProgress), "正在由工作组和参与人推进"),
            new DashboardMetric("待整理归档", String.valueOf(waitingArchive), "任务执行完成且所需工作积分已通过"),
            new DashboardMetric("待审工作积分", String.valueOf(pendingReview), "审核通过后计入有效工作量")
        );
    }

    private List<ReportItem> buildTaskStatusBoard(List<Task> tasks) {
        return List.of("待分配", "进行中", "审核修改中", "待填报工时", "待整理归档", "已完成")
            .stream().map(status -> new ReportItem(status,
                (int) tasks.stream().filter(task -> status.equals(task.status())).count())).toList();
    }

    private List<ReportItem> buildGroupWorkload(List<Task> tasks) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        WORK_GROUP_ORDER.forEach(group -> counts.put(group, 0));
        tasks.forEach(task -> counts.compute(task.groupName(), (key, value) -> value == null ? 1 : value + 1));
        counts.remove("");
        return counts.entrySet().stream().map(item -> new ReportItem(item.getKey(), item.getValue())).toList();
    }

    private void validatePersonnelImportConflicts(PersonnelWorkbookParser.ParsedWorkbook workbook) {
        Set<String> studentNumbers = workbook.rows().stream()
            .map(PersonnelWorkbookParser.PersonnelRow::studentNo)
            .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
        Map<String, String> volunteerNumberOwners = workbook.rows().stream()
            .filter(row -> !row.volunteerNo().isEmpty())
            .collect(java.util.stream.Collectors.toMap(
                PersonnelWorkbookParser.PersonnelRow::volunteerNo,
                PersonnelWorkbookParser.PersonnelRow::studentNo,
                (existing, duplicate) -> existing,
                LinkedHashMap::new
            ));
        Set<String> importedNames = workbook.rows().stream()
            .map(PersonnelWorkbookParser.PersonnelRow::name)
            .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
        String studentList = sqlStringList(studentNumbers);
        String nameList = sqlStringList(importedNames);
        String volunteerNumberCondition = volunteerNumberOwners.isEmpty()
            ? ""
            : " OR volunteer_no IN (" + sqlStringList(volunteerNumberOwners.keySet()) + ")";
        String sql = """
            SELECT name,student_no,login_name,role,organization,status,volunteer_no
            FROM users
            WHERE student_no IN (%s) OR login_name IN (%s)
               OR (status='ACTIVE' AND name IN (%s))%s;
            """.formatted(studentList, studentList, nameList, volunteerNumberCondition);
        for (String line : runQuery(sql)) {
            String[] columns = line.split("\\t", -1);
            String existingName = columns[0];
            String existingStudentNo = columns[1];
            String existingLogin = columns[2];
            String existingRole = columns[3];
            String existingOrganization = columns[4];
            boolean active = "ACTIVE".equals(columns[5]);
            String existingVolunteerNo = columns[6];
            boolean protectedAccount = "COUNSELOR".equals(existingRole)
                || !"本科学生会".equals(existingOrganization);

            if (studentNumbers.contains(existingStudentNo) && protectedAccount) {
                throw new IllegalArgumentException("学号 " + existingStudentNo
                    + " 已属于辅导员或其他组织账号，不能导入为本科学生会成员。");
            }
            if (studentNumbers.contains(existingLogin) && !existingStudentNo.equals(existingLogin)) {
                throw new IllegalArgumentException("学号 " + existingLogin
                    + " 与现有账号登录名冲突，无法导入。");
            }
            if (active && importedNames.contains(existingName) && protectedAccount) {
                throw new IllegalArgumentException("姓名“" + existingName
                    + "”与现有辅导员或其他组织账号重名，无法导入。");
            }
            String importedStudentNo = volunteerNumberOwners.get(existingVolunteerNo);
            if (importedStudentNo != null && !importedStudentNo.equals(existingStudentNo)) {
                throw new IllegalArgumentException("志愿者编号“" + existingVolunteerNo
                    + "”已属于其他账号，无法导入。");
            }
        }

        if (!workbook.groupNames().isEmpty()) {
            String groupList = sqlStringList(new LinkedHashSet<>(workbook.groupNames()));
            List<String> conflicts = runQuery("""
                SELECT name FROM work_groups
                WHERE name IN (%s) AND organization<>'本科学生会'
                ORDER BY name;
                """.formatted(groupList));
            if (!conflicts.isEmpty()) {
                throw new IllegalArgumentException("工作组“" + conflicts.getFirst()
                    + "”已属于其他组织，不能覆盖导入。");
            }
        }
    }

    private String sqlStringList(Set<String> values) {
        return values.stream().map(value -> "'" + escapeSql(value) + "'")
            .collect(java.util.stream.Collectors.joining(","));
    }

    private void ensureDatabase() {
        try {
            Files.createDirectories(SQLITE_DB_PATH.getParent());
            if (!hasExistingPersistentSchema()) {
                initializeNewDatabase();
            } else {
                applySqlFile(SCHEMA_SQL_PATH);
                ensureUserIdentityTagColumn();
            }
            ensureV1SchemaColumns();
            ensurePersonnelRoster();
            ensureDefaultMenuPermissions();
            ensureRoleMenuPermissions();
            ensureMandatoryMenuPermissions();
            ensureV1BusinessData();
            migrateKnownLegacyDemoWorkflow();
            ensureHistoricalSubmissionCompatibility();
            applySqlFile(LEGACY_PERSONNEL_REDIRECT_SQL_PATH);
            markInitialSeedApplied();
        } catch (IOException exception) {
            throw new IllegalStateException("初始化 SQLite 数据库失败", exception);
        }
    }

    private boolean hasExistingPersistentSchema() {
        if (!Files.exists(SQLITE_DB_PATH)) {
            return false;
        }
        return !"0".equals(runScalarQuery("""
            SELECT COUNT(*) FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%';
            """));
    }

    private void ensurePersonnelRoster() throws IOException {
        String source = runScalarQuery("""
            SELECT metadata_value FROM system_metadata WHERE metadata_key='personnel_roster_source';
            """);
        if (!"xlsx-import".equals(source)) {
            applySqlFile(PERSONNEL_ROSTER_SQL_PATH);
        }
    }

    private void initializeNewDatabase() throws IOException {
        String sql = """
            .bail on
            .timeout 5000
            PRAGMA foreign_keys = ON;
            BEGIN IMMEDIATE;
            """ + Files.readString(SCHEMA_SQL_PATH, StandardCharsets.UTF_8) + System.lineSeparator()
            + Files.readString(USERS_PERMISSIONS_SQL_PATH, StandardCharsets.UTF_8) + System.lineSeparator()
            + Files.readString(CALENDAR_SEED_SQL_PATH, StandardCharsets.UTF_8) + System.lineSeparator()
            + """
            INSERT OR REPLACE INTO system_metadata (metadata_key, metadata_value, updated_at)
            VALUES ('initial_seed_version', '2', CURRENT_TIMESTAMP);
            COMMIT;
            """;
        applySqlScript(sql);
    }

    private void ensureV1SchemaColumns() {
        if ("0".equals(runScalarQuery("SELECT COUNT(*) FROM pragma_table_info('users') WHERE name='volunteer_no';"))) {
            applySqlScript("""
                ALTER TABLE users ADD COLUMN volunteer_no TEXT NOT NULL DEFAULT ''
                CHECK(length(volunteer_no)<=64);
                """);
        }
        applySqlScript("""
            CREATE UNIQUE INDEX IF NOT EXISTS idx_users_volunteer_no_nonempty
            ON users(volunteer_no) WHERE volunteer_no<>'';
            """);
        if ("0".equals(runScalarQuery("SELECT COUNT(*) FROM pragma_table_info('calendar_entries') WHERE name='task_id';"))) {
            applySqlScript("ALTER TABLE calendar_entries ADD COLUMN task_id INTEGER REFERENCES tasks(id);");
        }
        if ("0".equals(runScalarQuery("SELECT COUNT(*) FROM pragma_table_info('calendar_entries') WHERE name='activity_id';"))) {
            applySqlScript("""
                ALTER TABLE calendar_entries ADD COLUMN activity_id INTEGER REFERENCES activities(id);
                UPDATE calendar_entries SET activity_id = (
                    SELECT activity_id FROM tasks WHERE tasks.id = calendar_entries.task_id
                ) WHERE activity_id IS NULL AND task_id IS NOT NULL;
                """);
        }
        if ("0".equals(runScalarQuery("SELECT COUNT(*) FROM pragma_table_info('activities') WHERE name='publish_date';"))) {
            applySqlScript("""
                ALTER TABLE activities ADD COLUMN publish_date TEXT;
                UPDATE activities SET publish_date = COALESCE(NULLIF(actual_publish_time, ''), planned_publish_time)
                WHERE publish_date IS NULL;
                """);
        }
        if ("0".equals(runScalarQuery("SELECT COUNT(*) FROM pragma_table_info('tasks') WHERE name='description';"))) {
            applySqlScript("ALTER TABLE tasks ADD COLUMN description TEXT NOT NULL DEFAULT '';");
        }
        if ("0".equals(runScalarQuery("SELECT COUNT(*) FROM pragma_table_info('tasks') WHERE name='publish_date';"))) {
            applySqlScript("ALTER TABLE tasks ADD COLUMN publish_date TEXT;");
        }
        if ("0".equals(runScalarQuery("SELECT COUNT(*) FROM pragma_table_info('tasks') WHERE name='review_stage';"))) {
            applySqlScript("ALTER TABLE tasks ADD COLUMN review_stage TEXT NOT NULL DEFAULT '待提交';");
        }
        if ("0".equals(runScalarQuery("SELECT COUNT(*) FROM pragma_table_info('tasks') WHERE name='performance_weight';"))) {
            applySqlScript("ALTER TABLE tasks ADD COLUMN performance_weight REAL NOT NULL DEFAULT 1.0 CHECK(performance_weight>=0.1 AND performance_weight<=10);");
        }
        applySqlScript("UPDATE tasks SET need_work_hour = 1 WHERE need_work_hour <> 1;");
        if ("0".equals(runScalarQuery("SELECT COUNT(*) FROM pragma_table_info('submissions') WHERE name='counselor_decision';"))) {
            applySqlScript("ALTER TABLE submissions ADD COLUMN counselor_decision TEXT NOT NULL DEFAULT '未操作';");
        }
        if ("0".equals(runScalarQuery("SELECT COUNT(*) FROM pragma_table_info('submissions') WHERE name='counselor_comment';"))) {
            applySqlScript("ALTER TABLE submissions ADD COLUMN counselor_comment TEXT NOT NULL DEFAULT '';");
        }
        if ("0".equals(runScalarQuery("SELECT COUNT(*) FROM pragma_table_info('submissions') WHERE name='counselor_reviewed_by';"))) {
            applySqlScript("ALTER TABLE submissions ADD COLUMN counselor_reviewed_by INTEGER REFERENCES users(id);");
        }
        if ("0".equals(runScalarQuery("SELECT COUNT(*) FROM pragma_table_info('submissions') WHERE name='counselor_reviewed_at';"))) {
            applySqlScript("ALTER TABLE submissions ADD COLUMN counselor_reviewed_at TEXT;");
        }
        applySqlScript("""
            CREATE UNIQUE INDEX IF NOT EXISTS idx_calendar_entries_task_id
            ON calendar_entries(task_id) WHERE task_id IS NOT NULL;
            """);
    }

    private void ensureV1BusinessData() {
        String count = runScalarQuery("""
            SELECT (SELECT COUNT(*) FROM activities) + (SELECT COUNT(*) FROM tasks)
                 + (SELECT COUNT(*) FROM work_hours);
            """);
        if (!"0".equals(count)) {
            linkLegacyCalendarEntriesSafely();
            return;
        }
        applySqlScript(initialBusinessDataSql());
        linkLegacyCalendarEntriesSafely();
    }

    private void linkLegacyCalendarEntriesSafely() {
        applySqlScript("""
            UPDATE calendar_entries AS calendar
            SET task_id = (
                SELECT MIN(task.id) FROM tasks AS task WHERE task.task_name = calendar.task_name
            )
            WHERE calendar.task_id IS NULL
              AND (SELECT COUNT(*) FROM tasks AS task WHERE task.task_name = calendar.task_name) = 1
              AND (SELECT COUNT(*) FROM calendar_entries AS candidate
                   WHERE candidate.task_id IS NULL AND candidate.task_name = calendar.task_name) = 1
              AND NOT EXISTS (
                  SELECT 1 FROM calendar_entries AS bound
                  WHERE bound.task_id = (
                      SELECT MIN(task.id) FROM tasks AS task WHERE task.task_name = calendar.task_name
                  )
              );
            """);
    }

    /** 将固定 ID 的旧演示审核流迁移到现行流程；每组变更都以完整旧样例匹配和元数据记录为前提。 */
    private void migrateKnownLegacyDemoWorkflow() {
        applySqlScript(transactionSql("""
            INSERT OR IGNORE INTO system_metadata(metadata_key,metadata_value,updated_at)
            SELECT 'migration_q03_pending_submission_301_v1',
                   '完整匹配旧演示任务202/成果301：待组长初审迁移为待部长初审，未生成审核人',CURRENT_TIMESTAMP
            FROM tasks t JOIN submissions s ON s.task_id=t.id
            WHERE t.id=202 AND t.activity_id=101 AND t.task_name='活动摄影直播图整理'
              AND t.description='整理活动摄影直播图片。' AND t.task_type='摄影' AND t.group_id=4
              AND t.status='审核修改中' AND t.publication_status='已发布' AND t.publish_date='2026-09-18'
              AND t.deadline='2026-09-18 21:00' AND t.need_work_hour=1 AND t.priority='高'
              AND t.archive_link='https://photo.example.edu.cn/activity-live' AND t.archive_title='摄影直播图发布页'
              AND t.review_stage='组长初审' AND t.created_by=1 AND t.primary_assignee_id=4
              AND t.reopen_reason IS NULL AND t.archived_at IS NULL AND t.performance_weight=1.0
              AND t.created_at='2026-08-03 14:31:17' AND t.updated_at='2026-08-03 14:31:17'
              AND s.id=301 AND s.submitter_user_id=4 AND s.version_no=1 AND s.type='摄影图集'
              AND s.submitted_at='2026-09-18 20:40' AND s.status='待组长初审'
              AND s.file_name='活动摄影精选-第一版.zip' AND s.link='' AND s.review_stage='组长初审'
              AND s.review_comment='' AND s.reviewed_by IS NULL AND s.counselor_decision='未操作'
              AND s.counselor_comment='' AND s.counselor_reviewed_by IS NULL AND s.counselor_reviewed_at IS NULL
              AND s.created_at='2026-08-03 14:31:17';
            UPDATE tasks SET review_stage='部长初审'
            WHERE id=202 AND review_stage='组长初审' AND status='审核修改中'
              AND EXISTS(SELECT 1 FROM system_metadata WHERE metadata_key='migration_q03_pending_submission_301_v1');
            UPDATE submissions SET status='待部长初审',review_stage='部长初审',
                review_comment='历史流程兼容记录：旧版待组长初审已迁移为现行部长初审，尚未生成审核人。'
            WHERE id=301 AND task_id=202 AND status='待组长初审' AND review_stage='组长初审'
              AND reviewed_by IS NULL
              AND EXISTS(SELECT 1 FROM system_metadata WHERE metadata_key='migration_q03_pending_submission_301_v1');

            INSERT OR IGNORE INTO system_metadata(metadata_key,metadata_value,updated_at)
            SELECT 'migration_q03_pending_submission_305_v1',
                   '完整匹配旧演示任务208/成果305：待组长初审迁移为待部长初审，未生成审核人',CURRENT_TIMESTAMP
            FROM tasks t JOIN submissions s ON s.task_id=t.id
            WHERE t.id=208 AND t.activity_id=101 AND t.task_name='讲座现场补拍选图'
              AND t.description='完成讲座现场补拍和选图。' AND t.task_type='摄影' AND t.group_id=4
              AND t.status='待整理归档' AND t.publication_status='已发布' AND t.publish_date='2026-09-24'
              AND t.deadline='2026-09-24 21:30' AND t.need_work_hour=1 AND t.priority='高'
              AND t.archive_link IS NULL AND t.archive_title IS NULL AND t.review_stage='已通过'
              AND t.created_by=1 AND t.primary_assignee_id=4 AND t.reopen_reason IS NULL AND t.archived_at IS NULL
              AND t.performance_weight=1.0 AND t.created_at='2026-08-03 14:31:17'
              AND t.updated_at='2026-08-03 14:31:17'
              AND s.id=305 AND s.submitter_user_id=4 AND s.version_no=1 AND s.type='讲座摄影补拍'
              AND s.submitted_at='2026-09-24 20:35' AND s.status='待组长初审'
              AND s.file_name='讲座现场补拍精选-v1.zip' AND s.link='' AND s.review_stage='组长初审'
              AND s.review_comment='' AND s.reviewed_by IS NULL AND s.counselor_decision='未操作'
              AND s.counselor_comment='' AND s.counselor_reviewed_by IS NULL AND s.counselor_reviewed_at IS NULL
              AND s.created_at='2026-08-03 14:31:17';
            UPDATE tasks SET status='审核修改中',review_stage='部长初审'
            WHERE id=208 AND status='待整理归档' AND review_stage='已通过'
              AND EXISTS(SELECT 1 FROM system_metadata WHERE metadata_key='migration_q03_pending_submission_305_v1');
            UPDATE submissions SET status='待部长初审',review_stage='部长初审',
                review_comment='历史流程兼容记录：旧版待组长初审已迁移为现行部长初审，尚未生成审核人。'
            WHERE id=305 AND task_id=208 AND status='待组长初审' AND review_stage='组长初审'
              AND reviewed_by IS NULL
              AND EXISTS(SELECT 1 FROM system_metadata WHERE metadata_key='migration_q03_pending_submission_305_v1');
            UPDATE calendar_entries SET status='审核修改中'
            WHERE id=1004 AND task_id=208 AND status='待整理归档' AND published_by='易智恒'
              AND published_by_role='COUNSELOR' AND updated_at='2026-09-24 10:30'
              AND EXISTS(SELECT 1 FROM system_metadata WHERE metadata_key='migration_q03_pending_submission_305_v1');

            INSERT OR IGNORE INTO system_metadata(metadata_key,metadata_value,updated_at)
            SELECT 'migration_q03_pending_submission_306_v1',
                   '完整匹配旧演示任务210/成果306：待组长初审迁移为待部长初审，未生成审核人',CURRENT_TIMESTAMP
            FROM tasks t JOIN submissions s ON s.task_id=t.id
            WHERE t.id=210 AND t.activity_id=102 AND t.task_name='宣传图文封面复核'
              AND t.description='复核宣传图文封面。' AND t.task_type='设计' AND t.group_id=4
              AND t.status='审核修改中' AND t.publication_status='已发布' AND t.publish_date='2026-09-25'
              AND t.deadline='2026-09-25 18:30' AND t.need_work_hour=1 AND t.priority='高'
              AND t.archive_link IS NULL AND t.archive_title IS NULL AND t.review_stage='组长初审'
              AND t.created_by=1 AND t.primary_assignee_id=4 AND t.reopen_reason IS NULL AND t.archived_at IS NULL
              AND t.performance_weight=1.0 AND t.created_at='2026-08-03 14:31:17'
              AND t.updated_at='2026-08-03 14:31:17'
              AND s.id=306 AND s.submitter_user_id=4 AND s.version_no=1 AND s.type='宣传图文封面'
              AND s.submitted_at='2026-09-25 17:50' AND s.status='待组长初审'
              AND s.file_name='宣传图文封面-v2.png' AND s.link='' AND s.review_stage='组长初审'
              AND s.review_comment='' AND s.reviewed_by IS NULL AND s.counselor_decision='未操作'
              AND s.counselor_comment='' AND s.counselor_reviewed_by IS NULL AND s.counselor_reviewed_at IS NULL
              AND s.created_at='2026-08-03 14:31:17';
            UPDATE tasks SET review_stage='部长初审'
            WHERE id=210 AND review_stage='组长初审' AND status='审核修改中'
              AND EXISTS(SELECT 1 FROM system_metadata WHERE metadata_key='migration_q03_pending_submission_306_v1');
            UPDATE submissions SET status='待部长初审',review_stage='部长初审',
                review_comment='历史流程兼容记录：旧版待组长初审已迁移为现行部长初审，尚未生成审核人。'
            WHERE id=306 AND task_id=210 AND status='待组长初审' AND review_stage='组长初审'
              AND reviewed_by IS NULL
              AND EXISTS(SELECT 1 FROM system_metadata WHERE metadata_key='migration_q03_pending_submission_306_v1');

            INSERT OR IGNORE INTO system_metadata(metadata_key,metadata_value,updated_at)
            SELECT 'migration_q03_historical_reviews_303_v1',
                   '成果303旧组长初审与辅导员终审保留为历史流程兼容记录；未伪造现行审核人',CURRENT_TIMESTAMP
            FROM submissions s
            WHERE s.id=303 AND s.task_id=204 AND s.submitter_user_id=4 AND s.version_no=1
              AND s.type='专栏归档' AND s.submitted_at='2026-09-11 17:40' AND s.status='已通过'
              AND s.file_name='学院专栏归档包.zip' AND s.link='' AND s.review_stage='已通过'
              AND s.review_comment='三级审核通过' AND s.reviewed_by=1 AND s.counselor_decision='未操作'
              AND s.counselor_comment='' AND s.counselor_reviewed_by IS NULL AND s.counselor_reviewed_at IS NULL
              AND s.created_at='2026-08-03 14:31:17'
              AND EXISTS(SELECT 1 FROM submission_reviews WHERE id=1 AND submission_id=303
                  AND stage='组长初审' AND reviewer_id=3 AND decision='通过' AND comment='初审通过'
                  AND reviewed_at='2026-09-11 17:40')
              AND EXISTS(SELECT 1 FROM submission_reviews WHERE id=3 AND submission_id=303
                  AND stage='主席部长复审' AND reviewer_id=6 AND decision='通过' AND comment='复审通过'
                  AND reviewed_at='2026-09-11 17:40')
              AND EXISTS(SELECT 1 FROM submission_reviews WHERE id=5 AND submission_id=303
                  AND stage='辅导员终审' AND reviewer_id=1 AND decision='通过' AND comment='终审通过'
                  AND reviewed_at='2026-09-11 17:40');
            UPDATE submission_reviews SET stage='历史流程兼容记录（旧组长初审）',
                comment='历史流程兼容记录：旧版组长初审；原意见：初审通过'
            WHERE id=1 AND submission_id=303 AND stage='组长初审' AND reviewer_id=3 AND decision='通过'
              AND comment='初审通过' AND reviewed_at='2026-09-11 17:40'
              AND EXISTS(SELECT 1 FROM system_metadata WHERE metadata_key='migration_q03_historical_reviews_303_v1');
            UPDATE submission_reviews SET stage='历史流程兼容记录（旧辅导员终审）',
                comment='历史流程兼容记录：旧版辅导员终审；原意见：终审通过'
            WHERE id=5 AND submission_id=303 AND stage='辅导员终审' AND reviewer_id=1 AND decision='通过'
              AND comment='终审通过' AND reviewed_at='2026-09-11 17:40'
              AND EXISTS(SELECT 1 FROM system_metadata WHERE metadata_key='migration_q03_historical_reviews_303_v1');
            UPDATE submissions SET reviewed_by=NULL,
                review_comment='历史流程兼容记录：旧版组长初审、主席部长复审和辅导员终审原样保留；未伪造现行两名主席或部长审核人。'
            WHERE id=303 AND reviewed_by=1 AND review_comment='三级审核通过'
              AND EXISTS(SELECT 1 FROM system_metadata WHERE metadata_key='migration_q03_historical_reviews_303_v1');

            INSERT OR IGNORE INTO system_metadata(metadata_key,metadata_value,updated_at)
            SELECT 'migration_q03_historical_reviews_304_v1',
                   '成果304旧组长初审与辅导员终审保留为历史流程兼容记录；未伪造现行审核人',CURRENT_TIMESTAMP
            FROM submissions s
            WHERE s.id=304 AND s.task_id=205 AND s.submitter_user_id=4 AND s.version_no=1
              AND s.type='推文头图' AND s.submitted_at='2026-09-16 17:10' AND s.status='已通过'
              AND s.file_name='校庆推文头图终版.png' AND s.link='' AND s.review_stage='已通过'
              AND s.review_comment='三级审核通过' AND s.reviewed_by=1 AND s.counselor_decision='未操作'
              AND s.counselor_comment='' AND s.counselor_reviewed_by IS NULL AND s.counselor_reviewed_at IS NULL
              AND s.created_at='2026-08-03 14:31:17'
              AND EXISTS(SELECT 1 FROM submission_reviews WHERE id=2 AND submission_id=304
                  AND stage='组长初审' AND reviewer_id=3 AND decision='通过' AND comment='初审通过'
                  AND reviewed_at='2026-09-16 17:10')
              AND EXISTS(SELECT 1 FROM submission_reviews WHERE id=4 AND submission_id=304
                  AND stage='主席部长复审' AND reviewer_id=6 AND decision='通过' AND comment='复审通过'
                  AND reviewed_at='2026-09-16 17:10')
              AND EXISTS(SELECT 1 FROM submission_reviews WHERE id=6 AND submission_id=304
                  AND stage='辅导员终审' AND reviewer_id=1 AND decision='通过' AND comment='终审通过'
                  AND reviewed_at='2026-09-16 17:10');
            UPDATE submission_reviews SET stage='历史流程兼容记录（旧组长初审）',
                comment='历史流程兼容记录：旧版组长初审；原意见：初审通过'
            WHERE id=2 AND submission_id=304 AND stage='组长初审' AND reviewer_id=3 AND decision='通过'
              AND comment='初审通过' AND reviewed_at='2026-09-16 17:10'
              AND EXISTS(SELECT 1 FROM system_metadata WHERE metadata_key='migration_q03_historical_reviews_304_v1');
            UPDATE submission_reviews SET stage='历史流程兼容记录（旧辅导员终审）',
                comment='历史流程兼容记录：旧版辅导员终审；原意见：终审通过'
            WHERE id=6 AND submission_id=304 AND stage='辅导员终审' AND reviewer_id=1 AND decision='通过'
              AND comment='终审通过' AND reviewed_at='2026-09-16 17:10'
              AND EXISTS(SELECT 1 FROM system_metadata WHERE metadata_key='migration_q03_historical_reviews_304_v1');
            UPDATE submissions SET reviewed_by=NULL,
                review_comment='历史流程兼容记录：旧版组长初审、主席部长复审和辅导员终审原样保留；未伪造现行两名主席或部长审核人。'
            WHERE id=304 AND reviewed_by=1 AND review_comment='三级审核通过'
              AND EXISTS(SELECT 1 FROM system_metadata WHERE metadata_key='migration_q03_historical_reviews_304_v1');
            """));
    }

    private void ensureHistoricalSubmissionCompatibility() {
        String sql = """
            SELECT t.id,COALESCE(t.primary_assignee_id,t.created_by),COALESCE(t.archive_link,''),t.updated_at
            FROM tasks t
            WHERE t.review_stage='已通过'
              AND COALESCE((SELECT latest.status FROM submissions latest
                            WHERE latest.task_id=t.id ORDER BY latest.version_no DESC LIMIT 1),'')<>'已通过'
            ORDER BY t.id;
            """;
        for (String row : runQuery(sql)) {
            String[] columns = row.split("\t", -1);
            long taskId = Long.parseLong(columns[0]);
            long submitterId = Long.parseLong(columns[1]);
            long submissionId = nextId("submissions", 300);
            int versionNo = Integer.parseInt(runScalarQuery(
                "SELECT COALESCE(MAX(version_no),0)+1 FROM submissions WHERE task_id=" + taskId + ";"
            ));
            applySqlScript(transactionSql("""
                INSERT INTO submissions(
                    id,task_id,submitter_user_id,version_no,type,submitted_at,status,file_name,link,
                    review_stage,review_comment,reviewed_by,created_at
                ) VALUES(%d,%d,%d,%d,'历史流程兼容记录','%s','已通过','','%s','已通过',
                    '历史流程兼容记录：仅补齐旧任务状态对应的成果门禁，未生成或伪造审核人。',NULL,'%s');
                """.formatted(submissionId, taskId, submitterId, versionNo, escapeSql(columns[3]),
                escapeSql(columns[2]), escapeSql(columns[3]))));
        }
    }

    private String initialBusinessDataSql() {
        return transactionSql("""
            INSERT INTO activities (id,title,organization,column_name,status,publish_date,owner_user_id,summary,created_by)
            VALUES
              (101,'学院品牌活动专题宣传','本科学生会','学院重点活动','推进中','2026-09-18',(SELECT id FROM users WHERE student_no='22374245'),'学院品牌活动的新闻、摄影和设计协同宣传。',(SELECT id FROM users WHERE student_no='ZY2403127')),
              (102,'新生季专题推送','本科学生会','迎新专题','已转任务','2026-09-23',(SELECT id FROM users WHERE student_no='22374245'),'迎新专题推送及配套视觉物料。',(SELECT id FROM users WHERE student_no='ZY2403127')),
              (103,'学院专栏月度归档','本科学生会','专栏汇编','已归档','2026-09-10',(SELECT id FROM users WHERE student_no='22374245'),'汇总学院专栏内容并保留完整归档记录。',(SELECT id FROM users WHERE student_no='ZY2403127'));

            INSERT INTO tasks (id,activity_id,task_name,description,task_type,group_id,status,publication_status,publish_date,deadline,need_work_hour,priority,review_stage,archive_link,archive_title,created_by,primary_assignee_id,archived_at)
            VALUES
              (201,101,'学院品牌活动新闻稿统稿','完成活动新闻稿统稿。','新闻稿',(SELECT id FROM work_groups WHERE name='机动组'),'待整理归档','已发布','2026-09-18','2026-09-18 18:00',1,'高','已通过',NULL,NULL,(SELECT id FROM users WHERE student_no='23373297'),(SELECT id FROM users WHERE student_no='24371504'),NULL),
              (202,101,'活动摄影直播图整理','整理活动摄影直播图片。','摄影',(SELECT id FROM work_groups WHERE name='机动组'),'待填报工时','已发布','2026-09-18','2026-09-18 21:00',1,'高','已通过',NULL,NULL,(SELECT id FROM users WHERE student_no='23373297'),(SELECT id FROM users WHERE student_no='24371504'),NULL),
              (203,102,'迎新主题海报版式设计','完成迎新主题海报版式。','设计',(SELECT id FROM work_groups WHERE name='机动组'),'待填报工时','已发布','2026-09-23','2026-09-23 16:00',1,'中','已通过',NULL,NULL,(SELECT id FROM users WHERE student_no='23373297'),(SELECT id FROM users WHERE student_no='24371504'),NULL),
              (204,103,'学院专栏月度归档整理','整理学院专栏月度归档。','新闻稿',(SELECT id FROM work_groups WHERE name='机动组'),'已完成','已发布','2026-09-10','2026-09-11 18:00',1,'低','已通过','https://news.example.edu.cn/column-archive','专栏归档下载页',(SELECT id FROM users WHERE student_no='23373297'),(SELECT id FROM users WHERE student_no='24371504'),CURRENT_TIMESTAMP),
              (205,101,'校庆推文头图补字','完成校庆推文头图补字。','设计',(SELECT id FROM work_groups WHERE name='机动组'),'已完成','已发布','2026-09-16','2026-09-16 18:00',1,'低','已通过','https://mp.weixin.qq.com/s/example-cover-finish','校庆推文头图终版',(SELECT id FROM users WHERE student_no='23373297'),(SELECT id FROM users WHERE student_no='24371504'),CURRENT_TIMESTAMP),
              (206,103,'学院人物采访提纲整理','整理学院人物采访提纲。','采访',(SELECT id FROM work_groups WHERE name='机动组'),'进行中','已发布','2026-09-21','2026-09-21 20:00',1,'中','待提交',NULL,NULL,(SELECT id FROM users WHERE student_no='23373297'),(SELECT id FROM users WHERE student_no='24371504'),NULL),
              (207,102,'新生手册封面尺寸适配','适配新生手册封面尺寸。','设计',(SELECT id FROM work_groups WHERE name='机动组'),'待填报工时','已发布','2026-09-23','2026-09-23 18:00',1,'中','已通过',NULL,NULL,(SELECT id FROM users WHERE student_no='23373297'),(SELECT id FROM users WHERE student_no='24371504'),NULL),
              (208,101,'讲座现场补拍选图','完成讲座现场补拍和选图。','摄影',(SELECT id FROM work_groups WHERE name='机动组'),'待填报工时','已发布','2026-09-24','2026-09-24 21:30',1,'高','已通过',NULL,NULL,(SELECT id FROM users WHERE student_no='23373297'),(SELECT id FROM users WHERE student_no='24371504'),NULL),
              (209,102,'活动快讯推文排版复核','复核活动快讯推文排版。','推文',(SELECT id FROM work_groups WHERE name='机动组'),'进行中','已发布','2026-09-24','2026-09-24 12:00',1,'中','待提交',NULL,NULL,(SELECT id FROM users WHERE student_no='23373297'),(SELECT id FROM users WHERE student_no='24371504'),NULL),
              (210,102,'宣传图文封面复核','复核宣传图文封面。','设计',(SELECT id FROM work_groups WHERE name='机动组'),'待填报工时','已发布','2026-09-25','2026-09-25 18:30',1,'高','已通过',NULL,NULL,(SELECT id FROM users WHERE student_no='23373297'),(SELECT id FROM users WHERE student_no='24371504'),NULL),
              (211,101,'讲座速记整理与校对','整理并校对讲座速记。','新闻稿',(SELECT id FROM work_groups WHERE name='机动组'),'进行中','已发布','2026-09-25','2026-09-25 12:00',1,'中','待提交',NULL,NULL,(SELECT id FROM users WHERE student_no='23373297'),(SELECT id FROM users WHERE student_no='24371504'),NULL);

            INSERT INTO submissions(
                id,task_id,submitter_user_id,version_no,type,submitted_at,status,file_name,link,
                review_stage,review_comment,reviewed_by,created_at
            ) VALUES
              (301,201,(SELECT id FROM users WHERE student_no='24371504'),1,'演示成果','2026-09-18 16:00','已通过','','https://example.edu/results/201','已通过','两级审核通过。',(SELECT id FROM users WHERE student_no='22374245'),'2026-09-18 16:00'),
              (302,202,(SELECT id FROM users WHERE student_no='24371504'),1,'演示成果','2026-09-18 19:00','已通过','','https://example.edu/results/202','已通过','两级审核通过。',(SELECT id FROM users WHERE student_no='22374245'),'2026-09-18 19:00'),
              (303,203,(SELECT id FROM users WHERE student_no='24371504'),1,'演示成果','2026-09-23 14:00','已通过','','https://example.edu/results/203','已通过','两级审核通过。',(SELECT id FROM users WHERE student_no='22374245'),'2026-09-23 14:00'),
              (304,204,(SELECT id FROM users WHERE student_no='24371504'),1,'演示成果','2026-09-11 16:00','已通过','','https://example.edu/results/204','已通过','两级审核通过。',(SELECT id FROM users WHERE student_no='22374245'),'2026-09-11 16:00'),
              (305,205,(SELECT id FROM users WHERE student_no='24371504'),1,'演示成果','2026-09-16 16:00','已通过','','https://example.edu/results/205','已通过','两级审核通过。',(SELECT id FROM users WHERE student_no='22374245'),'2026-09-16 16:00'),
              (306,207,(SELECT id FROM users WHERE student_no='24371504'),1,'演示成果','2026-09-23 16:00','已通过','','https://example.edu/results/207','已通过','两级审核通过。',(SELECT id FROM users WHERE student_no='22374245'),'2026-09-23 16:00'),
              (307,208,(SELECT id FROM users WHERE student_no='24371504'),1,'演示成果','2026-09-24 19:00','已通过','','https://example.edu/results/208','已通过','两级审核通过。',(SELECT id FROM users WHERE student_no='22374245'),'2026-09-24 19:00'),
              (308,210,(SELECT id FROM users WHERE student_no='24371504'),1,'演示成果','2026-09-25 16:00','已通过','','https://example.edu/results/210','已通过','两级审核通过。',(SELECT id FROM users WHERE student_no='22374245'),'2026-09-25 16:00');

            INSERT INTO submission_reviews(id,submission_id,stage,reviewer_id,decision,comment,reviewed_at)
            SELECT 1000+s.id*2,s.id,'部长初审',(SELECT id FROM users WHERE student_no='23373297'),'通过','演示数据：部长初审通过。',s.submitted_at
            FROM submissions s WHERE s.id BETWEEN 301 AND 308;
            INSERT INTO submission_reviews(id,submission_id,stage,reviewer_id,decision,comment,reviewed_at)
            SELECT 1001+s.id*2,s.id,'主席部长复审',(SELECT id FROM users WHERE student_no='22374245'),'通过','演示数据：主席部长复审通过。',s.submitted_at
            FROM submissions s WHERE s.id BETWEEN 301 AND 308;

            INSERT INTO task_participants (task_id,user_id,division,is_primary,assigned_by)
            SELECT t.id,(SELECT id FROM users WHERE student_no='24371504'),'负责执行和进度维护',1,(SELECT id FROM users WHERE student_no='22374245') FROM tasks t;

            INSERT INTO work_hours (id,task_id,user_id,hours,work_date,description,review_status,review_comment,reviewed_by,credited_hours,editor_credited_hours)
            VALUES
              (401,204,(SELECT id FROM users WHERE student_no='24371504'),2.0,'2026-09-11','完成月度归档整理。','已通过','可计入月度汇总。',(SELECT id FROM users WHERE student_no='22374245'),2.0,0),
              (402,201,(SELECT id FROM users WHERE student_no='24371504'),2.5,'2026-09-18','完成新闻稿首版统稿。','已通过','审核通过。',(SELECT id FROM users WHERE student_no='22374245'),2.5,0),
              (403,202,(SELECT id FROM users WHERE student_no='24371504'),3.0,'2026-09-18','完成摄影直播图初版。','待审核','',NULL,3.0,0),
              (404,205,(SELECT id FROM users WHERE student_no='24371504'),1.0,'2026-09-16','完成头图最终补字和导出。','已通过','审核通过。',(SELECT id FROM users WHERE student_no='22374245'),1.0,0),
              (405,203,(SELECT id FROM users WHERE student_no='24371504'),2.0,'2026-09-23','完成迎新主题海报版式设计。','待审核','',NULL,2.0,0),
              (406,207,(SELECT id FROM users WHERE student_no='24371504'),2.0,'2026-09-23','完成新生手册封面尺寸适配。','待审核','',NULL,2.0,0),
              (407,208,(SELECT id FROM users WHERE student_no='24371504'),2.5,'2026-09-24','完成讲座现场补拍和首轮选图。','待审核','',NULL,2.5,0),
              (408,210,(SELECT id FROM users WHERE student_no='24371504'),1.5,'2026-09-25','按主席意见修改宣传图文封面。','待审核','',NULL,1.5,0);

            """);
    }

    private void ensureUserIdentityTagColumn() {
        if ("1".equals(runScalarQuery("SELECT COUNT(*) FROM pragma_table_info('users') WHERE name='identity_tag';"))) {
            return;
        }
        applySqlScript("""
            ALTER TABLE users ADD COLUMN identity_tag TEXT NOT NULL DEFAULT '';
            UPDATE users SET identity_tag = CASE
                WHEN role='COUNSELOR' THEN '辅导员'
                WHEN role='MINISTER' AND post_name LIKE '%主席%' THEN '主席'
                WHEN role='MINISTER' THEN '部长'
                WHEN role='LEADER' THEN '组长' ELSE '骨干' END
            WHERE identity_tag='';
            """);
    }

    private void ensureDefaultMenuPermissions() {
        applySqlScript("""
            DELETE FROM user_menu_permissions
            WHERE user_id IN (SELECT id FROM users WHERE status<>'ACTIVE');

            WITH defaults(role, permission_code) AS (VALUES
                ('COUNSELOR','ORGANIZATION'),('COUNSELOR','ACTIVITIES'),('COUNSELOR','CALENDAR'),
                ('COUNSELOR','TASKS'),('COUNSELOR','WORKHOURS'),
                ('COUNSELOR','REPORTS'),('COUNSELOR','SETTINGS'),
                ('MINISTER','ORGANIZATION'),('MINISTER','ACTIVITIES'),('MINISTER','CALENDAR'),
                ('MINISTER','PUBLISH_TASK'),('MINISTER','TASKS'),('MINISTER','WORKHOURS'),('MINISTER','REPORTS'),('MINISTER','SETTINGS'),
                ('LEADER','ORGANIZATION'),('LEADER','CALENDAR'),('LEADER','TASKS'),('LEADER','WORKHOURS'),('LEADER','SETTINGS'),
                ('CORE_MEMBER','ORGANIZATION'),('CORE_MEMBER','CALENDAR'),('CORE_MEMBER','TASKS'),('CORE_MEMBER','WORKHOURS'),('CORE_MEMBER','SETTINGS'))
            INSERT OR IGNORE INTO user_menu_permissions(user_id,permission_code)
            SELECT u.id,d.permission_code FROM users u JOIN defaults d ON d.role=u.role
            WHERE u.status='ACTIVE'
              AND NOT EXISTS (SELECT 1 FROM user_menu_permissions p WHERE p.user_id=u.id);
            """);
    }

    private void ensureRoleMenuPermissions() {
        applySqlScript("""
            INSERT OR IGNORE INTO role_menu_permissions(role, permission_code)
            SELECT u.role,p.permission_code
            FROM users u JOIN user_menu_permissions p ON p.user_id=u.id
            WHERE u.status='ACTIVE' AND NOT EXISTS (SELECT 1 FROM role_menu_permissions)
            GROUP BY u.role,p.permission_code
            HAVING COUNT(DISTINCT u.id) = (
                SELECT COUNT(*) FROM users same_role
                WHERE same_role.status='ACTIVE' AND same_role.role=u.role
            );

            WITH defaults(role, permission_code) AS (VALUES
                ('COUNSELOR','ORGANIZATION'),('COUNSELOR','ACTIVITIES'),('COUNSELOR','CALENDAR'),
                ('COUNSELOR','TASKS'),('COUNSELOR','WORKHOURS'),
                ('COUNSELOR','REPORTS'),('COUNSELOR','SETTINGS'),
                ('MINISTER','ORGANIZATION'),('MINISTER','ACTIVITIES'),('MINISTER','CALENDAR'),
                ('MINISTER','PUBLISH_TASK'),('MINISTER','TASKS'),('MINISTER','WORKHOURS'),('MINISTER','REPORTS'),('MINISTER','SETTINGS'),
                ('LEADER','ORGANIZATION'),('LEADER','CALENDAR'),('LEADER','TASKS'),('LEADER','WORKHOURS'),('LEADER','SETTINGS'),
                ('CORE_MEMBER','ORGANIZATION'),('CORE_MEMBER','CALENDAR'),('CORE_MEMBER','TASKS'),('CORE_MEMBER','WORKHOURS'),('CORE_MEMBER','SETTINGS'))
            INSERT OR IGNORE INTO role_menu_permissions(role,permission_code)
            SELECT d.role,d.permission_code FROM defaults d
            WHERE NOT EXISTS (SELECT 1 FROM role_menu_permissions p WHERE p.role=d.role);

            INSERT OR IGNORE INTO role_menu_permissions(role,permission_code)
            SELECT role,'CALENDAR' FROM users GROUP BY role;
            """);
    }

    private void ensureMandatoryMenuPermissions() {
        applySqlScript("""
            DELETE FROM user_menu_permissions
            WHERE permission_code='PUBLISH_TASK'
              AND user_id IN (SELECT id FROM users WHERE role='COUNSELOR');
            DELETE FROM role_menu_permissions
            WHERE role='COUNSELOR' AND permission_code='PUBLISH_TASK';
            INSERT OR IGNORE INTO user_menu_permissions(user_id, permission_code)
            SELECT id, 'PUBLISH_TASK' FROM users WHERE role='MINISTER' AND status='ACTIVE';
            INSERT OR IGNORE INTO user_menu_permissions(user_id, permission_code)
            SELECT id, 'ORGANIZATION' FROM users WHERE status='ACTIVE';
            INSERT OR IGNORE INTO user_menu_permissions(user_id, permission_code)
            SELECT id, 'SETTINGS' FROM users WHERE status='ACTIVE';
            INSERT OR IGNORE INTO role_menu_permissions(role, permission_code)
            VALUES('MINISTER', 'PUBLISH_TASK'),('LEADER', 'WORKHOURS'),
                  ('COUNSELOR', 'ORGANIZATION'),('MINISTER', 'ORGANIZATION'),
                  ('LEADER', 'ORGANIZATION'),('CORE_MEMBER', 'ORGANIZATION'),
                  ('COUNSELOR', 'SETTINGS'),('MINISTER', 'SETTINGS'),
                  ('LEADER', 'SETTINGS'),('CORE_MEMBER', 'SETTINGS');
            """);
    }

    private void markInitialSeedApplied() {
        applySqlScript("""
            INSERT OR IGNORE INTO system_metadata(metadata_key,metadata_value,updated_at)
            VALUES('initial_seed_version','2',CURRENT_TIMESTAMP);
            INSERT OR REPLACE INTO system_metadata(metadata_key,metadata_value,updated_at)
            VALUES('v1_business_schema','1',CURRENT_TIMESTAMP);
            """);
    }

    private void refreshIdentityData() {
        identityAccounts = loadIdentityAccountsFromDb();
        users = identityAccounts.stream().map(IdentityAccount::toUserSummary).toList();
        workGroups = loadWorkGroupsFromDb(users);
    }

    private List<IdentityAccount> loadIdentityAccountsFromDb() {
        String sql = """
            SELECT u.id,u.name,u.student_no,u.volunteer_no,u.login_name,u.password_hash,u.phone,u.role,u.post_name,
                   u.identity_tag,u.organization,
                   COALESCE((SELECT group_concat(group_name,'|') FROM
                       (SELECT group_name FROM managed_groups WHERE user_id=u.id ORDER BY sort_order)),''),
                   COALESCE((SELECT group_concat(group_id,'|') FROM
                       (SELECT group_id FROM user_groups WHERE user_id=u.id ORDER BY group_id)),''),
                   COALESCE((SELECT group_concat(permission_code,'|') FROM
                       (SELECT permission_code FROM role_menu_permissions WHERE role=u.role ORDER BY permission_code)),'')
            FROM users u WHERE u.status='ACTIVE' ORDER BY u.id;
            """;
        return runQuery(sql).stream().map(line -> line.split("\t", -1)).map(columns -> new IdentityAccount(
            Long.parseLong(columns[0]), columns[1], columns[2], columns[3], columns[4], columns[5], columns[6],
            columns[7], columns[8], columns[9], columns[10], splitPipeValues(columns[11]), splitPipeLongs(columns[12]),
            splitPipeValues(columns[13])
        )).toList();
    }

    private List<RolePermission> getRolePermissions() {
        Map<String, List<String>> permissionsByRole = new LinkedHashMap<>();
        ROLE_ORDER.forEach(role -> permissionsByRole.put(role, new ArrayList<>()));
        runQuery("SELECT role,permission_code FROM role_menu_permissions ORDER BY role,permission_code;")
            .stream().map(line -> line.split("\\t", -1)).forEach(columns -> {
                List<String> codes = permissionsByRole.get(columns[0]);
                if (codes != null && MENU_PERMISSION_ORDER.contains(columns[1])) {
                    codes.add(columns[1]);
                }
            });
        return ROLE_ORDER.stream().map(role -> {
            Set<String> codes = new LinkedHashSet<>(permissionsByRole.get(role));
            return new RolePermission(role, MENU_PERMISSION_ORDER.stream().filter(codes::contains).toList());
        }).toList();
    }

    private List<WorkGroup> loadWorkGroupsFromDb(List<UserSummary> summaries) {
        return runQuery("SELECT id,name,organization FROM work_groups ORDER BY id;").stream()
            .map(line -> line.split("\t", -1)).map(columns -> {
                long id = Long.parseLong(columns[0]);
                List<String> organizationManagers = summaries.stream()
                    .filter(user -> "MINISTER".equals(user.role()) && columns[2].equals(user.organization()))
                    .sorted((left, right) -> Boolean.compare(
                        !left.identityTag().contains("主席"), !right.identityTag().contains("主席")
                    ))
                    .map(UserSummary::name).toList();
                List<String> leaders = summaries.stream()
                    .filter(user -> "LEADER".equals(user.role()) && user.managedGroups().contains(columns[1]))
                    .map(UserSummary::name).sorted().toList();
                String leader = leaders.isEmpty() ? "待补充" : leaders.getFirst();
                Set<String> managers = new LinkedHashSet<>(organizationManagers);
                leaders.stream().skip(1).forEach(managers::add);
                int memberCount = (int) summaries.stream()
                    .filter(user -> "CORE_MEMBER".equals(user.role()) && user.groupIds().contains(id)).count();
                return new WorkGroup(id, columns[1], columns[2], List.copyOf(managers), leader, memberCount);
            }).toList();
    }

    private Activity findActivity(Long id) {
        return getActivities().stream().filter(item -> Objects.equals(item.id(), id)).findFirst()
            .orElseThrow(() -> new IllegalArgumentException("未找到活动: " + id));
    }

    private Task findTask(Long id) {
        return getTasks().stream().filter(item -> Objects.equals(item.id(), id)).findFirst()
            .orElseThrow(() -> new IllegalArgumentException("未找到任务: " + id));
    }

    private Submission findSubmission(Long id) {
        return getSubmissions().stream().filter(item -> Objects.equals(item.id(), id)).findFirst()
            .orElseThrow(() -> new IllegalArgumentException("未找到成果版本: " + id));
    }

    private WorkHour findWorkHour(Long id) {
        return getWorkHours().stream().filter(item -> Objects.equals(item.id(), id)).findFirst()
            .orElseThrow(() -> new IllegalArgumentException("未找到工作积分记录: " + id));
    }

    private WorkHourAppeal findWorkHourAppeal(Long id) {
        return getWorkHourAppeals().stream().filter(item -> Objects.equals(item.id(), id)).findFirst()
            .orElseThrow(() -> new IllegalArgumentException("未找到工作积分申诉: " + id));
    }

    private CalendarEntry findCalendarEntry(Long id) {
        return getCalendarEntries().stream().filter(item -> Objects.equals(item.id(), id)).findFirst()
            .orElseThrow(() -> new IllegalArgumentException("未找到宣传日历记录: " + id));
    }

    private Notification findNotification(Long id) {
        return getNotifications().stream().filter(item -> Objects.equals(item.id(), id)).findFirst()
            .orElseThrow(() -> new IllegalArgumentException("未找到通知: " + id));
    }

    private long submissionSubmitterId(Long submissionId) {
        String value = runScalarQuery("SELECT submitter_user_id FROM submissions WHERE id=" + submissionId + ";");
        if (value.isEmpty()) {
            throw new IllegalArgumentException("未找到成果版本: " + submissionId);
        }
        return Long.parseLong(value);
    }

    private CalendarEntry findCalendarEntryByTaskId(Long taskId) {
        String id = runScalarQuery("SELECT id FROM calendar_entries WHERE task_id=" + taskId + " LIMIT 1;");
        if (id.isEmpty()) {
            throw new IllegalArgumentException("任务尚未生成宣传日历: " + taskId);
        }
        long entryId = Long.parseLong(id);
        return getCalendarEntries().stream().filter(item -> Objects.equals(item.id(), entryId)).findFirst().orElseThrow();
    }

    private WorkGroup findWorkGroup(String name) {
        refreshIdentityData();
        return workGroups.stream().filter(item -> item.name().equals(safeTrim(name))).findFirst()
            .orElseThrow(() -> new IllegalArgumentException("未找到工作组: " + name));
    }

    private TaskContext taskContext(Long taskId) {
        String sql = """
            SELECT t.id,t.task_name,a.organization,COALESCE(t.group_id,0),COALESCE(g.name,''),
                   t.publication_status,t.status,COALESCE(t.primary_assignee_id,0),1,t.review_stage
            FROM tasks t JOIN activities a ON a.id=t.activity_id
            LEFT JOIN work_groups g ON g.id=t.group_id WHERE t.id=%d;
            """.formatted(taskId);
        List<String> rows = runQuery(sql);
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("未找到任务: " + taskId);
        }
        String[] c = rows.getFirst().split("\t", -1);
        return new TaskContext(Long.parseLong(c[0]), c[1], c[2], "0".equals(c[3]) ? null : Long.parseLong(c[3]),
            c[4], c[5], c[6], "0".equals(c[7]) ? null : Long.parseLong(c[7]), "1".equals(c[8]), c[9]);
    }

    private WorkHourRow workHourRow(Long id) {
        String sql = """
            SELECT id,task_id,user_id,hours,description,review_status,COALESCE(edited_by,0)
            FROM work_hours WHERE id=%d;
            """.formatted(id);
        List<String> rows = runQuery(sql);
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("未找到工作积分记录: " + id);
        }
        String[] c = rows.getFirst().split("\t", -1);
        return new WorkHourRow(Long.parseLong(c[0]),Long.parseLong(c[1]),Long.parseLong(c[2]),
            Double.parseDouble(c[3]),c[4],c[5],"0".equals(c[6]) ? null : Long.parseLong(c[6]));
    }

    private IdentityAccount findIdentityAccount(Long id) {
        refreshIdentityData();
        return identityAccounts.stream().filter(item -> Objects.equals(item.id(), id)).findFirst()
            .orElseThrow(() -> new IllegalArgumentException("未找到成员: " + id));
    }

    private IdentityAccount findIdentityAccountByName(String name) {
        refreshIdentityData();
        return identityAccounts.stream().filter(item -> item.name().equals(safeTrim(name))).findFirst()
            .orElseThrow(() -> new IllegalArgumentException("未找到成员: " + name));
    }

    private IdentityAccount requireRole(Long operatorId, String... roles) {
        IdentityAccount operator = findIdentityAccount(operatorId);
        if (List.of(roles).stream().noneMatch(operator.role()::equals)) {
            throw new SecurityException("当前身份无权执行该操作。");
        }
        return operator;
    }

    private IdentityAccount requireRoleWithPermission(Long operatorId, String permissionCode, String... roles) {
        IdentityAccount operator = requireRole(operatorId, roles);
        if (!operator.menuPermissions().contains(permissionCode)) {
            throw new SecurityException("当前账号没有“" + permissionCode + "”菜单权限。");
        }
        return operator;
    }

    private void requireOrganizationScope(IdentityAccount operator, String organization) {
        if (!"COUNSELOR".equals(operator.role()) && !operator.organization().equals(organization)) {
            throw new SecurityException("无权操作其他组织的数据。");
        }
    }

    private boolean isTaskParticipant(Long taskId, Long userId) {
        return !"0".equals(runScalarQuery("SELECT COUNT(*) FROM task_participants WHERE task_id=" + taskId
            + " AND user_id=" + userId + ";"));
    }

    private long resolvePrimaryId(Long id, String assigneeName) {
        if (id != null && id > 0) {
            return id;
        }
        return findIdentityAccountByName(requiredValue(assigneeName, "主要负责人")).id();
    }

    private String participantSpecFromLegacy(String spec, Long primaryId, String assigneeName, String taskType) {
        if (!safeTrim(spec).isEmpty()) {
            return spec;
        }
        long id = resolvePrimaryId(primaryId, assigneeName);
        return id + "~负责" + defaultValue(taskType, "任务执行");
    }

    private String normalizeWorkHourStatus(String value) {
        return switch (safeTrim(value)) {
            case "通过", "已通过" -> "已通过";
            case "退回", "退回修改", "打回修改", "已驳回" -> "已驳回";
            default -> throw new IllegalArgumentException("工作积分审核状态只能是已通过或打回修改。");
        };
    }

    private String normalizeReviewDecision(String value) {
        return switch (safeTrim(value)) {
            case "通过", "已通过", "确认" -> "通过";
            case "退回", "退回修改", "不通过", "已驳回" -> "退回";
            default -> throw new IllegalArgumentException("成果审核决定只能是通过或不通过。");
        };
    }

    private String normalizeAppealStatus(String value) {
        return switch (safeTrim(value)) {
            case "通过", "已通过" -> "已通过";
            case "驳回", "已驳回", "不通过" -> "已驳回";
            default -> throw new IllegalArgumentException("申诉审批状态只能是已通过或已驳回。");
        };
    }

    private void validateHours(double hours) {
        if (!Double.isFinite(hours) || hours <= 0 || hours > 24) {
            throw new IllegalArgumentException("单次工作积分必须大于 0 且不超过 24。");
        }
    }

    private void validatePerformanceWeight(double performanceWeight) {
        if (!Double.isFinite(performanceWeight) || performanceWeight < 0.1 || performanceWeight > 10) {
            throw new IllegalArgumentException("绩效权重必须在 0.1 到 10 之间。");
        }
    }

    private long nextId(String table, long floor) {
        if (!Set.of("activities", "tasks", "submissions", "submission_reviews", "work_hours",
            "work_hour_edit_logs", "work_hour_appeals").contains(table)) {
            throw new IllegalArgumentException("不支持的编号表: " + table);
        }
        return Long.parseLong(runScalarQuery("SELECT COALESCE(MAX(id)," + floor + ")+1 FROM " + table + ";"));
    }

    private String auditSql(Long taskId, Long operatorId, String action, String details) {
        return "INSERT INTO task_audit_logs(task_id,operator_id,action,details) VALUES ("
            + taskId + "," + operatorId + ",'" + escapeSql(action) + "','" + escapeSql(details) + "');";
    }

    private String transactionSql(String body) {
        return ".bail on\n.timeout 5000\nPRAGMA foreign_keys=ON;\nBEGIN IMMEDIATE;\n" + body + "\nCOMMIT;\n";
    }

    private void applySqlFile(Path path) throws IOException {
        applySqlScript(Files.readString(path, StandardCharsets.UTF_8));
    }

    private void applySqlScript(String sql) {
        applySqlScriptWithOutput(sql);
    }

    private String applySqlScriptWithOutput(String sql) {
        ProcessBuilder builder = new ProcessBuilder("sqlite3", SQLITE_DB_PATH.toString());
        builder.redirectErrorStream(true);
        try {
            Process process = builder.start();
            try (OutputStream output = process.getOutputStream()) {
                output.write(sql.getBytes(StandardCharsets.UTF_8));
            }
            String result = readAll(process.getInputStream());
            int exitCode = process.waitFor();
            if (exitCode != 0) {
                throw new IllegalStateException("执行 SQLite 脚本失败: " + result);
            }
            return result;
        } catch (IOException exception) {
            throw new IllegalStateException("执行 SQLite 脚本失败", exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("执行 SQLite 脚本被中断", exception);
        }
    }

    private List<String> runQuery(String sql) {
        ProcessBuilder builder = new ProcessBuilder("sqlite3", "-noheader", "-separator", "\t", SQLITE_DB_PATH.toString(), sql);
        builder.redirectErrorStream(true);
        try {
            Process process = builder.start();
            String output = readAll(process.getInputStream());
            int exitCode = process.waitFor();
            if (exitCode != 0) {
                throw new IllegalStateException("执行 SQLite 查询失败: " + output);
            }
            return output.isBlank() ? List.of() : output.lines().toList();
        } catch (IOException exception) {
            throw new IllegalStateException("执行 SQLite 查询失败", exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("执行 SQLite 查询被中断", exception);
        }
    }

    private String runScalarQuery(String sql) {
        List<String> rows = runQuery(sql);
        return rows.isEmpty() ? "" : rows.getFirst().trim();
    }

    private double scalarDouble(String sql) {
        String value = runScalarQuery(sql);
        return value.isEmpty() ? 0 : Double.parseDouble(value);
    }

    private String readAll(InputStream input) throws IOException {
        return new String(input.readAllBytes(), StandardCharsets.UTF_8);
    }

    private List<String> splitPipeValues(String raw) {
        return raw == null || raw.isBlank() ? List.of() : List.of(raw.split("\\|"));
    }

    private List<Long> splitPipeLongs(String raw) {
        return splitPipeValues(raw).stream().filter(value -> !value.isBlank()).map(Long::parseLong).toList();
    }

    private String requiredValue(String value, String label) {
        String normalized = safeTrim(value);
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException(label + "不能为空。");
        }
        return normalized;
    }

    private String activityDate(String value, String label, boolean required) {
        String normalized = safeTrim(value);
        if (normalized.isEmpty()) {
            if (required) {
                throw new IllegalArgumentException(label + "不能为空。");
            }
            return "";
        }
        try {
            return LocalDate.parse(normalized).toString();
        } catch (DateTimeParseException exception) {
            throw new IllegalArgumentException(label + "必须使用 YYYY-MM-DD 格式。");
        }
    }

    private String deadlineDateTime(String value, String label) {
        String normalized = requiredValue(value, label).replace('T', ' ');
        try {
            return LocalDateTime.parse(normalized, DATE_TIME_FORMAT).format(DATE_TIME_FORMAT);
        } catch (DateTimeParseException exception) {
            throw new IllegalArgumentException(label + "必须使用 YYYY-MM-DD HH:mm 格式且为有效时间。");
        }
    }

    private String defaultValue(String value, String fallback) {
        return safeTrim(value).isEmpty() ? fallback : safeTrim(value);
    }

    private String safeTrim(String value) {
        return value == null ? "" : value.trim();
    }

    private String escapeSql(String value) {
        return safeTrim(value).replace("'", "''").replace("\r", " ").replace("\n", " ").replace("\t", " ");
    }

    private String nullableSql(String value) {
        return safeTrim(value).isEmpty() ? "NULL" : "'" + escapeSql(value) + "'";
    }

    private String emptyToNull(String value) {
        return safeTrim(value).isEmpty() ? null : value;
    }

    private Long parseLongOrNull(String value) {
        String normalized = safeTrim(value);
        if (normalized.isEmpty() || "0".equals(normalized)) {
            return null;
        }
        try {
            return Long.parseLong(normalized);
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private String currentTimestamp() {
        return LocalDateTime.now().format(DATE_TIME_FORMAT);
    }

    private String decimal(double value) {
        if (!Double.isFinite(value)) {
            throw new IllegalArgumentException("数值必须是有限数字。");
        }
        return Double.toString(round2(value));
    }

    private String csvDecimal(String value) {
        return decimal(Double.parseDouble(value));
    }

    private void appendCsvRow(StringBuilder csv, String... cells) {
        if (csv.length() > 1) {
            csv.append("\r\n");
        }
        for (int index = 0; index < cells.length; index++) {
            if (index > 0) {
                csv.append(',');
            }
            String value = cells[index] == null ? "" : cells[index];
            if (!value.isEmpty() && "=+-@".indexOf(value.charAt(0)) >= 0) {
                value = "'" + value;
            }
            csv.append('"').append(value.replace("\"", "\"\"")).append('"');
        }
    }

    private double percent(double numerator, double denominator) {
        return denominator <= 0 ? 0 : round2(numerator * 100.0 / denominator);
    }

    private double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private String sha256Hex(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("当前环境不支持 SHA-256", exception);
        }
    }

    private record ParticipantInput(long userId, String division, boolean primary) {
    }

    private record TaskContext(
        long taskId, String taskName, String organization, Long groupId, String groupName,
        String publicationStatus, String status, Long primaryAssigneeId, boolean needWorkHour, String reviewStage
    ) {
    }

    private record WorkHourRow(
        long id, long taskId, long userId, double hours, String description,
        String reviewStatus, Long editedBy
    ) {
    }

    private record IdentityAccount(
        long id, String name, String studentNo, String volunteerNo, String loginName, String passwordHash, String phone,
        String role, String postName, String identityTag, String organization,
        List<String> managedGroups, List<Long> groupIds, List<String> menuPermissions
    ) {
        private boolean matchesAccount(String account) {
            return account.equalsIgnoreCase(loginName) || account.equalsIgnoreCase(studentNo);
        }

        private UserSummary toUserSummary() {
            return new UserSummary(id, loginName, name, studentNo, volunteerNo, phone, role, postName, identityTag,
                organization, managedGroups, groupIds, menuPermissions);
        }
    }
}
