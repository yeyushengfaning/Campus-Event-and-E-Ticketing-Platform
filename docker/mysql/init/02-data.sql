-- ============================================================
-- 初始化演示数据（幂等：INSERT IGNORE）
-- 所有演示账号密码均为 123456
-- ============================================================

INSERT IGNORE INTO users (id, username, password_hash, role, status, nickname, student_no, phone, email) VALUES
(1, 'admin', '$2a$10$PMv0GzU0pAXvdNES4b/KG.8QQXLSWU4fQ..dQS9WWNEFJ.jutfZuy', 'ADMIN', 'ACTIVE', '平台运营管理员', NULL, '13800000001', 'admin@campus.edu.cn'),
(2, 'organizer1', '$2a$10$PMv0GzU0pAXvdNES4b/KG.8QQXLSWU4fQ..dQS9WWNEFJ.jutfZuy', 'ORGANIZER', 'ACTIVE', '校团委活动部', NULL, '13800000002', 'org1@campus.edu.cn'),
(3, 'organizer2', '$2a$10$PMv0GzU0pAXvdNES4b/KG.8QQXLSWU4fQ..dQS9WWNEFJ.jutfZuy', 'ORGANIZER', 'ACTIVE', '计算机学院学生会', NULL, '13800000003', 'org2@campus.edu.cn'),
(4, 'verifier1', '$2a$10$PMv0GzU0pAXvdNES4b/KG.8QQXLSWU4fQ..dQS9WWNEFJ.jutfZuy', 'VERIFIER', 'ACTIVE', '核验员小王', NULL, '13800000004', 'verify1@campus.edu.cn'),
(5, 'verifier2', '$2a$10$PMv0GzU0pAXvdNES4b/KG.8QQXLSWU4fQ..dQS9WWNEFJ.jutfZuy', 'VERIFIER', 'ACTIVE', '核验员小李', NULL, '13800000005', 'verify2@campus.edu.cn'),
(6, 'student1', '$2a$10$PMv0GzU0pAXvdNES4b/KG.8QQXLSWU4fQ..dQS9WWNEFJ.jutfZuy', 'PARTICIPANT', 'ACTIVE', '叶蓬', '20240001', '13900000001', 'student1@campus.edu.cn'),
(7, 'student2', '$2a$10$PMv0GzU0pAXvdNES4b/KG.8QQXLSWU4fQ..dQS9WWNEFJ.jutfZuy', 'PARTICIPANT', 'ACTIVE', '李明', '20240002', '13900000002', 'student2@campus.edu.cn'),
(8, 'student3', '$2a$10$PMv0GzU0pAXvdNES4b/KG.8QQXLSWU4fQ..dQS9WWNEFJ.jutfZuy', 'PARTICIPANT', 'ACTIVE', '王芳', '20240003', '13900000003', 'student3@campus.edu.cn'),
(9, 'student4', '$2a$10$PMv0GzU0pAXvdNES4b/KG.8QQXLSWU4fQ..dQS9WWNEFJ.jutfZuy', 'PARTICIPANT', 'ACTIVE', '张伟', '20240004', '13900000004', 'student4@campus.edu.cn'),
(10, 'student5', '$2a$10$PMv0GzU0pAXvdNES4b/KG.8QQXLSWU4fQ..dQS9WWNEFJ.jutfZuy', 'PARTICIPANT', 'ACTIVE', '陈静', '20240005', '13900000005', 'student5@campus.edu.cn');

INSERT IGNORE INTO organizer_profiles (id, user_id, org_name, contact, description) VALUES
(1, 2, '校团委活动部', '王老师 023-88880001', '负责全校大型文艺演出与讲座的统筹组织'),
(2, 3, '计算机学院学生会', '李同学 023-88880002', '负责学院学科竞赛、技术讲座与社团活动');

INSERT IGNORE INTO venues (id, name, location, capacity, status) VALUES
(1, '大学生活动中心主礼堂', '大学城校区学生活动中心 1 楼', 600, 'ACTIVE'),
(2, '校体育馆', '大学城校区体育馆', 1200, 'ACTIVE'),
(3, '学术报告厅', '图书馆 2 楼学术报告厅', 260, 'ACTIVE'),
(4, '学生活动中心多功能厅', '学生活动中心 3 楼', 180, 'ACTIVE');

INSERT IGNORE INTO events (id, title, category, tags, location, organizer_id, cover_url, description, notice, status, reviewed_by, reviewed_at, published_at) VALUES
(1, '校园歌手大赛决赛', '演出', '音乐,演出,决赛', '大学生活动中心主礼堂', 2, NULL,
 '一年一度的校园歌手大赛决赛，20 位校园唱将同台竞技，现场设有观众投票与抽奖环节。',
 '请提前 30 分钟凭电子票入场，演出开始后禁止入场；严禁携带饮料与危险物品。', 'PUBLISHED', 1, '2026-12-10 10:00:00', '2026-12-10 10:00:00'),
(2, 'Java 后端开发实战讲座', '讲座', 'Java,后端,Spring,就业', '学术报告厅', 2, NULL,
 '面向大三、大四学生的 Java 后端开发实战分享，覆盖 Spring Boot 分层设计、事务控制、缓存与求职准备。',
 '讲座免费参加，请提前 10 分钟入场签到；现场可领取学习资料。', 'PUBLISHED', 1, '2026-12-11 09:00:00', '2026-12-11 09:00:00'),
