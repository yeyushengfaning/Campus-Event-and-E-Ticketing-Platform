# API 接口文档 与 AI 工具清单

> 服务地址：`http://localhost:8080`；前端开发服务器 `http://127.0.0.1:5173`（Vite 将 `/api`、`/uploads` 代理至 8080）
>
> 在线文档：Knife4j `http://localhost:8080/doc.html`；OpenAPI JSON `http://localhost:8080/v3/api-docs`

---

## 1. 通用约定

### 1.1 统一响应体

除 CSV 导出与 SSE 流式接口外，所有接口返回：

```json
{
  "code": 0,
  "message": "success",
  "data": {}
}
```

- `code = 0` 表示成功；非 0 为业务错误码或 HTTP 语义错误码（见第 8 节）；
- 分页数据统一为 `{ "records": [], "total": 0, "current": 1, "size": 10 }`；
- 日期时间格式为 ISO-8601 本地时间（如 `2026-12-20T19:00:00`）；日期参数为 `yyyy-MM-dd`。

### 1.2 认证

- 登录 / 注册成功返回 JWT，后续请求头携带：`Authorization: Bearer <token>`；
- 未登录或令牌失效返回 HTTP 401，统一响应 `{"code":401,...}`；无权限返回 HTTP 403，`{"code":403,...}`；
- **公开接口（无需登录）**：`POST /api/auth/register`、`POST /api/auth/login`、`GET /api/events`、`GET /api/events/categories`、`GET /api/events/{id}`、`/uploads/**`、`/error`、OpenAPI/Knife4j 路径；
- 其余接口均需登录，并按角色限制（`PARTICIPANT` / `ORGANIZER` / `VERIFIER` / `ADMIN`）。

### 1.3 通用错误码

| 码 | 含义 | 码 | 含义 |
| --- | --- | --- | --- |
| `0` | 成功 | `400` | 请求参数错误 / 参数校验失败（HTTP 400） |
| `401` | 未登录或登录已过期 | `403` | 无权执行该操作 / 角色不匹配 |
| `404` | 资源不存在（含访问他人资源） | `409` | 业务状态冲突（HTTP 409） |
| `500` | 服务器内部错误 | `1001` | 名额已满，可加入候补队列 |
| `1002` | 已报名该场次，请勿重复报名 | `1003` | 与已报名场次时间冲突（`data` 含冲突信息） |
| `1004` | 超过该票种每人限购数量 | `1005` | 报名已截止 |
| `1006` | 该票已核验，不能重复入场（`data.firstCheckedInAt` 为首次核验时间） | `1007` | 无效票或票码校验失败（含已退票/作废） |
| `1008` | 非本场次门票（`data` 含实际所属活动与场次时间） | `1009` | 订单已过期 |
| `1010` | 订单已支付，请勿重复支付 | `1011` | 当前状态不可退票 |
| `1012` | 当前状态不可取消 | `1013` | 活动不存在或未发布 |
| `1014` | 名额设置不合法（缩减后小于已占用名额等） | `1015` | 该场地在所选时间段已被占用 |
| `1016` | 当前尚有余票，无需候补 | `1017` | 已在候补队列中 |
| `1018` | 确认操作已过期，请重新发起 | `1019` | 该确认已处理，请勿重复提交 |
| `1100` | AI 服务未配置（缺少 `DEEPSEEK_API_KEY`） | `1101` | AI 服务调用失败，请稍后重试 |
| `1200` | 文件类型或大小不符合要求 | | |

---

## 2. 认证与个人资料（`/api/auth`）

| 方法 | 路径 | 权限 | 说明 |
| --- | --- | --- | --- |
| POST | `/api/auth/register` | 公开 | 注册参与者账号（**只能创建 `PARTICIPANT`**，传入 `role` 会被忽略/拒绝） |
| POST | `/api/auth/login` | 公开 | 用户名密码登录，返回 JWT 与用户信息 |
| POST | `/api/auth/logout` | 登录 | 退出登录（前端清除令牌） |
| GET | `/api/auth/me` | 登录 | 当前登录用户信息 |
| PUT | `/api/auth/profile` | 登录 | 修改昵称、学号、手机、邮箱、头像地址 |
| POST | `/api/auth/avatar` | 登录 | 上传头像（`multipart/form-data`，字段名 `file`） |

