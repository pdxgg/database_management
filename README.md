# My DB App

My DB App 是一个基于 Spring Boot 和 Vue 3 的 MySQL Web 管理工具，目标是提供类似 Navicat 的常用数据库管理能力。

![mydb_img1.png](img/mydb_img1.png)

本文档同时面向使用者、开发者和后续接手项目的智能体。开始修改代码前，请先阅读“项目结构”“前端交互模型”“后端调用链”和“当前限制”。

## 1. 当前能力

### 1.1 连接管理

- 新建、编辑、删除、测试 MySQL 连接。
- 同时连接多个 MySQL 实例。
- 记住上次处于连接状态的连接，下次打开前端时自动尝试重连。
- 将连接信息保存到操作系统配置目录。
- 密码使用本机生成的 AES-GCM 密钥加密保存。
- 支持为连接配置默认数据库。

### 1.2 数据库与表浏览

- 浏览连接下的数据库。
- 浏览数据库中的普通表和视图。
- 查看表字段、类型、长度、主键、可空、自增和默认值。
- 分页浏览表数据。
- 对当前表所有字段执行模糊搜索。
- 支持单条新增、编辑、删除。
- 支持勾选多条数据后批量修改、批量删除。
- 没有主键的表仅允许查询和新增，不允许修改或删除。

### 1.3 SQL 查询与执行计划

- 执行单条 SQL。
- 展示查询字段、查询结果、返回行数、影响行数和执行耗时。
- `SELECT` 和 `WITH` 查询会自动执行 `EXPLAIN`。
- 展示 EXPLAIN 字段的中文解释、预计扫描行数、全表扫描数量和索引使用风险。
- SQL 查询最大返回行数和超时时间可配置。
- 禁止一次执行多条 SQL。
- 危险 SQL 必须经过前端二次确认，后端也会校验确认标记。

### 1.4 导入、导出与备份

- 单表导出 CSV、表结构 SQL、表结构和数据 SQL。
- 批量勾选普通表，合并导出：
  - 仅表结构 SQL
  - 仅 INSERT 数据 SQL
  - 表结构和 INSERT 数据 SQL
- 批量勾选普通表，分别生成数据文件并打包为 ZIP：
  - CSV
  - Excel XLSX
  - JSON
- CSV 使用 UTF-8 BOM，降低 Excel 打开中文乱码的概率。
- Excel 第一行为字段表头，数据从第二行开始，并包含冻结表头和自动筛选。
- 支持将 CSV、XLSX、JSON 数据批量插入指定表。
- 支持整个连接级别的 SQL 备份和覆盖恢复。

### 1.5 CRUD 代码生成

- 批量勾选普通表生成 ZIP。
- 后端生成 Spring Boot JDBC 三层 CRUD：
  - `domain`
  - `repository`
  - `service`
  - `controller`
- 前端生成 Vue 3 + Element Plus：
  - API 文件
  - 基础 CRUD 页面
- ZIP 内附带接入目标项目的 `README.md`。

## 2. 技术栈与运行要求

### 后端

- Java 21
- Spring Boot 4.0.6
- Spring Web
- Spring JDBC
- MySQL Connector/J
- Jackson
- Apache POI：Excel 导入导出
- Apache Commons CSV：CSV 导入导出
- Maven

### 前端

- Vue 3
- TypeScript
- Element Plus
- Axios
- Vite 6
- Node.js `>=20 <24`，建议 Node.js 22 LTS

## 3. 总体架构

```mermaid
flowchart LR
    UI["Vue 3 单页界面<br/>App.vue"] --> API["Axios /api 请求"]
    API --> Proxy["Vite 开发代理<br/>localhost:5173 -> localhost:9006"]
    Proxy --> Controller["Spring Controller"]
    Controller --> Service["Spring Service"]
    Service --> Repository["Repository / JDBC"]
    Repository --> MySQL["目标 MySQL 实例"]
    Repository --> Config["本地加密连接配置"]
```

后端遵循三层架构：

