# 明理 · 法律论证标注与教学支持系统

用于裁判文书的独立标注、多人裁定、成果交换与教学练习。协作版使用 Vue 3、Spring Boot、MyBatis 和 MySQL。初始数据为虚构案例，适合本地课程演示。请使用脱敏材料。

## 先在 Windows 上运行

**双击项目根目录的 `启动完整系统.cmd`。** 启动器会检查 `backend\target\mingli-1.0.0.jar`。这个文件把明理的网页、Java 后端和后端依赖打包在一起。它由本项目生成，无需到网上单独搜索下载。

| 拿到的文件 | 本机需要准备 | 启动时会发生什么 |
| --- | --- | --- |
| Git 拉取的源码 | JDK 21、MySQL Server 8、Node.js 24（含 npm）、Maven 3.9 | Git 忽略了构建产物。缺少 JAR 时，启动器会先构建网页，再用 Maven 测试、打包并启动。首次下载依赖需要联网。 |
| 项目组制作的本机运行包 | Java 21、MySQL Server 8 | 将整个 ZIP 解压到同一文件夹，保留子目录，再双击启动。已有 JAR 时跳过构建，无需 Node.js、Maven 或 Docker。 |

1. 启动窗口会显示使用的 Java 和 MySQL 目录。启动器优先选用 Java 21，能识别常见 JDK 和部分 IntelliJ IDEA、PyCharm 自带的 Java。它只为当前启动进程及子进程设置 `JAVA_HOME`、`MYSQL_HOME` 和 `PATH`，不会改变其他项目的默认 Java。若检测失败，请将前两个变量分别指向安装根目录。MySQL 的 bin 目录需同时有 `mysqld.exe` 和 `mysqladmin.exe`。
2. 启动器仅监听本机，在 `%LOCALAPPDATA%\MingliCourt` 创建独立数据目录，在 33681 端口启动独立 MySQL 实例。它不会连接或修改已有 3306 实例。首次启动会生成数据库凭据，完成迁移后初始化七个示例账号和 T01 任务。
3. 等窗口显示初始密码并打开 [本机工作台](http://127.0.0.1:18081)。首次可用大写账号 `A` 登录。若浏览器没有自动打开，手动访问同一地址。点击右上角姓名可以修改个人密码，已修改的密码优先于初始密码。
4. 误关黑色窗口后，重新双击 `启动完整系统.cmd`。启动器会核对正在运行的应用和数据库，重新显示初始密码并打开网页。使用结束后，在启动窗口按回车并等待数据库正常停止。如果提示端口被其他程序占用，请先确认占用情况。只有在这套系统完全停止后，才使用下方命令更换端口。

```powershell
powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File .\scripts\local.ps1 -Port 18082 -DatabasePort 33682
```

完整系统使用 MySQL 保存数据。旧版离线演示保存在浏览器中的草稿不会自动导入。

### 更新源码和制作本机运行包

日常双击会复用已有 JAR。拉取新版源码后，先在原启动窗口按回车停止系统，再在项目根目录的 PowerShell 中运行以下命令，重新打包并启动。

```powershell
powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File .\scripts\local.ps1 -Rebuild
```

如需把同一版程序交给老师或组员，确认能打开登录页后按回车停止，在项目根目录执行以下命令。把生成的 ZIP 交给对方即可。包中只含启动文件、说明和 JAR，不含你的数据库、上传文书、个人密码或本机配置。对方在新电脑上首次启动时会得到自己的示例数据和初始密码。

```powershell
New-Item -ItemType Directory -Force release | Out-Null
tar.exe -a -cf release/mingli-windows.zip --options zip:hdrcharset=UTF-8 启动完整系统.cmd scripts/local.ps1 backend/target/mingli-1.0.0.jar README.md
```

## 五分钟演示核心流程

| 登录名 | 身份         | 可试的操作                                         |
| ------ | ------------ | -------------------------------------------------- |
| A、B   | 标注员甲、乙 | 分别查看个人标注集，核对并提交关系图示             |
| C      | 裁定者       | 比对正式提交，处理分歧，复核图示并定稿             |
| ADMIN  | 项目负责人   | 管理账号、文书、指南、任务、试标、质量反馈和审计   |
| E      | 领域专家     | 处理分派给自己的疑难事项，要求补充或给出结论与依据 |
| T      | 教师         | 导入定稿 JSON，核对标准图，发布练习，查看进度      |
| S      | 学生         | 学习、保存个人练习、提交后对照标准结果             |

示例账号初始共用本机生成或部署时指定的 `SEED_PASSWORD`。多用户演示前请分别改密，或由负责人创建新账号。

**同一浏览器可同时演示多个角色。** 用 `ADMIN` 登录后，复制当前标签页三次，在三个登录页分别登录 `A`、`B`、`C`，无需在原页退出。回到 `ADMIN` 创建任务后，其他三页点击「刷新」即可看到分配的任务。每页可单独退出。修改密码会让同一浏览器会话中该账号的所有登录失效，其他账号不受影响。

本机地址或 HTTPS 下，支持 Web Locks 和会话存储的浏览器可在刷新后恢复当前标签页的账号。若浏览器不支持该功能，刷新后需重新登录。每个登录独立计算 60 分钟的空闲时间。

1. 用 A 进入「任务管理 → 进入工作台」。T01 的 D01 已完成指南确认、统一切割和要素复核。第 7 版草稿显示 P1「被告已签收货物」支持 P2「被告应支付货款」。勾选「已核对图示」，提交并记下回执。修改关系后要保存并重新生成图示。
2. 用 B 提交同一篇文书。乙的局部编号为 Q7、Q8，示例关系是「反对」。标注员无法从个人接口读取对方的草稿。
3. 用 C 进入「比对与裁定」，点击「比对最新提交」，选择候选并填写理由。也可修改结果、排除该项或转给 E。确认关系后按裁定版生成图示，核对对象、方向和角色，确认定稿。
4. C 或该任务创建者在「查看成果」下载同一版本的 JSON、SVG、PNG。多篇任务要等全部文书定稿才能导出。A、B 可在「个人对照」查看原始提交和定稿的差异。
5. T 在「教学练习」导入 JSON，预览后确认新建副本，选中该成果，核对图示并分配给 S。S 完成练习后可看标准答案。T 看到的是提交人数和已交版本，学生草稿不进入统计。

## 从空白材料创建任务

- ADMIN 在「文书与指南」上传 UTF-8 TXT、DOCX 或可提取文字的 PDF，也可直接录入文本。每个文件最多 10 MiB，正文最多 100,000 个 Unicode 码点。纯扫描件请先转换为文字。系统提示重复文件和重复案号，用户决定是否继续。
- 填写标题、案号、法院和案由。系统尝试在「本院认为」与「判决如下」之间确定候选范围。人工调整起止位置后点击「按区间取文」，核对校正稿再确认。每次校正保留独立版本，过往任务仍使用原绑定版本。
- 可使用示例指南 G03，或上传自己的指南，核对 JSON 中的要素类别、子类型和五类关系规则后发布。关系槽按来源在前、目标在后排列，`either` 可引用命题或其他关系，`variadic` 允许额外前提。新版指南不会替换历史任务的指南。
- 在「创建任务」按篇选择确认稿、至少两名不同标注员和一名裁定者。选择「独立试标」可以单独收集分歧，负责人可查看差异并记录指南校准意见。
- 正式标注员先确认任务绑定的指南，再依次提交个人切割、要素和关系。裁定者在各阶段比对个人正式提交，确认统一切割、复核要素、确认关系。每篇至少两人提交可比对，本实现要求已分配的全部标注员交齐后推进阶段。
- 进入「个人切割」后，可以先点「按标点自动分段」，再在原文两个字之间点击拆分。点绿色分隔线或右侧「与上段合并」即可合段。点预览中的段落可定位原文，误操作可以撤销。核对后点击「提交个人切割」。裁定者可在比对页直接调整统一分段。
- 切割只统计内部边界。两人一致性等于交集大小除以并集大小，都为空时记 100%。多人取所有两两组合的最低原始值，必须严格大于 80%。若未达标，由裁定者发布反馈，成员修订再交。反馈对本篇成员可见，避免在公开反馈中泄露个人答案。
- 工作台停笔约 900 毫秒后自动保存，手动保存与自动保存使用同一队列。版本冲突时先核对服务端草稿再选择。提交结果不明确时保留页面，使用「查询提交状态」或「原请求重试」。重新打开页面可恢复最后一次已持久化的草稿并查看提交历史。

## 架构与代码位置

```text
浏览器  Vue 3 + Vue Router + Vite
   │  同源 /api，HTTP 会话 Cookie + 标签页登录标识
   ├─ Compose 部署  Nginx 终止 TLS 并转发 /api
   └─ Windows 本机  Spring Boot 同时提供静态页面
                      │
              Spring Boot 分层单体
       任务 ── 标注 ── 裁定 ── 成果与教学
                      │
             MyBatis + MySQL InnoDB
                原件目录 / 文件卷
```

| 位置                                                     | 责任                                                                        |
| -------------------------------------------------------- | --------------------------------------------------------------------------- |
| `src/online/`                                            | 协作版入口、会话、任务和材料、编辑器、自动保存、比对、教学、SVG 与 PNG 下载 |
| `src/views/`、`src/stores/`                              | 保留的离线原型，登录页与协作版共用                                          |
| `backend/src/main/java/court/Web.java`                   | 登录、注销、账号、BCrypt、会话检查、错误映射与审计                          |
| `court/task/`                                            | 原件与正文版本、指南、任务、成员、学习确认和授权查询                        |
| `court/annotation/`                                      | 按篇按人隔离的草稿、版本、要素与有序关系、图示、提交策略、回执              |
| `court/review/`                                          | 切割一致性、按区间对齐、差异与来源映射、专家转办、关系裁定、定稿            |
| `court/learning/`                                        | 成果导出、导入校验与副本、独立试标、教师标准与学生作答                      |
| `backend/src/main/resources/db/migration/V1__schema.sql` | 33 张业务表的主外键、索引、唯一约束和检查约束                               |
| `backend/src/main/resources/demo.sql`、`court/Seed.java` | 首次空库示例数据与密码散列，重启不覆盖现有业务记录                          |
| `compose.yaml`、`deploy/nginx.conf`、前后端 Dockerfile   | 本地 HTTPS 部署、健康检查、数据库卷和原件卷                                 |

### 数据与事务约定

- MySQL 使用 InnoDB、utf8mb4、UTC 时间。浏览器和 Java 均按 Unicode 码点解释版本正文中的左闭右开区间，保留换行、空白和标点。
- 每份草稿指向不可变版本。保存时按修订号检查并创建本阶段的新快照，关系对象另存有序引用和外键。比对输入、差异列表、逐项裁定理由及来源映射结合关系表和 JSON 快照保存。图示在服务器记录节点、连线、角色和来源关系版本，浏览器负责布局和图像编码。
- 正式提交使用 READ COMMITTED。先查篇级成员授权并锁定本人标注集、阶段草稿，再检查同号请求、修订号、阶段、正文、指南、对象与图示来源。提交和审计在同一事务内完成。数据库以 `(set_id, request_id)`、`(set_id, stage, source_revision)` 两组唯一键防止重复登记。
- 提交摘要按对象键排序并保留数组顺序、空值和原文字符后计算 SHA-256。首次成功响应 201，同号同内容返回原回执和 200。同号不同内容或同一修订换号返回 409。查询只读，已授权但尚未找到返回 404。
- 切割、要素、关系、图示复核、定稿分别对应 `CUT`、`ELEMENT`、`RELATION`、`GRAPH`、`FINAL`。已提交版本保留，裁定和教学不会回写原个人结果。

### 常用接口

写请求携带 `X-Mingli: 1`，JSON 使用 UTF-8、snake_case。上传使用 multipart 字段 `file`。登录成功后保留会话 Cookie 和响应头 `X-Mingli-Tab`，此后所有需登录的请求（包括下载原件）都要同时发送该 Cookie 和同名请求头。服务端在当前会话内查找对应账号，禁止通过请求体选择操作者。以下 `{base}` 表示 `/api/tasks/{task}/documents/{doc}/annotation-sets/{set}`。

| 方法与路径                                                    | 用途                                                       |
| ------------------------------------------------------------- | ---------------------------------------------------------- |
| GET /api/health                                               | 迁移和初始化完成后检查数据库                               |
| POST /api/auth/login、GET /api/auth/me、POST /api/auth/logout | 账号密码、当前身份、注销                                   |
| GET /api/tasks、POST /api/tasks、POST /api/tasks/{task}/ack   | 授权列表、创建和指南确认                                   |
| GET {base}、PUT {base}/draft                                  | 本人工作台、阶段草稿与修订号                               |
| POST {base}/graphs                                            | 按已保存的关系版本生成图示                                 |
| POST {base}/submissions                                       | 提交完整快照、请求号和版本引用                             |
| GET {base}/submissions/by-request/{request_id}                | 回查原回执                                                 |
| POST /api/tasks/{task}/documents/{doc}/comparisons            | 比对当前阶段各人的最新正式提交                             |
| POST /api/tasks/{task}/documents/{doc}/relation-decisions     | 确认关系裁定并生成独立结果                                 |
| POST /api/tasks/{task}/documents/{doc}/review-graph、finalize | 生成裁定图、确认或退回                                     |
| POST /api/results/{id}/export?format=json                     | 核对导出权限并返回同版数据，也可传 svg 或 png 供浏览器编码 |
| POST /api/imports、POST /api/imports?confirm=true             | 预览校验、确认新建副本                                     |

完整请求体、顺序和预期响应见 [接口回归脚本](scripts/integration.mjs)。常见失败包括 400 必填字段缺失、401 会话无效、403 权限不足、409 修订冲突或阶段未开放、422 快照或图示不匹配和 500 存储失败。

## Docker Compose 部署

准备 Docker Desktop 的 Linux 容器模式或 Docker Engine 与 Compose v2，另备 mkcert。本机部署只映射 `127.0.0.1:8443`。首次构建需要访问镜像仓库、npm 和 Maven Central。

1. 在项目根目录首次执行以下命令。已有配置时保留原文件。用三个不同的随机长密码填写 `.env` 中的 `MYSQL_ROOT_PASSWORD`、`DB_PASSWORD`、`SEED_PASSWORD`。示例账号密码至少 10 个字符、最多 72 个 UTF-8 字节。建议使用 24 位以上随机字母数字。密码、私钥和原件均不提交 Git。

```powershell
Copy-Item .env.example .env
New-Item -ItemType Directory -Force certs
mkcert -install
mkcert -cert-file certs/localhost.pem -key-file certs/localhost-key.pem localhost 127.0.0.1
```

2. 校验配置并启动。待 db、api、web 都健康后打开 [HTTPS 工作台](https://localhost:8443)。端口冲突时修改 `WEB_PORT`。初始账号密码只在首次空库初始化时生效。

```powershell
docker compose config --quiet
docker compose up -d --build
docker compose ps
docker compose logs --tail 100 api
```

3. 日常停止使用 `docker compose down`，再次启动使用 `docker compose up -d`。项目名固定为 `court-tagging`。不要在需要保留数据时附加 `-v`，该参数会删除数据卷。更改已有数据库的密码需同步修改 MySQL 账号与部署配置。

### 持久化与备份

- Compose 的 `db_data` 保存 MySQL 数据，`app_files` 保存 `/srv/court/files` 原件。备份时暂停写入，将数据库和原件作为同一批次保存。以下命令将 SQL 文件先写入容器，再复制到主机，避免 Windows PowerShell 重定向改变编码。
- Windows 独立启动器请在正常停止后备份整个 `%LOCALAPPDATA%\MingliCourt`。凭据文件使用当前 Windows 用户的 DPAPI 保护。整目录备份适合同机同用户恢复，跨机器迁移请使用数据库逻辑备份和原件副本，勿只复制密文凭据。

```powershell
New-Item -ItemType Directory -Force backup
docker compose stop web api
docker compose exec -T db sh -c 'MYSQL_PWD="$MYSQL_PASSWORD" mysqldump --single-transaction --no-tablespaces --set-gtid-purged=OFF -u"$MYSQL_USER" "$MYSQL_DATABASE" > /tmp/court.sql'
docker compose cp db:/tmp/court.sql ./backup/court.sql
docker compose cp api:/srv/court/files ./backup/files
docker compose start api web
```

恢复时使用新的空库和独立文件卷，先导入 SQL 并还原原件目录，再启动 API，检查 Flyway 历史、原文、草稿、回执和定稿图来源。升级数据库结构时新增有序迁移，保留已经执行的脚本及校验值。

## 从源码开发与构建

使用 Java 21、Maven 3.9、Node.js 24 和 MySQL 8。项目根目录执行以下命令。前端构建须先于本机 JAR 打包，Maven 会将 `dist` 放入 JAR 静态目录。原生 Windows 启动器会自动准备专用数据库。

```powershell
npm ci
npm run build
mvn -s backend/settings.xml -f backend/pom.xml clean package
.\启动完整系统.cmd
```

也可自行准备数据库，下面的 SQL 在目标 MySQL 上由有建库权限的管理员一次性执行。请替换占位密码，使用新的库和独立业务账号。

```sql
CREATE DATABASE court_tagging CHARACTER SET utf8mb4 COLLATE utf8mb4_bin;
CREATE USER 'court'@'localhost' IDENTIFIED BY '<数据库专用密码>';
GRANT ALL ON court_tagging.* TO 'court'@'localhost';
```

```powershell
$env:DB_HOST = '127.0.0.1'
$env:DB_PORT = '3306'
$env:DB_NAME = 'court_tagging'
$env:DB_USER = 'court'
$env:DB_PASSWORD = '<数据库专用密码>'
$env:SEED_PASSWORD = '<演示账号初始密码>'
$env:SERVER_ADDRESS = '127.0.0.1'
$env:APP_FILES = "$PWD\court-files"
java -jar backend/target/mingli-1.0.0.jar
```

默认后端地址为 [http://127.0.0.1:8080](http://127.0.0.1:8080)。另开终端执行 `npm run dev` 进行热更新，Vite 将 `/api` 转发到 8080。如使用本机启动器提供的后端，先设置 `$env:API_TARGET = 'http://127.0.0.1:18081'` 再启动 Vite。原生 Java 进程读取环境变量，Compose 才会自动读取根目录 `.env`。

## 测试与验收边界

```powershell
npm test
mvn -s backend/settings.xml -f backend/pom.xml test
```

接口回归会新建样例数据，仅在**独立测试库**执行。先用上面的环境变量启动一套新的测试服务，确保七个示例账号仍使用同一个测试密码。在执行脚本的终端设置同样的 `SEED_PASSWORD`。

```powershell
$env:TEST_API = 'http://127.0.0.1:8080/api'
$env:CONFIRM_TEST_DB = 'yes'
npm run test:api
```

本机验证环境包括 Java 21.0.9、Maven 3.9.11、Node 24.14.0、MySQL 8.0.46 和 Edge。已验证空库迁移、重启、自动保存、两个用户各阶段的并发重发与越权拒绝、旧图拦截、裁定和专家闭环、三种格式下载、再导入、练习与试标。另在独立库模拟提交写入后审计失败，确认事务整体回滚。Compose v2.39.4 通过配置校验，本机未运行 Docker 引擎，容器构建和 TLS 全链路仍需在目标主机验证。

### 当前实现与验收范围

- 课程演示按单实例部署，登录会话保存在服务进程，重启后需重新登录。原型的浏览器缓存不会自动迁移。初始账号、共享示例密码与本地证书仅适合受控演示环境。
- 指南高级规则和裁定结果的人工改写使用 JSON 编辑。比对默认取每人最新正式版本。当前以整阶段快照留存每次修订，部分列表由前端分页，批量长期使用前需评估空间与查询开销。
- 导出日志记录服务端授权和取数，浏览器负责生成图像与落盘。网络中断时可按同一成果重新下载。待确认提交的原请求保留在当前页面，关闭页面后请先查个人提交历史。
- 还未完成需求书规定的千篇文书、50 会话和 10 用户持续 15 分钟的负载验收，也没有覆盖全部文件规模与格式组合。功能联调结果不能替代这些性能结论。
