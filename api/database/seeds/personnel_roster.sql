.bail on
.timeout 5000
PRAGMA foreign_keys = ON;
BEGIN IMMEDIATE;

-- 以业务方提供的《自动化新闻媒体中心.xlsx》“工作人员名单”为学生成员唯一来源。
-- 本脚本每次启动都会执行：按学号更新既有账号（保留 id 和密码），为新成员创建
-- 初始密码为 123456 的账号，并将不再在名单中的本科学生会旧账号软停用。
CREATE TEMP TABLE personnel_roster (
    sort_order INTEGER PRIMARY KEY,
    name TEXT NOT NULL,
    student_no TEXT NOT NULL UNIQUE,
    phone TEXT NOT NULL,
    department TEXT NOT NULL,
    role TEXT NOT NULL,
    identity_tag TEXT NOT NULL,
    group_one TEXT NOT NULL DEFAULT '',
    group_two TEXT NOT NULL DEFAULT ''
);

INSERT INTO personnel_roster (
    sort_order, name, student_no, phone, department, role, identity_tag, group_one, group_two
) VALUES
    (1, '陈铭良', '22374245', '13725621231', '副主席', 'MINISTER', '副主席', '', ''),
    (2, '魏猛宇', '23373297', '18265615267', '宣传一部部长', 'MINISTER', '部长', '', ''),
    (3, '梁诗曼', '23373005', '13423968651', '宣传二部负责人', 'MINISTER', '负责人', '', ''),
    (4, '熊昱博', '23373305', '18811480661', '宣传二部负责人', 'MINISTER', '负责人', '', ''),
    (5, '董奕豪', '24371504', '19567536525', '宣传一部', 'CORE_MEMBER', '成员', '节庆组', '机动组'),
    (6, '付宸玺', '22241015', '19503760985', '宣传一部', 'CORE_MEMBER', '成员', '新闻组', '摄影组'),
    (7, '黄景灏', '24371293', '13995806992', '宣传一部', 'CORE_MEMBER', '成员', '专栏组', '新闻组'),
    (8, '马浩桐', '24371194', '18733578456', '宣传一部', 'CORE_MEMBER', '成员', '新闻组', '机动组'),
    (9, '宋昱翰', '24373437', '13361337521', '宣传一部副部长', 'LEADER', '副部长', '专栏组', ''),
    (10, '王昱涵', '24371023', '15538359396', '宣传一部', 'CORE_MEMBER', '成员', '节庆组', '机动组'),
    (11, '向瑞博', '24371137', '18758722917', '宣传一部副部长', 'LEADER', '副部长', '新闻组', ''),
    (12, '徐瑞泽', '24373346', '18368570125', '宣传一部', 'CORE_MEMBER', '成员', '机动组', '新闻组'),
    (13, '张怀远', '24373009', '13520285570', '宣传一部', 'CORE_MEMBER', '成员', '机动组', '专栏组'),
    (14, '赵依楠', '24373306', '18161902362', '宣传一部副部长', 'LEADER', '副部长', '节庆组', ''),
    (15, '庄闽桐', '24371477', '13264455352', '宣传一部', 'CORE_MEMBER', '成员', '专栏组', '节庆组'),
    (16, '陈乙', '23371080', '15255652306', '宣传一部副部长', 'LEADER', '副部长', '机动组', ''),
    (17, '林锋', '23371027', '13976036517', '宣传一部', 'CORE_MEMBER', '成员', '专栏组', '机动组'),
    (18, '黄雨丰', '23373451', '15971867937', '宣传一部', 'CORE_MEMBER', '成员', '机动组', '专栏组'),
    (19, '常文博', '24373402', '18844217099', '宣传一部', 'CORE_MEMBER', '成员', '专栏组', '新闻组'),
    (20, '相思甜', '24373032', '13273172007', '宣传一部', 'CORE_MEMBER', '成员', '节庆组', '机动组'),
    (21, '苑少轩', '24373082', '15236454767', '宣传一部', 'CORE_MEMBER', '成员', '节庆组', '专栏组'),
    (22, '罗旋', '23371393', '18975220578', '宣传一部', 'CORE_MEMBER', '成员', '节庆组', '新闻组'),
    (23, '章彦斌', '24371375', '15852251762', '宣传二部', 'CORE_MEMBER', '成员', '摄影组', ''),
    (24, '郭子豪', '24371265', '13609663959', '宣传二部', 'CORE_MEMBER', '成员', '摄影组', ''),
    (25, '陈思彤', '24373036', '15828106800', '宣传二部', 'CORE_MEMBER', '成员', '设计组', '节庆组'),
    (26, '李柯彤', '24374351', '15235507529', '宣传二部', 'CORE_MEMBER', '成员', '设计组', '专栏组'),
    (27, '李雨萱', '24373480', '13971153305', '宣传二部副部长', 'LEADER', '副部长', '设计组', ''),
    (28, '罗钰萱', '24371095', '18397300197', '宣传二部', 'CORE_MEMBER', '成员', '设计组', '节庆组'),
    (29, '张慧涵', '24375083', '18841420556', '宣传二部', 'CORE_MEMBER', '成员', '设计组', '节庆组'),
    (30, '陈啸霖', '24371039', '18810789121', '宣传二部', 'CORE_MEMBER', '成员', '设计组', '专栏组'),
    (31, '王一诺', '22371572', '15801876722', '宣传二部', 'CORE_MEMBER', '成员', '设计组', '机动组'),
    (32, '何洪然', '24372147', '19881883312', '宣传二部', 'CORE_MEMBER', '成员', '设计组', '新闻组'),
    (33, '周弈涵', '22374151', '13756029467', '宣传二部', 'CORE_MEMBER', '成员', '设计组', '新闻组'),
    (34, '苏德那', '24373014', '18847695869', '宣传二部', 'CORE_MEMBER', '成员', '摄影组', ''),
    (35, '张致远', '24371157', '18701531263', '宣传二部', 'CORE_MEMBER', '成员', '摄影组', ''),
    (36, '刘铭远', '24373434', '13365565544', '宣传二部', 'CORE_MEMBER', '成员', '摄影组', ''),
    (37, '卢诗彦', '24373307', '18801053656', '宣传二部副部长', 'LEADER', '副部长', '摄影组', ''),
    (38, '黄潇', '24373471', '18177737897', '宣传二部副部长', 'LEADER', '副部长', '设计组', ''),
    (39, '朱子奕', '24373126', '13209500769', '宣传二部', 'CORE_MEMBER', '成员', '摄影组', ''),
    (40, '蔡景诞', '24373325', '15361924219', '宣传二部', 'CORE_MEMBER', '成员', '摄影组', '新闻组');

