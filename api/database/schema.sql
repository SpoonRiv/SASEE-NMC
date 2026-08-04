PRAGMA foreign_keys = ON;

CREATE TABLE IF NOT EXISTS system_metadata (
    metadata_key TEXT PRIMARY KEY,
    metadata_value TEXT NOT NULL,
    updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS users (
    id INTEGER PRIMARY KEY,
    name TEXT NOT NULL,
    student_no TEXT NOT NULL UNIQUE,
    volunteer_no TEXT NOT NULL DEFAULT '' CHECK(length(volunteer_no)<=64),
    login_name TEXT NOT NULL UNIQUE,
    password_hash TEXT NOT NULL,
    phone TEXT NOT NULL,
    role TEXT NOT NULL,
    post_name TEXT NOT NULL,
    identity_tag TEXT NOT NULL DEFAULT '',
    organization TEXT NOT NULL,
    status TEXT NOT NULL DEFAULT 'ACTIVE'
);

CREATE TABLE IF NOT EXISTS work_groups (
    id INTEGER PRIMARY KEY,
    name TEXT NOT NULL UNIQUE,
    organization TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS managed_groups (
    user_id INTEGER NOT NULL,
    group_name TEXT NOT NULL,
    sort_order INTEGER NOT NULL DEFAULT 0,
    PRIMARY KEY (user_id, group_name),
    FOREIGN KEY (user_id) REFERENCES users(id)
);

CREATE TABLE IF NOT EXISTS user_groups (
    user_id INTEGER NOT NULL,
    group_id INTEGER NOT NULL,
    PRIMARY KEY (user_id, group_id),
    FOREIGN KEY (user_id) REFERENCES users(id),
    FOREIGN KEY (group_id) REFERENCES work_groups(id)
);

CREATE TABLE IF NOT EXISTS user_menu_permissions (
    user_id INTEGER NOT NULL,
    permission_code TEXT NOT NULL,
    PRIMARY KEY (user_id, permission_code),
    FOREIGN KEY (user_id) REFERENCES users(id)
);

-- 菜单权限按身份统一维护。user_menu_permissions 仅保留用于兼容旧数据迁移，
-- 运行时权限以本表为唯一来源。
CREATE TABLE IF NOT EXISTS role_menu_permissions (
    role TEXT NOT NULL,
    permission_code TEXT NOT NULL,
    PRIMARY KEY (role, permission_code)
);

CREATE TABLE IF NOT EXISTS calendar_entries (
    id INTEGER PRIMARY KEY,
    task_id INTEGER,
    publish_date TEXT NOT NULL,
    activity_title TEXT NOT NULL,
    task_name TEXT NOT NULL,
    group_name TEXT NOT NULL,
    owner_name TEXT NOT NULL,
    assignee_name TEXT NOT NULL,
    status TEXT NOT NULL,
    published_by TEXT NOT NULL,
    published_by_role TEXT NOT NULL,
    updated_by TEXT NOT NULL,
    updated_at TEXT NOT NULL,
    FOREIGN KEY (task_id) REFERENCES tasks(id)
);

-- V1 业务数据从这里开始全部持续保存在 SQLite。以下语句只增量建表，
-- 不会删除或覆盖已有账号、宣传日历和业务记录。
CREATE TABLE IF NOT EXISTS activities (
    id INTEGER PRIMARY KEY,
    title TEXT NOT NULL,
    organization TEXT NOT NULL,
    column_name TEXT NOT NULL DEFAULT '',
    status TEXT NOT NULL DEFAULT '筹备中',
    planned_publish_time TEXT,
    actual_publish_time TEXT,
    owner_user_id INTEGER NOT NULL,
    summary TEXT NOT NULL DEFAULT '',
    created_by INTEGER NOT NULL,
    created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (owner_user_id) REFERENCES users(id),
    FOREIGN KEY (created_by) REFERENCES users(id)
);

CREATE TABLE IF NOT EXISTS tasks (
    id INTEGER PRIMARY KEY,
    activity_id INTEGER NOT NULL,
    task_name TEXT NOT NULL,
    description TEXT NOT NULL DEFAULT '',
    task_type TEXT NOT NULL,
    group_id INTEGER,
    status TEXT NOT NULL DEFAULT '待分配',
    publication_status TEXT NOT NULL DEFAULT '草稿'
        CHECK (publication_status IN ('草稿', '已发布')),
    publish_date TEXT,
    deadline TEXT NOT NULL,
    need_work_hour INTEGER NOT NULL DEFAULT 1 CHECK (need_work_hour IN (0, 1)),
    priority TEXT NOT NULL DEFAULT '中',
    performance_weight REAL NOT NULL DEFAULT 1.0
        CHECK (performance_weight >= 0.1 AND performance_weight <= 10),
    archive_link TEXT,
    archive_title TEXT,
    review_stage TEXT NOT NULL DEFAULT '待提交',
    created_by INTEGER NOT NULL,
    primary_assignee_id INTEGER,
    reopen_reason TEXT,
    archived_at TEXT,
    created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (activity_id) REFERENCES activities(id),
    FOREIGN KEY (group_id) REFERENCES work_groups(id),
    FOREIGN KEY (created_by) REFERENCES users(id),
    FOREIGN KEY (primary_assignee_id) REFERENCES users(id)
);

CREATE TABLE IF NOT EXISTS task_participants (
    task_id INTEGER NOT NULL,
    user_id INTEGER NOT NULL,
    division TEXT NOT NULL DEFAULT '',
    is_primary INTEGER NOT NULL DEFAULT 0 CHECK (is_primary IN (0, 1)),
    assigned_by INTEGER NOT NULL,
    assigned_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (task_id, user_id),
    FOREIGN KEY (task_id) REFERENCES tasks(id) ON DELETE CASCADE,
    FOREIGN KEY (user_id) REFERENCES users(id),
    FOREIGN KEY (assigned_by) REFERENCES users(id)
);

CREATE UNIQUE INDEX IF NOT EXISTS idx_task_one_primary_participant
ON task_participants(task_id)
WHERE is_primary = 1;

CREATE TABLE IF NOT EXISTS submissions (
    id INTEGER PRIMARY KEY,
    task_id INTEGER NOT NULL,
    submitter_user_id INTEGER NOT NULL,
    version_no INTEGER NOT NULL,
    type TEXT NOT NULL,
    submitted_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
    status TEXT NOT NULL DEFAULT '待部长初审',
    file_name TEXT NOT NULL DEFAULT '',
    link TEXT NOT NULL DEFAULT '',
    review_stage TEXT NOT NULL DEFAULT '部长初审',
    review_comment TEXT NOT NULL DEFAULT '',
    reviewed_by INTEGER,
    counselor_decision TEXT NOT NULL DEFAULT '未操作',
    counselor_comment TEXT NOT NULL DEFAULT '',
    counselor_reviewed_by INTEGER,
    counselor_reviewed_at TEXT,
    created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (task_id, version_no),
    FOREIGN KEY (task_id) REFERENCES tasks(id) ON DELETE CASCADE,
    FOREIGN KEY (submitter_user_id) REFERENCES users(id),
    FOREIGN KEY (reviewed_by) REFERENCES users(id),
    FOREIGN KEY (counselor_reviewed_by) REFERENCES users(id)
);

CREATE TABLE IF NOT EXISTS submission_reviews (
    id INTEGER PRIMARY KEY,
    submission_id INTEGER NOT NULL,
    stage TEXT NOT NULL,
    reviewer_id INTEGER NOT NULL,
    decision TEXT NOT NULL CHECK (decision IN ('通过', '退回')),
    comment TEXT NOT NULL DEFAULT '',
    reviewed_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (submission_id, stage),
    FOREIGN KEY (submission_id) REFERENCES submissions(id) ON DELETE CASCADE,
    FOREIGN KEY (reviewer_id) REFERENCES users(id)
);

CREATE TABLE IF NOT EXISTS work_hours (
    id INTEGER PRIMARY KEY,
    task_id INTEGER NOT NULL,
    user_id INTEGER NOT NULL,
    hours REAL NOT NULL CHECK (hours > 0 AND hours <= 24),
    work_date TEXT NOT NULL,
    description TEXT NOT NULL,
    review_status TEXT NOT NULL DEFAULT '待审核',
    review_comment TEXT NOT NULL DEFAULT '',
    reviewed_by INTEGER,
    edited_by INTEGER,
    edit_reason TEXT NOT NULL DEFAULT '',
    credited_hours REAL NOT NULL DEFAULT 0,
    editor_credited_hours REAL NOT NULL DEFAULT 0,
    created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (task_id, user_id, work_date),
    FOREIGN KEY (task_id) REFERENCES tasks(id) ON DELETE CASCADE,
    FOREIGN KEY (user_id) REFERENCES users(id),
    FOREIGN KEY (reviewed_by) REFERENCES users(id),
    FOREIGN KEY (edited_by) REFERENCES users(id)
);

CREATE TABLE IF NOT EXISTS work_hour_edit_logs (
    id INTEGER PRIMARY KEY,
    work_hour_id INTEGER NOT NULL,
    editor_id INTEGER NOT NULL,
    original_hours REAL NOT NULL,
    new_hours REAL NOT NULL,
    original_description TEXT NOT NULL,
    new_description TEXT NOT NULL,
    reason TEXT NOT NULL,
    created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (work_hour_id) REFERENCES work_hours(id) ON DELETE CASCADE,
    FOREIGN KEY (editor_id) REFERENCES users(id)
);

CREATE TABLE IF NOT EXISTS work_hour_appeals (
    id INTEGER PRIMARY KEY,
    work_hour_id INTEGER NOT NULL,
    applicant_id INTEGER NOT NULL,
    original_hours REAL NOT NULL,
    requested_hours REAL NOT NULL CHECK (requested_hours > 0 AND requested_hours <= 24),
    reason TEXT NOT NULL,
    status TEXT NOT NULL DEFAULT '待处理'
        CHECK (status IN ('待处理', '已通过', '已驳回')),
    review_comment TEXT NOT NULL DEFAULT '',
    reviewed_by INTEGER,
    created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
    reviewed_at TEXT,
    FOREIGN KEY (work_hour_id) REFERENCES work_hours(id) ON DELETE CASCADE,
    FOREIGN KEY (applicant_id) REFERENCES users(id),
    FOREIGN KEY (reviewed_by) REFERENCES users(id)
);

CREATE UNIQUE INDEX IF NOT EXISTS idx_work_hour_one_pending_appeal
ON work_hour_appeals(work_hour_id, applicant_id)
WHERE status = '待处理';

CREATE TABLE IF NOT EXISTS notifications (
    id INTEGER PRIMARY KEY,
    user_id INTEGER NOT NULL,
    task_id INTEGER,
    type TEXT NOT NULL,
    title TEXT NOT NULL,
    message TEXT NOT NULL,
    is_read INTEGER NOT NULL DEFAULT 0 CHECK (is_read IN (0, 1)),
    created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    FOREIGN KEY (task_id) REFERENCES tasks(id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_notifications_user_unread
ON notifications(user_id, is_read, created_at);

CREATE UNIQUE INDEX IF NOT EXISTS idx_notifications_deadline_once
ON notifications(user_id, task_id, type)
WHERE task_id IS NOT NULL AND type IN ('TASK_DUE_SOON', 'TASK_OVERDUE');

CREATE TABLE IF NOT EXISTS task_audit_logs (
    id INTEGER PRIMARY KEY,
    task_id INTEGER NOT NULL,
    operator_id INTEGER NOT NULL,
    action TEXT NOT NULL,
    details TEXT NOT NULL DEFAULT '',
    created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (task_id) REFERENCES tasks(id) ON DELETE CASCADE,
    FOREIGN KEY (operator_id) REFERENCES users(id)
);

CREATE INDEX IF NOT EXISTS idx_task_audit_logs_task_time
ON task_audit_logs(task_id, created_at);
