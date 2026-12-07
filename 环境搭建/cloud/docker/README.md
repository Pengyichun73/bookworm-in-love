# 本机 Docker 应用栈

将 Java、SSH、受限代理和 Cloudflare Tunnel 纳入现有 `bookworm-local` Compose 项目；服务器仍提供私有中间件。ES、Qdrant 沿用原命名卷，不复制或初始化数据。

## 操作

首次迁移先运行原 `Stop-PublicAccess.ps1` 与 `Stop-LocalDevelopment.ps1 -StopContainers`。不要与原宿主机 Java/SSH 模式同时启动。

```powershell
# 首次部署或 Java 更新：本机 Maven 打包、构建镜像并启动
& ./环境搭建/cloud/Deploy-DockerStack.ps1

# 日常启动：仅复用已构建镜像
& ./环境搭建/cloud/Start-DockerStack.ps1

# 停止本项目本机容器，不删除数据卷
& ./环境搭建/cloud/Stop-DockerStack.ps1
```

这些命令使用现有阿里云管理连接确认当前 IP、按需启动服务器及云端中间件。只在命令执行阶段使用 MCP/Workbench，容器运行不依赖 Agent。Docker Desktop 需使用 Linux 容器；首次镜像构建需要访问镜像仓库及 Alpine 软件源。

所有容器 `restart: "no"`，Docker 重启不自动运行。Java 不再启动宿主机终端进程；Maven 只在发版时运行。Vue 前端仍由 Vercel 发布，本脚本不提交代码、不推送、不部署前端。

## 网络与配置

SSH、九个 Java 服务、代理及连接器共用 `ssh-tunnel` 的网络命名空间。数据库转发、Nacos 注册、Feign 调用仍在这个隔离空间内使用回环地址，避免外部 Nacos 返回无法解析的容器 DNS。宿主机只映射网关 `127.0.0.1:8500` 和供 Vite 图片代理使用的 MinIO 对象端口 `127.0.0.1:19000`；不映射 MinIO 管理控制台、数据库及业务端口。19000 在容器内接收转发，宿主机仍仅绑定回环地址；不新增公网入口。

2026-12-07 补充：原 Docker 栈只映射 8500，导致 Vite 的 `/media/tingshu/` 代理连接 19000 失败并返回 502。生成器和 SSH 镜像入口已补齐对象端口；已有运行容器需要在下一次完整应用栈部署时重建才能生效，不能只重启 Vite。共享网络命名空间的服务需由既有完整部署脚本协调重建，不应单独强制替换隧道容器。

ES/Qdrant 通过现有 Compose 服务名访问。AI 生成网关通过 `host.docker.internal:3425` 访问；宿主机服务是否接受该地址、模型密钥与知识库质量需要另行核对，不把容器健康当作 AI 可用证明。

`Prepare-DockerStack.py` 从已有私有服务配置生成 `frontend/.design/cloud-deployment/docker-stack/` 中的 properties 和 Compose JSON。这里可能含密钥，禁止打印完整 `docker compose config`、提交或公开分享。SSH 私钥、可信主机文件、Tunnel Token 和原 JWT 签名证书只读挂载；SSH 私钥复制到容器临时文件并收紧权限，不关闭主机校验。镜像构建使用独立的运行 JAR 副本，移除其中的密钥文件，原始构建产物和证书保留。Docker 管理权限用户仍能读取容器环境，应保护本机 Docker 权限。

公网代理继续使用原路径白名单；Access、Worker、Service Token 和 Vercel 源站保护不变。直播不启动。日志写回原服务日志目录，技术/审计保留规则沿用原配置。

## 状态边界

2026-12-06 已完成首次实际部署：JDK 21 全量 `clean package` 成功，跳过自动化测试；九个 Java 服务、SSH、受限代理和 Cloudflare Tunnel 已容器化，连同现有 ES/Qdrant 共 14 个本机项目容器运行。九个 Java 服务均健康注册到 Nacos，连接器 `/ready` 返回成功，宿主机不再运行本项目 Java/SSH/cloudflared 进程。

只读诊断确认：本机网关的第三方登录配置、创作者列表、分类、声音详情、专辑搜索均 HTTP 200、业务码 200；带现有服务凭据的公网源站分类请求同样返回 200；匿名网页仍 302 跳转 Access。没有执行 SQL 迁移、媒体上传删除、实际支付或 AI 付费调用；这些诊断不等于完整业务验收。

首次启动曾发现 Windows 签名证书路径不适用于 Linux，以及旧增量编译产物错误引用 `TrackDetailVo`。现已通过证书挂载和 `clean package` 修复，发版脚本固定执行干净构建。检查记录位于已忽略的 `frontend/.design/cloud-deployment/docker-stack/deployment-readback.json`。

不要运行 `down -v`。需要回退时停止本 Docker 栈，再使用原宿主机启动脚本；两种模式不能并行。
