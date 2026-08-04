.bail on
.timeout 5000
PRAGMA foreign_keys = ON;
BEGIN IMMEDIATE;

-- 仅迁移仓库曾分发的两名旧演示账号及固定演示业务记录。通过精确姓名、学号、
-- 组织、停用状态和固定业务 ID 共同限界，避免改写后续创建的真实业务历史。
CREATE TEMP TABLE legacy_personnel_redirect (
    old_user_id INTEGER PRIMARY KEY,
    new_user_id INTEGER NOT NULL UNIQUE,
    old_name TEXT NOT NULL,
    new_name TEXT NOT NULL
);

INSERT INTO legacy_personnel_redirect (old_user_id, new_user_id, old_name, new_name)
SELECT legacy.id, replacement.id, '刘佳', '陈铭良'
FROM users legacy
JOIN users replacement ON replacement.student_no = '22374245'
WHERE legacy.student_no = '24374189'
  AND legacy.name = '刘佳'
  AND legacy.organization = '本科学生会'
  AND legacy.status = 'INACTIVE'
  AND replacement.name = '陈铭良'
  AND replacement.organization = '本科学生会'
  AND replacement.status = 'ACTIVE'
  AND NOT EXISTS (
      SELECT 1 FROM system_metadata
      WHERE metadata_key = 'migration_known_legacy_personnel_redirect_v1'
  )
UNION ALL
SELECT legacy.id, replacement.id, '贾溪湍', '董奕豪'
FROM users legacy
JOIN users replacement ON replacement.student_no = '24371504'
WHERE legacy.student_no = '25373171'
  AND legacy.name = '贾溪湍'
  AND legacy.organization = '本科学生会'
  AND legacy.status = 'INACTIVE'
  AND replacement.name = '董奕豪'
  AND replacement.organization = '本科学生会'
  AND replacement.status = 'ACTIVE'
  AND NOT EXISTS (
      SELECT 1 FROM system_metadata
      WHERE metadata_key = 'migration_known_legacy_personnel_redirect_v1'
  );

-- 两组精确映射必须同时存在，否则本次完全不迁移，也不写版本标记。
DELETE FROM legacy_personnel_redirect
WHERE (SELECT COUNT(*) FROM legacy_personnel_redirect) <> 2;

-- 旧账号上的兼容关系先合并到新账号，再移除旧外键；名册脚本仍是最终分组来源。
INSERT OR IGNORE INTO managed_groups (user_id, group_name, sort_order)
SELECT redirect.new_user_id, relation.group_name, relation.sort_order
FROM managed_groups relation
JOIN legacy_personnel_redirect redirect ON redirect.old_user_id = relation.user_id;
DELETE FROM managed_groups
WHERE user_id IN (SELECT old_user_id FROM legacy_personnel_redirect);

INSERT OR IGNORE INTO user_groups (user_id, group_id)
SELECT redirect.new_user_id, relation.group_id
FROM user_groups relation
JOIN legacy_personnel_redirect redirect ON redirect.old_user_id = relation.user_id;
DELETE FROM user_groups
WHERE user_id IN (SELECT old_user_id FROM legacy_personnel_redirect);

INSERT OR IGNORE INTO user_menu_permissions (user_id, permission_code)
SELECT redirect.new_user_id, relation.permission_code
FROM user_menu_permissions relation
JOIN legacy_personnel_redirect redirect ON redirect.old_user_id = relation.user_id;
DELETE FROM user_menu_permissions
WHERE user_id IN (SELECT old_user_id FROM legacy_personnel_redirect);

-- 固定演示活动 101-103 与任务 201-211。
UPDATE activities
SET owner_user_id = (
    SELECT new_user_id FROM legacy_personnel_redirect
    WHERE old_user_id = activities.owner_user_id
)
WHERE id BETWEEN 101 AND 103
  AND owner_user_id IN (SELECT old_user_id FROM legacy_personnel_redirect);
UPDATE activities
SET created_by = (
    SELECT new_user_id FROM legacy_personnel_redirect
    WHERE old_user_id = activities.created_by
)
WHERE id BETWEEN 101 AND 103
  AND created_by IN (SELECT old_user_id FROM legacy_personnel_redirect);

