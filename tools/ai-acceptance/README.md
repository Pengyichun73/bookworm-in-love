# A1～A6 验收工具

2026-12-12 属性能力观察：`observe-capabilities.py prepare --batch <批次>` 从当前公开来源冻结题集；发布后显式执行 `observe-capabilities.py run --batch <批次> --provider-call-budget 24`。需要现有 Docker、可信 SSH 路由和 PyMySQL；不安装依赖、不修改鉴权或业务数据。每次聊天最多六次上游调用，总预算最多24次；按追溯号读取真实用量，缺失即停止。结果仅进入 Git 忽略目录，不生成自动准确率，不在构建/CI 中自动执行。

## 单次公网流式补证

`capture-public-stream.py` 仅供明确授权后的单次公网观察，使用已有批次中的 C01“最近新增的公开专辑有哪些？”，不接收任意问题，不自动执行或重试：

```powershell
python tools/ai-acceptance/capture-public-stream.py --batch capability-20261212-v2
```

依赖已安装的 requests、观察工具所用的 Docker / PyMySQL / 可信 SSH 路由，以及私有目录中既有 Cloudflare service-token。复用既有认证，不输出凭据，不修改鉴权配置。上述批次已经完成补证，再次执行会因已有文件而拒绝请求；不要通过删除证据来重发。

- 原始 SSE 按字节保存，严格 UTF-8 解码后按事件边界解析，避免 HTTP 默认编码导致中文损坏。
- 检查 meta / result / done 唯一且 trace 一致，delta 拼接与最终 answer 相同，无替换字符；限制响应大小与读取时间。
- 通过只读数据库连接查询逐 trace 用量，要求零提供商调用且用量完整。检查失败立即退出，不自动重发聊天。
- 结果为批次私有目录内的 `public-stream-utf8.sse` 和 `public-stream-utf8.json`；任一文件存在即拒绝覆盖。失败阶段未完成采集时可能只有诊断 JSON，不能据文件存在宣称流式成功。
- 仅观察目录问答，不执行审核、退款、购买、字幕上传或索引操作。聊天自身的正常日志和指标写入不等于业务状态零副作用，也不证明浏览器交互验收完成。

能力边界、逐题来源对照及未知用量见 [2026-12-12 能力观察报告](../../backend/AI客服平台数据可感知与能力观察-2026-12-12.md)。

## 既有验收工具

2026-12-07 最终回归见 [100题报告](../../backend/AI客服100题最终回归验收-2026-12-07.md)。`ReleaseBoundaryChecks.java` 使用隔离依赖检查向量不可用、重排失败、生成降级及榜单失败/空结果，不停止生产服务、不调用付费模型。`TranscriptIsolationChecks.java` 通过连接级临时表检查换版、撤回和源故障，不修改真实媒体或发布状态。

这些工具由“完整实现并验收”授权新增，不在日常构建、服务启动或 CI 自动运行，不调用其他项目账号，不修改生产业务容器。

## 离线边界

- `AiSessionChecks.java`：多会话隔离、删除/过期拒读、终态原子写入路径、脱敏与trace冲突，使用内存JDBC及事务管理器替身，不证明真实MySQL事务已验收。
- `StreamCancellationChecks.java`：启动一次仅回环可达的临时模拟流提供商，检查显式取消解除阻塞读取、异常分类和未知用量记账；不调用真实模型，结束关闭临时服务。

- `PublicKnowledgeChecks.java`：非字幕规则召回与榜单路由回归，覆盖自然问法、分类范围、标题歧义、词项映射、SQL 参数与权限约束；只使用内存替身，不调用付费模型、不连接数据库。
- `FaqAnswerChecks.java`：FAQ原文直答的范围、完整原文、真实来源版本、撤回复核、多来源提示及目录/理解分流；不把词项匹配当作模型分数，不调用付费模型。
- `ChatRoutingChecks.java`：以空模型客户端验证目录与FAQ直答不依赖模型，并核对账号范围内的会话保存与游客隔离；只使用内存替身。
- `TranscriptIsolationChecks.java`：仅在显式授权后运行。使用 JDBC 连接级 MySQL 临时表复制一个已发布来源，执行媒体版本替换、撤回发布指针及旧缓存拒答；复用真实字幕 Repository 和来源资格实现，Mapper 适配与 Redis 缓存使用隔离替身，不调用付费模型。连接关闭即销毁临时表，不修改真实音频或发布状态。需要通过环境变量提供 `TRANSCRIPT_CHECK_JDBC`、`TRANSCRIPT_CHECK_USER`、`TRANSCRIPT_CHECK_PASSWORD`，不得打印凭据。
- `AcceptanceChecks.java`：通过已有应用 JAR 的类路径运行，无新增 Maven 测试依赖。使用本机原创字幕、内存 Redis 与本机模拟流式提供商，核对 RRF、指标、数字校验、管理鉴权、真实分段读取、字幕版本、缓存和防剧透。不是生产模型准确率。
- `sse-checks.mjs`：复用已安装 TypeScript 转译 SSE 解析器，核对 UTF-8 分字节、CRLF、多行 data、半帧、大小限制、结束取消。执行 `node tools/ai-acceptance/sse-checks.mjs`。
- `RealModelCheck.java`：显式运行时最多一次真实生成调用，原创公开文本、最多160输出token，模型网关从环境读取。真实输入token可能包含提供商额外上下文，缺真实单价时费用未知，不冒充免费。

Java 工具需先用项目 JDK21 打包 service-ai，将 JAR 的 BOOT-INF/classes 和 BOOT-INF/lib 解包到 Git 忽略目录后使用 javac/java 运行；本轮命令和日志留在 `frontend/.design/cloud-deployment/ai-complete-acceptance/`。工具代码不通过业务进程执行。

## 真实中间件与 HTTP

`runtime-checks.py` 启动一个临时 `bookworm-ai-acceptance` 容器，共享既有 SSH 容器网络，端口8592，不注册Nacos、不替换生产AI实例，禁止自动扫描与事件消费。结束时停止并删除临时容器、关闭本次独立数据库隧道。

```powershell
python tools/ai-acceptance/runtime-checks.py --prepare-data --models
```

两个开关都具有实际效果：

- `--prepare-data`：使用已配置的本项目数据库连接和可信SSH，仅备份/修订五份A1默认FAQ并创建反馈处理/人工评价独立表。随后通过内网暂存单份来源，不执行全库重建。检测到现有自动导入开启时拒绝继续FAQ修订，避免无预算Embedding。
- `--models`：最多两次正常聊天HTTP请求，每次由后端限制最多六次提供商调用；路径可能是业务、生成或降级，不能只因SSE done就认定实际调用了模型。必须核对日志/用量和来源。没有此开关不执行这两次请求。

验收会新增一条明确标记的合成负面反馈、人工处理记录、一题无模型评价批次和对应N/A复核，不删除或伪装成真实用户评价。动态ID及执行前FAQ备份记录在私有报告中。请求错误不自动重发写入。

默认配置复用当前运行AI容器挂载文件，不打印完整环境、数据库密码、模型Key或管理密钥。新管理密钥仅写入忽略目录临时env，用于临时实例；生产密钥需要通过既有部署私有配置单独设置，不硬编码。

所有结果、原始响应、快照、密钥及产物只在 Git 忽略目录。反馈和问答即使来自验收也可能含隐私，不能整体提交日志。本轮不执行Git提交、push或公网部署。

100条A5候选题是人工知识质量评价材料，不由这些有限边界用例自动变为100条通过。模型原文输出、功能检查、人工金标准确率和部署状态必须分别报告。
