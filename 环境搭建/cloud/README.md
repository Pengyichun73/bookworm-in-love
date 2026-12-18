# 本地开发：云端中间件 + 本机 Java 与 Vue

## 当前推荐：本机 Docker 应用栈

2026-12-06 已将网关及业务服务（共九个 Java 服务）、SSH 通道、受限代理和 Cloudflare Tunnel 迁入本机 Docker。统一使用 `Deploy-DockerStack.ps1` 发版、`Start-DockerStack.ps1` 手动启动和 `Stop-DockerStack.ps1` 停止，详见 [Docker 应用栈](docker/README.md)。所有容器保持 `restart: "no"`。下文宿主机 Java/Vite 方式保留为开发调试与回退说明，不与 Docker 应用栈并行启动。

## 显式受邀公网模式

新增的受邀公网模式和动态公网 IP 说明见 `public-access/README.md`。电脑重启后的正式启动是 `Start-DockerStack.ps1`，它会一并拉起本机 `cloudflared`；不要重新配置 Cloudflare。`Start-PublicAccess.ps1` 只保留为宿主机回退，不能与 Docker 栈并行。`Start-CloudTunnel.ps1` 现在每次从现有托管连接查询指定 ECS 的当前公网 IP，不再在查询失败时使用缓存；SSH 使用固定主机别名与既有可信密钥，保持严格校验。

截至 2026-12-04，DNS 已迁至 Cloudflare 并激活；受邀入口、Vercel 同源生产部署和本机 Tunnel 已配置，机器端回源、只读业务、本人浏览器登录及应用会话撤销后的重新认证验收通过，部署状态为 `ready=true`。公网访问使用本机 Tunnel，不恢复阿里云旧公网 Web 入口。下文“本地开发”描述保留原有开发模式，最新公网状态以 `public-access/README.md` 为准。

## 当前运行方式

默认开发模式在本机使用 Java 与 Vue；显式受邀公网模式通过 Cloudflare 接入同一本机 Java。阿里云河源 ECS 是按量付费实例，仅用于私有中间件；历史阿里云 Web 入口曾出现备案拦截，不再作为本项目公网回源。

网页登录与创作链路已完成单独验收，记录见 `backend/网页登录权限与创作链路验收.md`。新环境在使用当前登录代码前，须执行 `backend/sql/2026-12-03-网页用户角色.sql`；当前环境已执行，管理员凭据仅保存在 Git 忽略的本机验收目录。该角色属于网页用户体系，不复用旧管理端的 sys_user 数字 ID。

`https://listen.takagihub.online` 现在由 Cloudflare Access 与 Worker 保护，页面回源 Vercel，业务回源本机 Tunnel。Access 仅决定入口资格，网页内账号继续使用项目原有认证；直播保持停用，各项外部云服务仍取决于实际配置。本地开发入口和代理方式如下。

```text
本机浏览器 http://127.0.0.1:5173
  /backend/api/*            -> Vite -> 本机网关 8500
  /live-ws/api/websocket/*  -> Vite -> 本机直播服务 8581
  /media/tingshu/*          -> Vite -> 本机 19000 -> SSH -> 云端 MinIO
本机 Java -> SSH 本地转发 -> 云端 MySQL / Redis / MongoDB / RabbitMQ / Nacos / Seata
本机 Java -> 本机 Docker -> Elasticsearch / Qdrant
```

所有本项目独立容器使用 `restart: "no"`，Docker 或服务器重启后需要手动启动。没有添加开机启动、计划任务或后台自动拉起。其他项目的容器和共享 Caddy 不由本项目启停脚本管理。

## 启动与停止

先确认阿里云实例正在运行。在服务器具有 Docker 权限的终端手动执行：

```bash
sudo systemctl start docker
cd /opt/bookworm-middleware/cloud
docker compose up -d --no-build --pull never
docker compose ps
```

本机 Docker Desktop 已运行、依赖和 JAR 已准备后，在仓库根目录的 PowerShell 执行：