```text
Controller -> Service -> Repository -> MySQL / 本地文件
```

- `Controller`：定义 HTTP API、接收参数、返回 JSON 或下载文件。
- `Service`：组织业务流程、转换请求和响应模型。
- `Repository`：执行 JDBC、读取元数据、拼装 SQL、持久化本地连接配置。
- `ApiExceptionHandler`：将异常统一转换为 `{ "message": "..." }`。

## 4. 项目目录

```text
my_db_app/
├── pom.xml
├── README.md
├── src/
│   ├── main/
│   │   ├── java/com/pdx/my_db_app/
│   │   │   ├── MyDbAppApplication.java
│   │   │   ├── common/
│   │   │   │   └── ApiExceptionHandler.java
│   │   │   ├── config/
│   │   │   │   └── WebConfig.java
│   │   │   ├── connection/
│   │   │   │   ├── ConnectionController.java
│   │   │   │   ├── ConnectionService.java
│   │   │   │   ├── ConnectionRepository.java
│   │   │   │   └── ConnectionProfile.java
│   │   │   ├── database/
│   │   │   │   ├── DatabaseController.java
│   │   │   │   ├── DatabaseService.java
│   │   │   │   ├── DatabaseRepository.java
│   │   │   │   └── DataTransferService.java
│   │   │   ├── backup/
│   │   │   │   ├── BackupController.java
│   │   │   │   ├── BackupService.java
│   │   │   │   └── BackupRepository.java
│   │   │   └── generator/
│   │   │       ├── CodeGeneratorController.java
│   │   │       ├── CodeGeneratorService.java
│   │   │       └── CodeGeneratorRepository.java
│   │   └── resources/
│   │       └── application.yaml
│   └── test/java/com/pdx/my_db_app/
│       ├── MyDbAppApplicationTests.java
│       ├── DangerousSqlTests.java
│       └── CodeGeneratorServiceTests.java
└── frontend/
    ├── package.json
    ├── vite.config.ts
    ├── scripts/
    │   └── run-tool.mjs
    └── src/
        ├── main.ts
        ├── api.ts
        ├── App.vue
        └── style.css
```

注意：`frontend/src` 中可能存在 TypeScript 编译产生的同名 `.js` 文件。实际开发入口是 `.ts` 和 `.vue` 文件。

## 5. 后端业务域与调用链

### 5.1 连接管理 `connection`

职责：

- `ConnectionController`：连接配置 CRUD、测试连接、返回配置目录。
- `ConnectionService`：打开 JDBC 连接并构造 MySQL JDBC URL。
- `ConnectionRepository`：连接配置文件读写、校验、AES-GCM 加解密。
- `ConnectionProfile`：连接数据模型；通过 `publicView()` 返回前端时隐藏密码。

关键调用链：

```text
保存连接
POST /api/connections
-> ConnectionController.save
-> ConnectionService.save
-> ConnectionRepository.save
-> 密码 AES-GCM 加密
-> connections.json
```

```text
打开数据库连接
业务 Repository
-> ConnectionService.open(connectionId, database)
-> ConnectionRepository.get(connectionId)
-> 解密密码
-> DriverManager.getConnection(...)
```

JDBC 连接默认参数：

```text
useUnicode=true
characterEncoding=utf8
serverTimezone=UTC
allowMultiQueries=false
useSSL=false
connectTimeout=5000
socketTimeout=30000
```

`allowMultiQueries=false` 是额外的安全限制，SQL 查询界面也会在应用层禁止一次执行多条 SQL。

### 5.2 数据库管理 `database`

职责：

- `DatabaseController`：数据库、表、字段、数据 CRUD、SQL 查询和导出 API。
- `DatabaseService`：三层架构中的业务转发与响应模型转换。
- `DatabaseRepository`：JDBC 元数据读取、分页查询、数据修改、SQL 执行、EXPLAIN 和 SQL 导出。
- `DataTransferService`：CSV、Excel、JSON 的批量导入导出。

表数据读取调用链：