UPDATE tasks
SET created_by = (
    SELECT new_user_id FROM legacy_personnel_redirect
    WHERE old_user_id = tasks.created_by
)
WHERE id BETWEEN 201 AND 211
  AND created_by IN (SELECT old_user_id FROM legacy_personnel_redirect);
UPDATE tasks
SET primary_assignee_id = (
    SELECT new_user_id FROM legacy_personnel_redirect
    WHERE old_user_id = tasks.primary_assignee_id
)
WHERE id BETWEEN 201 AND 211
  AND primary_assignee_id IN (SELECT old_user_id FROM legacy_personnel_redirect);

-- 若同一演示任务已经包含替代账号，保留替代账号行并合并主负责人标志，避免唯一键冲突。
CREATE TEMP TABLE legacy_participant_collision AS
SELECT legacy.task_id,
       legacy.user_id AS old_user_id,
       redirect.new_user_id,
       legacy.is_primary AS legacy_is_primary,
       legacy.division AS legacy_division
FROM task_participants legacy
JOIN legacy_personnel_redirect redirect ON redirect.old_user_id = legacy.user_id
JOIN task_participants replacement
  ON replacement.task_id = legacy.task_id
 AND replacement.user_id = redirect.new_user_id
WHERE legacy.task_id BETWEEN 201 AND 211;

DELETE FROM task_participants
WHERE task_id BETWEEN 201 AND 211
  AND EXISTS (
      SELECT 1 FROM legacy_participant_collision collision
      WHERE collision.task_id = task_participants.task_id
        AND collision.old_user_id = task_participants.user_id
  );

UPDATE task_participants
SET is_primary = MAX(
        is_primary,
        COALESCE((
            SELECT collision.legacy_is_primary
            FROM legacy_participant_collision collision
            WHERE collision.task_id = task_participants.task_id
              AND collision.new_user_id = task_participants.user_id
        ), 0)
    ),
    division = CASE WHEN division = '' THEN COALESCE((
        SELECT collision.legacy_division
        FROM legacy_participant_collision collision
        WHERE collision.task_id = task_participants.task_id
          AND collision.new_user_id = task_participants.user_id
    ), '') ELSE division END
WHERE task_id BETWEEN 201 AND 211
  AND EXISTS (
      SELECT 1 FROM legacy_participant_collision collision
      WHERE collision.task_id = task_participants.task_id
        AND collision.new_user_id = task_participants.user_id
  );

UPDATE task_participants
SET user_id = (
    SELECT new_user_id FROM legacy_personnel_redirect
    WHERE old_user_id = task_participants.user_id
)
WHERE task_id BETWEEN 201 AND 211
  AND user_id IN (SELECT old_user_id FROM legacy_personnel_redirect);
UPDATE task_participants
SET assigned_by = (
    SELECT new_user_id FROM legacy_personnel_redirect
    WHERE old_user_id = task_participants.assigned_by
)
WHERE task_id BETWEEN 201 AND 211
  AND assigned_by IN (SELECT old_user_id FROM legacy_personnel_redirect);

-- 固定演示成果 301-308 及其审核记录。
UPDATE submissions
SET submitter_user_id = (
    SELECT new_user_id FROM legacy_personnel_redirect
    WHERE old_user_id = submissions.submitter_user_id
)
WHERE id BETWEEN 301 AND 308
  AND submitter_user_id IN (SELECT old_user_id FROM legacy_personnel_redirect);
UPDATE submissions
SET reviewed_by = (
    SELECT new_user_id FROM legacy_personnel_redirect
    WHERE old_user_id = submissions.reviewed_by
)
WHERE id BETWEEN 301 AND 308
  AND reviewed_by IN (SELECT old_user_id FROM legacy_personnel_redirect);
UPDATE submissions
SET counselor_reviewed_by = (
    SELECT new_user_id FROM legacy_personnel_redirect
    WHERE old_user_id = submissions.counselor_reviewed_by
)
WHERE id BETWEEN 301 AND 308
  AND counselor_reviewed_by IN (SELECT old_user_id FROM legacy_personnel_redirect);

UPDATE submission_reviews
SET reviewer_id = (
    SELECT new_user_id FROM legacy_personnel_redirect
    WHERE old_user_id = submission_reviews.reviewer_id
)
WHERE submission_id BETWEEN 301 AND 308
  AND reviewer_id IN (SELECT old_user_id FROM legacy_personnel_redirect);

