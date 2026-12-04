# 网页认证人机验证

现有 Turnstile 组件接入 Vue 登录和注册，action 分别为 `login`、`signup`。浏览器发送 `turnstileToken`，用户服务在账号业务执行前调用 Cloudflare Siteverify。必须同时通过 success、action、hostname 校验；超时、过期、重复使用、缺失配置均拒绝继续认证。第三方 OAuth 路径维持原行为。

公开 Site key 可通过 `VITE_TURNSTILE_SITE_KEY` 覆盖；服务端 Secret 只使用 `TURNSTILE_SECRET`，不得放入 VITE 变量。现有本地启动脚本从被忽略的 `frontend/.design/cloud-deployment/.env` 加载 Secret，进程环境优先。文件值请使用单行原始值或成对引号，不使用行尾注释。

本地启动脚本在没有明确配置时默认 `TURNSTILE_HOSTNAMES=localhost,127.0.0.1`，Cloudflare 组件允许域名也必须包含对应本地域名。IDEA 直接运行时，在 Run Configuration 中设置这两个环境变量；仅加载 Spring 外部 properties 不会自动加载该私有 env 文件。

公网启动入口会向 Java 启动脚本显式传入 `-TurnstileHostnames @('listen.takagihub.online')`，优先于进程环境和私有文件中的白名单，避免本机运行的后端把公网验证结果当成本地域名错误拒绝。本项目私有环境文件也已保存实际入口域名，直接重启用户服务时可复用。修改环境后须重启现有用户服务；启动脚本复用已有进程不会更新该进程的环境。

生产部署必须显式设置 `TURNSTILE_HOSTNAMES` 为实际前端域名，如 `listen.takagihub.online,bookworm-in-love-web.vercel.app`，不得包含 localhost 或 127.0.0.1。组件后台也需允许这些域名。Vercel 离线展示维持原状，不加载验证组件；本机后端的上线与前端构建是独立操作。

SPA 在每次请求完成后重置 token，切换登录和注册时销毁并重建对应 action 的组件。Secret 不记录到日志，网络异常也不输出 Cloudflare 响应正文。未启用 token 缓存或自动重试兑换。

登录/注册请求开始前即清空可提交 Token，并检查提交中状态，避免一次验证码被连续提交。用户服务分别记录配置缺失、Cloudflare 拒绝（只含错误码）、action 不符、hostname 不符及网络异常类别，并沿用现有追溯号；不记录验证码、Secret 或完整 Siteverify 响应。

验收需使用浏览器新获取的真实 token：成功兑换一次后，再次提交同一个 token 必须拒绝；分别确认两个 action 和 hostname 白名单生效。构建成功不等同于这些真实验收完成。
