# 校园大型活动报名与电子票务平台（CampusPass）

> 软件系统开发实践课程期末综合实践项目 —— 校园活动「发布审核 → 报名/候补 → 付费下单 → 模拟支付 → 电子票 → 现场扫码核验 → 统计导出」全流程平台，并内置基于 Spring AI + DeepSeek 的「AI 活动推荐与报名规划智能体」。

## 技术栈

| 层次 | 技术 |
| --- | --- |
| 后端 | Java 21、Spring Boot 4.2.1、Spring MVC、Spring Security + JWT + BCrypt、MyBatis-Plus 3.5.19、Bean Validation、Springdoc + Knife4j、ZXing、Spring AI 2.1.0（DeepSeek，SSE 流式 + Tool Calling） |
| 数据 | MySQL 8.0（`schema.sql` + `data.sql` 启动初始化）、Redis 7（Lua 余量预扣、用户级分布式锁、余票缓存；Redisson 4.9.0 核心库提供读缓存回源锁与布隆过滤器） |
| 前端 | Vue 3 + TypeScript + Vite + Element Plus + Vue Router + Pinia + Axios + `@zxing/browser`（摄像头扫码） |
| 测试 | JUnit 5、Spring Boot Test、MockMvc、Spring AI 测试桩、Mockito；`vue-tsc` + `vite build` |
| 环境 | 根目录 `docker-compose.yml` 提供 MySQL 与 Redis 本地容器 |

## 核心能力

- **参与者**：公开检索活动（关键词/分类/标签/日期）、查看实时余量与票种、免费票报名即出票、付费票下单与模拟支付、满额候补、取消报名与退票、电子票二维码、消息通知、AI 报名助手（SSE 流式对话 + 待确认报名卡片 + 工具调用日志）。
- **组织者**：创建/编辑活动、配置场次（时间与场地冲突校验）与票种（免费/付费、名额、限购、改额审计）、提交运营审核、下架活动、脱敏报名名单、CSV 导出、场次/票种统计、变更通知。
- **核验员**：仅见被分配场次及核验进度、摄像头扫码核验（`@zxing/browser`）、隐藏的手动票号兜底、核验成功/重复核验（`1006` + 首次时间）/无效票（`1007`）/非本场次（`1008`）结果清晰展示。
- **运营管理员**：数据总览、活动审核（通过/驳回/下架）、创建后台账号、调整角色与禁用用户、核验员场次分配、场地管理、全平台名额审计。
- **AI 智能体**：受控工具（`searchEvents` / `getEventDetails` / `checkTicketAvailability` / `getMyRegistrations` / `createRegistration`）全部绑定当前登录用户；`createRegistration` 仅生成待确认操作，用户显式确认后才真正报名；工具日志脱敏；未配置 `DEEPSEEK_API_KEY` 时降级为友好错误提示且不影响其余业务。
- **一致性保障**：Redis Lua 预扣 + 用户级分布式锁 → 数据库事务内条件更新 `remaining_quota >= 1` 防超卖（`version` 版本号乐观锁用于调整总名额）+ 生成列唯一索引幂等兜底；失败路径直接删除余票缓存、以数据库真值重建；支付、确认操作、核验均幂等。
- **读缓存与防护**：公开活动详情（整份 JSON，逻辑过期 20s + 物理 TTL 10min 抖动 + 负缓存 45s）与已发布分类/场地字典缓存，统一封装在 `cache` 包；读路径先查正缓存（命中只花 1 次 `GET`），未命中再查负缓存与布隆过滤器防穿透，配合互斥回源 + 逻辑过期异步重建防击穿、TTL 抖动防雪崩；写操作事务提交后失效相关缓存，Redis/Redisson 故障时全部降级直查数据库；报名/退票等余量变化以数据库与余票缓存为准，不失效详情展示缓存。

## 目录结构

