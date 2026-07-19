PRAGMA foreign_keys = ON;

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

INSERT OR IGNORE INTO work_groups (id, name, organization) VALUES
    (1, '新闻组', '本科学生会'),
    (2, '摄影组', '本科学生会'),
    (6, '设计组', '本科学生会');

INSERT OR IGNORE INTO users (id, name, student_no, login_name, password_hash, phone, role, post_name, organization, status) VALUES
    (1, '演示辅导员', 'DEMO0001', 'DEMO0001', '8d969eef6ecad3c29a3a629280e686cf0c3f5d5a86aff3ca12020c923adc6c92', '13800000001', 'COUNSELOR', '辅导员', '学院学生工作', 'ACTIVE'),
    (2, '演示主席', 'DEMO0002', 'DEMO0002', '8d969eef6ecad3c29a3a629280e686cf0c3f5d5a86aff3ca12020c923adc6c92', '13800000002', 'MINISTER', '本科学生会主席', '本科学生会', 'ACTIVE'),
    (5, '演示组长01', 'DEMO0005', 'DEMO0005', '8d969eef6ecad3c29a3a629280e686cf0c3f5d5a86aff3ca12020c923adc6c92', '13800000005', 'LEADER', '宣传一部组长', '本科学生会', 'ACTIVE'),
    (6, '演示成员01', 'DEMO0006', 'DEMO0006', '8d969eef6ecad3c29a3a629280e686cf0c3f5d5a86aff3ca12020c923adc6c92', '13800000006', 'CORE_MEMBER', '骨干', '本科学生会', 'ACTIVE'),
    (14, '演示成员02', 'DEMO0014', 'DEMO0014', '8d969eef6ecad3c29a3a629280e686cf0c3f5d5a86aff3ca12020c923adc6c92', '13800000014', 'CORE_MEMBER', '骨干', '本科学生会', 'ACTIVE');

UPDATE users
SET identity_tag = CASE
    WHEN role = 'COUNSELOR' THEN '辅导员'
    WHEN role = 'MINISTER' AND post_name LIKE '%主席%' THEN '主席'
    WHEN role = 'MINISTER' THEN '部长'
    WHEN role = 'LEADER' THEN '组长'
    ELSE '骨干'
END
WHERE identity_tag = '';

INSERT OR IGNORE INTO managed_groups (user_id, group_name, sort_order) VALUES
    (1, '本科学生会', 1),
    (2, '新闻组', 1),
    (2, '摄影组', 2),
    (2, '设计组', 3),
    (5, '新闻组', 1),
    (5, '摄影组', 2),
    (5, '设计组', 3);

INSERT OR IGNORE INTO user_groups (user_id, group_id) VALUES
    (5, 1),
    (5, 2),
    (5, 6),
    (6, 1),
    (6, 2),
    (14, 1),
    (14, 6);

INSERT OR IGNORE INTO calendar_entries (
    id, publish_date, activity_title, task_name, group_name, owner_name, assignee_name, status,
    published_by, published_by_role, updated_by, updated_at
) VALUES
    (1001, '2026-09-18', '学院品牌活动专题宣传', '学院品牌活动新闻稿统稿', '新闻组', '演示组长01', '演示成员02', '进行中', '演示辅导员', 'COUNSELOR', '演示主席', '2026-09-17 09:00'),
    (1002, '2026-09-18', '学院品牌活动专题宣传', '活动摄影直播图整理', '摄影组', '演示组长01', '演示成员01', '审核修改中', '演示主席', 'MINISTER', '演示组长01', '2026-09-18 11:20'),
    (1003, '2026-09-23', '新生季专题推送', '迎新主题海报版式设计', '设计组', '演示组长01', '演示成员02', '待填报工时', '演示辅导员', 'COUNSELOR', '演示主席', '2026-09-22 09:00'),
    (1004, '2026-09-24', '学院品牌活动专题宣传', '讲座现场补拍选图', '摄影组', '演示组长01', '演示成员02', '待整理归档', '演示主席', 'MINISTER', '演示组长01', '2026-09-24 10:30'),
    (1005, '2026-09-25', '新生季专题推送', '宣传图文封面复核', '设计组', '演示主席', '演示成员01', '审核修改中', '演示辅导员', 'COUNSELOR', '演示主席', '2026-09-24 18:00');
