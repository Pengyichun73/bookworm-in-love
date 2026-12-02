# Docker 部署说明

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