```text
Campus-Event-and-E-Ticketing-Platform/
├── src/main/java/org/yeyushengfaning/campuseventandeticketingplatform/
│   ├── controller/        # REST 接口（Auth / Event / Registration / Verifier / Organizer / Admin / Notification / Agent / File）
│   ├── service/           # 业务规则、事务、并发名额与统计
│   ├── agent/             # Spring AI 智能体、工具、待确认操作、日志
│   ├── cache/             # 读缓存门面、缓存规则、布隆过滤器与预热（Redisson）
│   ├── mapper/ entity/ dto/ security/ config/ common/ job/ util/
│   └── ...
├── src/main/resources/
│   ├── application.yaml
│   └── db/schema.sql、db/data.sql
├── src/test/java/...      # 74 个自动化测试（Service/并发、MockMvc、AI 工具与 SSE、读缓存与降级）
├── frontend/              # Vue 3 + TypeScript 四角色前端
│   └── src/views/{participant,organizer,verifier,admin}
├── docs/                  # 交付文档（Markdown）
│   ├── 01-需求与用例说明.md
│   ├── 02-数据库设计与ER图.md
│   ├── 03-API接口与AI工具清单.md
│   └── 04-测试报告.md
├── docker/mysql/init/     # Docker 初始化 SQL（与 resources/db 同步）
├── docker-compose.yml
└── pom.xml
```

## 快速开始

### 1. 启动 MySQL 与 Redis

```bash
docker compose up -d
```

> `docker/mysql/init/01-schema.sql`、`02-data.sql` 会在 MySQL 容器**首次**初始化时执行；如已有旧数据卷，应用启动时 `spring.sql.init` 也会自动执行 `src/main/resources/db/schema.sql` 与 `data.sql`（幂等建表 + `INSERT IGNORE` 种子数据）。

### 2. 启动后端（JDK 21）

```bash
export JAVA_HOME=/d/java/jdk21 && export PATH="$JAVA_HOME/bin:$PATH"
./mvnw -B -DskipTests package
java -jar target/Campus-Event-and-E-Ticketing-Platform-0.0.1-SNAPSHOT.jar
```

- 服务地址：`http://localhost:8080`
- 接口文档：`http://localhost:8080/doc.html`、`http://localhost:8080/v3/api-docs`
- 可选环境变量：`DB_USERNAME`、`DB_PASSWORD`、`REDIS_PASSWORD`、`DEEPSEEK_API_KEY`、`UPLOAD_DIR`、`JWT_SECRET`、`QR_SECRET`（均有本地默认值，`DEEPSEEK_API_KEY` 不配置时 AI 功能降级）

### 3. 启动前端（Node 22）

```bash
cd frontend
npm install
npm run dev
```

- 访问：`http://127.0.0.1:5173`（Vite 已代理 `/api` 与 `/uploads` 到 8080）
- 生产构建：`npm run build`（产物在 `frontend/dist`）

### 4. 演示账号（密码均为 `123456`）

| 角色 | 账号 |
| --- | --- |
| 运营管理员 | `admin` |
| 组织者 | `organizer1`、`organizer2` |
| 核验员 | `verifier1`（场次 1/3/5）、`verifier2`（场次 2/7） |
| 参与者 | `student1` ～ `student5`（`student1` / `student2` 已有示例报名与电子票） |

## 测试

```bash
export JAVA_HOME=/d/java/jdk21 && export PATH="$JAVA_HOME/bin:$PATH"
./mvnw -B test            # 74 个测试全部通过（使用独立测试库 campus_event_test）
cd frontend && npx vue-tsc --noEmit && npm run build
```

详细用例与结果见 [`docs/04-测试报告.md`](docs/04-测试报告.md)。

## 文档

- [需求与用例说明](docs/01-需求与用例说明.md)
- [数据库设计与 ER 图](docs/02-数据库设计与ER图.md)
- [API 接口与 AI 工具清单](docs/03-API接口与AI工具清单.md)
- [测试报告](docs/04-测试报告.md)
