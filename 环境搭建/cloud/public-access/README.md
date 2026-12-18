# 受邀公网入口

## 状态与前置条件

本目录实现已确认的 Cloudflare Access → Worker → Vercel / 本机 Named Tunnel 方案。阿里云仅保留私有中间件，音频继续由腾讯云 VOD 提供。公开入口使用 `listen.takagihub.online`，源站使用 `listen-api.takagihub.online`。

默认不开放公网。私有部署状态位于 `frontend/.design/cloud-deployment/public-access/deployment.json`。`ready=false` 时普通启动命令拒绝开放入口；Cloudflare Zone 激活、源站限制和后端依赖准备完成后，才允许进行限定验收。

2026-12-04 已完成免费 Zone 激活、原 DNSPod 六条业务记录迁移、本人邮箱 Access、源站 Service Token 与连接器验证、Worker、Vercel 受限回源及生产前端部署。当前权威 NS 为：

```text
ben.ns.cloudflare.com
irena.ns.cloudflare.com
```

父区 DS 查询未发现 DNSSEC DS 记录。其他项目的业务记录保持原值并使用 DNS only，只有听书网页和源站经过 Cloudflare。Vercel 生产部署已使用同源配置，默认和部署域名的直接请求已验证返回 403；受信回源 JS/CSS 与本机构建 SHA256 一致。

Tunnel 已建立四个健康连接。公网未登录请求进入 Access 登录页；源站未认证请求被拒绝，受信源站已有账号登录及只读 API 检查通过。本人邮箱登录已通过，真实浏览器的首页、分类、专辑详情和章节目录读取成功。听书网页应用令牌撤销后，审计日志确认通过仍有效的全局 Access 会话重新认证并签发新会话。本轮接入验收已完成，部署状态为 `ready=true`。

## 完成配置

完成注册商 NS 切换并确认 Zone Active 后，在仓库根目录执行：

```powershell
& ./环境搭建/cloud/Configure-PublicAccess.ps1
```

脚本发现现有 Magpie Hub 和工具，复用已绑定账号；配置本人邮箱 Access、源站 Service Token、连接器令牌验证、Worker、Vercel 回源限制、当前本地前端源码部署与入口路由。不会提交或推送，不购买资源，不修改其他项目 DNS。部分操作会立即生效；失败时查看私有快照和资源状态，不通过删建重复部署解决问题。

Vercel 回源规则需要实际处于 active 状态。如果服务仅保存了草稿，脚本停止，需发布该规则后继续。恢复执行会复用已记录的 Vercel 部署，不重复创建。

配置脚本不会自行把 `ready` 改为 `true`。应先完成默认域名拒绝、源站拒绝、本人邮箱登录、线上资源哈希与只读业务验收，再记录 `ready=true` 和实际证据。未完成的验收不得标记通过。配置包装脚本仅为当前进程读取现有系统代理，结束后恢复环境变量，不写死代理端口或修改系统网络。

机器验收命令：

```powershell
& ./环境搭建/cloud/Configure-PublicAccess.ps1 -Verify
```

该命令执行已授权的访问控制、版本哈希、既有账号登录和业务读取检查，不上传、购买或修改内容，也不自动宣告本人已通过邮箱验证。

## 启动和停止
电脑重启后不要重新执行 `Configure-PublicAccess.ps1`。Zone、NS、Access、Worker、Service Token 和 Vercel 回源限制保存在 Cloudflare 与 Vercel，不随本机关机消失。需要重新拉起的只有本机容器里的 `cloudflared` 连接器，以及它所依赖的 SSH、Java 和云端中间件。

镜像已经构建过时，在仓库根目录执行日常启动：
```powershell
& ./环境搭建/cloud/Start-DockerStack.ps1
```
该命令复用已有镜像，查询并在必要时启动指定 ECS，通过现有 Workbench 执行云端 `compose up -d --no-build --pull never`，再启动本机 SSH、九个 Java 服务、回环代理和 `cloudflared`。因此正常情况下不必再登录服务器手动执行 `docker compose start`。服务器上的这条命令只启动已经存在且处于停止状态的中间件容器，不会启动 Cloudflare，也不会在容器不存在时创建它们。

只有 Java 源码或镜像定义变化后才重新打包构建：
```powershell
& ./环境搭建/cloud/Deploy-DockerStack.ps1
```
它会执行 `mvn clean package` 和镜像构建，并固定调用带 `-Build` 的启动。电脑重启后重复执行会无必要地重新构建，专辑镜像还可能再次下载 ffmpeg。

所有本项目容器都是 `restart: "no"`。Docker Desktop 或 Windows 重启后，`cloudflared` 不会自动连接；必须由上面的启动命令拉起。边缘上的 Access 登录页和 Worker 仍保持原配置，不需要重新发布。

`Start-PublicAccess.ps1` 是旧的宿主机 Java、SSH 和 cloudflared 路径，只作为回退，不能与 Docker 栈同时运行。