```powershell
& ./环境搭建/cloud/Start-LocalDevelopment.ps1
```

脚本依次启动本机 ES/Qdrant、数据库 SSH 通道、本机 Java 和 Vite。前端地址固定为 `http://127.0.0.1:5173`；端口冲突时停止启动并报错，不占用另一个端口。需要由 IDEA 启动 Java 时，可先在 IDEA 启动服务，再运行脚本并传 `-SkipJava`。

停止本地前后端与数据库通道，保留容器和数据：

```powershell
& ./环境搭建/cloud/Stop-LocalDevelopment.ps1
```

同时停止本项目本机容器：

```powershell
& ./环境搭建/cloud/Stop-LocalDevelopment.ps1 -StopContainers
```

云端容器另行手动停止，不删除命名卷：

```bash
cd /opt/bookworm-middleware/cloud
docker compose stop
```

不要运行 `down -v`。云端实例是否停机由使用者自行决定，停止本地开发脚本不会停止 ECS 或修改计费方式。仅本地开发不需要 `Start-PublicTunnel.ps1` 或 Caddy。

## 前端配置与媒体代理

`frontend/.env.development` 默认配置：

```dotenv
VITE_API_BASE_URL=/backend
VITE_UPLOAD_BASE_URL=/backend
VITE_WEBSOCKET_BASE_URL=/live-ws/api/websocket
VITE_MEDIA_BASE_URL=/media
```

`frontend/.env.production` 的四项地址均为空，生产构建使用现有离线模式。个性化覆盖分别使用 Git 忽略的 `.env.development.local`、`.env.production.local`。`VITE_*` 是浏览器公开变量，禁止放入密钥。

数据库、ES 及缓存中的统一媒体地址保留。前端请求封装在本地模式下将已知 MinIO URL 映射为 `/media/tingshu/...`，由 Vite 经 SSH 通道读取原对象。映射仅针对已确认的旧虚拟机、当前统一媒体域名和本机 MinIO 地址，不代理其他域名，不改写 VOD 音频链接。

Vite 只监听 `127.0.0.1`，代理目标固定；仅开放本项目 API、直播 WS 和 `tingshu` 对象路径，不提供桶列表或管理控制台代理。数据库保存的地址和前端实际读取地址可不同，这不是重新上传文件或改变对象归属。

`minio.endpointUrl=http://127.0.0.1:19000` 用于本机 Java 操作 S3；`minio.publicBaseUrl` 用于返回统一对象 URL，两者职责不同。现有私有配置保留统一媒体 URL，浏览器通过本地映射读取。

## 端口与运行位置

| 服务 | 运行位置 | 本机入口 |
| --- | --- | --- |
| MySQL | 云端 Docker | `127.0.0.1:13307` |
| Redis | 云端 Docker | `127.0.0.1:16379` |
| MongoDB | 云端 Docker | `127.0.0.1:27018` |
| RabbitMQ / 管理台 | 云端 Docker | `127.0.0.1:15673` / `25672` |
| Nacos HTTP / gRPC | 云端 Docker | `127.0.0.1:18848` / `19848` |
| Seata 协调器 / 控制台 | 云端 Docker | `127.0.0.1:18091` / `17091` |
| MinIO S3 / 控制台 | 云端 Docker | `127.0.0.1:19000` / `19001` |
| Elasticsearch / Qdrant | 本机 Docker | `127.0.0.1:19200` / `16333` |
| Java 网关 | 本机 JDK 21 | `127.0.0.1:8500` |
| Vue / Vite | 本机 Node.js | `127.0.0.1:5173` |

云端 MinIO 发布在服务器回环 `29100/29101`，本机经 SSH 转发；不是其他项目占用的 `9000/9001`。云端全部中间件使用回环发布端口，不需要新增公网数据库安全组规则。

## 配置、构建与 IDEA

