# 学生工作新闻媒体中心后端 Demo

当前沙箱无法访问 Maven Central，因此这版后端使用 `JDK 21+` 自带的 `HttpServer` 实现零依赖 Java API demo，并通过本机 `sqlite3` 命令维护 `SQLite` 数据库，用于先固定接口形状和联调方式。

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
java -cp api/out com.trae.mediacenter.MediaCenterApplication
```

macOS / Linux：

```bash
node ./scripts/compile-api.mjs
java -cp api/out com.trae.mediacenter.MediaCenterApplication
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
- 管理人员名单及权限：`api/database/seeds/users_permissions.sql`
- 宣传日历：`api/database/seeds/calendar_entries.sql`
- 当前成员、账号、组别关系已改为从 `SQLite` 读取，不再使用 `CSV`
- 启动后端时会自动同步表结构和演示种子数据
- 如果想重置数据库，推荐执行 `npm run api:reset-db`

## 已实现接口

- `POST /api/auth/login`
- `GET /api/dashboard/overview`
- `GET /api/dashboard/bootstrap`
- `GET /api/organizations/tree`
- `GET /api/activities`
- `GET /api/tasks`
- `PATCH /api/tasks/{id}/status`
- `GET /api/workhours`
- `PATCH /api/workhours/{id}/review`
- `GET /api/settings/workflow-states`
- `GET /api/reports/summary`

## 后续迁移建议

- 本地或学校服务器可以恢复到 `Spring Boot + MySQL` 正式实现。
- 当前 `SQLite` 的表结构可以直接迁移到正式数据库，优先迁移 `users`、`work_groups`、`managed_groups`、`user_groups`。
- 当前 `api/src/main/java/com/trae/mediacenter/service/DemoDataService.java` 中的数据结构和接口字段可以直接迁移到正式后端。
- 前端已配置 `/api` 代理到 `http://localhost:8080`，后续把 Pinia store 改成真实请求即可。

## 常见问题

- `8080` 端口被占用：先关闭已有服务，再执行 `npm run api:start`
- 登录失败：确认账号输入的是姓名或学号，初始密码为 `123456`
- 数据库想重新初始化：执行 `npm run api:reset-db && npm run api:start`