```text
GET .../tables/{table}/rows
-> DatabaseController.rows
-> DatabaseService.rows
-> DatabaseRepository.rows
-> 校验表存在
-> 构造搜索、排序、分页 SQL
-> 返回 columns / primaryKeys / rows / total / page / size
```

数据修改约束：

- 新增、修改均校验字段名必须存在于目标表。
- 修改和删除必须携带完整主键。
- 单条修改、批量修改、批量删除均通过预编译参数绑定执行。
- 批量修改和批量删除使用事务，异常时回滚。
- 表名和字段名通过元数据校验并使用反引号转义。

SQL 查询调用链：

```text
前端先请求 POST .../query/risk
-> DatabaseRepository.dangerReason
-> 如危险则前端弹出二次确认
-> POST .../query，携带 confirmed=true
-> DatabaseRepository.execute 再次执行后端校验
-> 执行 SQL
-> SELECT/WITH 自动执行 EXPLAIN
-> 返回结果和执行计划
```

### 5.3 数据导入导出 `DataTransferService`

批量 CSV、Excel、JSON 导出流程：

```text
POST .../databases/{database}/export/data/{format}
-> DataTransferService.export
-> 校验只能导出普通表
-> 每张表执行 SELECT *
-> 每张表生成一个数据文件
-> 所有文件写入 ZIP
-> 返回浏览器下载
```

文件命名：

```text
ZIP：格式-数据库-yyyy-MM-dd-HH-mm.zip
ZIP 内：格式-表名称-yyyy-MM-dd-HH-mm.ext
```

导入流程：

```text
POST .../tables/{table}/import
-> 按扩展名解析 CSV / XLSX / JSON
-> 第一行或对象键作为字段名
-> 校验字段均存在于目标表
-> 使用 PreparedStatement 批量 INSERT
-> 全部成功后提交，任意失败则整批回滚
```

导入当前是“插入”语义，不是覆盖或 Upsert。导入前不会自动清空目标表。

### 5.4 连接备份与恢复 `backup`

职责：

- `BackupController`：流式下载备份和接收恢复文件。
- `BackupService`：校验上传文件并建立 UTF-8 Reader/Writer。
- `BackupRepository`：遍历业务数据库、生成 SQL、解析并执行恢复 SQL。

备份包含：

- 每个业务数据库的创建语句。
- 普通表结构。
- 普通表数据。
- 视图结构。

备份排除：

- `information_schema`
- `mysql`
- `performance_schema`
- `sys`
- 数据库账户、权限、存储过程、函数、事件和触发器。

备份使用流式响应，文件名为：

```text
mysql-backup-yyyy-MM-dd-HH-mm.sql
```

恢复会按分号拆分并执行备份 SQL，其中可能包含 `DROP`、`CREATE` 和 `INSERT`。前端会显示高风险二次确认，但恢复接口本身应仅在可信本地环境使用。

### 5.5 代码生成 `generator`

职责：

- `CodeGeneratorController`：接收批量生成配置并下载 ZIP。
- `CodeGeneratorRepository`：使用 JDBC 元数据读取表、字段和主键。
- `CodeGeneratorService`：生成 Java、TypeScript、Vue 和接入说明。

生成流程：

```text
POST .../code-generation
-> 校验包名和模块名
-> 加载所选普通表元数据
-> 要求每张表有且只有一个主键
-> 根据 JDBC 类型映射 Java 类型
-> 生成三层后端代码和 Vue CRUD 页面
-> 写入 ZIP
```

生成代码是基础模板，不包含鉴权、分页、复杂校验、权限按钮和业务规则。

### 5.6 公共配置与错误处理

`WebConfig` 当前允许任意来源访问 `/api/**`：

```text
allowedOriginPatterns("*")
allowedMethods("*")
allowedHeaders("*")
exposedHeaders("*")
```

该配置用于避免不同域名、IP 和端口访问时出现 `Invalid CORS request`。它没有来源限制，只适合明确接受跨域风险的部署环境。