`frontend/.design/cloud-deployment/` 是 Git 忽略的私有目录，包含部署 `.env`、连接信息、每服务配置、恢复清单和运行日志；SSH 密钥位于 `frontend/.design/`。不要提交、截图或复制凭据到公开文档。

现有密码和连接文件必须保留，禁止给已初始化数据卷重新生成另一套密码。需要重新生成私有配置时执行 `python ./环境搭建/cloud/prepare-cloud.py`；该脚本不重复导入业务 SQL。

本项目 Java 使用 JDK 21。命令行构建前加载 JDK，并先停止本项目 Java，避免 Windows 锁定 JAR：

```powershell
& ./环境搭建/cloud/Stop-JavaServices.ps1
. ./环境搭建/cloud/Use-Java21.ps1
mvn -f ./tingshu-server/pom.xml package -Dmaven.test.skip=true -DskipTests
npm --prefix frontend run build
```

以上构建跳过自动化测试，不代表业务验收。IDEA 使用 `tingshu-server/.run/bookworm-*.run.xml` 和实际指向 JDK 21 的 `zulu-21` SDK。配置引用服务对应的外部私有 properties，使用参数文件缩短类路径；不要同时用脚本和 IDEA 启动同一服务。

## 已恢复数据与限制

- MySQL 恢复 51 张业务表及 1 个分类视图、1,579 个专辑、51,934 条声音记录，5 份增量迁移已执行；原始 SQL 含建表/删除语句，不应再次直接导入已使用数据库。恢复前快照和进度位于服务器 `/opt/bookworm-middleware/restore-20261203/`。
- 旧 MinIO 桶 9 个对象、2,052,944 字节已迁入本项目独立桶，逐个 SHA-256 校验一致，源对象未改动。20 处业务媒体引用已更新，原值保存在私有目录；本轮本地化不重复修改数据库。
- `Migrate-LegacyMinio.py` 可按需重用：同名同内容跳过，内容冲突停止，不删除源文件。`--public-read` 仅授予该封面桶 GetObject；不能用于隐私媒体桶，已有不同策略时不覆盖。
- 当前 VOD 应用 `1366938078` 查询到 1 个 MP3；`VOD_SECRET_ID`、`VOD_SECRET_KEY` 从环境读取，应用 ID 来自本地私有配置。没有上传、转码或删除音频。其他历史音频存在 404 或访问受限情况，封面迁移不能修复这些音频。
- ES 8.5.0 已安装 IK 8.5.0，`albuminfo`、`suggestinfo` 各有 1,579 条业务文档；Lucene 文档数包含 nested 文档，不是专辑数量。排行榜和布隆过滤器已恢复。
- 老微信账号没有网页 PBKDF2 密码，应通过正常注册创建网页账号；未补造测试账号、创作者或历史 MongoDB 数据。
- 支付默认禁用，缺商户配置不阻断服务启动；现有演示支付逻辑仍不具备真实交易上线条件。
- 直播 CSS、真实媒体连麦、第三方扫码登录、收费 AI 模型以及历史 MongoDB 数据各有配置或数据边界，不因本地前后端启动而视为全部可用。
- XXL-Job 管理端、Canal 和可选 Kibana/Logstash 不随默认开发脚本启动。日志仍保留在本机 Java 日志目录。

## 公网方案状态

旧 Caddy 配置与 `Start-PublicTunnel.ps1` 保留为参考，默认开发流程不调用。历史阿里云 Web 入口明确复现过 `Non-compliance ICP Filing`，不通过更换端口、关闭 TLS 校验等方式恢复。当前受邀方案使用本机 Cloudflare Tunnel，阿里云仍仅提供私有中间件。

Vercel 部署只上传或构建前端，不部署本机 Java、数据库、SSH 密钥或私有配置。master 用于正式发布。受邀生产部署使用 `public-access/production.env` 的公开同源地址，仓库 `.env.production` 保留离线默认；切换模式需同时核对 Vercel 构建环境变量并重新部署，不能仅修改本地文件。