**注册请求**：`{ "username": "student6", "password": "123456", "nickname": "小明", "studentNo": "2024000001", "phone": "13900001111", "email": "s6@campus.edu.cn" }`

**登录请求**：`{ "username": "student1", "password": "123456" }`

**登录响应 `data`**：

```json
{
  "token": "eyJhbGciOiJIUzI1NiIs...",
  "user": {
    "id": 6, "username": "student1", "role": "PARTICIPANT", "status": "ACTIVE",
    "nickname": "张同学", "studentNo": "2024000001", "phone": "13900001111",
    "email": "student1@campus.edu.cn", "avatarUrl": null, "orgName": null,
    "createdAt": "2026-12-18T09:00:00"
  }
}
```

**修改资料请求**：`{ "nickname": "新昵称", "phone": "13900002222", "email": "new@campus.edu.cn", "studentNo": "2024000001", "avatarUrl": "/uploads/xxx.png" }`

---

## 3. 活动发现与公开接口（`/api`）

| 方法 | 路径 | 权限 | 说明 |
| --- | --- | --- | --- |
| GET | `/api/events` | 公开 | 分页检索已发布活动 |
| GET | `/api/events/categories` | 公开 | 已发布活动的分类列表 |
| GET | `/api/events/{id}` | 公开 | 已发布活动详情（含场次、场地、票种与实时余量；未发布返回 `1013`） |
| GET | `/api/venues` | 登录 | 场地列表（默认仅启用场地；`activeOnly=false` 含停用，仅组织者/管理员使用） |

**`GET /api/events` 查询参数**

| 参数 | 类型 | 说明 |
| --- | --- | --- |
| `keyword` | string | 匹配标题、简介、地点、标签 |
| `category` | string | 分类（如 讲座、演出、竞赛、社团） |
| `tag` | string | 标签关键词 |
| `dateFrom` / `dateTo` | `yyyy-MM-dd` | 按场次开始日期范围筛选 |
| `page` / `size` | int | 默认 1 / 10（服务端有上限保护） |

**响应记录 `EventListItem`**：`id, title, category, tags, location, organizerId, organizerName, organizerOrgName, coverUrl, description, status, rejectReason, earliestStart, latestEnd, minPrice, totalQuota, remainingQuota, sessionCount, createdAt`

**活动详情 `EventDetailView` 要点**：

```json
{
  "id": 1, "title": "校园歌手大赛决赛", "category": "演出", "tags": "音乐,比赛,校园",
  "location": "大学生活动中心主礼堂", "organizerId": 2, "organizerName": "校团委活动部",
  "organizerOrgName": "校团委活动部", "organizerContact": "023-88000001",
  "coverUrl": null, "description": "...", "notice": "...", "status": "PUBLISHED",
  "sessions": [
    {
      "id": 1, "eventId": 1, "venueId": 1, "venueName": "大学生活动中心主礼堂",
      "venueLocation": "大学城校区", "venueCapacity": 600,
      "startTime": "2026-12-28T19:00:00", "endTime": "2026-12-28T21:00:00",
      "registrationDeadline": "2026-12-28T17:00:00", "status": "ACTIVE",
      "ticketTypes": [
        { "id": 1, "sessionId": 1, "name": "决赛免费观众票", "kind": "FREE", "price": 0.00,
          "totalQuota": 100, "remainingQuota": 99, "maxPerUser": 2, "status": "ACTIVE" }
      ]
    }
  ]
}
```

---

