-- ============================================================
-- 校园大型活动报名与电子票务平台 建表脚本（MySQL 8.0）
-- ============================================================

CREATE TABLE IF NOT EXISTS users (
  id BIGINT NOT NULL AUTO_INCREMENT,
  username VARCHAR(50) NOT NULL,
  password_hash VARCHAR(100) NOT NULL,
  role VARCHAR(20) NOT NULL DEFAULT 'PARTICIPANT',
  status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
  nickname VARCHAR(50) DEFAULT NULL,
  student_no VARCHAR(30) DEFAULT NULL,
  phone VARCHAR(20) DEFAULT NULL,
  email VARCHAR(100) DEFAULT NULL,
  avatar_url VARCHAR(255) DEFAULT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_users_username (username),
  UNIQUE KEY uk_users_student_no (student_no),
  KEY idx_users_role (role)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户表';

CREATE TABLE IF NOT EXISTS organizer_profiles (
  id BIGINT NOT NULL AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  org_name VARCHAR(100) NOT NULL,
  contact VARCHAR(100) DEFAULT NULL,
  description VARCHAR(500) DEFAULT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_org_profile_user (user_id),
  CONSTRAINT fk_org_profile_user FOREIGN KEY (user_id) REFERENCES users (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='组织者资料表';

CREATE TABLE IF NOT EXISTS venues (
  id BIGINT NOT NULL AUTO_INCREMENT,
  name VARCHAR(100) NOT NULL,
  location VARCHAR(200) DEFAULT NULL,
  capacity INT NOT NULL DEFAULT 0,
  status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_venues_name (name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='场地表';

CREATE TABLE IF NOT EXISTS events (
  id BIGINT NOT NULL AUTO_INCREMENT,
  title VARCHAR(150) NOT NULL,
  category VARCHAR(50) NOT NULL,
  tags VARCHAR(255) DEFAULT NULL,
  location VARCHAR(200) DEFAULT NULL,
  organizer_id BIGINT NOT NULL,
  cover_url VARCHAR(255) DEFAULT NULL,
  description TEXT,
  notice TEXT,
  status VARCHAR(30) NOT NULL DEFAULT 'PENDING_REVIEW',
  reject_reason VARCHAR(500) DEFAULT NULL,
  reviewed_by BIGINT DEFAULT NULL,
  reviewed_at DATETIME DEFAULT NULL,
  published_at DATETIME DEFAULT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_events_status_category (status, category),
  KEY idx_events_organizer (organizer_id),
  KEY idx_events_status_created (status, created_at),
  CONSTRAINT fk_events_organizer FOREIGN KEY (organizer_id) REFERENCES users (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='活动表';

CREATE TABLE IF NOT EXISTS event_sessions (
  id BIGINT NOT NULL AUTO_INCREMENT,
  event_id BIGINT NOT NULL,
  venue_id BIGINT DEFAULT NULL,
  start_time DATETIME NOT NULL,
  end_time DATETIME NOT NULL,
  registration_deadline DATETIME NOT NULL,
  status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_sessions_event (event_id),
  KEY idx_sessions_start (start_time),
  KEY idx_sessions_venue_time (venue_id, start_time, end_time),
  CONSTRAINT fk_sessions_event FOREIGN KEY (event_id) REFERENCES events (id),
  CONSTRAINT fk_sessions_venue FOREIGN KEY (venue_id) REFERENCES venues (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='活动场次表';

CREATE TABLE IF NOT EXISTS ticket_types (
  id BIGINT NOT NULL AUTO_INCREMENT,
  session_id BIGINT NOT NULL,
  name VARCHAR(100) NOT NULL,
  kind VARCHAR(10) NOT NULL DEFAULT 'FREE',
  price DECIMAL(10,2) NOT NULL DEFAULT 0.00,
  total_quota INT NOT NULL,
  remaining_quota INT NOT NULL,
  max_per_user INT NOT NULL DEFAULT 1,
  status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
  version INT NOT NULL DEFAULT 0,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_ticket_types_session (session_id),
  CONSTRAINT fk_ticket_types_session FOREIGN KEY (session_id) REFERENCES event_sessions (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='票种与库存表';

CREATE TABLE IF NOT EXISTS ticket_inventory_audits (
  id BIGINT NOT NULL AUTO_INCREMENT,
  ticket_type_id BIGINT NOT NULL,
  old_total_quota INT NOT NULL,
  new_total_quota INT NOT NULL,
  reason VARCHAR(255) DEFAULT NULL,
  operator_id BIGINT NOT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_inv_audit_ticket_type (ticket_type_id),
  CONSTRAINT fk_inv_audit_ticket_type FOREIGN KEY (ticket_type_id) REFERENCES ticket_types (id),
  CONSTRAINT fk_inv_audit_operator FOREIGN KEY (operator_id) REFERENCES users (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='票种名额变更审计表';

CREATE TABLE IF NOT EXISTS staff_assignments (
  id BIGINT NOT NULL AUTO_INCREMENT,
  verifier_id BIGINT NOT NULL,
  session_id BIGINT NOT NULL,
  assigned_by BIGINT DEFAULT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_staff_verifier_session (verifier_id, session_id),
  KEY idx_staff_session (session_id),
  CONSTRAINT fk_staff_verifier FOREIGN KEY (verifier_id) REFERENCES users (id),
  CONSTRAINT fk_staff_session FOREIGN KEY (session_id) REFERENCES event_sessions (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='核验人员分配表';

CREATE TABLE IF NOT EXISTS registrations (
  id BIGINT NOT NULL AUTO_INCREMENT,
  registration_no VARCHAR(40) NOT NULL,
  user_id BIGINT NOT NULL,
  event_id BIGINT NOT NULL,
  session_id BIGINT NOT NULL,
  ticket_type_id BIGINT NOT NULL,
  status VARCHAR(30) NOT NULL,
  order_id BIGINT DEFAULT NULL,
  idempotency_key VARCHAR(100) DEFAULT NULL,
  cancelled_at DATETIME DEFAULT NULL,
  active_mark TINYINT GENERATED ALWAYS AS (CASE WHEN status IN ('PENDING_PAYMENT','CONFIRMED') THEN 1 ELSE NULL END) STORED,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_reg_no (registration_no),
  UNIQUE KEY uk_reg_idempotency (idempotency_key),
  UNIQUE KEY uk_reg_active (user_id, session_id, ticket_type_id, active_mark),
  KEY idx_reg_user (user_id, status),
  KEY idx_reg_event (event_id, status),
  KEY idx_reg_session (session_id, status),
  CONSTRAINT fk_reg_user FOREIGN KEY (user_id) REFERENCES users (id),
  CONSTRAINT fk_reg_event FOREIGN KEY (event_id) REFERENCES events (id),
  CONSTRAINT fk_reg_session FOREIGN KEY (session_id) REFERENCES event_sessions (id),
  CONSTRAINT fk_reg_ticket_type FOREIGN KEY (ticket_type_id) REFERENCES ticket_types (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='报名记录表';

CREATE TABLE IF NOT EXISTS orders (
  id BIGINT NOT NULL AUTO_INCREMENT,
  order_no VARCHAR(40) NOT NULL,
  user_id BIGINT NOT NULL,
  registration_id BIGINT NOT NULL,
  ticket_type_id BIGINT NOT NULL,
  amount DECIMAL(10,2) NOT NULL,
  status VARCHAR(30) NOT NULL DEFAULT 'PENDING_PAYMENT',
  expire_at DATETIME NOT NULL,
  paid_at DATETIME DEFAULT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_order_no (order_no),
  UNIQUE KEY uk_order_registration (registration_id),
  KEY idx_orders_user (user_id, status),
  KEY idx_orders_status_expire (status, expire_at),
  CONSTRAINT fk_orders_registration FOREIGN KEY (registration_id) REFERENCES registrations (id),
  CONSTRAINT fk_orders_ticket_type FOREIGN KEY (ticket_type_id) REFERENCES ticket_types (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='付费订单表';

CREATE TABLE IF NOT EXISTS payment_records (
  id BIGINT NOT NULL AUTO_INCREMENT,
  payment_no VARCHAR(50) NOT NULL,
  order_id BIGINT NOT NULL,
  idempotency_key VARCHAR(100) NOT NULL,
  amount DECIMAL(10,2) NOT NULL,
  status VARCHAR(20) NOT NULL DEFAULT 'SUCCESS',
  paid_at DATETIME NOT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_payment_no (payment_no),
  UNIQUE KEY uk_payment_idempotency (idempotency_key),
  KEY idx_payment_order (order_id),
  CONSTRAINT fk_payment_order FOREIGN KEY (order_id) REFERENCES orders (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='支付流水表';

CREATE TABLE IF NOT EXISTS tickets (
  id BIGINT NOT NULL AUTO_INCREMENT,
  ticket_no VARCHAR(40) NOT NULL,
  registration_id BIGINT NOT NULL,
  event_id BIGINT NOT NULL,
  session_id BIGINT NOT NULL,
  user_id BIGINT NOT NULL,
  ticket_type_id BIGINT NOT NULL,
  status VARCHAR(20) NOT NULL DEFAULT 'VALID',
  checked_in_at DATETIME DEFAULT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_ticket_no (ticket_no),
  UNIQUE KEY uk_ticket_registration (registration_id),
  KEY idx_tickets_user (user_id),
  KEY idx_tickets_session (session_id, status),
  CONSTRAINT fk_tickets_registration FOREIGN KEY (registration_id) REFERENCES registrations (id),
  CONSTRAINT fk_tickets_session FOREIGN KEY (session_id) REFERENCES event_sessions (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='电子票表';

CREATE TABLE IF NOT EXISTS refunds (
  id BIGINT NOT NULL AUTO_INCREMENT,
  refund_no VARCHAR(50) NOT NULL,
  order_id BIGINT DEFAULT NULL,
  registration_id BIGINT NOT NULL,
  user_id BIGINT NOT NULL,
  amount DECIMAL(10,2) NOT NULL DEFAULT 0.00,
  reason VARCHAR(255) DEFAULT NULL,
  status VARCHAR(20) NOT NULL DEFAULT 'SUCCESS',
  processed_at DATETIME NOT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_refund_no (refund_no),
  KEY idx_refund_registration (registration_id),
  CONSTRAINT fk_refund_registration FOREIGN KEY (registration_id) REFERENCES registrations (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='退票退款记录表';

CREATE TABLE IF NOT EXISTS checkin_records (
  id BIGINT NOT NULL AUTO_INCREMENT,
  ticket_id BIGINT NOT NULL,
  ticket_no VARCHAR(40) NOT NULL,
  event_id BIGINT NOT NULL,
  session_id BIGINT NOT NULL,
  verifier_id BIGINT NOT NULL,
  device_info VARCHAR(255) DEFAULT NULL,
  checked_in_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_checkin_ticket (ticket_id),
  KEY idx_checkin_session (session_id),
  KEY idx_checkin_verifier (verifier_id),
  CONSTRAINT fk_checkin_ticket FOREIGN KEY (ticket_id) REFERENCES tickets (id),
  CONSTRAINT fk_checkin_session FOREIGN KEY (session_id) REFERENCES event_sessions (id),
  CONSTRAINT fk_checkin_verifier FOREIGN KEY (verifier_id) REFERENCES users (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='核验记录表';

CREATE TABLE IF NOT EXISTS waitlist_entries (
  id BIGINT NOT NULL AUTO_INCREMENT,
  session_id BIGINT NOT NULL,
  ticket_type_id BIGINT NOT NULL,
  user_id BIGINT NOT NULL,
  registration_id BIGINT DEFAULT NULL,
  status VARCHAR(20) NOT NULL DEFAULT 'WAITING',
  notified_at DATETIME DEFAULT NULL,
  waiting_mark TINYINT GENERATED ALWAYS AS (CASE WHEN status IN ('WAITING','NOTIFIED') THEN 1 ELSE NULL END) STORED,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_waitlist_active (ticket_type_id, user_id, waiting_mark),
  KEY idx_waitlist_queue (ticket_type_id, status, id),
  CONSTRAINT fk_waitlist_session FOREIGN KEY (session_id) REFERENCES event_sessions (id),
  CONSTRAINT fk_waitlist_ticket_type FOREIGN KEY (ticket_type_id) REFERENCES ticket_types (id),
  CONSTRAINT fk_waitlist_user FOREIGN KEY (user_id) REFERENCES users (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='候补队列表';

CREATE TABLE IF NOT EXISTS notifications (
  id BIGINT NOT NULL AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  type VARCHAR(30) NOT NULL,
  title VARCHAR(150) NOT NULL,
  content VARCHAR(1000) NOT NULL,
  biz_id BIGINT DEFAULT NULL,
  is_read TINYINT NOT NULL DEFAULT 0,
  read_at DATETIME DEFAULT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_notifications_user (user_id, is_read),
  KEY idx_notifications_user_created (user_id, created_at),
  CONSTRAINT fk_notifications_user FOREIGN KEY (user_id) REFERENCES users (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='站内通知表';

CREATE TABLE IF NOT EXISTS agent_conversations (
  id BIGINT NOT NULL AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  title VARCHAR(150) NOT NULL DEFAULT '新对话',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_agent_conv_user (user_id, updated_at),
  CONSTRAINT fk_agent_conv_user FOREIGN KEY (user_id) REFERENCES users (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='智能体会话表';

CREATE TABLE IF NOT EXISTS agent_messages (
  id BIGINT NOT NULL AUTO_INCREMENT,
  conversation_id BIGINT NOT NULL,
  role VARCHAR(20) NOT NULL,
  content TEXT NOT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_agent_msg_conv (conversation_id, id),
  CONSTRAINT fk_agent_msg_conv FOREIGN KEY (conversation_id) REFERENCES agent_conversations (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='智能体消息表';

CREATE TABLE IF NOT EXISTS agent_tool_logs (
  id BIGINT NOT NULL AUTO_INCREMENT,
  conversation_id BIGINT DEFAULT NULL,
  user_id BIGINT NOT NULL,
  tool_name VARCHAR(80) NOT NULL,
  arguments_summary VARCHAR(1000) DEFAULT NULL,
  result_summary VARCHAR(2000) DEFAULT NULL,
  success TINYINT NOT NULL DEFAULT 1,
  duration_ms BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_agent_tool_conv (conversation_id),
  KEY idx_agent_tool_user (user_id, created_at),
  CONSTRAINT fk_agent_tool_user FOREIGN KEY (user_id) REFERENCES users (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='智能体工具调用日志表';

CREATE TABLE IF NOT EXISTS agent_pending_actions (
  id BIGINT NOT NULL AUTO_INCREMENT,
  conversation_id BIGINT DEFAULT NULL,
  user_id BIGINT NOT NULL,
  event_id BIGINT NOT NULL,
  session_id BIGINT NOT NULL,
  ticket_type_id BIGINT NOT NULL,
  summary_json TEXT NOT NULL,
  status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
  registration_id BIGINT DEFAULT NULL,
  expires_at DATETIME NOT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_pending_user (user_id, status),
  KEY idx_pending_conversation (conversation_id),
  CONSTRAINT fk_pending_user FOREIGN KEY (user_id) REFERENCES users (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='智能体待确认报名操作表';
