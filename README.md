# 恋上听书

恋上听书是一个面向网页端的音频内容创作、管理与收听平台。用户可以注册网页账号、创建专辑、上传音频、浏览创作者、收听专辑、保存播放进度、订阅内容、购买付费专辑或单曲，并在个人主页查看收藏、订单、余额和创作内容。

项目最初包含微信小程序和 uni-app 代码，当前主线已经调整为 **Vue 3 + TypeScript 网页平台**。小程序源码仍保留在 `tingshu-front/`，用于历史参考，不属于当前网页端的启动入口。

## 当前状态

歌曲搜索排序、AI 同名版本识别和知识库增量维护见[设计计划与实施记录](docs/ai-song-knowledge-design.md)。本次记录区分本地源码、构建结果与线上运行状态。

AI 客服本轮实现、100 题回归结果与覆盖限制见 [最终回归验收报告](backend/AI客服100题最终回归验收-2026-12-07.md)。助手证据审核不等于独立人工金标；模糊问题没有可靠依据时使用温和兜底，不承诺每题都生成答案。受邀网站 Access 会话已调整为 24 小时，同一浏览器需保留 Cookie。

- 网页前端位于 `frontend/`，使用 Vue 3、TypeScript、Vite、Pinia 和 Vue Router。
- Java 后端位于 `tingshu-server/`，使用 Spring Boot、Spring Cloud Alibaba、Nacos、Feign、MyBatis-Plus 和 Seata。
- 音频文件主要使用腾讯云 VOD；封面和部分对象存储使用 MinIO。
- 搜索使用 Elasticsearch 8.5.0 和 IK 分词；Redis 用于缓存、限流、会话、排行榜和业务状态。
- AI 客服已经接入 FAQ-RAG、只读业务查询、Qdrant 向量库以及硅基流动 Embedding/Rerank 配置逻辑，知识库增量同步默认关闭。
- 直播路由保留停用页，不继续初始化播放器、推流服务或聊天 WebSocket。
- 微信支付在缺少正式商户配置时默认关闭；当前验收支付使用账户余额，超管只获得无限测试额度，订单、支出和购买权益仍正常记录。
- 正式网页入口为 [listen.takagihub.online](https://listen.takagihub.online/)，由 Cloudflare Access 进行受邀访问控制；Access 通过后，网页账号仍需要单独登录。

## 主要功能

### 收听与内容发现

- 发现页、分类页、搜索页、排行榜和热门创作者。
- 专辑详情、声音详情、创作者主页和公开作品列表。
- 播放器、播放队列、断点续播、播放历史和字幕侧栏。
- 本地书架、云端订阅、收藏声音和已购买内容。
- Spotify 风格的深色界面、侧边栏、底部播放器、抽屉、弹窗和移动端布局。

### 创作与账号

- 网页用户名或手机号密码注册、登录、退出和修改密码。
- 微信/QQ 网页扫码登录入口保留，但必须配置开放平台参数后才会启用。
- 个人主页、头像预设、头像上传、昵称和个人简介。
- 创作中心、专辑创建、音频上传、专辑公开状态和声音管理。
- 创作者公开主页只展示正常账号的公开且审核通过的专辑，不返回手机号、OpenID、密码、余额、角色或推流地址。
- 请求追溯号、JSON 滚动日志和关键操作审计；集中采集到 ES/Kibana 为可选能力。
- 创作中心支持最多 2 个并发上传任务、单项取消/重试和保存结果核对；字幕可在本页副本中编辑时间轴、导出 SRT 并提交新版本审核，不直接覆盖已发布内容。
- `/listening-report` 展示账号记录快照；可选收听事件采集使用现有 MongoDB 独立集合，按真实收到的播放区间聚合。不从断点推算全年时长，未知日期不补零，浏览器上报也不证明用户注意力。

收听事件采集默认关闭，当前授权部署通过本地忽略的 `docker-stack/features.json` 显式开启；事件保留 7 天、日汇总保留 365 天、统计时区默认 `Asia/Shanghai`。实施、限制及验收记录见 [收听统计实施说明](backend/7B-收听统计实施说明.md) 和 [本次验收与发布](backend/验收与发布-2026-12-07.md)。

### 收听权限与结算

专辑收费规则沿用现有数据库字段：

| 字段组合 | 含义 |
| --- | --- |
| `pay_type=0101` | 免费收听 |
| `pay_type=0102` | VIP 免费，会员有效时可收听 |
| `pay_type=0103`、`price_type=0201` | 按单曲购买 |
| `pay_type=0103`、`price_type=0202` | 按整张专辑购买 |

目录和播放接口统一返回 `accessState`、`accessLabel`、`playable` 等权限字段。免费试听按专辑的正序章节数判定；VIP 过期后立即失效；付费内容不会因为普通登录或管理预览而自动解锁。

单曲继承所属专辑的收费方式和单曲价格，当前没有为每条声音单独定价。VIP 只解锁 VIP 免费内容，普通付费专辑和单曲仍需购买。

余额结算使用服务端重新计算的报价，支付完成后才授予 `user_paid_album` 或 `user_paid_track` 权益。超管测试额度不会减少实际余额，但会生成正常订单、余额消费记录和购买权益。真实微信支付需要正式商户号、商户证书和 API v3 配置，当前默认不启用。

## 技术架构

```mermaid
flowchart LR
    Browser[Vue 3 网页] --> Gateway[server-gateway :8500]
    Gateway --> User[service-user :8511]
    Gateway --> Album[service-album :8531]
    Gateway --> Search[service-search :8541]
    Gateway --> Order[service-order :8551]
    Gateway --> Account[service-account :8521]
    Gateway --> AI[service-ai :8591]
    User --> MySQL[(MySQL)]
    Album --> MySQL
    Order --> MySQL
    Search --> ES[(Elasticsearch)]
    AI --> Qdrant[(Qdrant)]
    User --> Redis[(Redis)]
    Order --> Redis
    Album --> VOD[Tencent Cloud VOD]
    Album --> MinIO[(MinIO)]
```

| 服务 | 默认端口 | 作用 |
| --- | ---: | --- |
| `server-gateway` | `8500` | 网关、统一入口和请求转发 |
| `service-user` | `8511` | 网页账号、用户资料、创作者公开查询 |
| `service-account` | `8521` | 余额、账户流水和余额支付配套接口 |
| `service-album` | `8531` | 分类、专辑、声音、媒体和字幕 |
| `service-search` | `8541` | Elasticsearch 搜索、联想和排行榜 |
| `service-order` | `8551` | 订单、结算、余额支付和权益交付 |
| `service-payment` | `8561` | 微信支付预留；服务可启动，支付通道默认禁用 |
| `service-dispatch` | `8571` | 定时任务和调度相关能力 |
| `service-ai` | `8591` | AI 客服、FAQ-RAG 和只读业务工具 |
| `service-live` | `8581` | 直播代码保留但当前业务入口停用 |

## 目录说明

```text
frontend/                 Vue 3 + TypeScript 网页前端
tingshu-server/            Spring Cloud Alibaba Java 后端
backend/                   设计记录、实施说明、验收记录和 SQL 迁移
环境搭建/                  Docker、SSH 通道、JDK、启动和公网入口脚本
tools/demo-data/           受控的演示数据、音频导入和原创字幕工具
tools/lyrics-manager/      LRC 字幕解析与管理工具
downloads/                 本地下载和分析数据，不得提交大文件或私有内容
tingshu-front/             历史 uni-app/微信小程序源码
minio-upload-master/       独立的 MinIO 上传演示项目
xxl-job-master/            XXL-Job 相关源码
```

## 本地开发

### 本机 Docker 统一运行（新增）

Java 网关与业务服务、SSH 通道、受限代理和 Cloudflare Tunnel 已提供统一 Docker 编排，沿用本机 ES/Qdrant 和云端中间件。2026-12-06 已完成首次镜像构建与启动，九个 Java 服务健康注册到 Nacos，并完成基础只读接口诊断。准备步骤与回退边界见[本机 Docker 应用栈](环境搭建/cloud/docker/README.md)。

```powershell
# 首次部署或 Java 更新
& ./环境搭建/cloud/Deploy-DockerStack.ps1
# 日常手动启动
& ./环境搭建/cloud/Start-DockerStack.ps1
# 停止本机项目容器，保留数据
& ./环境搭建/cloud/Stop-DockerStack.ps1
```

以下宿主机 Java 启停方式仍作为开发、调试和回退入口，不能与 Docker 应用栈并行运行。

### 前置条件

- Windows 与 PowerShell 7（`pwsh`）。
- JDK 21、Maven 3.9.x、Node.js `>=22.12.0` 和 npm。
- Docker Desktop。
- 可访问的阿里云 ECS，用于运行 MySQL、Redis、MongoDB、RabbitMQ、Nacos、Seata 和 MinIO。
- 本机 Docker 中运行 Elasticsearch 8.5.0 和 Qdrant 1.9.0。
- 已准备 Git 忽略目录中的私有配置、SSH 密钥和数据库连接信息。

私有配置位于 `frontend/.design/cloud-deployment/`，包含密码、令牌、运行日志、连接信息和验收回执，禁止提交、截图或复制到公开文档。

首次克隆仓库时，该私有目录不会随代码下载。需自行准备数据库、中间件、SSH 和各服务外部配置，并完成基础 SQL 与增量迁移；源码中的历史虚拟机地址不能直接作为新环境连接地址。具体配置和迁移说明见[环境文档](环境搭建/cloud/README.md)。

`环境搭建/` 中的原始 SQL 导出可能包含删除、重建表的语句，已有数据环境应先备份并核对增量迁移，不能直接重复导入。

### 启动开发环境

先在服务器上启动项目中间件：

```bash
cd /opt/bookworm-middleware/cloud
docker compose up -d --no-build --pull never
docker compose ps
```

所有本项目容器使用 `restart: "no"`，服务器或 Docker 重启后需要手动执行启动命令，不会自动拉起服务。

首次使用先安装前端依赖：

```powershell
npm --prefix frontend ci
```

Java JAR 按下文构建准备好后，在仓库根目录启动本机容器、SSH 通道、Java 服务和 Vue：

```powershell
& ./环境搭建/cloud/Start-LocalDevelopment.ps1
```

前端地址：`http://127.0.0.1:5173`
Java 网关：`http://127.0.0.1:8500`

停止本地前后端并保留数据：

```powershell
& ./环境搭建/cloud/Stop-LocalDevelopment.ps1
```

同时停止本机 Docker 容器：

```powershell
& ./环境搭建/cloud/Stop-LocalDevelopment.ps1 -StopContainers
```

云端中间件单独停止：

```bash
cd /opt/bookworm-middleware/cloud
docker compose stop
```

不要对现有数据环境运行 `docker compose down -v`，否则会删除命名卷中的数据。

### 前端环境变量

本地开发通常使用 `frontend/.env.development`：

```dotenv
VITE_API_BASE_URL=/backend
VITE_UPLOAD_BASE_URL=/backend
VITE_WEBSOCKET_BASE_URL=/live-ws/api/websocket
VITE_MEDIA_BASE_URL=/media
```

本机覆盖使用 Git 忽略的 `frontend/.env.development.local` 或 `frontend/.env.production.local`。所有 `VITE_*` 变量都会进入浏览器，不能放入数据库密码、云端密钥、JWT 或其他服务端凭据。

仓库中的 `frontend/.env.production` 默认使用空地址，构建后进入离线展示模式。连接真实后端的 Vercel 正式部署需要设置生产环境变量，例如同源 `/backend` 和 `/media`；构建变量修改后需重新部署。

## 构建与检查

Java 构建前应停止正在运行的本项目 Java 服务，避免 Windows 锁定 JAR：

```powershell
& ./环境搭建/cloud/Stop-JavaServices.ps1
. ./环境搭建/cloud/Use-Java21.ps1
mvn -f ./tingshu-server/pom.xml package '-Dmaven.test.skip=true' '-DskipTests'
```

前端类型检查和生产构建：

```powershell
npm --prefix frontend run build
```

`npm run build` 会先执行 `vue-tsc --noEmit`，再执行 Vite 生产构建。上述 Java 命令显式跳过自动化测试；构建通过只代表编译和静态打包成功，不等于完成登录、播放、支付或外部云服务验收。

相关记录：

- [收费与收听权限验收](backend/收费与收听权限验收.md)
- [用户主页与头像设置](backend/用户主页与头像设置.md)
- [创作者主页设计与数据契约](backend/创作者主页-DESIGN.md)
- [日志追溯系统使用说明](backend/日志追溯系统使用说明.md)
- [AI 知识库增量同步实施说明](backend/AI知识库增量同步实施说明.md)
- [AI 专项增强：A1～A6 完整实现与验收](backend/AI专项增强-完整实现与验收.md)
- [Spotify 风格全站设计同步](backend/Spotify全站设计同步记录.md)

## 音频和字幕导入工具

`tools/demo-data/` 中的工具只用于人工触发的演示批次，不属于业务服务启动流程。

| 文件 | 用途 |
| --- | --- |
| `download_playlist.py` | 通过已登录的网易云 MCP 下载歌单音频到本地并保存校验回执。 |
| `import_playlist_audio.py` | 按免费、VIP、单曲和整辑规则导入歌单音频。 |
| `import_remaining_audio.py` | 恢复剩余音频批次，复用上传、封面、账号和检查点逻辑。 |
| `subtitles.py` | 本地音频节拍分析、原创“嘟嘟嘟嘟”字幕上传和审核发布。 |

典型命令：

```powershell
python tools/demo-data/download_playlist.py --playlist 8278937351 --apply
python tools/demo-data/import_playlist_audio.py --playlist 8278937351 --apply
python tools/demo-data/import_remaining_audio.py --prepare
python tools/demo-data/import_remaining_audio.py --apply --workers 2
python tools/demo-data/subtitles.py --apply --workers 4
```

执行前必须确认当前数据库、音频文件、VOD 媒资和专辑批次属于预期环境。`--apply` 可能上传媒体、创建内容、生成字幕、产生订单或更新检索数据；默认不带 `--apply` 时只准备或显示计划。账号密码、下载文件、分析缓存和上传回执均保持 Git 忽略。

网易云 MCP 是开发侧下载工具，不是恋上听书平台的运行时依赖；平台本身没有新增网易云下载接口。

## AI 客服

AI 客服入口为 `/api/ai/chat`，前端通过右下角客服抽屉访问。源码已提供以下接口与处理逻辑，实际运行取决于模型、知识库、业务权限和环境配置：

- FAQ 知识库检索和引用展示。
- 订单、会员、订阅、专辑等只读业务查询。
- Qdrant 向量召回、硅基流动 `Qwen/Qwen3-Embedding-0.6B` 向量化和 `Qwen/Qwen3-Reranker-0.6B` 重排序。
- Redis 会话摘要、引用校验、敏感字段裁剪和降级回答。

生成模型通过可配置的 OpenAI 兼容网关调用，默认地址为 `http://127.0.0.1:3425/v1`、模型为 `auto`。生成网关不随 Java 服务打包，缺少配置或依赖不可用时应以接口返回的降级状态为准。

知识库增量导入和事件同步默认关闭：

```dotenv
AI_KNOWLEDGE_INGEST_ENABLED=false
AI_KNOWLEDGE_EVENTS_ENABLED=false
AI_CONTENT_EVENTS_ENABLED=false
```

启用前应先执行对应 SQL 迁移、导入 FAQ、配置 `SILICONFLOW_API_KEY`、准备 Qdrant，并按 [AI 知识库增量同步实施说明](backend/AI知识库增量同步实施说明.md) 核对指标和失败记录。

## 公网部署

### 前端

Vercel 项目绑定 GitHub 仓库 `bookworm-in-love`，`master` 用于正式发布，前端根目录为 `frontend`，构建命令为 `npm run build`，输出目录为 `dist`。Vercel 只部署前端，不部署 Java、数据库、Docker、SSH 密钥或私有配置。

正式网页入口：[https://listen.takagihub.online](https://listen.takagihub.online)

该入口由 Cloudflare Access、Worker 和受限回源保护。Access 只负责受邀邮箱进入网站，网页账号仍由项目自己的注册登录系统负责。内嵌浏览器可能无法加载 Turnstile；出现“人机验证暂不可用”时，应使用能够正常加载 Turnstile 的 Chrome 或 Edge 完成网页账号登录。

### 后端

当前后端方案是“云端 Docker 中间件 + 本机 Docker 应用栈”。Java、SSH 通道、受限代理和 Cloudflare Tunnel 均在本机 Docker 内运行；后端不部署到 Vercel。本机关机、休眠、断网或应用容器停止时，公网业务会不可用。

启动 Docker 受邀公网模式：

```powershell
& ./环境搭建/cloud/Start-DockerStack.ps1
```

停止入口和本机通道：

```powershell
& ./环境搭建/cloud/Stop-DockerStack.ps1
```

详见[本地开发与云端中间件说明](环境搭建/cloud/README.md)和[受邀公网入口说明](环境搭建/cloud/public-access/README.md)。

## 明确限制

- 微信支付没有正式商户号、商户证书和生产回调配置，不能作为真实支付上线依据。
- 直播功能已停用，CSS 推拉流、网页推流、连麦媒体通道和聊天服务不在当前运行路径中。
- 微信小程序登录不是当前网页账号的登录依赖；网页使用用户名或手机号密码体系。
- 微信/QQ 扫码登录仅保留配置入口，未配置开放平台参数时不会伪造二维码。
- VOD 历史媒体是否可访问取决于腾讯云媒资和原地址状态，数据库中的旧 URL 不代表文件一定存在。
- MinIO、VOD、ES、Qdrant、AI 网关和阿里云中间件都需要对应配置；服务启动成功不代表每个外部能力都可用。
- 生产入口使用 Cloudflare Access 白名单，不等于公开互联网匿名访问。

## 安全与协作约定

- 不提交 `.env`、`.env.*.local`、`*.pem`、`*.jks`、`*.key`、私有验收目录、账号密码、Token、云端连接信息和本地运行日志。
- 不使用 `git add .` 将下载的音频、分析缓存或私有回执加入提交；提交前检查 `git status --short` 和 `git diff --cached --check`。
- 数据库迁移、演示数据导入、余额支付和媒资删除必须使用明确的批次标识，并保留回执。
- 删除音频或专辑前确认没有共享媒资引用，优先使用既有业务删除接口，不直接删除生产数据。
- 提交信息使用简短、准确的中文或标准技术格式；不要在提交中写入账号、密码、Token 或完整服务器配置。

## 相关入口

- 前端：`frontend/`
- Java 后端：`tingshu-server/`
- 本地环境脚本：`环境搭建/cloud/`
- 公网入口脚本：`环境搭建/cloud/public-access/`
- 数据库脚本：`backend/sql/`
- 验收与设计记录：`backend/`
- 演示数据工具：`tools/demo-data/README.md`