## 4. 报名、订单与候补（参与者，`/api`）

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | `/api/registrations` | 提交报名：免费票直接 `CONFIRMED` 并出票；付费票生成 `PENDING_PAYMENT` 订单并锁定名额 |
| GET | `/api/registrations/my` | 我的报名分页列表（`status` 可选：`PENDING_PAYMENT`/`CONFIRMED`/`CANCELLED`/`WAITLISTED`/`EXPIRED`/`REFUNDED`；`page`/`size`） |
| GET | `/api/registrations/{id}` | 我的报名详情（含二维码、订单、候补信息；非本人返回 `404`） |
| POST | `/api/registrations/{id}/cancel` | 取消报名（未核验且未开场的免费票 / 待支付订单） |
| POST | `/api/registrations/{id}/refund` | 申请退票（未核验且未开场的已支付付费票），请求体 `{ "reason": "行程冲突" }` 可省略 |
| POST | `/api/orders/{orderNo}/pay` | 模拟支付，请求体 `{ "idempotencyKey": "pay-xxx" }` 可省略 |
| POST | `/api/waitlist` | 名额已满时加入候补 |
| POST | `/api/waitlist/{id}/cancel` | 取消候补（`id` 为候补记录 ID，可在报名视图 `waitlistId` 获取） |

**报名请求 `POST /api/registrations`**

```json
{ "sessionId": 1, "ticketTypeId": 1, "idempotencyKey": "reg-lx3k9a-8f2c1d" }
```

**报名响应 `RegisterResult`**

| 字段 | 说明 |
| --- | --- |
| `registrationId` / `registrationNo` / `status` | 报名 ID、报名号、状态（`CONFIRMED` 或 `PENDING_PAYMENT` 或 `WAITLISTED`） |
| `ticketNo` / `qrContent` / `qrImageBase64` | 免费票：电子票号、二维码内容、二维码 PNG 的 Base64（`data:image/png;base64,...`） |
| `orderNo` / `orderStatus` / `orderAmount` / `orderExpireAt` | 付费票：订单号、订单状态、应付金额、支付截止时间 |
| `message` | 提示信息 |

**报名视图 `RegistrationView` 附加字段**：`eventId/eventTitle/eventCategory/eventCoverUrl`、`sessionId/venueName/venueLocation/startTime/endTime`、`ticketTypeId/ticketTypeName/kind/price`、`orderNo/orderStatus/orderAmount/orderExpireAt`、`ticketId/ticketNo/ticketStatus/checkedInAt`、`qrContent/qrImageBase64`、`waitlistId`（候补中时返回候补记录 ID）、`cancellable`、`refundable`、`createdAt`。

**支付响应 `PayResult`**：`{ "orderNo": "...", "status": "PAID", "paymentNo": "PAY...", "ticketNo": "TK...", "qrContent": "...", "qrImageBase64": "...", "message": "..." }`

**退票响应 `RefundResult`**：`{ "refundNo": "RF...", "orderNo": "ORD...", "amount": 39.00, "status": "REFUNDED", "message": "..." }`

**候补请求与响应**：

```json
// 请求 POST /api/waitlist
{ "sessionId": 2, "ticketTypeId": 6 }

// 响应 data (WaitlistResult)
{ "waitlistId": 3, "registrationId": 12, "ticketTypeId": 6, "position": 1, "status": "WAITING", "message": "已加入候补队列，当前排在第 1 位" }
```

---

## 5. 消息通知（登录用户，`/api/notifications`）

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/api/notifications` | 分页消息列表，参数 `unreadOnly`（默认 false）、`page`、`size` |
| GET | `/api/notifications/unread-count` | 未读数量 `{ "count": 1 }` |
| POST | `/api/notifications/{id}/read` | 标记单条已读（非本人消息返回 `404`） |
| POST | `/api/notifications/read-all` | 全部标为已读，返回 `{ "updated": n }` |

**消息类型 `type`**：`REGISTRATION_SUCCESS`、`REGISTRATION_CANCELLED`、`WAITLIST_JOINED`、`WAITLIST_AVAILABLE`、`PAYMENT_SUCCESS`、`REFUND_SUCCESS`、`EVENT_CHANGED`、`EVENT_REMINDER`。

**消息视图 `NotificationView`**：`id, type, title, content, bizId, read, readAt, createdAt`。

---

## 6. 核验员（`/api/verifier`，需 `VERIFIER` 角色）

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/api/verifier/sessions` | 查询被分配至当前核验员的场次及核验进度（`confirmedCount`、`checkedInCount`） |
| POST | `/api/verifier/checkin` | 扫码或手动票号核验电子票 |