`ApiExceptionHandler` 的错误响应统一为：

```json
{
  "message": "错误说明"
}
```

前端 Axios 响应拦截器会将该 `message` 转换为 JavaScript `Error`。

## 6. 后端 API 路由

所有接口均以 `/api` 开头。

### 6.1 连接 API

| 方法 | 路径 | 用途 |
| --- | --- | --- |
| GET | `/connections` | 查询已保存连接，返回结果不包含密码 |
| GET | `/connections/config-location` | 查询连接配置保存目录 |
| POST | `/connections` | 新建或更新连接 |
| DELETE | `/connections/{id}` | 删除连接 |
| POST | `/connections/test` | 测试尚未保存的连接表单 |
| POST | `/connections/{id}/test` | 测试已保存连接 |

### 6.2 元数据与表数据 API

以下路径前缀为 `/connections/{connectionId}`。

| 方法 | 路径 | 用途 |
| --- | --- | --- |
| GET | `/databases` | 查询数据库列表 |
| GET | `/databases/{database}/tables` | 查询普通表和视图 |
| GET | `/databases/{database}/tables/{table}/columns` | 查询表字段 |
| GET | `/databases/{database}/tables/{table}/rows` | 分页查询表数据 |
| POST | `/databases/{database}/tables/{table}/rows` | 新增一条数据 |
| PUT | `/databases/{database}/tables/{table}/rows` | 按主键修改一条数据 |
| DELETE | `/databases/{database}/tables/{table}/rows` | 按主键批量删除 |
| PUT | `/databases/{database}/tables/{table}/rows/batch` | 按主键批量修改 |

分页查询参数：

```text
page=1
size=50
sort=字段名
direction=asc|desc
search=模糊搜索内容
```

### 6.3 SQL API

| 方法 | 路径 | 用途 |
| --- | --- | --- |
| POST | `/connections/{connectionId}/query/risk` | 判断 SQL 是否危险 |
| POST | `/connections/{connectionId}/query` | 执行单条 SQL |

请求示例：

```json
{
  "database": "example",
  "sql": "SELECT * FROM users",
  "confirmed": false
}
```

查询响应主要字段：

```json
{
  "columns": ["id", "name"],
  "rows": [{ "id": 1, "name": "Alice" }],
  "affectedRows": -1,
  "rowCount": 1,
  "elapsedMs": 12,
  "explain": {
    "columns": ["id", "select_type", "table", "type", "key", "rows", "Extra"],
    "rows": []
  }
}
```

### 6.4 导入导出 API

以下路径前缀为 `/connections/{connectionId}/databases/{database}`。

| 方法 | 路径 | 用途 |
| --- | --- | --- |
| GET | `/tables/{table}/export/csv` | 单表 CSV |
| GET | `/tables/{table}/export/structure` | 单表结构 SQL |
| GET | `/tables/{table}/export/sql` | 单表结构和数据 SQL |
| POST | `/export/insert-sql` | 多表 INSERT SQL |
| POST | `/export/structure-sql` | 多表结构 SQL |
| POST | `/export/full-sql` | 多表结构和数据 SQL |
| POST | `/export/data/csv` | 多表 CSV ZIP |
| POST | `/export/data/excel` | 多表 Excel ZIP |
| POST | `/export/data/json` | 多表 JSON ZIP |
| POST | `/tables/{table}/import` | 导入 CSV、XLSX 或 JSON |

批量导出请求体：

```json
{
  "tables": ["users", "orders"]
}
```

导入接口使用 `multipart/form-data`，文件字段名为 `file`。

### 6.5 备份与恢复 API

| 方法 | 路径 | 用途 |
| --- | --- | --- |
| GET | `/connections/{connectionId}/backup` | 下载连接级 SQL 备份 |
| POST | `/connections/{connectionId}/backup/restore` | 上传并执行 SQL 备份 |

### 6.6 代码生成 API

| 方法 | 路径 | 用途 |
| --- | --- | --- |
| POST | `/connections/{connectionId}/databases/{database}/code-generation` | 批量生成 CRUD ZIP |

