# 学生工作新闻媒体中心管理系统 Demo

学院学生工作新闻媒体中心演示系统。

- 前端：`Vue 3 + Vite + TypeScript`
- 后端：`JDK 21 HttpServer`
- 数据库：`SQLite`

## 项目结构

```text
.
├── src/
│   ├── assets/             # 前端静态资源
│   ├── components/         # 可复用界面组件
│   ├── composables/        # Vue 组合式逻辑
│   ├── layouts/            # 应用级页面布局
│   ├── mocks/              # 后端不可用时的演示数据
│   ├── pages/              # 路由页面
│   ├── router/             # 路由与访问控制
│   ├── services/           # API 请求封装
│   ├── stores/             # Pinia 状态与业务操作
│   └── types/              # 前端领域与接口类型
├── api/
│   ├── database/
│   │   ├── schema.sql      # SQLite 表结构
│   │   └── seeds/          # 首次建库初始数据
│   └── src/main/java/      # 零依赖 Java API
└── scripts/                # 编译、清理和本地数据库维护脚本
```

`node_modules/`、`dist/`、`api/out/` 和 `api/target/` 是可重建内容。本地 SQLite 数据库不提交到仓库，但它是持续维护的业务数据，不属于可随意删除的缓存。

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

首次启动全新系统时，后端会自动：

- 编译 `api/src/main/java`
- 创建 `api/database/sqlite/media_center.db`
- 创建数据库表结构
- 导入 `api/database/seeds/` 下的初始账号与日历

后续启动只检查并补充当前表结构，已有成员、工作组和日历数据会持续保留，不会被初始数据删除或覆盖。

## 测试账号

以下账号仅用于封闭测试，初始密码统一为 `123456`：

| 姓名 | 学号或工号 | 身份 |
| --- | --- | --- |
| 赵金昊 | `ZY2403127` | 辅导员 |
| 易智恒 | `ZB25233A1` | 辅导员 |
| 魏猛宇 | `23373297` | 机动组组长 |
| 贾溪湍 | `25373171` | 机动组骨干 |
| 宋昱翰 | `24373437` | 本科学生会宣传一部部长 |
| 刘佳 | `24374189` | 本科学生会主席 |
| 黄潇 | `24373471` | 本科学生会宣传二部部长 |

请使用表中的 `学号或工号` 登录。手机号尚未提供，系统统一显示为“待补充”。

## 常用命令

```bash
# 启动前端
npm run dev

# 启动后端
npm run api:start

# 编译后端
npm run api:compile

# 类型检查
npm run check

# ESLint
npm run lint

# 清理前后端构建产物（不会删除数据库）
npm run clean
```

## 常见问题

登录失败时优先检查：

- 后端是否已启动
- 登录密码是否为 `123456`
- 输入的是学号或工号
- `http://localhost:8080` 是否可访问

数据库会持续维护，正常启动和故障排查都不需要重置。进行版本升级或批量调整前，应先停止后端并备份 `api/database/sqlite/media_center.db`。

数据库相关文件统一放在 `api/database/`：

- `schema.sql`：表结构
- `seeds/users_permissions.sql`：首次建库的账号及权限
- `seeds/calendar_entries.sql`：首次建库的宣传日历

更多后端说明见 `api/README.md`。