**核验请求 `CheckinRequest`**

```json
{
  "sessionId": 1,
  "qrContent": "CAMPUS-TICKET:TK26121800000001.9f3c...",
  "ticketNo": null,
  "deviceInfo": "web-camera Mozilla/5.0 ..."
}
```

- `qrContent` 与 `ticketNo` 至少提供一个；二维码内容格式为 `CAMPUS-TICKET:{ticketNo}.{Base64URL(HMAC-SHA256(ticketNo, app.qr.secret))}`；
- `deviceInfo` 最长 255 字符（服务端截断至 250 保存）。

**核验响应 `CheckinResult`**

```json
{
  "result": "SUCCESS",
  "message": "核验成功，请入场",
  "ticketNo": "TK26121800000001",
  "ticketId": 1,
  "eventId": 1,
  "eventTitle": "校园歌手大赛决赛",
  "sessionId": 1,
  "venueId": 1,
  "venueName": "大学生活动中心主礼堂",
  "sessionStartTime": "2026-12-28T19:00:00",
  "ticketTypeName": "决赛免费观众票",
  "participantName": "张*（2024****01）",
  "orderId": null,
  "paidAmount": null,
  "checkedInAt": "2026-12-28T18:45:12",
  "firstCheckedInAt": null
}
```

**核验异常响应示例**

- 重复核验（HTTP 200，业务码 `1006`）：

```json
{
  "code": 1006,
  "message": "该票已核验，不能重复入场（首次核验时间 2026-12-28 18:45:12）",
  "data": { "result": "ALREADY_CHECKED_IN", "ticketNo": "TK26121800000001",
            "firstCheckedInAt": "2026-12-28T18:45:12", "message": "..." }
}
```

- 非本场次（`1008`）：`data = { "result": "WRONG_SESSION", "ticketNo": "...", "ticketEventId": 2, "ticketEventTitle": "Java 后端开发实战讲座", "ticketSessionStartTime": "..." }`；
- 已退票/作废（`1007`）：`data = { "result": "VOID", "ticketNo": "..." }`；伪造签名或票号不存在（`1007`）无 `data`；
- 未被分配到该场次（`403`）。

---

## 7. 组织者（`/api/organizer`，需 `ORGANIZER` 角色）