请求示例：

```json
{
  "tables": ["sys_user", "sys_role"],
  "packageName": "com.example.app",
  "moduleName": "system",
  "tablePrefix": "sys_",
  "author": "developer"
}
```

## 7. 前端结构与交互模型

### 7.1 前端没有 Vue Router

当前项目没有安装或使用 `vue-router`。整个前端是一个由 `App.vue` 承载的单页工作台。

用户所看到的“页面切换”由以下状态控制：

| 状态 | 作用 |
| --- | --- |
| `selectedConnection` | 当前操作的连接 |
| `connectionDatabases` | 每个已连接实例对应的数据库列表，同时代表在线连接状态 |
| `selectedDatabase` | 当前数据库 |
| `selectedTable` | 当前表 |
| `activeTab` | 当前工作区标签：`data`、`structure`、`sql` |
| `rows` / `rowColumns` / `primaryKeys` | 当前表数据和元信息 |
| `tableColumns` | 当前表结构 |
| `queryResult` / `queryResultTab` | SQL 查询结果和 EXPLAIN 标签 |
| `connectionDialog` 等布尔值 | 控制不同业务弹窗 |

如果未来引入 Vue Router，应先拆分 `App.vue`，再为连接工作台、SQL 编辑器等页面设计 URL。当前不要假设存在 `/connections/...` 的前端浏览器路由，这些路径全部是后端 API 路由。

### 7.2 前端文件职责

- `main.ts`
  - 创建 Vue 应用。
  - 全局安装 Element Plus。
  - 加载全局样式并挂载 `App.vue`。
- `api.ts`
  - 创建 Axios 实例，`baseURL` 为 `/api`，默认超时 35 秒。
  - 将后端 `{ message }` 转为 JavaScript `Error`。
  - 提供路径参数编码函数 `enc()`。
- `App.vue`
  - 保存全部工作台状态。
  - 定义全部用户交互函数。
  - 渲染连接树、数据工作区、SQL 工作区和弹窗。
- `style.css`
  - 定义工作台、侧边栏、数据编辑器、EXPLAIN 和弹窗样式。
- `vite.config.ts`
  - 前端端口固定为 `5173`。
  - 将 `/api` 代理到 `http://localhost:9006`。
- `scripts/run-tool.mjs`
  - 统一启动 Vite 和 `vue-tsc`。
  - macOS 下如果检测到 Codex.app 内置 Node，会优先改用 `/opt/homebrew/bin/node`，避免 Rollup 原生模块签名冲突。

### 7.3 工作台布局

```text
顶部工具栏
├── 新建连接
├── SQL 查询
├── 批量导出
├── 导入数据
├── 代码生成
├── 备份与恢复
└── 配置位置

左侧连接树
└── 连接
    └── 数据库
        └── 表 / 视图

右侧工作区
├── 欢迎页
├── 表数据
├── 表结构
└── SQL 查询
    ├── 查询结果
    └── 执行计划 EXPLAIN
```

### 7.4 核心前端交互流程

应用启动：

```text
onMounted
-> loadProfiles()
-> GET /connections
-> GET /connections/config-location
-> 从 localStorage 读取 my-db-app-connected
-> 对上次在线的连接逐个静默重连
```

保存连接：

```text
新建连接 / 编辑连接
-> connectionDialog
-> 可先 testForm()
-> saveConnection()
-> POST /connections
-> 重新 loadProfiles()
```

连接与浏览：

```text
点击连接
-> connect(profile)
-> POST /connections/{id}/test
-> GET /connections/{id}/databases
-> 将数据库列表写入 connectionDatabases[id]

展开数据库
-> loadTables(profile, database)
-> GET .../tables
-> 使用 connectionId:database 作为 tables 缓存键

点击表
-> openTable(...)
-> 并行 loadRows() + loadColumns()
-> activeTab = data
```

新增与编辑数据：