(3, '程序设计竞赛校内选拔赛', '竞赛', '算法,竞赛,ACM', '校体育馆', 3, NULL,
 '一年一度的程序设计竞赛校内选拔赛，采用 ACM 赛制，优胜者将代表学校参加省赛。',
 '请携带学生证与电子票，于开赛前 20 分钟完成检录；竞赛期间不得使用手机。', 'PUBLISHED', 1, '2026-12-12 14:00:00', '2026-12-12 14:00:00'),
(4, '社团招新嘉年华', '社团', '招新,社团,嘉年华', '学生活动中心多功能厅', 3, NULL,
 '全校 60 余个学生社团集中招新，现场设有社团风采展示与互动体验区。',
 '活动免费开放，请文明有序参与。', 'PENDING_REVIEW', NULL, NULL, NULL),
(5, 'AI 前沿技术分享会', '讲座', 'AI,大模型,前沿', '大学生活动中心主礼堂', 2, NULL,
 '邀请企业专家与学院老师分享大模型应用开发、Agent 与智能体工具调用的最新实践。',
 '免费预约，请提前 15 分钟入场。', 'PUBLISHED', 1, '2026-12-15 16:00:00', '2026-12-15 16:00:00');

INSERT IGNORE INTO event_sessions (id, event_id, venue_id, start_time, end_time, registration_deadline, status) VALUES
(1, 1, 1, '2026-12-26 19:00:00', '2026-12-26 21:00:00', '2026-12-26 12:00:00', 'ACTIVE'),
(2, 1, 1, '2026-12-27 19:00:00', '2026-12-27 21:00:00', '2026-12-27 12:00:00', 'ACTIVE'),
(3, 2, 3, '2026-12-24 14:00:00', '2026-12-24 16:00:00', '2026-12-24 10:00:00', 'ACTIVE'),
(4, 2, 4, '2026-12-24 16:30:00', '2026-12-24 18:00:00', '2026-12-24 12:00:00', 'ACTIVE'),
(5, 3, 2, '2026-12-24 14:30:00', '2026-12-24 17:00:00', '2026-12-24 09:00:00', 'ACTIVE'),
(6, 5, 1, '2027-01-05 14:00:00', '2027-01-05 16:00:00', '2027-01-05 09:00:00', 'ACTIVE'),
(7, 4, 4, '2027-01-10 10:00:00', '2027-01-10 12:00:00', '2027-01-09 18:00:00', 'ACTIVE');

INSERT IGNORE INTO ticket_types (id, session_id, name, kind, price, total_quota, remaining_quota, max_per_user, status, version) VALUES
(1, 1, '决赛免费观众票', 'FREE', 0.00, 100, 99, 2, 'ACTIVE', 0),
(2, 1, 'VIP 前排付费票', 'PAID', 39.00, 20, 20, 1, 'ACTIVE', 0),
(3, 2, '加场免费观众票', 'FREE', 0.00, 80, 80, 2, 'ACTIVE', 0),
(4, 3, '讲座免费票', 'FREE', 0.00, 150, 149, 2, 'ACTIVE', 0),
(5, 3, '午餐交流票', 'PAID', 15.00, 30, 30, 1, 'ACTIVE', 0),
(6, 5, '参赛免费票', 'FREE', 0.00, 50, 50, 1, 'ACTIVE', 0),
(7, 5, '观摩票', 'FREE', 0.00, 200, 200, 2, 'ACTIVE', 0),
(8, 6, '分享会免费票', 'FREE', 0.00, 120, 120, 2, 'ACTIVE', 0),
(9, 7, '招新嘉年华免费票', 'FREE', 0.00, 200, 200, 2, 'ACTIVE', 0);

INSERT IGNORE INTO staff_assignments (id, verifier_id, session_id, assigned_by) VALUES
(1, 4, 1, 1),
(2, 4, 3, 1),
(3, 4, 5, 1),
(4, 5, 2, 1),
(5, 5, 7, 1);

INSERT IGNORE INTO registrations (id, registration_no, user_id, event_id, session_id, ticket_type_id, status, order_id, idempotency_key, created_at) VALUES
(1, 'REG20261219000001', 6, 1, 1, 1, 'CONFIRMED', NULL, NULL, '2026-12-18 10:00:00'),
(2, 'REG20261219000002', 7, 2, 3, 4, 'CONFIRMED', NULL, NULL, '2026-12-18 11:00:00');

INSERT IGNORE INTO tickets (id, ticket_no, registration_id, event_id, session_id, user_id, ticket_type_id, status, created_at) VALUES
(1, 'TK26121800000001', 1, 1, 1, 6, 1, 'VALID', '2026-12-18 10:00:00'),
(2, 'TK26121800000002', 2, 2, 3, 7, 4, 'VALID', '2026-12-18 11:00:00');

INSERT IGNORE INTO notifications (id, user_id, type, title, content, biz_id, is_read, created_at) VALUES
(1, 6, 'REGISTRATION_SUCCESS', '报名成功', '你已成功报名「校园歌手大赛决赛」场次 1 的「决赛免费观众票」，电子票号 TK26121800000001，请按时到场。', 1, 0, '2026-12-18 10:00:00'),
(2, 7, 'REGISTRATION_SUCCESS', '报名成功', '你已成功报名「Java 后端开发实战讲座」场次 3 的「讲座免费票」，电子票号 TK26121800000002，请按时到场。', 2, 1, '2026-12-18 11:00:00');
