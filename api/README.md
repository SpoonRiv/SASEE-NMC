# 学生工作新闻媒体中心后端 Demo

当前后端使用 `JDK 21+` 自带的 `HttpServer` 实现零依赖 Java API，并通过本机 `sqlite3` 命令维护 `SQLite` 数据库，用于本地演示和前后端联调。

后端开发以 [`docs/V1-业务规则.md`](../docs/V1-业务规则.md) 为验收基线。原始表格内容冲突时，优先级为：

1. “关键问题确认”及“不同意见 / 最终规则”；
2. “修改意见 / 补充说明”；
3. 角色权限表勾选结果；
4. 初始建议。

最新业务口径将需求方与任务编排职责分开：本轮暂以活动台账兼容承载宣传需求；辅导员只维护本人发起的需求，主席或部长负责拆解、分配、正式发布任务并维护宣传日历。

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

可以通过环境变量调整运行位置：

- `SASEE_NMC_PORT`：服务端口，默认 `8080`
- `SASEE_NMC_DB_PATH`：SQLite 文件路径，默认 `api/database/sqlite/media_center.db`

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
- 首次建库辅导员账号及权限：`api/database/seeds/users_permissions.sql`
- 本科学生会初始 40 人名册及组别同步：`api/database/seeds/personnel_roster.sql`
- 首次建库宣传日历：`api/database/seeds/calendar_entries.sql`
- 当前成员、账号、组别关系从 `SQLite` 读取；首次成功 Excel 导入前，后端启动会按内置初始名册幂等同步 40 名学生并保留辅导员
- 成功 Excel 覆盖导入后会记录 `personnel_roster_source=xlsx-import`，后续重启保留导入结果，不再被内置初始名册覆盖
- 全新空库只在第一次启动时导入初始数据
- 后续启动只增量同步表结构，已有业务数据不会被删除或覆盖
- 当前已实现的活动、任务、参与人、进度、工作积分、归档和操作审计均保存在 SQLite 中，后端重启后仍会保留
- 成果历史版本、两级审核、系统通知、申诉修订、权重配置和加权结果均持续保存，并通过增量迁移加入已有数据库；旧辅导员成果意见字段和历史记录只读保留

### 数据维护原则

默认维护库会持续保留并做增量升级，日常使用和版本更新都不需要清库。首次安装流程与业务回归统一使用 `npm run api:smoke-v1` 创建隔离的临时数据库验证，不连接默认维护库。

## 已实现接口

- `POST /api/auth/login`
- `GET /api/dashboard/overview`
- `GET /api/dashboard/bootstrap`
- `GET /api/organizations/tree`
- `POST /api/organizations/personnel/import?operatorId={id}`（仅辅导员；原始 `.xlsx` 请求体，最大 2 MiB）
- `GET /api/activities`
- `POST /api/activities`（宣传需求兼容入口；辅导员只能以本人为需求方、不能填写实际发布日期，新需求状态固定为“待处理”）
- `PATCH /api/activities/{id}`（辅导员只维护本人发起的需求，不能修改负责人、受理状态或实际发布日期）
- `GET /api/calendar`
- `PATCH /api/calendar/{id}`（本组织主席或部长维护预计发布日期，与任务联动）
- `GET /api/tasks`
- `POST /api/tasks/drafts`（主席或部长创建草稿）
- `POST /api/tasks/drafts/batch`（主席或部长按多个工作组原子拆分独立草稿，`groupSpec` 以 `|` 分隔）
- `POST /api/tasks/{id}/publish`（本组织主席或部长发布草稿并同步宣传日历）
- `PATCH /api/tasks/{id}/assignment`
- `PATCH /api/tasks/{id}/status`
- `POST /api/tasks/{id}/submissions`（新增成果版本）
- `PATCH /api/submissions/{id}/review`（部长初审、另一主席或部长复审）
- `POST /api/tasks/{id}/archive`
- `POST /api/tasks/{id}/reopen`
- `PATCH /api/roles/{role}/permissions`（辅导员按身份统一配置菜单权限）
- `POST /api/workhours`
- `GET /api/workhours`
- `GET /api/work-points/export?operatorId={id}`（仅组长；导出其负责的全部工作组当前在册成员工作积分 CSV）
- `PATCH /api/workhours/{id}/review`
- `PATCH /api/workhours/{id}/emergency-edit`
- `GET /api/workhour-appeals`
- `POST /api/workhours/{id}/appeals`
- `PATCH /api/workhour-appeals/{id}/review`
- `GET /api/notifications`
- `PATCH /api/notifications/{id}/read`
- `GET /api/settings/workflow-states`
- `GET /api/reports/summary`