### 7.1 活动

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/api/organizer/events` | 本人活动分页列表，参数 `status`、`keyword`、`page`、`size` |
| POST | `/api/organizer/events` | 创建活动（初始状态 `PENDING_REVIEW`） |
| GET | `/api/organizer/events/{id}` | 本人活动详情（含场次、票种与余量；非本人 `403`） |
| PUT | `/api/organizer/events/{id}` | 修改本人活动（`REJECTED` 状态修改后自动重新进入 `PENDING_REVIEW` 并清空驳回原因） |
| POST | `/api/organizer/events/{id}/submit` | 提交审核（需至少配置一个场次和一个票种） |
| POST | `/api/organizer/events/{id}/offline` | 下架本人已发布活动并通知已报名用户 |
| POST | `/api/organizer/events/{id}/notify` | 向已确认报名用户发送变更通知，返回 `{ "notified": n }` |

**活动保存请求 `EventSaveRequest`**：`{ "title": "...", "category": "讲座", "tags": "Java,后端", "location": "...", "coverUrl": "/uploads/...", "description": "...", "notice": "..." }`

### 7.2 场次

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | `/api/organizer/events/{eventId}/sessions` | 新增场次（校验开始<结束、报名截止≤开始、同场地时间不重叠 `1015`） |
| PUT | `/api/organizer/sessions/{sessionId}` | 修改场次（已发布活动变更会通知已报名用户） |
| DELETE | `/api/organizer/sessions/{sessionId}` | 删除场次（仅无报名记录时允许） |

**场次保存请求 `SessionSaveRequest`**：

```json
{ "venueId": 1, "startTime": "2026-12-28T19:00:00", "endTime": "2026-12-28T21:00:00", "registrationDeadline": "2026-12-28T17:00:00" }
```

### 7.3 票种

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | `/api/organizer/sessions/{sessionId}/ticket-types` | 新增票种（免费/付费、票价、总名额、每人限购） |
| PUT | `/api/organizer/ticket-types/{ticketTypeId}` | 修改票种（调整总名额写入审计记录；名额增加时通知候补者） |
| DELETE | `/api/organizer/ticket-types/{ticketTypeId}` | 删除票种（仅无报名/候补记录时允许） |

**新增票种请求 `TicketTypeSaveRequest`**：`{ "name": "VIP 前排付费票", "kind": "PAID", "price": 39.00, "totalQuota": 20, "maxPerUser": 1 }`（`kind` 为 `FREE` 时 `price` 必须为 0）

**修改票种请求 `TicketTypeUpdateRequest`**：`{ "name": "VIP 前排票", "price": 49.00, "totalQuota": 25, "maxPerUser": 2 }`（`kind` 不可修改；`totalQuota` 不得小于已占用名额 `totalQuota - remainingQuota`，否则 `1014`）

### 7.4 名单、导出、统计与审计

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/api/organizer/events/{id}/registrations` | 报名名单分页（`status`、`sessionId`、`page`、`size`），姓名/学号/手机号脱敏 |
| GET | `/api/organizer/events/{id}/registrations/export` | 导出 CSV（`Content-Type: text/csv; charset=UTF-8`，含 BOM，文件名 `event-{id}-registrations.csv`） |
| GET | `/api/organizer/events/{id}/stats` | 活动统计（确认数、核验数、到场率、候补数、总名额/余量、场次与票种分布） |
| GET | `/api/organizer/audits` | 本人活动的票种名额审计（`ticketTypeId`、`page`、`size`） |

**名单记录 `OrganizerRegistrationView`**：`id, registrationNo, eventId, sessionId, sessionStartTime, sessionEndTime, venueName, ticketTypeId, ticketTypeName, userId, nickname, studentNoMasked, phoneMasked, status, ticketNo, ticketStatus, checkedInAt, orderNo, orderStatus, orderAmount, createdAt`

**统计响应 `EventStatsView`**：`eventId, title, status, confirmedCount, checkedInCount, attendanceRate, waitlistCount, totalQuota, remainingQuota, sessions[]（sessionId, venueId, venueName, startTime, endTime, confirmedCount, checkedInCount）, ticketTypes[]（ticketTypeId, ticketTypeName, kind, confirmedCount, totalQuota, remainingQuota）`

**审计记录 `InventoryAuditView`**：`id, ticketTypeId, ticketTypeName, sessionId, eventTitle, oldTotalQuota, newTotalQuota, reason, operatorId, operatorName, createdAt`

---

