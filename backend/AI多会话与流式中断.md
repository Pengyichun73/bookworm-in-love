# AI 多会话留存与流式中断

日期：2026-12-08。本轮是后端增量，不改变公开知识、字幕资格或个人业务查询权限；没有执行迁移、付费模型调用、Git 提交或部署。现有前端歌单、画中画等未提交改动保留。

## 一、实现与存储

1. `AiStreamRegistry` 按 traceId 保存活跃流的登录用户、会话、连接IP、执行上下文、Future、用户停止标记和已成功发送的正文。注册发生在 meta 之前，正常结束、失败、取消、排队取消、容量拒绝和控制器关闭均有回收路径。
2. `AiExecution` 区分取消、用户主动取消和完成。终态写入与取消通过同一锁串行化：取消先发生则禁止 completed 写入；事务完成先发生则后续停止返回已结束，不能把完整答案反标为取消。
3. 已登录用户的每轮用户消息和助手消息在一个 MySQL 事务内写入，同时更新会话头。唯一键 `(user_id, session_id, trace_id, role)` 防止兜底重复写；同一追溯号用于不同问题时返回冲突，不静默覆盖。
4. 只写 `completed/cancelled/failed`，不写 pending 或 generating；生成过程在内存中。用户取消后保存已成功发给客户端的截断正文，即使为空也明确 cancelled。真正异常为 failed。空问题、超长问题、限流和非法会话未被业务接受，不产生历史轮次；排队阶段尚未接受的问题也不伪造生成记录。
5. 统一 `AiChatService.chat` 完成出口，覆盖规则边界、创作者、显式音频分析、普通音频分析、排行榜、歧义澄清、目录、空结果、FAQ、RAG及降级，避免提前 return 遗漏。
6. Redis key 为 `ai:session:v2:{userId}:{sessionId}`，缓存最近6轮 completed 对话30分钟。缓存版本与 MySQL 消息计数/更新时间匹配；失配或 Redis 不可用从 MySQL 回源。写入/删除后失效新旧缓存键。匿名请求没有聊天记录或会话热缓存，不继承登录用户对话；原有匿名限流和无正文用量计量仍保留。
7. `buildPrompt` 最多使用6轮 completed；中断、失败均不进入上下文。结构化引用、榜单、公开业务证据、工具、耗时、HyDE及回答模式保存在 payload_json，不把它们当作未经复核的新知识来源。

## 二、迁移与配置

先审查并执行独立脚本，再部署新服务：

`backend/sql/2026-12-08-AI会话留存与消息终态.sql`

仅在 `tingshu_ai` 新建 `ai_chat_session` 和 `ai_chat_message`，不改现有知识/评价/反馈表；脚本可重复执行，但不会自动升级已存在的同名不兼容表。部署前应先备份并确认数据库版本支持 JSON 和 CHECK（当前项目 MySQL 8）。本轮没有执行脚本。

配置：

| 配置 | 默认 | 说明 |
| --- | --- | --- |
| `AI_SESSION_RETENTION_DAYS` | 30 | 最近活跃会话和可返回消息的保留天数 |
| `AI_SESSION_CLEANUP_MS` | 3600000 | 每轮有限批次清理的间隔 |

读取接口立即按保留期过滤；后台每次最多标记1000个过期会话、删除1000条过期消息，物理清理可能滞后于逻辑期限。删除会话软删会话头，同时清除消息内容和标题。保留最小 userId/sessionId 删除墓碑，防止在途请求重新创建已删除会话；不把墓碑当作可见历史。若改为删除墓碑，必须另行解决旧在途请求复活问题。

新版本登录问答依赖两张表，不能跳过迁移就上线。数据库故障时不能承诺终态一定落盘：会记录带 traceId 的留存失败告警；事务不会故意保留半对消息或 pending 行，仍需恢复数据库后人工核对失败请求。本轮未验证真实 MySQL 回滚或迁移执行。

## 三、公开接口契约

沿用 `Result` 包装及 token 登录验签。用户ID只能来自 `AuthContextHolder.getUserId()`，不接受请求指定用户身份。登录历史接口返回 `Cache-Control: private, no-store`。

