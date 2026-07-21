# 学生工作新闻媒体中心管理系统 Demo

学院学生工作新闻媒体中心演示系统。

- 前端：`Vue 3 + Vite + TypeScript`
- 后端：`JDK 21 HttpServer`
- 数据库：`SQLite`

## 环境要求

- `Node.js 20+`
- `npm 10+`
- `JDK 21`
- `sqlite3`

macOS 可直接安装：

```bash
brew install node
brew install openjdk@21
brew install sqlite
```

安装后检查：

```bash
node -v
npm -v
javac -version
sqlite3 --version
```

## 快速启动

在项目根目录执行：

```bash
npm install
```

第一个终端启动后端：

```bash
npm run api:start
```

第二个终端启动前端：

```bash
npm run dev
```

访问地址：

- 前端：`http://localhost:5173`
- 后端：`http://localhost:8080`

首次启动后端会自动：

- 编译 `api/src/main/java`
- 创建 `api/database/sqlite/media_center.db`
- 导入 `api/database/schema.sql`
- 导入 `api/database/seeds/` 下的演示数据

## 演示账号

- 默认密码：`123456`
- `演示辅导员` / `DEMO0001`
- `演示主席` / `DEMO0002`
- `演示组长01` / `DEMO0005`
- `演示成员01` / `DEMO0006`

支持使用 `姓名` 或 `学号` 登录。

## 常用命令

```bash
# 启动前端
npm run dev

# 启动后端
npm run api:start

# 编译后端
npm run api:compile

# 重置数据库
npm run api:reset-db

# 类型检查
npm run check

# ESLint
npm run lint
```

## 常见问题

登录失败时优先检查：

- 后端是否已启动
- 登录密码是否为 `123456`
- 输入的是姓名或学号
- `http://localhost:8080` 是否可访问

如果要重置数据库：

```bash
npm run api:reset-db
npm run api:start
```

数据库相关文件统一放在 `api/database/`：

- `schema.sql`：表结构
- `seeds/users_permissions.sql`：管理人员名单及权限
- `seeds/calendar_entries.sql`：宣传日历

更多后端说明见 `api/README.md`。