## 8. 运营后台（`/api/admin`，需 `ADMIN` 角色）

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/api/admin/overview` | 平台数据总览：`userCount, participantCount, organizerCount, verifierCount, eventCount, publishedEventCount, pendingReviewCount, registrationCount, checkedInCount` |
| GET | `/api/admin/events` | 全部活动分页（`status`、`keyword`、`page`、`size`） |
| GET | `/api/admin/events/{id}` | 任意状态活动详情 |
| POST | `/api/admin/events/{id}/review` | 审核活动：`{ "approved": true }` 通过并发布；`{ "approved": false, "reason": "..." }` 驳回（原因必填） |
| POST | `/api/admin/events/{id}/offline` | 下架违规活动并通知已报名用户与组织者 |
| GET | `/api/admin/users` | 用户分页（`role`、`keyword`、`page`、`size`） |
| POST | `/api/admin/users` | 创建后台账号（角色只能为 `ORGANIZER` / `VERIFIER` / `ADMIN`） |
| PUT | `/api/admin/users/{id}/role` | 调整角色：`{ "role": "ORGANIZER" }`（不能降级自己；变更后旧令牌失效） |
| PUT | `/api/admin/users/{id}/status` | 启用/禁用：`{ "status": "ACTIVE" }` 或 `{ "status": "DISABLED" }`（不能禁用自己） |
| GET | `/api/admin/staff-assignments` | 核验员分配分页（`verifierId`、`page`、`size`） |
| POST | `/api/admin/staff-assignments` | 新增分配：`{ "verifierId": 4, "sessionId": 6 }`（重复分配 `409`） |
| DELETE | `/api/admin/staff-assignments/{id}` | 取消分配 |
| GET | `/api/admin/audits` | 全平台名额审计分页（`ticketTypeId`、`page`、`size`） |
| GET | `/api/admin/venues` | 场地列表（含停用） |
| POST | `/api/admin/venues` | 新增场地：`{ "name": "学术报告厅", "location": "图书馆一楼", "capacity": 300, "status": "ACTIVE" }` |
| PUT | `/api/admin/venues/{id}` | 修改场地（字段同上） |

**创建后台账号请求 `CreateUserRequest`**：

```json
{
  "username": "organizer3", "password": "123456", "role": "ORGANIZER",
  "nickname": "社团联合会", "orgName": "社团联合会", "contact": "13800003333",
  "studentNo": null, "phone": null, "email": "club@campus.edu.cn"
}
```

**分配视图 `StaffAssignmentView`**：`id, verifierId, verifierName, sessionId, eventId, eventTitle, startTime, endTime, venueName`

---

## 9. AI 智能体接口（`/api/agent`，需登录）

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | `/api/agent/chat` | 流式对话，`Content-Type: application/json`，`Accept: text/event-stream`；请求 `{ "conversationId": null, "message": "..." }` |
| GET | `/api/agent/conversations` | 我的会话列表（按更新时间倒序） |
| GET | `/api/agent/conversations/{id}/messages` | 会话消息历史（非本人 `404`） |
| DELETE | `/api/agent/conversations/{id}` | 删除我的会话（级联删除消息） |
| GET | `/api/agent/pending-actions` | 当前用户所有 `PENDING` 待确认报名操作 |
| GET | `/api/agent/pending-actions/{id}` | 待确认操作详情（非本人 `404`） |
| POST | `/api/agent/confirmations/{id}/confirm` | 显式确认并执行真实报名（幂等；过期 `1018`；冲突/满额保留 `PENDING`） |
| POST | `/api/agent/confirmations/{id}/cancel` | 取消待确认操作（幂等；已确认/已过期返回 `1019`/`1018`） |
| GET | `/api/agent/tool-logs` | 我的工具调用日志分页（`page`、`size`） |

### 9.1 SSE 事件协议

响应 `Content-Type: text/event-stream`，每个事件由 `event:` 与单行 `data:`（JSON）组成：

| 事件 | `data` 结构 | 说明 |
| --- | --- | --- |
| `token` | `{ "content": "增量文本" }` | 模型输出的流式增量片段 |
| `message` | `{ "conversationId": 1, "messageId": 5, "content": "完整回复", "toolsUsed": ["searchEvents"], "pendingActionId": null }` | 本轮助手消息已落库后的汇总事件 |
| `pendingAction` | `{ "id": 3, "eventId": 1, "eventTitle": "...", "sessionId": 1, "venueName": "...", "startTime": "...", "endTime": "...", "ticketTypeId": 2, "ticketTypeName": "...", "kind": "PAID", "price": 39.00, "remainingQuota": 20, "summary": "...", "status": "PENDING", "expiresAt": "..." }` | 生成了待确认报名操作，前端展示确认卡片 |
| `error` | `{ "code": 1101, "message": "...", "conversationId": 1 }` | 模型调用异常或未配置（`1100`） |
| `done` | `{ "conversationId": 1, "success": true }` | 流结束标记；异常时 `success=false` |

**正常 SSE 示例**

```text
event:token
data:{"content":"根据你的兴趣"}

event:token
data:{"content":"，推荐以下活动……"}