### 1. 原问答

- `POST /api/ai/chat`、`POST /api/ai/chat/stream`：原 ChatRequest 字段保留。省略 sessionId 时生成 UUID；继续旧会话必须携带同一个 sessionId。
- ChatResponse 增量增加 `sessionId`，方便同步调用在省略该字段时继续同一会话；原字段不改名。
- SSE `meta` 增量增加 `sessionId`，内容为 `{traceId, sessionId}`。原 `status/delta/result/done/error` 保持兼容。
- 正常顺序：`meta → status/delta → result → done`；执行过程中可有多个 status/delta。

### 2. 显式停止

`POST /api/ai/chat/cancel`，可选登录，请求：

```json
{
  "traceId": "0123456789abcdef0123456789abcdef",
  "sessionId": "current-session-id"
}
```

正常响应 `Result.data`：

```json
{
  "traceId": "0123456789abcdef0123456789abcdef",
  "status": "cancelled"
}
```

- 已结束/不存在：幂等返回 `status=not_found_or_finished`。
- 非法traceId/sessionId：业务400；已找到任务但会话/身份不符：业务403，不停止任何任务。
- 登录任务必须用户ID和sessionId均一致；匿名任务必须匿名身份及sessionId一致。traceId必须32位十六进制，sessionId只能1～100位字母/数字/下划线/短横线。匿名调用方应生成不可猜测的UUID，不能把短公共名称当作会话凭证。
- 已打开且仍可写的 SSE 尽力发送一次 `cancelled`：`{traceId, reason:"user_cancelled"}`，然后关闭；真实断连/超时记取消但原因不冒充用户操作。已关闭连接无法承诺收到该事件。
- 取消响应表示已接受停止，不表示所有上游已经退费，也不表示终态事务此刻已完成。历史可在工作线程 finally 完成后重新读取，不应立即重复发起同轮提问。
- 注册表为本实例内存，适合当前单AI实例。将来多实例须让stream与cancel路由到同一实例，或另行设计跨实例取消；当前不能宣称支持跨实例停止。

### 3. 会话管理（必须登录）

| 方法 | 路径 | `Result.data` |
| --- | --- | --- |
| GET | `/api/ai/sessions?limit=30` | 数组：`sessionId,title,messageCount,lastStatus,updatedAt` |
| GET | `/api/ai/sessions/{sessionId}/messages` | 正序消息数组：`id,traceId,role,content,status,queryStatus,retrievalMode,createdAt,data` |
| DELETE | `/api/ai/sessions/{sessionId}` | 空；幂等删除当前用户范围，不影响其他账号同名会话 |

limit限制1～100；标题取脱敏首问前36个Unicode码点。messageCount是当前保留期内消息条数（用户和助手各计1），不是轮次数。已删除/过期或属于其他账号的历史查询统一404；继续已删除/过期会话返回410，应新建sessionId。

消息的 `data` 为结构化回答元数据，包括 `citations/ranking/businessEvidence/toolsUsed/latencyMs/hydeUsed/answerMode/queryStatus/retrievalMode/traceId`。正文取 `content`，不要把 `data` 当 HTML 执行。用户消息和 cancelled/failed 记录的 data 为null，前端应明确显示终态，不自动续接半截内容或允许对它提交“完整回答”评价。

现有 AiSupportDrawer 还没有接入多会话列表、历史恢复或显式 cancel；本轮仅提供后端与清晰契约，没有声称前端UI已完成。接入时应在拿到meta后保存traceId/sessionId，停止时用同一账号 token 调cancel，再按 cancelled/result/done 处理；只 abort Fetch 仍走断连取消，不等同显式用户停止。切换账号清空旧可见消息、旧元数据与在途请求。

### 4. 网关与公网入口

- Java网关仅增加 chat/cancel 和 sessions 系列路径，不放行知识运维或评价接口。
- `环境搭建/cloud/public-access/routes.mjs` 同时为Worker与受限源站提供精确方法/路径白名单。本轮仅改源码；后续发布必须更新网关、Worker与源站镜像，否则公网新接口仍被旧白名单拒绝。
- 不改变 Cloudflare Access、源站可信标识、业务登录或内网运维Key。

