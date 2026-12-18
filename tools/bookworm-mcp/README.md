# Bookworm MCP Server

独立的 Streamable HTTP MCP Resource Server。服务仅监听回环地址，由现有受保护 Tunnel 转发时再考虑部署；当前没有公网路由配置。

## 当前切片

- `bookworm_list_categories`：`catalog:read`
- `bookworm_get_public_ranking`：`catalog:read`，仅播放、订阅、评论和热度维度
- `bookworm_get_public_track`：`catalog:read`，返回字段白名单，不包含价格、付费类型和媒体凭据
- `bookworm_search_public_tracks`：`catalog:read`，按公开曲目名搜索，分页最多 20 条
- `bookworm_search_public_creators`：`catalog:read`，按公开创作者名搜索，分页最多 20 条
- `bookworm_get_public_creator`：`catalog:read`，仅公开创作者资料
- `bookworm_list_public_creator_albums`：`catalog:read`，只返回已公开专辑且不透出付费字段
- `bookworm_list_public_creator_popular_tracks`：`catalog:read`，最多 10 首，明确标注为创作者范围播放排序
- `bookworm_get_published_lyrics`：`lyrics:read_published`，仅读取当前已发布字幕

Resource Server 使用配置的 HTTPS issuer、JWKS 与固定 audience 验证 ES256/RS256 JWT，并根据 OAuth access token 实际授予的 scope 自动展示和校验工具。不得把网页 JWT、Cloudflare Access JWT 或其他服务 audience token 当作 MCP access token。

## 当前尚未打通的组成

项目 OAuth Authorization Server、项目账号登录后的授权同意页、授权码 + PKCE、refresh token 轮换、撤销端点和授权元数据已经由 `service-user` 提供。MCP Resource Server 只信任固定 issuer、JWKS 和 audience，并通过 OAuth token 的实际 scope 控制工具可见性与调用权限。

Authorization Server 使用预注册静态客户端，不提供动态注册。客户端使用服务端配置的 `client_id`（如配置 secret 则必须携带）、精确预注册回调（当前支持 `http://localhost/callback` 与 `http://127.0.0.1:8765/callback`）和 PKCE。

曲目与创作者搜索通过现有公开创作者查询接口实现；不使用未经逐条公开资格复核的通用 ES 专辑搜索。个人推荐、用户书架、收听记录、评论、播放控制和写入工具按 OAuth 实际授予的 scope 自动展示，未授予对应 scope 时不会出现在工具列表中。

## 配置与启动

Node.js `>=22.12.0`。

```powershell
Copy-Item .env.example .env
npm ci
npm run build
npm start
```

通过进程环境变量注入部署配置；`.env` 不提交。开发/部署前须将 `BOOKWORM_MCP_ISSUER`、`BOOKWORM_MCP_JWKS_URL` 和 `BOOKWORM_MCP_AUDIENCE` 替换为已实现且实际可读回的授权服务器参数。API base URL 必须是固定网关地址，调用参数不能改变 host 或路径前缀。

当前服务使用项目 OAuth 发行方；客户端始终连接固定的 `/mcp` 地址，工具列表由 access token 的实际 scope 决定，不依赖 URL profile。

## 安全边界

- MCP 不接收 `userId` 输入、不包含财务工具，不包含上传、审批、删除、通用 HTTP、SQL、Shell 或运维工具。
- 工具注解是 Host 的提示，不是授权机制；服务端每次调用仍校验 scope。
- API 超时 12 秒；异常消息不包含原始回包、token 或服务端堆栈。
- HTTPS 只用于 OAuth issuer/JWKS 和远程公开 endpoint；内部 MCP API base 只接受 HTTP/HTTPS，部署时应限定在 localhost/private network。
- `BOOKWORM_MCP_ALLOWED_HOST` 只允许预期 Host。当前服务器绑定 `127.0.0.1`。

## 下一项必要实施

1. 保持 OAuth 授权码 + PKCE、精确 redirect URI、令牌轮换、撤销与 scope 同意流程的一致性。
2. MCP 客户端统一连接固定 `https://mcp.takagihub.online/mcp`，不再通过 URL profile 选择工具组。
3. 新增或调整工具时同步维护 scope、内部 Facade 和公开字段白名单；不能把 OAuth `sub` 直接伪造为旧业务 JWT 或可调用的 `userId`。
4. 继续通过受保护 Tunnel 暴露 MCP，不开放 ECS 公网端口。


## Personal read tools

- `bookworm_list_recommendation_styles`, `bookworm_get_my_daily_recommendations`, `bookworm_get_my_radar`, `bookworm_get_my_style_recommendations`: `recommendations:personalize`
- `bookworm_get_my_bookshelf`, `bookworm_list_my_collections`, `bookworm_list_my_subscriptions`: `library:read_self`
- `bookworm_get_my_listening_summary`, `bookworm_get_my_recent_track`, `bookworm_list_my_ai_sessions`: `history:read_self`

Personal tools send the verified MCP bearer token to fixed internal routes. They do not accept `userId`, expose payment fields, or provide refresh, write, approval, upload, or administrator actions. The first recommendation read can create the existing Redis snapshot; it never calls a refresh endpoint. The client always connects to `/mcp`; tool visibility follows the token scopes.