event:message
data:{"conversationId":12,"messageId":48,"content":"根据你的兴趣，推荐以下活动……","toolsUsed":["searchEvents","checkTicketAvailability"],"pendingActionId":null}

event:done
data:{"conversationId":12,"success":true}
```

**带待确认报名的 SSE 示例**

```text
event:token
data:{"content":"已为你准备好报名信息，请确认："}

event:pendingAction
data:{"id":7,"conversationId":12,"eventId":1,"eventTitle":"校园歌手大赛决赛","sessionId":1,"venueName":"大学生活动中心主礼堂","startTime":"2026-12-28T19:00:00","endTime":"2026-12-28T21:00:00","ticketTypeId":2,"ticketTypeName":"VIP 前排付费票","kind":"PAID","price":39.00,"remainingQuota":20,"summary":"...","status":"PENDING","expiresAt":"2026-12-19T12:30:00"}

event:message
data:{"conversationId":12,"messageId":48,"content":"已为你准备好报名信息，请确认：","toolsUsed":["getEventDetails","checkTicketAvailability","createRegistration"],"pendingActionId":7}

event:done
data:{"conversationId":12,"success":true}
```

**未配置 AI Key 的 SSE 示例**（HTTP 200，`text/event-stream`）

```text
event:error
data:{"code":1100,"message":"AI 服务未配置（缺少 DEEPSEEK_API_KEY）","conversationId":null}