```text
openInsert() / openEdit(row)
-> 根据字段元数据构造 rowForm
-> 可空字段通过 nullFields 区分 NULL 和空字符串
-> saveRow()
-> POST 或 PUT .../rows
-> 重新加载当前页数据
```

SQL 执行：

```text
executeSql()
-> POST .../query/risk
-> 若 dangerous=true，显示二次确认
-> POST .../query，危险 SQL 携带 confirmed=true
-> 展示结果和 EXPLAIN
```

批量导出：

```text
openBatchExport()
-> 加载数据库表
-> 默认选中所有普通表
-> 用户选择格式和表
-> batchExport()
-> 请求 Blob
-> 浏览器创建临时 URL 并下载
```

导入：

```text
openImportData()
-> 选择普通表
-> 拖入 CSV / XLSX / JSON
-> 二次确认
-> multipart/form-data 上传
-> 成功后刷新当前表
```

连接在线状态持久化：

- `connections.json` 保存“连接配置”。
- 浏览器 `localStorage` 的 `my-db-app-connected` 保存“上次哪些连接处于在线状态”。
- `connectionDatabases` 只存在于当前前端运行内存中。
- 关闭前端不会在后端维护长连接；每次后端操作都会按连接配置重新打开 JDBC Connection。

## 8. 连接配置持久化与安全

连接配置目录按以下优先级确定：

1. Spring 属性 `app.config-dir`
2. 环境变量 `MY_DB_APP_CONFIG_DIR`
3. Windows：`%APPDATA%\MyDbApp`
4. Linux/macOS：`$XDG_CONFIG_HOME/my-db-app` 或 `~/.config/my-db-app`

目录中包含：

| 文件 | 用途 |
| --- | --- |
| `connections.json` | 连接配置与加密后的密码 |
| `secret.key` | 本机 AES 密钥 |

密码保存流程：

```text
明文密码
-> 每次保存生成随机 12 字节 IV
-> AES/GCM/NoPadding 加密
-> IV 和密文使用 Base64 写入 connections.json
```

在支持 POSIX 权限的系统中：

- 配置目录权限设为仅所有者可读、写、进入。
- 配置文件和密钥文件设为仅所有者可读写。

不要提交 `connections.json` 和 `secret.key`。如果丢失 `secret.key`，已有连接密码将无法解密。

## 9. 危险 SQL 保护

当前会被识别为危险 SQL 的情况：

- 没有 `WHERE` 的全表 `UPDATE`。
- 没有 `WHERE` 的全表 `DELETE`。
- 使用 `WHERE 1=1`、`WHERE 0=0`、`WHERE TRUE` 的全表修改或删除。
- `DROP`、`TRUNCATE`。
- `ALTER`、`RENAME`。
- `GRANT`、`REVOKE`、`CREATE USER`、`ALTER USER`、`DROP USER`。

保护分两层：

1. 前端先调用 `/query/risk`，危险时显示二次确认。
2. 后端 `/query` 再次执行相同校验，没有 `confirmed=true` 时拒绝执行。

当前危险 SQL 检测使用规则表达式，不是完整 SQL AST 解析器。复杂 SQL、方言、嵌套语句仍可能存在漏判；本项目当前定位为可信本地环境中的开发工具，不应直接暴露到公网。

## 10. 配置项

`src/main/resources/application.yaml`：

```yaml
server:
  address: 127.0.0.1
  port: 9006
spring:
  application:
    name: my_db_app
  jackson:
    default-property-inclusion: non_null
  servlet:
    multipart:
      max-file-size: 512MB
      max-request-size: 512MB
app:
  query:
    max-rows: 500
    timeout-seconds: 30
```

主要配置说明：

| 配置 | 默认值 | 用途 |
| --- | --- | --- |
| `server.address` | `127.0.0.1` | 仅监听本机，避免便携版服务暴露到局域网 |
| `server.port` | `9006` | 后端 HTTP 端口 |
| `app.config-dir` | 空 | 显式指定连接配置目录 |
| `app.query.max-rows` | `500` | 表分页单页上限和 SQL 查询最大返回行数 |
| `app.query.timeout-seconds` | `30` | JDBC 查询超时 |
| `spring.servlet.multipart.max-file-size` | `512MB` | 单个导入或恢复文件上限 |
| `spring.servlet.multipart.max-request-size` | `512MB` | multipart 请求上限 |