-- 固定演示工时 401-408 及其编辑/申诉子记录。先消解申请人唯一键，再处理工时归属。
UPDATE work_hour_edit_logs
SET editor_id = (
    SELECT new_user_id FROM legacy_personnel_redirect
    WHERE old_user_id = work_hour_edit_logs.editor_id
)
WHERE work_hour_id BETWEEN 401 AND 408
  AND editor_id IN (SELECT old_user_id FROM legacy_personnel_redirect);

DELETE FROM work_hour_appeals
WHERE work_hour_id BETWEEN 401 AND 408
  AND status = '待处理'
  AND applicant_id IN (SELECT old_user_id FROM legacy_personnel_redirect)
  AND EXISTS (
      SELECT 1
      FROM legacy_personnel_redirect redirect
      JOIN work_hour_appeals replacement
        ON replacement.work_hour_id = work_hour_appeals.work_hour_id
       AND replacement.applicant_id = redirect.new_user_id
       AND replacement.status = '待处理'
      WHERE redirect.old_user_id = work_hour_appeals.applicant_id
  );
UPDATE work_hour_appeals
SET applicant_id = (
    SELECT new_user_id FROM legacy_personnel_redirect
    WHERE old_user_id = work_hour_appeals.applicant_id
)
WHERE work_hour_id BETWEEN 401 AND 408
  AND applicant_id IN (SELECT old_user_id FROM legacy_personnel_redirect);
UPDATE work_hour_appeals
SET reviewed_by = (
    SELECT new_user_id FROM legacy_personnel_redirect
    WHERE old_user_id = work_hour_appeals.reviewed_by
)
WHERE work_hour_id BETWEEN 401 AND 408
  AND reviewed_by IN (SELECT old_user_id FROM legacy_personnel_redirect);

-- 若替代账号已有同任务同日期工时，保留替代账号行并将旧行的子记录安全并入。
CREATE TEMP TABLE legacy_work_hour_collision AS
SELECT legacy.id AS legacy_work_hour_id, replacement.id AS replacement_work_hour_id
FROM work_hours legacy
JOIN legacy_personnel_redirect redirect ON redirect.old_user_id = legacy.user_id
JOIN work_hours replacement
  ON replacement.task_id = legacy.task_id
 AND replacement.user_id = redirect.new_user_id
 AND replacement.work_date = legacy.work_date
WHERE legacy.id BETWEEN 401 AND 408;

DELETE FROM work_hour_appeals
WHERE status = '待处理'
  AND work_hour_id IN (
      SELECT legacy_work_hour_id FROM legacy_work_hour_collision
  )
  AND EXISTS (
      SELECT 1
      FROM legacy_work_hour_collision collision
      JOIN work_hour_appeals replacement
        ON replacement.work_hour_id = collision.replacement_work_hour_id
       AND replacement.applicant_id = work_hour_appeals.applicant_id
       AND replacement.status = '待处理'
      WHERE collision.legacy_work_hour_id = work_hour_appeals.work_hour_id
  );
UPDATE work_hour_edit_logs
SET work_hour_id = (
    SELECT replacement_work_hour_id FROM legacy_work_hour_collision
    WHERE legacy_work_hour_id = work_hour_edit_logs.work_hour_id
)
WHERE work_hour_id IN (SELECT legacy_work_hour_id FROM legacy_work_hour_collision);
UPDATE work_hour_appeals
SET work_hour_id = (
    SELECT replacement_work_hour_id FROM legacy_work_hour_collision
    WHERE legacy_work_hour_id = work_hour_appeals.work_hour_id
)
WHERE work_hour_id IN (SELECT legacy_work_hour_id FROM legacy_work_hour_collision);
DELETE FROM work_hours
WHERE id IN (SELECT legacy_work_hour_id FROM legacy_work_hour_collision);

UPDATE work_hours
SET user_id = (
    SELECT new_user_id FROM legacy_personnel_redirect
    WHERE old_user_id = work_hours.user_id
)
WHERE id BETWEEN 401 AND 408
  AND user_id IN (SELECT old_user_id FROM legacy_personnel_redirect);
UPDATE work_hours
SET reviewed_by = (
    SELECT new_user_id FROM legacy_personnel_redirect
    WHERE old_user_id = work_hours.reviewed_by
)
WHERE id BETWEEN 401 AND 408
  AND reviewed_by IN (SELECT old_user_id FROM legacy_personnel_redirect);