### 人员名册 Excel 覆盖导入

导入接口只接受 `Content-Type: application/vnd.openxmlformats-officedocument.spreadsheetml.sheet`，请求体直接发送 `.xlsx` 文件字节，不使用 JSON 或 multipart。工作表优先读取“工作人员名单”，若不存在则读取首张工作表；第 1 行表头必须依次为：

```text
姓名、学号、性别、联系方式、微信号、志愿者编号、部门、组别一、组别二
```

姓名、学号、联系方式、部门必填；学号必须是 8 位数字文本，联系方式必须是 11 位数字。志愿者编号可留空，填写后会持久化并用于工作积分导出。组别为空或“——”均视为未填写。导入会拒绝重复姓名、学号或非空志愿者编号、公式或损坏文件、与辅导员或其他组织账号冲突的身份，以及已属于其他组织的同名工作组。

导入以单个 SQLite 事务覆盖本科学生会名册：同学号保留用户 ID 和密码，新账号默认密码为 `123456`，不在表格中的原本科学生会学生账号会软停用并移除个人权限及分组关系。辅导员和其他组织账号不会被修改；既有工作组不会删除。成功导入会在系统元数据中记录执行辅导员的 ID 和姓名。接口返回导入、新增、更新、停用人数，身份数量、有效组名和非阻塞提示。

所有写接口都会在后端校验操作者身份、业务范围和当前流程节点。当前 Demo 由请求中的 `operatorId` 标识操作者，正式部署前仍需接入服务端会话或统一身份认证。

工作积分导出接口返回带 UTF-8 BOM 的 `text/csv` 附件。成员范围以导出时仍为 `ACTIVE CORE_MEMBER` 且保留 `user_groups` 关系的人员为准，按组别分别列出，零积分成员也会保留一行。累计填报、待审核和已驳回积分沿用原填报数值；累计有效积分只汇总审核通过记录的 `credited_hours`，不把紧急代改人的 `editor_credited_hours` 计入当前组员。每个组只统计该组任务产生的记录，防止双组成员的数据跨组泄露。组长身份的 `WORKHOURS` 菜单权限为固定必选，启动迁移和权限更新都会自动补齐。

## 已落地的 V1 闭环

当前 Demo 已接入宣传需求兼容台账、成果版本、两名不同主席部长的两级审核、任务与宣传日历联动、六类关键通知、工作积分申诉修订、紧急代改 50/50 计入、任务级绩效权重和归档门禁。旧辅导员成果意见字段和历史记录继续保留，但新流程不再提供辅导员成果审核操作或通知。

当前未定的业务参数仅剩申诉办理时限与全局权重制度。V1 先沿用工作积分审核角色处理申诉，任务权重默认为中性值 `1.0`，创建草稿时可在 `0.1–10` 之间调整。

## V1 冒烟测试

```bash
npm run api:smoke-v1
```

测试会在随机端口启动后端并创建临时 SQLite 数据库，覆盖 2 名辅导员与 40 名学生账号登录、Excel 名册合法/非法覆盖导入、ID 与密码保留、旧账号软停用、跨组织冲突回滚、需求方边界、主席部长草稿发布与分组分人、成果版本与两级审核、日历联动、六类通知、工作积分与申诉、50/50 和加权绩效、归档门禁及重启持久性，不会连接或修改日常数据库。

## 后续迁移建议

- 本地或学校服务器可以恢复到 `Spring Boot + MySQL` 正式实现。
- 当前 `SQLite` 的表结构可以直接迁移到正式数据库，优先迁移 `users`、`work_groups`、`managed_groups`、`user_groups`。
- 当前 `api/src/main/java/org/sasee/nmc/service/MediaCenterService.java` 中的数据结构和接口字段可以继续迁移到正式后端。
- 前端读取失败时可展示本地演示数据；写入失败会明确报错，不会把本地演示数据伪装成真实成功。
- 宣传日历只能由主席或部长的“发布任务”业务入口生成，并由本组织主席或部长在不产生重复数据的前提下修改预计发布日期。
- 临时联调可同时设置 `SASEE_NMC_DB_PATH` 和 `SASEE_NMC_PORT`，避免改动日常数据库或占用默认端口。

## 常见问题

- `8080` 端口被占用：先关闭已有服务，再执行 `npm run api:start`
- 登录失败：确认账号输入的是学号或工号，初始密码为 `123456`
- 数据维护：停止后端后备份 `api/database/sqlite/media_center.db`，不要通过删除数据库排查问题