## 11. 启动与验证

### 11.1 启动后端

需要 Java 21 和 Maven：

```bash
mvn spring-boot:run
```

后端默认地址：

```text
http://localhost:9006
```

### 11.2 启动前端

```bash
cd frontend
npm install
npm run dev
```

前端默认地址：

```text
http://localhost:5173
```

如果提示 `Port 5173 is already in use`，说明已有 Vite 进程正在运行。应停止旧进程后再启动，不要依赖自动切换到其他端口，因为开发代理和 CORS 排查会变得混乱。

在 IntelliJ IDEA 中启动时，建议将 Node interpreter 设置为系统 Node，例如：

```text
/opt/homebrew/bin/node
```

### 11.3 测试与构建

```bash
mvn test
cd frontend && npm run build
```

当前测试覆盖：

- Spring Boot 上下文启动。
- 连接配置持久化相关行为。
- 危险 SQL 判断。
- 代码生成器基础逻辑。

前端当前没有自动化测试，主要通过 TypeScript 检查和 Vite 生产构建验证。

## 12. 便携版打包

便携版不使用 Nginx。Maven 会将 `frontend/dist` 作为 Spring Boot 静态资源放入应用 JAR，运行时由 Spring Boot 同时提供页面和 `/api`。

每个平台压缩包包含：

```text
my-db-app-{version}-{platform}/
├── app/
│   ├── my-db-app.jar
│   └── lib/
├── runtime/
├── config/application.yaml
├── data/
├── logs/
├── README.txt
└── 平台启停脚本
```

- `app/`：应用 JAR、Vue 静态资源和 Java 运行依赖。
- `runtime/`：对应操作系统和 CPU 架构的 Java 21 运行时。
- `data/`：便携版连接配置和本机加密密钥。
- `logs/`：运行日志。
- 目标电脑不需要安装 Java、Node.js、Maven 或 Nginx。
- 服务仅监听 `127.0.0.1:9006`。

构建命令：

```bash
./packaging/build-portable.sh macos-arm64
./packaging/build-portable.sh macos-x64
./packaging/build-portable.sh windows-x64
./packaging/build-portable.sh all
```

产物写入 `release/`：

```text
release/my-db-app-0.0.1-macos-arm64.zip
release/my-db-app-0.0.1-macos-x64.zip
release/my-db-app-0.0.1-windows-x64.zip
```

macOS 解压后双击 `start.command` 启动，双击 `stop.command` 停止。Windows 解压后双击 `start.bat` 启动，双击 `stop.bat` 停止。启动后访问：

```text
http://127.0.0.1:9006
```

构建限制：

- macOS ARM64 优先使用 `jdk/openjdk-21_macos-aarch64_bin.tar.gz`。
- macOS x64 优先使用 `jdk/openjdk-21_macos-x64_bin.tar.gz`。
- Windows x64 优先使用 `jdk/openjdk-21_windows-x64_bin.zip`；本地不存在时才从 Eclipse Adoptium 下载并缓存。
- Windows 包可以在 macOS 上组装，但必须在真实 Windows x64 系统上完成最终启动验证。
- 如果目标 Windows 是 ARM64，需要增加对应的 Windows ARM64 JRE 和构建目标。
- `release/` 和 `packaging/cache/` 已被 Git 忽略。

## 13. 常见开发任务定位

