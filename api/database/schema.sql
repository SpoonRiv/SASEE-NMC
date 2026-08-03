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

CREATE TABLE IF NOT EXISTS calendar_entries (
    id INTEGER PRIMARY KEY,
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
    updated_at TEXT NOT NULL
);