停止本机 Docker 栈：
```powershell
& ./环境搭建/cloud/Stop-DockerStack.ps1
```
停止命令不停止 ECS、不改变计费方式、不删除数据卷，也不管理其他项目。需要节省停机时单独明确操作；不添加自动开关机任务。

## 动态公网 IP 与 SSH 身份

`Resolve-EcsConnection.ps1` 仅识别私有配置中已授权的河源实例。它通过当前 Codex 配置发现本机 Magpie Hub，发现 Alibaba Cloud CallCLI 工具，查询实例当前状态及普通公网 IPv4；等待上限 300 秒，间隔 5 秒。

公网启动允许启动已停止实例；原有本地开发脚本不主动启动 ECS。查询失败、Hub 不可用、实例锁定、异常状态或公网 IP 未就绪时停止，不使用缓存地址，不购买 EIP，不自动修改带宽。

地址确认后原子更新连接文件。SSH 使用已保存的原服务器公钥，并以实例 ID 标识服务器的固定别名，保留严格校验。只迁移可信旧密钥，不扫描后自动信任；密钥变化必须核实。IP 变化不要求修改浏览器访问域名，也不自动修改其他项目 DNS。

中间件启动使用原有 Workbench 管理权限。`bookworm-deploy` SSH 账号没有 Docker/sudo 权限，不为方便启动而加入 Docker 组或扩大权限。

## 安全与业务边界

DNSSEC 当前处于准备阶段：Cloudflare 已启用权威签名，状态为 `pending`；密钥标签及 SHA256 DS 摘要已根据公钥独立核对一致。腾讯云注册商侧 DS 尚待在已登录的域名安全管理中提交，父区尚无 DS，因此不能宣称端到端 DNSSEC 已生效。后续必须以父区 DS、Cloudflare 状态和 DNSSEC 验证结果共同确认完成，不在 DNSPod 普通解析列表中添加替代记录。

2026-12-04 追加免费加固：最低 TLS 已由 1.0 提升为 1.2；两个听书域名的普通 HTTP 请求以 308 跳转至 HTTPS，保留路径、查询参数及请求方法，并排除 ACME 证书验证路径；两个听书域名的响应通过 Cache Rule 显式禁止边缘缓存。最低 TLS 属于 Zone 级设置，调整前核对当前只有两个听书域名启用代理；其他项目保持 DNS only。以后若存在其他已代理项目，独立加固脚本会跳过提高 Zone 最低 TLS，避免未经核对影响其他项目。

该加固已纳入完整配置流程，也可以在不启动服务、不重新部署前端、不改变 Access 白名单的情况下单独执行：

```powershell
& ./环境搭建/cloud/Configure-PublicAccess.ps1 -Harden
```

修改前保存私有快照，修改后读回实际规则。记录位于私有 `hardening.json`；Cloudflare 控制台中可以在 Rules 查看 HTTPS 跳转和缓存规则，在 SSL/TLS 的 Edge Certificates 查看最低 TLS 版本。根域的 Always Use HTTPS 总开关可以保持 off，因为这里使用有域名范围和证书路径例外的独立跳转规则。

- Worker 和回环代理共用 `routes.mjs`，限制 HTTP 方法和业务路径；内部接口、管理员状态修改、支付网关、直播和任意代理被拒绝。
- Worker 独立验证 Access JWT 的 RS256 签名、固定 issuer、应用 audience 和有效期，不依赖可伪造请求头或未经验证的邮箱字段。验证密钥仅从已配置团队的官方证书地址读取。
- 浏览器只通过 `/backend/api/**` 和 `/media/tingshu/**` 请求业务与封面；源站独立使用 Service Token，连接器校验 Access AUD。
- API/身份响应不缓存；不信任客户端转发身份头；回源密钥、Service Token 不发送至浏览器。
- 请求体总量上限 100 MiB，音频文件仍由现有服务执行单文件 10 MB 限制，不扩容上传限制。
- 现有 AI 路由保留，但本轮不调用模型、不改变模型开关或凭据；直播保持停用。
- VOD 原有公共 URL 不受 Access 单独保护，本轮不承诺私有音频或防分享。
- 本机关机、休眠、断网或依赖停止会导致后端不可用，不回退到旧阿里云公网业务入口。

## 邀请、撤销与恢复

朋友加入时，在 Cloudflare Access 的 `Bookworm invited website` 应用策略中添加具体邮箱，不使用 `Everyone` 或允许所有验证码登录者。Access 只决定进入资格，项目账号继续决定业务权限。撤销时同时移除邮箱和撤销已有 Access 会话。

恢复信息位于私有 `snapshots` 目录。Vercel 发布来自当前本地前端源码，不包含 Git 提交或推送；后续 Git 发布需要包含预期改动。DNS 回滚应核对其他项目迁移期间的新增记录，再恢复原 NS，不能直接覆盖其他业务。

以后修改入口或重新发布时，配置脚本会先设为 `ready=false`；重新核对源站、公网登录与资源哈希后再确认开放，不能把历史验收当作新版本已通过。