| 要修改的能力 | 优先查看文件 |
| --- | --- |
| 连接字段、加密、配置目录 | `connection/ConnectionProfile.java`、`ConnectionRepository.java` |
| JDBC URL 或连接参数 | `connection/ConnectionService.java` |
| 表数据查询、CRUD、SQL 执行、EXPLAIN | `database/DatabaseRepository.java` |
| 数据库相关 HTTP API | `database/DatabaseController.java` |
| CSV、Excel、JSON 导入导出 | `database/DataTransferService.java` |
| 整个连接备份与恢复 | `backup/BackupRepository.java` |
| CRUD 代码生成模板 | `generator/CodeGeneratorService.java` |
| 前端交互、状态、弹窗、工作区 | `frontend/src/App.vue` |
| Axios 错误处理 | `frontend/src/api.ts` |
| 前端样式 | `frontend/src/style.css` |
| 本地跨域 | `config/WebConfig.java` |
| 查询限制、端口、上传大小 | `application.yaml` |
| macOS、Windows 便携包 | `packaging/build-portable.sh`、`packaging/templates/` |

新增后端能力时，优先保持当前分层：

```text
Controller：HTTP 协议
Service：业务编排
Repository：JDBC / 文件访问
```

新增前端大型能力时，应优先从 `App.vue` 拆出组件和 composable，避免继续扩大单文件复杂度。

## 14. 当前限制与后续优化方向

### 安全限制

- 没有登录、鉴权、权限隔离和审计日志。
- CORS 允许任意来源、方法和请求头访问 `/api/**`。
- JDBC 固定 `useSSL=false`。
- 危险 SQL 使用规则匹配，不能覆盖所有复杂语句。
- 备份恢复接口会直接执行上传 SQL。
- 该应用应仅运行在可信本地环境，不应直接部署到公网。

### 数据与性能限制

- 每次业务操作重新创建 JDBC Connection，没有连接池和长期会话管理。
- 批量 CSV、Excel、JSON 导出会将 ZIP 保存在内存后一次返回。
- Excel 大表导出使用 `XSSFWorkbook`，超大数据量可能占用大量内存。
- CSV、Excel、JSON 导入会先完整解析到内存。
- SQL 备份导出是流式的，但恢复仍会解析并逐条执行。
- 表数据搜索会对所有字段执行 `CAST(... AS CHAR) LIKE`，大表上可能较慢。
- SQL 查询结果最多返回 `app.query.max-rows` 行。

### 功能限制

- 仅支持 MySQL。
- 前端没有 Vue Router、状态管理库和组件拆分。
- 表数据编辑对复杂类型主要使用文本输入框。
- 批量数据导入只支持 INSERT，不支持 Upsert、覆盖策略和字段映射。
- 代码生成器只支持有且只有一个主键的普通表。
- 备份不包含账户、权限、触发器、函数、存储过程和事件。
- 没有 SQL 历史、收藏、格式化、自动补全、事务会话和查询取消。

推荐后续优先级：

1. 增加数据库连接池和连接生命周期管理。
2. 拆分 `App.vue`，引入组件、composable 和 Vue Router。
3. 使用 SQL Parser 改进危险 SQL 检测。
4. 为大数据导入导出增加流式处理、进度和取消能力。
5. 增加操作审计、鉴权和只读模式。
6. 增加 SQL 历史、格式化、自动补全和收藏。

## 15. 给后续智能体的接手说明

开始工作前：

1. 先阅读本 README 和目标业务域的 Controller、Service、Repository。
2. 不要假设前端存在 Vue Router；当前导航由 `App.vue` 状态控制。
3. 不要把浏览器 `localStorage` 在线状态与后端连接配置持久化混为一谈。
4. 修改数据库标识符相关逻辑时，必须继续做元数据校验和反引号转义。
5. 修改更新、删除逻辑时，必须保留主键约束和批量事务回滚。
6. 修改 SQL 执行逻辑时，必须保留单语句限制、超时、最大行数和危险 SQL 后端校验。
7. 修改导入恢复逻辑时，必须明确事务、覆盖范围和失败行为。
8. 完成代码修改后至少运行：

```bash
mvn test
cd frontend && npm run build
```

如果新增了 API，请同步更新本 README 的“后端 API 路由”和对应调用链；如果引入了真正的前端路由，也必须更新“前端没有 Vue Router”章节。
