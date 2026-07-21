DELETE FROM managed_groups;
DELETE FROM user_groups;
DELETE FROM users;
DELETE FROM work_groups;

INSERT INTO work_groups (id, name, organization) VALUES
    (1, '新闻组', '本科学生会'),
    (2, '摄影组', '本科学生会'),
    (6, '设计组', '本科学生会');

INSERT INTO users (id, name, student_no, login_name, password_hash, phone, role, post_name, identity_tag, organization, status) VALUES
    (1, '演示辅导员', 'DEMO0001', 'DEMO0001', '8d969eef6ecad3c29a3a629280e686cf0c3f5d5a86aff3ca12020c923adc6c92', '13800000001', 'COUNSELOR', '辅导员', '辅导员', '学院学生工作', 'ACTIVE'),
    (2, '演示主席', 'DEMO0002', 'DEMO0002', '8d969eef6ecad3c29a3a629280e686cf0c3f5d5a86aff3ca12020c923adc6c92', '13800000002', 'MINISTER', '本科学生会主席', '主席', '本科学生会', 'ACTIVE'),
    (5, '演示组长01', 'DEMO0005', 'DEMO0005', '8d969eef6ecad3c29a3a629280e686cf0c3f5d5a86aff3ca12020c923adc6c92', '13800000005', 'LEADER', '宣传组长', '组长', '本科学生会', 'ACTIVE'),
    (6, '演示成员01', 'DEMO0006', 'DEMO0006', '8d969eef6ecad3c29a3a629280e686cf0c3f5d5a86aff3ca12020c923adc6c92', '13800000006', 'CORE_MEMBER', '骨干', '骨干', '本科学生会', 'ACTIVE'),
    (14, '演示成员02', 'DEMO0014', 'DEMO0014', '8d969eef6ecad3c29a3a629280e686cf0c3f5d5a86aff3ca12020c923adc6c92', '13800000014', 'CORE_MEMBER', '骨干', '骨干', '本科学生会', 'ACTIVE');

INSERT INTO managed_groups (user_id, group_name, sort_order) VALUES
    (1, '本科学生会', 1),
    (2, '新闻组', 1),
    (2, '摄影组', 2),
    (2, '设计组', 3),
    (5, '新闻组', 1),
    (5, '摄影组', 2),
    (5, '设计组', 3);

INSERT INTO user_groups (user_id, group_id) VALUES
    (5, 1),
    (5, 2),
    (5, 6),
    (6, 1),
    (6, 2),
    (14, 1),
    (14, 6);
