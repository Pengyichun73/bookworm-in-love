# Docker 部署说明

## 当前推荐：混合部署

阿里云只运行 MySQL、Redis、MongoDB、RabbitMQ、Nacos、Seata、MinIO；本机 Docker 运行 Elasticsearch、Qdrant，Kibana/Logstash 按需启动；Java 服务继续在本机 IDE 或命令行运行。对应配置、SSH 隧道、私有配置和手动启停方式见 [cloud/README.md](cloud/README.md)。以下两种原有配置保留用于其他开发方式，不要与混合配置同时启动同一套业务依赖。

## 手动启停与阿里云部署限制

两份 Compose 的所有服务均使用 `restart: "no"`。容器退出后不会自动重启，服务器或 Docker 重启后也不会由容器重启策略自动启动；需要主动执行 Compose 命令。不要另外配置 systemd、定时任务或其他平台在开机时执行 `compose up/start`。

修改 Compose 文件不会改变服务器上已经创建的容器。已有容器必须在后续人工部署时通过 Compose 重建，或显式更新其 restart policy，才会采用新策略。`profiles` 只控制 Compose 服务选择，不能替代重启策略。

在服务器部署目录内，镜像已经构建、数据库及环境变量已经初始化后，仅启动后端（不启动已部署在 Vercel 的前端）：

```bash
docker compose -p bookworm -f tinshu-docker-compose.yaml -f docker-compose.apps.yaml --profile apps up -d --no-build server-gateway service-user service-album service-search service-order service-account service-dispatch service-payment service-live service-ai
```

该命令会启动所选服务及其声明的依赖，不代表 4 核 8 GiB 已有足够资源承载它们。停机保留容器及数据，下次仍可使用上述命令人工启动：

```bash
docker compose -p bookworm -f tinshu-docker-compose.yaml -f docker-compose.apps.yaml --profile apps --profile observability stop
```

需要删除容器及网络、保留数据卷时使用：

```bash
docker compose -p bookworm -f tinshu-docker-compose.yaml -f docker-compose.apps.yaml --profile apps --profile observability down
```

不要添加 `down -v`，否则会删除本项目的命名数据卷。绑定目录中的数据需另行备份；Compose 数据卷不等同于数据库备份。

4 核 8 GiB 服务器适合先做低并发演示的资源评估，不应直接按当前默认配置全量上线：

- 当前后端包含 10 个 Java 进程，Dockerfile 默认每个 `-Xms256m -Xmx512m`。仅 Java 最大堆合计 5 GiB，此外还需要非堆、线程栈和直接内存；Elasticsearch、Nacos、Seata、数据库和操作系统也需要内存。现有 Compose 未设置容器总内存限制，不能承诺全量运行稳定。
- 前端继续使用 Vercel，首次部署优先按真实调用依赖选择服务。Kibana、Logstash 等运维组件按需启动，直播暂不需要时可不启动相关服务；完整订单流程仍需核对 Seata 等依赖，不能为了省内存伪造业务成功。
- 优先在本机或 CI 构建镜像，避免服务器同时进行多个 Maven 镜像构建。40GB 系统盘需要另行检查实际剩余空间，预留镜像、数据库和日志空间。
- 当前 Compose 是开发配置：存在默认密码、管理端口对所有网卡发布、Elasticsearch/Nacos 关闭认证等设置。上云前必须修改密码、限制端口绑定及安全组；不要把 MySQL、Redis、MongoDB、Nacos、Elasticsearch、Qdrant 和管理后台直接开放公网。
- 数据库导入、迁移、认证密钥挂载、Seata 配置、Elasticsearch 中文分词插件及公网 HTTPS 入口需分别检查。仅安装 Docker 或创建容器不等于后端业务已可用。
- AI 生成服务依赖的本地 Magpie 地址不会随镜像迁移到阿里云；需要实际可达的生成接口，未配置时仅按既有降级逻辑提供服务。

## 两种使用方式

### 1. 只启动中间件（本地开发，当前默认）

```powershell
cd 环境搭建
docker compose -p bookworm -f tinshu-docker-compose.yaml up -d
```

Java 服务仍在 IDEA 中运行，使用仓库现有 `192.168.37.130` 地址。启动前先导入 `tingshu_*.sql`、`nacos_config.sql`、`seata.sql`，并执行 `backend/sql/` 下本轮新增脚本。

已补齐的基础设施：

- Redis 挂载 `redis.conf`，按其中 `requirepass 123456` 启动。
- RabbitMQ 挂载并启用 `rabbitmq_delayed_message_exchange`，订单超时关单依赖该插件。
- MongoDB 加入 `ts_net`，容器内可用 `mongodb:27017` 访问。
- Nacos 等待 MySQL 健康检查通过后启动。

### 2. 整站容器化（网关 + 业务服务 + 前端）

```powershell
cd 环境搭建
docker compose -p bookworm -f tinshu-docker-compose.yaml -f docker-compose.apps.yaml --profile apps up -d --build
```

