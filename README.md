# 学生工作新闻媒体中心管理系统 Demo

一个面向学院学生工作新闻媒体中心的演示系统，支持按身份登录、任务进度管理、工时填报与审核、归档链接管理、成员与工作组展示。

当前项目适合作为 GitHub 演示仓库和本地联调 Demo 使用：

- 前端：`Vue 3 + TypeScript + Vite + Pinia + Vue Router + Tailwind CSS`
- 后端：`JDK 21` 自带 `HttpServer`
- 数据库：`SQLite`

## 项目特性

- 支持 `辅导员 / 主席部长 / 组长 / 骨干` 四类身份登录
- 登录支持 `姓名` 或 `学号`
- 身份数据来自 `SQLite` 数据库，不再使用本地模拟账号作为最终来源
- 首次启动后端时会自动初始化数据库并导入脱敏后的演示数据
- 已适配桌面端和移动端演示
- 当前公开仓库使用的是脱敏演示账号，不包含原始成员名单

## 目录说明

- `src/`：前端页面、组件、状态管理
- `api/src/main/java/`：后端接口源码
- `api/data/init_media_center.sql`：SQLite 初始化脚本
- `api/data/media_center.db`：本地数据库文件，首次启动自动生成

## 本地部署环境

当前仓库已经调整为跨平台启动方式，支持：

- `Windows 10/11`
- `macOS`
- `Linux`

需要提前安装：

- `Node.js 20+`
- `npm 10+`
- `JDK 21`
- `sqlite3`

## 安装说明

### Windows 10/11

建议使用 `PowerShell` 作为命令行终端。

#### 1. 安装 Git

任选其一：

- 安装 [Git for Windows](https://git-scm.com/download/win)
- 或使用：

```powershell
winget install Git.Git
```

#### 2. 安装 Node.js

任选其一：

- 安装 [Node.js LTS](https://nodejs.org/)
- 或使用：

```powershell
winget install OpenJS.NodeJS.LTS
```

#### 3. 安装 JDK 21

任选其一：

- 安装 [Eclipse Temurin 21 JDK](https://adoptium.net/)
- 或使用：

```powershell
winget install EclipseAdoptium.Temurin.21.JDK
```

#### 4. 安装 SQLite

任选其一：

- 安装 [SQLite 官方预编译工具](https://www.sqlite.org/download.html)
- 或使用：

```powershell
winget install SQLite.SQLite
```

#### 5. 重新打开 PowerShell，检查环境

```powershell
node -v
npm -v
javac -version
sqlite3 --version
```

### macOS

如果你使用 Homebrew，可直接执行：

```bash
brew install node
brew install openjdk@21
brew install sqlite
```

安装完成后检查：

```bash
node -v
npm -v
javac -version
sqlite3 --version
```

### Linux

不同发行版安装方式略有不同，下面给出常见示例。

#### Ubuntu / Debian

```bash
sudo apt update
sudo apt install -y nodejs npm openjdk-21-jdk sqlite3
```

#### Fedora

```bash
sudo dnf install -y nodejs npm java-21-openjdk-devel sqlite
```

安装完成后检查：

```bash
node -v
npm -v
javac -version
sqlite3 --version
```

## 首次启动

### 1. 克隆项目

Windows PowerShell：

```powershell
git clone <你的 GitHub 仓库地址>
cd <仓库目录>
```

macOS / Linux：

```bash
git clone <你的 GitHub 仓库地址>
cd <仓库目录>
```

### 2. 安装前端依赖

Windows PowerShell：

```powershell
npm install
```

macOS / Linux：

```bash
npm install
```

### 3. 启动后端

项目根目录执行：

Windows PowerShell：

```powershell
npm run api:start
```

macOS / Linux：

```bash
npm run api:start
```

后端默认监听：

```text
http://localhost:8080
```

首次启动时会自动：

- 编译 `api/src/main/java` 下的 Java 源码
- 创建 `api/data/media_center.db`
- 按 `api/data/init_media_center.sql` 初始化成员、账号和组别关系

### 4. 启动前端

新开一个终端，在项目根目录执行：

Windows PowerShell：

```powershell
npm run dev
```

macOS / Linux：

```bash
npm run dev
```

前端默认地址通常为：

```text
http://localhost:5173
```

浏览器打开后即可访问演示系统。

## 演示账号

当前初始化密码统一为：

```text
123456
```

可直接使用以下方式登录：

- `演示辅导员` / `DEMO0001`
- `演示主席` / `DEMO0002`
- `演示组长01` / `DEMO0005`
- `演示成员01` / `DEMO0006`

登录时支持输入：

- 姓名
- 学号

## 数据库说明

当前身份和组织关系保存在 `SQLite` 数据库中。

主要表：

- `users`
- `work_groups`
- `managed_groups`
- `user_groups`

数据库文件默认不提交到 GitHub，本地首次启动会自动生成。

如果你想重置本地数据库，推荐直接执行跨平台脚本：

```bash
npm run api:reset-db
npm run api:start
```

Windows PowerShell 也可以手动执行：

```powershell
Remove-Item .\\api\\data\\media_center.db -Force
npm run api:start
```

macOS / Linux 也可以手动执行：

```bash
rm -f api/data/media_center.db
npm run api:start
```

## 常用命令

```bash
# 启动前端开发环境
npm run dev

# 编译后端
npm run api:compile

# 启动后端
npm run api:start

# 重置数据库
npm run api:reset-db

# 前端类型检查
npm run check

# ESLint 检查
npm run lint

# 前端打包
npm run build
```

## 本地演示流程

推荐的本地演示方式：

1. 先启动后端：`npm run api:start`
2. 再启动前端：`npm run dev`
3. 打开 `http://localhost:5173`
4. 使用姓名或学号加默认密码登录

## 常见问题

### 1. 登录失败

检查以下内容：

- 后端是否已经启动
- 输入的是姓名或学号，而不是手机号
- 密码是否为 `123456`
- `http://localhost:8080` 是否能正常访问

### 2. 8080 端口被占用

说明本机已有其他服务占用了后端端口。先关闭占用进程，再重新启动后端。

Windows PowerShell 可先检查：

```powershell
Get-NetTCPConnection -LocalPort 8080
```

macOS / Linux 可先检查：

```bash
ss -ltnp '( sport = :8080 )'
```

### 3. 5173 页面打不开

确认前端是否已启动：

```bash
npm run dev
```

### 4. 数据库想重新初始化

推荐直接执行：

```bash
npm run api:reset-db
npm run api:start
```

### 5. Windows 能不能运行

可以。

当前仓库已经把后端编译脚本改成了跨平台版本，`Windows PowerShell`、`macOS`、`Linux` 都可以直接执行：

```powershell
npm run api:start
```

如果你在 Windows 上运行，建议优先使用：

- `PowerShell`
- `Windows Terminal`

不建议优先使用过旧的 `cmd.exe` 环境。

## GitHub 使用建议

如果你准备把项目放到 GitHub，建议保留以下内容：

- 当前 `README.md` 作为仓库首页说明
- `api/README.md` 作为后端补充说明
- `.gitignore` 中忽略本地数据库文件 `api/data/media_center.db`

建议不要提交：

- 本地生成的数据库文件
- `node_modules`
- `api/out`

## 后续演进建议

当前数据库里已经接入：

- 成员账号
- 角色身份
- 工作组关系

下一步可以继续接入数据库的业务数据：

- `activities`
- `tasks`
- `work_hours`
- `archives`
- 密码重置与成员停用

## 补充文档

- 后端说明：`api/README.md`
