# 学生工作新闻媒体中心后端 Demo

当前后端使用 `JDK 21+` 自带的 `HttpServer` 实现零依赖 Java API，并通过本机 `sqlite3` 命令维护 `SQLite` 数据库，用于本地演示和前后端联调。

## 启动方式

在项目根目录执行：

```bash
npm run api:start
```

`npm run api:start` 会先执行跨平台的 Java 编译脚本，再启动后端。

如果你确实需要手动执行：

Windows PowerShell：

```powershell
node .\scripts\compile-api.mjs
java -cp api/out org.sasee.nmc.MediaCenterApplication
```

macOS / Linux：

```bash
node ./scripts/compile-api.mjs
java -cp api/out org.sasee.nmc.MediaCenterApplication
```

服务默认运行在：

```text
http://localhost:8080
```

如果需要配合前端本地演示，请再开一个终端，在项目根目录执行：

```bash
npm install
npm run dev
```

前端开发地址通常为：

```text
http://localhost:5173
```

前端会通过 Vite 代理把 `/api` 请求转发到 `http://localhost:8080`。

## 环境要求

- `Node.js 20+`
- `npm 10+`
- `JDK 21`
- `sqlite3`

## SQLite 数据库

- 数据库文件：`api/database/sqlite/media_center.db`
- 表结构：`api/database/schema.sql`
- 首次建库账号及权限：`api/database/seeds/users_permissions.sql`
- 首次建库宣传日历：`api/database/seeds/calendar_entries.sql`
- 当前成员、账号、组别关系已改为从 `SQLite` 读取，不再使用 `CSV`
- 全新空库只在第一次启动时导入初始数据
- 后续启动只同步表结构，已有成员、工作组和日历数据不会被删除或覆盖
- 当前任务、成果和工时仍是后端内存演示数据，尚未纳入本次 SQLite 持久化范围

### 仅限开发测试的清库

正常使用不需要、也不应重置数据库。只有需要重新验证首次安装流程时，开发人员才能执行：

```bash
npm run api:reset-test-db -- --confirm-test-reset
npm run api:start
```

该命令会先把当前数据库备份到 `api/database/backups/`，再删除测试数据库；请勿在正式业务环境使用。

## 已实现接口

- `POST /api/auth/login`
- `GET /api/dashboard/overview`
- `GET /api/dashboard/bootstrap`
- `GET /api/organizations/tree`
- `GET /api/activities`
- `GET /api/calendar`
- `GET /api/tasks`
- `POST /api/tasks/publish`（发布任务并同步生成只读宣传日历条目）
- `PATCH /api/tasks/{id}/status`
- `PATCH /api/users/{id}/permissions`（辅导员配置学生菜单权限）
- `GET /api/workhours`
- `PATCH /api/workhours/{id}`
- `PATCH /api/workhours/{id}/review`
- `GET /api/settings/workflow-states`
- `GET /api/reports/summary`

## 后续迁移建议

- 本地或学校服务器可以恢复到 `Spring Boot + MySQL` 正式实现。
- 当前 `SQLite` 的表结构可以直接迁移到正式数据库，优先迁移 `users`、`work_groups`、`managed_groups`、`user_groups`。
- 当前 `api/src/main/java/org/sasee/nmc/service/MediaCenterService.java` 中的数据结构和接口字段可以继续迁移到正式后端。
- 前端已优先通过 `/api` 读取和修改数据，同时保留本地演示数据作为后端不可用时的降级方案。
- 宣传日历仅提供共享查询；日历数据只能由“发布任务”业务入口生成。
- 本地烟测可通过 `SASEE_NMC_DB_PATH=/tmp/media_center.db npm run api:start` 使用临时数据库，避免改动日常数据库。

## 常见问题

- `8080` 端口被占用：先关闭已有服务，再执行 `npm run api:start`
- 登录失败：确认账号输入的是学号或工号，初始密码为 `123456`
- 数据维护：停止后端后备份 `api/database/sqlite/media_center.db`，不要通过删除数据库排查问题