首次使用前先创建数据库并导入（导出文件本身不含 `CREATE DATABASE`）：

```powershell
docker exec -i tinshu-mysql mysql -uroot -proot -e "CREATE DATABASE IF NOT EXISTS tingshu_album DEFAULT CHARSET utf8mb4; CREATE DATABASE IF NOT EXISTS tingshu_user DEFAULT CHARSET utf8mb4; CREATE DATABASE IF NOT EXISTS tingshu_order DEFAULT CHARSET utf8mb4; CREATE DATABASE IF NOT EXISTS tingshu_account DEFAULT CHARSET utf8mb4; CREATE DATABASE IF NOT EXISTS tingshu_payment DEFAULT CHARSET utf8mb4; CREATE DATABASE IF NOT EXISTS tingshu_live DEFAULT CHARSET utf8mb4; CREATE DATABASE IF NOT EXISTS tingshu_dispatch DEFAULT CHARSET utf8mb4; CREATE DATABASE IF NOT EXISTS tingshu_system DEFAULT CHARSET utf8mb4; CREATE DATABASE IF NOT EXISTS nacos_config DEFAULT CHARSET utf8mb4; CREATE DATABASE IF NOT EXISTS seata DEFAULT CHARSET utf8mb4;"
docker exec -i tinshu-mysql mysql -uroot -proot tingshu_album < tingshu_album.sql
docker exec -i tinshu-mysql mysql -uroot -proot tingshu_user < tingshu_user.sql
docker exec -i tinshu-mysql mysql -uroot -proot tingshu_order < tingshu_order.sql
docker exec -i tinshu-mysql mysql -uroot -proot tingshu_account < tingshu_account.sql
docker exec -i tinshu-mysql mysql -uroot -proot tingshu_payment < tingshu_payment.sql
docker exec -i tinshu-mysql mysql -uroot -proot tingshu_live < tingshu_live.sql
docker exec -i tinshu-mysql mysql -uroot -proot tingshu_dispatch < tingshu_dispatch.sql
docker exec -i tinshu-mysql mysql -uroot -proot tingshu_system < tingshu_system.sql
docker exec -i tinshu-mysql mysql -uroot -proot nacos_config < nacos_config.sql
docker exec -i tinshu-mysql mysql -uroot -proot seata < seata.sql
docker exec -i tinshu-mysql mysql -uroot -proot < ../backend/sql/2026-12-02-ai客服知识库.sql
```

入口：

- 前端：`http://localhost:8080`
- 网关：`http://localhost:8500`
- 直播间 WebSocket：`ws://localhost:8080/api/websocket/{roomId}`，由 Nginx 转发到 `service-live:8581`

常用环境变量：

```powershell
$env:FRONTEND_API_BASE_URL = "http://localhost:8080"
$env:FRONTEND_WS_BASE_URL = "ws://localhost:8080/api/websocket"
$env:AI_CHAT_BASE_URL = "http://host.docker.internal:3425/v1"
$env:SILICONFLOW_API_KEY = "<your-key>"
$env:LIVE_SECRET_ID = "<your-id>"
$env:LIVE_SECRET_KEY = "<your-key>"
$env:LIVE_PUSH_DOMAIN = "<push-domain>"
$env:LIVE_PLAY_DOMAIN = "<play-domain>"
$env:LIVE_PUSH_KEY = "<push-key>"
$env:WX_APP_ID = "<app-id>"
$env:WX_APP_SECRET = "<app-secret>"
```

说明：

- 前端构建参数默认指向 `http://localhost:8080`，部署到域名后需改为实际 HTTPS/WSS 地址并重新构建。
- `service-ai` 的 Magpie 网关默认通过 `host.docker.internal` 访问宿主机；Linux 服务器若不可用，请改为实际可达地址。
- 腾讯云直播密钥、硅基流动 Key、微信 AppID 未配置时服务仍可启动，对应功能按既有逻辑降级。
- Compose 已包含 `seata-server:1.7.1`，订单提交使用 `@GlobalTransactional` 时可注册到 Nacos。首次启动前必须把 Nacos 中 `seataServer.properties` 的 `store.db.url` 从 `192.168.37.130:3307` 改为 `mysql-master:3306`，否则容器内 Seata 无法写入事务表。
- 现有 `seataServer.properties` 未配置 `service.vgroupMapping` 的事务分组映射，`service-order`、`service-account` 的 `application-id` 为各自服务名，因此需要在 Nacos 配置中补充 `service.vgroupMapping.service-order=default`、`service.vgroupMapping.service-account=default` 与 `seata.tx-service-group`（客户端默认 `default_tx_group`）的对应关系；否则事务分组会解析失败。
- 当前 Compose 不包含 Canal Server；`service-cdc` 默认连接 `192.168.37.130:11111`，未部署 Canal 时不要启动该模块。