INSERT INTO work_groups (name, organization) VALUES
    ('新闻组', '本科学生会'),
    ('摄影组', '本科学生会'),
    ('设计组', '本科学生会'),
    ('机动组', '本科学生会'),
    ('专栏组', '本科学生会'),
    ('节庆组', '本科学生会')
ON CONFLICT(name) DO UPDATE SET organization = excluded.organization;

UPDATE users
SET name = (SELECT roster.name FROM personnel_roster roster WHERE roster.student_no = users.student_no),
    login_name = student_no,
    phone = (SELECT roster.phone FROM personnel_roster roster WHERE roster.student_no = users.student_no),
    role = (SELECT roster.role FROM personnel_roster roster WHERE roster.student_no = users.student_no),
    post_name = (SELECT roster.department FROM personnel_roster roster WHERE roster.student_no = users.student_no),
    identity_tag = CASE (SELECT roster.role FROM personnel_roster roster WHERE roster.student_no = users.student_no)
        WHEN 'MINISTER' THEN '主席部长' WHEN 'LEADER' THEN '组长' ELSE '骨干' END,
    organization = '本科学生会',
    status = 'ACTIVE'
WHERE student_no IN (SELECT student_no FROM personnel_roster);

INSERT INTO users (
    name, student_no, login_name, password_hash, phone, role, post_name, identity_tag, organization, status
)
SELECT roster.name, roster.student_no, roster.student_no,
       '8d969eef6ecad3c29a3a629280e686cf0c3f5d5a86aff3ca12020c923adc6c92',
       roster.phone, roster.role, roster.department,
       CASE roster.role WHEN 'MINISTER' THEN '主席部长' WHEN 'LEADER' THEN '组长' ELSE '骨干' END,
       '本科学生会', 'ACTIVE'
FROM personnel_roster roster
WHERE NOT EXISTS (SELECT 1 FROM users existing WHERE existing.student_no = roster.student_no)
ORDER BY roster.sort_order;

UPDATE users
SET status = 'INACTIVE'
WHERE organization = '本科学生会'
  AND student_no NOT IN (SELECT student_no FROM personnel_roster);

DELETE FROM managed_groups
WHERE user_id IN (
    SELECT users.id FROM users JOIN personnel_roster ON personnel_roster.student_no = users.student_no
);
DELETE FROM user_groups
WHERE user_id IN (
    SELECT users.id FROM users JOIN personnel_roster ON personnel_roster.student_no = users.student_no
);
DELETE FROM user_menu_permissions
WHERE user_id IN (
    SELECT users.id FROM users JOIN personnel_roster ON personnel_roster.student_no = users.student_no
);

INSERT INTO managed_groups (user_id, group_name, sort_order)
SELECT users.id, roster.group_one, 1
FROM personnel_roster roster
JOIN users ON users.student_no = roster.student_no
WHERE roster.role = 'LEADER' AND roster.group_one <> '';

INSERT INTO user_groups (user_id, group_id)
SELECT users.id, work_groups.id
FROM personnel_roster roster
JOIN users ON users.student_no = roster.student_no
JOIN work_groups ON work_groups.name = roster.group_one
WHERE roster.role = 'CORE_MEMBER' AND roster.group_one <> ''
UNION
SELECT users.id, work_groups.id
FROM personnel_roster roster
JOIN users ON users.student_no = roster.student_no
JOIN work_groups ON work_groups.name = roster.group_two
WHERE roster.role = 'CORE_MEMBER' AND roster.group_two <> '';

INSERT OR REPLACE INTO system_metadata (metadata_key, metadata_value, updated_at)
VALUES ('personnel_roster_version', '2026-08-04-xlsx-v1', CURRENT_TIMESTAMP);

DROP TABLE personnel_roster;
COMMIT;
