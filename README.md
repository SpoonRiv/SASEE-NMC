# 学生工作新闻媒体中心管理系统 Demo

学院学生工作新闻媒体中心演示系统。

当前开发以业务方提交的 V1 最终确认表为基线，具体流程、权限和验收口径见 [V1 业务规则与验收口径](docs/V1-业务规则.md)。出现冲突时依次以“关键问题确认 / 最终规则”、“修改意见”、权限表、初始建议为准。

- 前端：`Vue 3 + Vite + TypeScript`
- 后端：`JDK 21 HttpServer`
- 数据库：`SQLite`

## V1 最终口径摘要

- 主席和部长不拆分系统身份；任务允许多人参与，但必须指定一名主要负责人并写明分工。
- 当前以活动台账兼容承载“宣传需求”：辅导员只登记和维护本人发起的需求，不参与任务发布、分配、进度维护或日历维护。
- 主席或部长受理需求、拆分工作组子任务并正式发布；日历由正式任务自动生成，也只由本组织主席或部长维护预计发布日期。
- 成果文件或链接按次生成版本；部长初审，另一主席或部长复审，复审后即通过，辅导员不参与成果审核。
- 紧急代改工作积分必须留痕，原责任人和代改人各计 50%；需要工作积分的任务必须等所有参与人工作积分都通过后才能归档。
- 系统内提醒覆盖任务分配、临近截止、逾期、成果退回、待审核和待归档六类；报表还需支持申诉修订和可追溯的加权绩效。

上述流程已接入当前本地 Demo，业务验收口径和仍待业务方细化的申诉时限、全局权重制度见 [`docs/V1-业务规则.md`](docs/V1-业务规则.md)。

用户界面和导出文件统一使用“工作积分”。为兼容现有 SQLite 数据与接口，`work_hours`、`hours`、`WORKHOURS` 及 `待填报工时` 等内部标识暂不迁移；这些技术标识不应直接作为用户可见文案。

为兼容既有数据库，成果表中的 `counselor_decision` 等旧字段及历史审核记录继续只读保留；新流程不会再写入辅导员成果意见。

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
- 创建当前 Demo 已实现的数据库表结构
- 导入 `api/database/seeds/` 下的真实测试账号、日历以及 V1 初始业务样例

后续启动只增量补充表结构；已持久化的成员、工作组、活动、任务进度、成果版本与审核历史、工作积分与申诉、绩效权重、归档、通知和日历会持续保留，不会被初始数据删除或覆盖，也不需要通过重置数据库升级。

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

# 使用随机端口和临时 SQLite 数据库验证当前已接入的 API 主流程
npm run api:smoke-v1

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
