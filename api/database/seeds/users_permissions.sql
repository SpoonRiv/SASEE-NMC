INSERT OR IGNORE INTO work_groups (id, name, organization) VALUES
    (1, '新闻组', '本科学生会'),
    (2, '摄影组', '本科学生会'),
    (3, '设计组', '本科学生会'),
    (4, '机动组', '本科学生会'),
    (5, '专栏组', '本科学生会'),
    (6, '节庆组', '本科学生会');

INSERT OR IGNORE INTO users (id, name, student_no, login_name, password_hash, phone, role, post_name, identity_tag, organization, status) VALUES
    (1, '赵金昊', 'ZY2403127', 'ZY2403127', '8d969eef6ecad3c29a3a629280e686cf0c3f5d5a86aff3ca12020c923adc6c92', '', 'COUNSELOR', '辅导员', '辅导员', '学院学生工作', 'ACTIVE'),
    (2, '易智恒', 'ZB25233A1', 'ZB25233A1', '8d969eef6ecad3c29a3a629280e686cf0c3f5d5a86aff3ca12020c923adc6c92', '', 'COUNSELOR', '辅导员', '辅导员', '学院学生工作', 'ACTIVE');

WITH default_permissions(role, permission_code) AS (
    VALUES
        ('COUNSELOR', 'ORGANIZATION'),
        ('COUNSELOR', 'ACTIVITIES'),
        ('COUNSELOR', 'CALENDAR'),
        ('COUNSELOR', 'TASKS'),
        ('COUNSELOR', 'WORKHOURS'),
        ('COUNSELOR', 'REPORTS'),
        ('COUNSELOR', 'SETTINGS'),
        ('MINISTER', 'ORGANIZATION'),
        ('MINISTER', 'ACTIVITIES'),
        ('MINISTER', 'CALENDAR'),
        ('MINISTER', 'PUBLISH_TASK'),
        ('MINISTER', 'TASKS'),
        ('MINISTER', 'WORKHOURS'),
        ('MINISTER', 'REPORTS'),
        ('MINISTER', 'SETTINGS'),
        ('LEADER', 'ORGANIZATION'),
        ('LEADER', 'CALENDAR'),
        ('LEADER', 'TASKS'),
        ('LEADER', 'WORKHOURS'),
        ('LEADER', 'SETTINGS'),
        ('CORE_MEMBER', 'ORGANIZATION'),
        ('CORE_MEMBER', 'CALENDAR'),
        ('CORE_MEMBER', 'TASKS'),
        ('CORE_MEMBER', 'WORKHOURS'),
        ('CORE_MEMBER', 'SETTINGS')
)
INSERT OR IGNORE INTO user_menu_permissions (user_id, permission_code)
SELECT users.id, default_permissions.permission_code
FROM users
JOIN default_permissions ON default_permissions.role = users.role;

WITH default_role_permissions(role, permission_code) AS (
    VALUES
        ('COUNSELOR', 'ORGANIZATION'),
        ('COUNSELOR', 'ACTIVITIES'),
        ('COUNSELOR', 'CALENDAR'),
        ('COUNSELOR', 'TASKS'),
        ('COUNSELOR', 'WORKHOURS'),
        ('COUNSELOR', 'REPORTS'),
        ('COUNSELOR', 'SETTINGS'),
        ('MINISTER', 'ORGANIZATION'),
        ('MINISTER', 'ACTIVITIES'),
        ('MINISTER', 'CALENDAR'),
        ('MINISTER', 'PUBLISH_TASK'),
        ('MINISTER', 'TASKS'),
        ('MINISTER', 'WORKHOURS'),
        ('MINISTER', 'REPORTS'),
        ('MINISTER', 'SETTINGS'),
        ('LEADER', 'ORGANIZATION'),
        ('LEADER', 'CALENDAR'),
        ('LEADER', 'TASKS'),
        ('LEADER', 'WORKHOURS'),
        ('LEADER', 'SETTINGS'),
        ('CORE_MEMBER', 'ORGANIZATION'),
        ('CORE_MEMBER', 'CALENDAR'),
        ('CORE_MEMBER', 'TASKS'),
        ('CORE_MEMBER', 'WORKHOURS'),
        ('CORE_MEMBER', 'SETTINGS')
)
INSERT OR IGNORE INTO role_menu_permissions (role, permission_code)
SELECT role, permission_code FROM default_role_permissions;