event:done
data:{"conversationId":null,"success":false}
```

**确认响应 `ConfirmResult`**

```json
{
  "pendingActionId": 7, "status": "CONFIRMED",
  "registrationId": 21, "registrationNo": "REG20261219000021", "registrationStatus": "PENDING_PAYMENT",
  "ticketNo": null, "orderNo": "ORD20261219000007", "orderStatus": "PENDING_PAYMENT",
  "orderAmount": 39.00, "orderExpireAt": "2026-12-19T12:45:00",
  "qrContent": null, "qrImageBase64": null, "message": "待支付订单已创建，请在 15 分钟内完成支付"
}
```

免费票确认成功时 `registrationStatus=CONFIRMED`，同时返回 `ticketNo`、`qrContent`、`qrImageBase64`。

**工具日志视图 `ToolLogView`**：`id, conversationId, toolName, argumentsSummary, resultSummary, success, durationMs, createdAt`（参数与结果摘要截断，手机号脱敏为 `139****5678`）。

---

## 10. 文件上传（`/api/files`，需登录）

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | `/api/files/upload` | 上传图片（`multipart/form-data`，字段名 `file`），返回 `{ "url": "/uploads/xxx.png" }` |

- 校验：HTTP 大小限制 `max-file-size: 5MB`、`max-request-size: 10MB`；仅允许常见图片类型（jpg/jpeg/png/webp/gif），否则返回 `1200`；
- 上传目录由 `app.upload.dir`（默认 `./uploads`）配置，通过 `/uploads/**` 静态访问。

---

## 11. AI 工具清单

所有工具均通过 Spring AI `@Tool` 注册，由 `AgentTools` 调用 Service 层实现；**当前登录用户 `userId` 由后端会话上下文/安全上下文注入，工具参数中不包含 `userId`，模型无法伪造身份**。工具统一返回 JSON 字符串，失败时返回 `{ "success": false, "errorCode": ..., "message": "..." }` 风格的真实错误信息，模型必须如实转述。

| 工具名 | 参数（`@ToolParam`） | 返回摘要 | 权限/业务边界 |
| --- | --- | --- | --- |
| `searchEvents` | `keyword`（可空）、`category`（可空）、`dateFrom`（`yyyy-MM-dd`，可空）、`dateTo`（可空）、`tag`（可空） | `{"total": n, "items": [...]}`：每项含 `eventId, title, category, tags, location, organizer, earliestStart, latestEnd, minPrice, totalQuota, remainingQuota, sessionCount, hasFreeTicket` | 只检索 `PUBLISHED` 活动；日期格式非法返回失败 JSON；不返回待审核/已下架活动 |
| `getEventDetails` | `eventId`（必填） | 活动介绍、参与须知、主办方、场次（时间、场地）与各票种（名称、`kind`、价格、总名额、余量、每人限购） | 仅可查询已发布活动；未发布/不存在返回 `{success:false, errorCode:1013}` |
| `checkTicketAvailability` | `sessionId`（必填）、`ticketTypeId`（必填） | 是否可报名、余量、总名额、价格、报名截止时间、是否满额、满额时是否可加入候补 | 票种必须属于该场次，否则返回失败；不占用名额，仅查询 |
| `getMyRegistrations` | 无 | 当前用户自己的有效报名、待支付订单、电子票与候补记录（活动标题、场次起止时间、场地、票种、状态），并输出时间冲突检测结果 | 只返回当前登录用户的数据；不返回其他用户信息 |
| `createRegistration` | `eventId`、`sessionId`、`ticketTypeId`（均必填） | 校验余量/资格/限购/时间冲突后**仅生成待确认报名操作**（`PENDING`），返回 `pendingActionId` 与报名摘要；不直接扣名额、不出票 | 若名额已满、已截止、重复报名、时间冲突等，直接返回失败 JSON 且不生成待确认操作；确认时再次校验并由后端真正执行报名 |

**两阶段确认流程**

1. 模型调用 `createRegistration` → 后端执行预校验并写 `agent_pending_actions(PENDING, expires_at)` → SSE `pendingAction` 事件推送摘要；
2. 前端展示确认卡片 → 用户点击「确认报名」→ `POST /api/agent/confirmations/{id}/confirm`：
   - 校验待确认操作归属当前用户（否则 `403`）；
   - 状态必须为 `PENDING`；过期 → `1018`；
   - 事务内重新校验名额/限购/时间冲突并执行真实报名：
     - 免费票：`CONFIRMED` + 生成电子票；
     - 付费票：生成 `PENDING_PAYMENT` 订单并锁定名额；
   - 待确认操作置 `CONFIRMED` 并关联 `registration_id`；重复确认幂等返回同一结果；
   - 若确认瞬间满额/冲突 → 返回 `1001`/`1003`，待确认操作保持 `PENDING`；
3. 用户点击「取消」→ `POST /api/agent/confirmations/{id}/cancel` → 状态置 `CANCELLED`，之后确认返回 `1019`；
4. 超过 `expires_at` 未处理由定时任务置 `EXPIRED`，前端待确认列表不再展示。

**示例：`searchEvents` 返回片段**

```json
{
  "total": 2,
  "items": [
    { "eventId": 1, "title": "校园歌手大赛决赛", "category": "演出", "tags": "音乐,比赛,校园",
      "location": "大学生活动中心主礼堂", "organizer": "校团委活动部",
      "earliestStart": "2026-12-28 19:00:00", "latestEnd": "2026-12-28 21:00:00",
      "minPrice": 0.00, "totalQuota": 320, "remainingQuota": 300, "sessionCount": 2, "hasFreeTicket": true }
  ]
}
```

**示例：`createRegistration` 成功返回片段**

```json
{
  "success": true,
  "result": "PENDING_CONFIRMATION",
  "pendingActionId": 7,
  "expiresAt": "2026-12-19 12:30:00",
  "summary": "校园歌手大赛决赛 · 2026-12-28 19:00 ~ 21:00 · 大学生活动中心主礼堂 · VIP 前排付费票（¥39.00）",
  "message": "已生成待确认报名操作，尚未真正报名成功。请向用户展示活动、场次、票种、价格、名额摘要，并请用户点击「确认报名」后再执行报名。"
}
```

**工具失败统一返回**

```json
{ "success": false, "errorCode": 1013, "message": "活动不存在或未发布",
  "instruction": "请如实向用户说明该错误，不要编造成功或替代数据" }
```

> 说明：工具的具体文案可能随版本略有差异，但字段语义、权限边界与错误码保持一致；模型侧系统提示词明确要求「先查询真实数据再推荐、展示摘要并等待确认、不得编造活动与余票」。