## 四、用量、安全和异常

- 流式取消以 `retrieval_mode=cancelled` 与 `chat.cancelled` 区分真实错误，实际发生的 providerCalls、已报告token及未知成本原样留档，不伪造零费用。尚未开始执行的排队取消才明确0次调用。
- `ChatClient` 对取消/线程中断抛 CancellationException，取消responseFuture并关闭读取流；不会把取消包装为“Streaming generation incomplete”。本地模拟流验证了阻塞读取可以被取消解除。
- 保存前复用公共脱敏规则，并补充常见中文密码/验证码字段和手机号处理；payload仅允许已有公开回答字段，不保存请求token或供应商Key。文本脱敏不是完整DLP，仍不应向客服粘贴凭据；历史查询不会扩大获取他人业务数据的权限。
- 删除操作插入/锁定墓碑，正常写入在同一会话头上串行，避免“第一次回答尚未完成时删除”导致复活。Redis缓存回源时先检查当前数据库有效性，不能直接信任残留热缓存。

## 五、文件与检查

修改：`AiChatApiController`、`AiChatService`、`ChatSessionService`、`AiExecution`、`AiKnowledgeMetrics`、`ChatClient`、`ChatResponse`、AI application.yaml、网关 application.yaml、公网 routes.mjs。

新增：`AiStreamRegistry`、`AiSessionApiController`、`CancelChatRequest`、独立SQL、本说明及 `tools/ai-acceptance/AiSessionChecks.java`、`StreamCancellationChecks.java`；适配原 `ChatRoutingChecks.java` 的会话替身。

已执行检查：

- JDK21：`mvn -f tingshu-server/pom.xml -pl service/service-ai,server-gateway -am test-compile -DskipTests`，通过。该命令只编译，不等于执行了Maven单测。
- 按项目已有独立Java检查方式运行：AiSessionChecks 55条断言，ChatRoutingChecks 16条断言，StreamCancellationChecks 4条断言，通过。包含重复SQL占位/范围检查，不把75条断言称为75个独立业务场景。
- 结构化历史使用项目已有Jackson转换Java record，再脱敏序列化，避免原Fastjson路径丢失 `RankingSnapshot`、`CatalogEvidence` 的字段；离线检查包含真实record类型的元数据恢复约束。
- SQL/事务使用内存替身；流式使用本机临时HTTP模拟提供商，结束即关闭；没有连接业务数据库、调用真实模型或启动项目容器。
- 公网路由分类器8条断言通过：新cancel/会话读删路径可识别，知识管理、评价和不支持的方法保持拒绝。`git diff --check`通过。
- 日志位于Git忽略的 `frontend/.design/cloud-deployment/ai-session-checks/` 与 `ai-sessions-test-compile.log`。

## 六、上线前人工场景

1. 先备份并执行SQL，部署服务/网关/入口白名单。登录A创建两会话并回读卡片，B同sessionId不可见A记录；注销匿名不读写A会话。
2. 用边界拒答、创作者、排行榜、歧义、FAQ、音频分析、RAG分别问一轮，核对每轮两条消息、结构化字段、时间和计数。
3. 开始慢流，读meta后显式停止；核对cancelled事件、截断正文、只落一对终态记录，无error事件、无pending，无重复收费计量。重复cancel幂等。
4. 换账号、错sessionId及登录身份中断匿名任务均被拒；排队取消、浏览器断连、SSE超时、线程池满后无注册泄漏。生产模拟这些条件应单独限流隔离，不停全站制造故障。
5. 同时完成/取消，核对完成优先或取消优先仅一种终态；取消后新提问的模型上下文不含半截答案。
6. 删除正在回答的会话，尤其首轮尚未入库时；结束后不复活。重复删除不影响他人同名会话。
7. 清理指定测试会话Redis热缓存后继续提问，核对最近6轮completed从MySQL回源；旧版本缓存不复用，过期/已删除记录不显示。
8. 模拟供应商断流与数据库写入失败，核对failed与cancelled不同；事务真回滚、历史接口不缓存、token/手机号脱敏及用量未知项需要实际环境另行确认。