UPDATE work_hours
SET edited_by = (
    SELECT new_user_id FROM legacy_personnel_redirect
    WHERE old_user_id = work_hours.edited_by
)
WHERE id BETWEEN 401 AND 408
  AND edited_by IN (SELECT old_user_id FROM legacy_personnel_redirect);

-- 仅处理固定演示任务上的通知和审计操作人；到期通知冲突时保留替代账号行。
DELETE FROM notifications
WHERE task_id BETWEEN 201 AND 211
  AND type IN ('TASK_DUE_SOON', 'TASK_OVERDUE')
  AND user_id IN (SELECT old_user_id FROM legacy_personnel_redirect)
  AND EXISTS (
      SELECT 1
      FROM legacy_personnel_redirect redirect
      JOIN notifications replacement
        ON replacement.user_id = redirect.new_user_id
       AND replacement.task_id = notifications.task_id
       AND replacement.type = notifications.type
      WHERE redirect.old_user_id = notifications.user_id
  );
UPDATE notifications
SET user_id = (
    SELECT new_user_id FROM legacy_personnel_redirect
    WHERE old_user_id = notifications.user_id
)
WHERE task_id BETWEEN 201 AND 211
  AND user_id IN (SELECT old_user_id FROM legacy_personnel_redirect);

UPDATE task_audit_logs
SET operator_id = (
    SELECT new_user_id FROM legacy_personnel_redirect
    WHERE old_user_id = task_audit_logs.operator_id
)
WHERE task_id BETWEEN 201 AND 211
  AND operator_id IN (SELECT old_user_id FROM legacy_personnel_redirect);

-- 日历没有用户外键，只替换固定演示行中的精确旧姓名；两组映射的身份枚举保持不变。
UPDATE calendar_entries SET owner_name = '陈铭良'
WHERE id BETWEEN 1001 AND 1005 AND owner_name = '刘佳'
  AND EXISTS (SELECT 1 FROM legacy_personnel_redirect);
UPDATE calendar_entries SET assignee_name = '陈铭良'
WHERE id BETWEEN 1001 AND 1005 AND assignee_name = '刘佳'
  AND EXISTS (SELECT 1 FROM legacy_personnel_redirect);
UPDATE calendar_entries SET published_by = '陈铭良'
WHERE id BETWEEN 1001 AND 1005 AND published_by = '刘佳'
  AND EXISTS (SELECT 1 FROM legacy_personnel_redirect);
UPDATE calendar_entries SET updated_by = '陈铭良'
WHERE id BETWEEN 1001 AND 1005 AND updated_by = '刘佳'
  AND EXISTS (SELECT 1 FROM legacy_personnel_redirect);

UPDATE calendar_entries SET owner_name = '董奕豪'
WHERE id BETWEEN 1001 AND 1005 AND owner_name = '贾溪湍'
  AND EXISTS (SELECT 1 FROM legacy_personnel_redirect);
UPDATE calendar_entries SET assignee_name = '董奕豪'
WHERE id BETWEEN 1001 AND 1005 AND assignee_name = '贾溪湍'
  AND EXISTS (SELECT 1 FROM legacy_personnel_redirect);
UPDATE calendar_entries SET published_by = '董奕豪'
WHERE id BETWEEN 1001 AND 1005 AND published_by = '贾溪湍'
  AND EXISTS (SELECT 1 FROM legacy_personnel_redirect);
UPDATE calendar_entries SET updated_by = '董奕豪'
WHERE id BETWEEN 1001 AND 1005 AND updated_by = '贾溪湍'
  AND EXISTS (SELECT 1 FROM legacy_personnel_redirect);

INSERT INTO system_metadata (metadata_key, metadata_value, updated_at)
SELECT 'migration_known_legacy_personnel_redirect_v1',
       '固定演示账号刘佳转陈铭良、贾溪湍转董奕豪；旧账号保留为INACTIVE',
       CURRENT_TIMESTAMP
WHERE (SELECT COUNT(*) FROM legacy_personnel_redirect) = 2;

DROP TABLE legacy_work_hour_collision;
DROP TABLE legacy_participant_collision;
DROP TABLE legacy_personnel_redirect;
COMMIT;
