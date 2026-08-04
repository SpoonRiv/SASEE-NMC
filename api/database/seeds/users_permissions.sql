INSERT OR IGNORE INTO work_groups (id, name, organization) VALUES
    (4, '机动组', '本科学生会');

INSERT OR IGNORE INTO users (id, name, student_no, login_name, password_hash, phone, role, post_name, identity_tag, organization, status) VALUES
    (1, '赵金昊', 'ZY2403127', 'ZY2403127', '8d969eef6ecad3c29a3a629280e686cf0c3f5d5a86aff3ca12020c923adc6c92', '', 'COUNSELOR', '辅导员', '辅导员', '学院学生工作', 'ACTIVE'),
    (2, '易智恒', 'ZB25233A1', 'ZB25233A1', '8d969eef6ecad3c29a3a629280e686cf0c3f5d5a86aff3ca12020c923adc6c92', '', 'COUNSELOR', '辅导员', '辅导员', '学院学生工作', 'ACTIVE'),
    (3, '魏猛宇', '23373297', '23373297', '8d969eef6ecad3c29a3a629280e686cf0c3f5d5a86aff3ca12020c923adc6c92', '', 'LEADER', '机动组组长', '组长', '本科学生会', 'ACTIVE'),
    (4, '贾溪湍', '25373171', '25373171', '8d969eef6ecad3c29a3a629280e686cf0c3f5d5a86aff3ca12020c923adc6c92', '', 'CORE_MEMBER', '机动组骨干', '骨干', '本科学生会', 'ACTIVE'),
    (5, '宋昱翰', '24373437', '24373437', '8d969eef6ecad3c29a3a629280e686cf0c3f5d5a86aff3ca12020c923adc6c92', '', 'MINISTER', '本科学生会宣传一部部长', '部长', '本科学生会', 'ACTIVE'),
    (6, '刘佳', '24374189', '24374189', '8d969eef6ecad3c29a3a629280e686cf0c3f5d5a86aff3ca12020c923adc6c92', '', 'MINISTER', '本科学生会主席', '主席', '本科学生会', 'ACTIVE'),
    (7, '黄潇', '24373471', '24373471', '8d969eef6ecad3c29a3a629280e686cf0c3f5d5a86aff3ca12020c923adc6c92', '', 'MINISTER', '本科学生会宣传二部部长', '部长', '本科学生会', 'ACTIVE');

INSERT OR IGNORE INTO managed_groups (user_id, group_name, sort_order)
SELECT id, '机动组', 1
FROM users
WHERE login_name = '23373297';

INSERT OR IGNORE INTO user_groups (user_id, group_id)
SELECT users.id, work_groups.id
FROM users
JOIN work_groups ON work_groups.name = '机动组'
WHERE users.login_name = '25373171';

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
JOIN default_permissions ON default_permissions.role = users.role;

WITH default_role_permissions(role, permission_code) AS (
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
        ('MINISTER', 'PUBLISH_TASK'),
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
INSERT OR IGNORE INTO role_menu_permissions (role, permission_code)
SELECT role, permission_code FROM default_role_permissions;
