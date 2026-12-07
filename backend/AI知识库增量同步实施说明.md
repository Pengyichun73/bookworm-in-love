# AI知识库增量同步实施说明

2026-12-07 运行更新：已通过内网定向刷新本批 88 个真实字幕来源，67 个合格版本激活、214 个向量点核对一致；21 个不准入来源继续排除。另修正关联简介中的过时字幕说明，14 张专辑的知识版本已刷新。本次没有开启全库定时导入、全量重建或放宽收费正文资格，详见 [真实字幕知识同步与验收](AI真实字幕知识同步与验收-2026-12-07.md)。

## 本次实现范围

在现有service-ai、service-album、MySQL、RabbitMQ和Qdrant上实现增量知识同步，没有增加中间件或业务运行时MCP依赖。现有实体定义保持不变，版本、任务、缓存和游标使用独立表。

知识来源限定为：

- `ai_kb_document`中source_type为faq、status为active且未删除的FAQ。
- 审核通过、公开且未删除的专辑标题和简介。公开专辑的付费类型不改变简介的公开性；不索引受保护的音频正文。
- 已发布、音频版本匹配且符合公开免费范围的审核字幕，规则见[AI客服与审核字幕](AI客服与审核字幕.md)。

订单、余额、VIP有效期、购买权限、用户隐私、评论和直播数据不进入向量库。遗留订单与VIP工具方法尚在，但当前客服聊天链路不调用私人业务工具，相关问题引导账号页面。未实现语音转写、音频摘要自动生成或模型训练。

A1 已补充[知识治理及修订清单](AI知识治理-A1.md)：排除两份完全匹配的失实旧默认样本，在回答上下文中标注来源边界，并提供只修订已知默认正文的数据脚本。此次没有自动执行脚本或启用同步，不代表生产库存量已经逐条审核。

## 链路与一致性

### 增量扫描

每分钟按`(update_time,id)`游标分页读取FAQ和专辑变更；分别创建覆盖该组合的索引。每页默认100条，每轮每个来源最多10页，持久化扫描位置后继续下一轮。

每次扫描固定上界为源数据库当前时间减5秒，完成一轮后回看30秒，以内容哈希消除重复。没有变化时不建立新版本、不调用Embedding。扫描不使用关键词判断变更，不调用生成模型。所有关联数据库连接应保持一致的时区设置。

另有每10分钟、每个来源最多100个已知来源的轮巡对账，用于补足物理删除、漏消息和绕过业务API的状态修改。对账按来源ID推进，不反复全量向量化。它是补漏路径，不是强一致CDC；超出回看窗口的长事务、绕过更新时间的批量SQL，应在操作完成后请求重新扫描。

### 事务事件

启用后，专辑创建、修改、下架或删除会在内容事务内写`ai_content_outbox`。事务回滚时事件一起回滚。发布器取得数据库租约后投递持久消息，必须收到RabbitMQ确认且没有不可路由返回，才标记sent。

事件只包含事件ID和专辑ID，不传用户隐私、完整内容或旧版本快照。消费者回源获取当前状态，再幂等提交知识任务，因此重复或迟到事件不会依据消息中的旧正文构建索引。

发布失败最多尝试3次，进入dead状态后保留错误类型与原追溯号。消费者暂时失败会将消息送入持久死信队列；定时增量扫描仍会补漏。此事件专供AI知识同步，现有ES上架消息流程没有被替换为这套Outbox。

### 版本与向量缓存

每份来源有desired_revision和active_revision。新版本的SQL切片与UUID点ID先入库，构建任务使用数据库租约、所有权令牌和有界批处理，外部HTTP调用不占用SQL长事务。

缓存键包含提供商地址、模型、维度和切片内容哈希。未变化的切片可以跨版本复用缓存向量；重试也可复用已经成功向量化的批次。单份正文超过100000字符时进入可见的失败记录，先拆分或修正正文，不通过空索引假装成功。

Qdrant使用已核对的1.9.0接口：

- `PUT /collections/{collection}/points?wait=true`
- `POST /collections/{collection}/points/delete?wait=true`
- `POST /collections/{collection}/points/search`

写入必须HTTP成功、业务status为ok且operation为completed。集合维度和距离不匹配会明确失败，不重建或覆盖原集合。Embedding响应根据index恢复顺序，并核对数量、维度和有限数值，避免向量错配。

只有新版本所有点完成写入、租约仍有效且仍为desired_revision时，才原子切换active_revision。旧版本随后进入清理流程。失败最多3次，指数退避最高300秒；人工重试保留原切片和点ID。没有Embedding配置时普通构建任务保持pending，撤回任务仍可完成本地状态更新。

### 撤回、旧向量与检索安全

FAQ停用/删除、专辑不公开/审核不通过/删除，都会先撤销检索资格，再重试清理Qdrant点。清理按pipeline与revisionId定向操作，旧工作线程可能仍在结束，因此清理为其留出租约加HTTP超时的宽限窗口。

旧版FAQ向量使用documentId且没有pipeline标记；对应来源已切换或撤回后，定向清理这些旧点。不会清空集合，也不会删除旧SQL切片表。Qdrant集合必须专属于本项目。

新检索只接收`pipeline=bookworm-kb-v2`的候选，并用SQL核对点ID、有效版本、来源和正文哈希。专辑可见性通过批量内部接口实时回源校验；FAQ直接检查当前文档。重排后再核对一次有效引用，过期、撤回或来源不可用的内容不进入回答上下文。关键词降级也执行同样的来源校验。

新版本构建期间，若旧正文已与来源不一致，会拒绝旧向量候选；可以从当前版本SQL切片降级检索。HyDE仅在向量模式召回不足时最多调用一次，关键词降级不会额外调用HyDE。

## 新增表

| 库 | 表 | 用途 |
|---|---|---|
| tingshu_ai | ai_kb_source_state | 来源哈希、期望版本、可用版本及旧点清理状态 |
| tingshu_ai | ai_kb_revision | 构建/重试/租约/失败/清理及延迟样本 |
| tingshu_ai | ai_kb_revision_chunk | 版本化切片与固定UUID点ID |
| tingshu_ai | ai_kb_vector_cache | 模型隔离的切片向量缓存 |
| tingshu_ai | ai_kb_scan_cursor | 增量游标、固定上界和对账进度 |
| tingshu_ai | ai_kb_metric_daily | 日级计数、token和成本估算 |
| tingshu_ai | ai_kb_request_metric | 每次问答的追溯号、耗时、引用覆盖和用量 |
| tingshu_album | ai_content_outbox | 内容事务事件、确认与失败记录 |

## 启用顺序

1. 先确认原AI基础表和业务库存在，审阅并执行`backend/sql/2026-12-03-AI增量知识同步.sql`。脚本只建独立表和缺失索引，不自动导入正文或执行云端操作。
2. 审阅现有active FAQ。原初始化示例中存在微信支付、退款等说明，不能未经业务确认就当作当前正式规则；本次代码不自动认定其事实正确，也不改写用户已有知识。
3. 部署包含新内部来源接口的service-album，再部署service-ai。服务端口和管理接口只供本机/内网访问，不开放公网。
4. 在service-ai显式设置`AI_KNOWLEDGE_INGEST_ENABLED=true`，开始分页补齐。默认false，启动不会全量导入或调用Embedding。
5. 若启用事件驱动，在service-ai设置`AI_KNOWLEDGE_EVENTS_ENABLED=true`，在service-album设置`AI_CONTENT_EVENTS_ENABLED=true`。先确认迁移完成；启用Outbox后，其插入失败会使对应内容事务回滚，以保证事件不丢失。
6. 查看内网metrics接口的积压、失败、延迟与费用未知项，再决定是否调整批量大小。首次扫描完成前，新知识库不能视为已就绪。

其他配置沿用：`SILICONFLOW_API_KEY`、`QDRANT_BASE_URL`、可选`QDRANT_API_KEY`、生成模型网关配置。Embedding/Rerank仍使用指定的Qwen3两个0.6B模型、1024维。租约和批量范围有参数校验。

仅在有可靠模型单价时设置以下变量，单位为同一币种的每百万token价格：

```text
AI_EMBEDDING_PRICE_PER_MILLION
AI_RERANK_PRICE_PER_MILLION
AI_CHAT_INPUT_PRICE_PER_MILLION
AI_CHAT_OUTPUT_PRICE_PER_MILLION
```

默认不填写。生成模型使用auto路由时，单一人工单价不一定代表实际账单，应保持未知或按真实计费条件配置，不能把估算当作结算金额。

## 内网维护接口

网关仍只放行`/api/ai/chat`和`/api/ai/feedback`，不新增管理端公网路由。

| 方法与路径 | 行为 |
|---|---|
| GET /api/ai/kb/documents | 查看最多200份FAQ文档 |
| POST /api/ai/kb/documents | 新建FAQ，参数title/category/content；只排队，不在HTTP请求中向量化 |
| PUT /api/ai/kb/documents/{id} | 更新FAQ；status为inactive时撤回，正文仍保留 |
| DELETE /api/ai/kb/documents/{id} | 逻辑删除并撤销检索资格 |
| POST /api/ai/kb/rebuild | 重置增量游标，哈希未变的来源仍跳过；扫描占用租约时409 |
| POST /api/ai/kb/rebuild?restoreVectors=true | 同时重新排队可恢复版本，用于Qdrant丢失后的恢复；缓存缺失时会重新产生Embedding成本 |
| POST /api/ai/kb/revisions/{id}/retry | 重试构建或清理失败；超长正文必须先修正来源 |
| POST /api/ai/kb/sources/album/{id}/refresh | 重新读取指定专辑并提交版本任务 |
| POST /api/ai/kb/sources/faq/{id}/cleanup/retry | 重试旧版FAQ点的失败清理 |
| GET /api/ai/kb/metrics | 查询只读同步、检索、延迟和费用统计 |
| GET /rpc/inner/albuminfo/knowledge/events | 查看Outbox计数与失败事件 |
| POST /rpc/inner/albuminfo/knowledge/events/{id}/retry | 重试发布失败事件 |

默认参数：扫描60秒、工作轮询5秒、对账600秒、工作任务每轮4份、每批Embedding16条、构建最多3次、任务租约180秒。FAQ新增是创建新的文档来源；更新同一来源应使用PUT和原ID，不按标题静默合并不同文档。

## 指标口径与成本

- `queue`、`cleanup`、`recentFailures`：直接读取持久化任务状态，不把HTTP成功等同于向量成功。
- `syncLatency`：当天非首次导入版本的源变更至索引可用时间P50/P95；首次导入另列backfill，避免旧数据年份污染稳态延迟。
- `answerLatency`：当天问答请求耗时P50/P95；没有样本时为null。
- `retrievalHitRequests / retrievalRequests`：有效引用覆盖率，不是金标Recall@K、引用正确率或答案准确率。
- `retrieval.stale_rejected`、`inactive_rejected`、`source_unavailable`：分别记录正文/可见性过期、无有效版本、来源查询不可用；它们不是已泄漏答案数。
- `embedding.cache_hits`、`sync.hash_skipped`：展示复用和跳过数量，不把缺少对照组的计数伪装成节省百分比。
- providerCalls、reportedTokens、usageComplete和estimatedCost来自实际提供商响应。未返回用量、失败请求的未知消耗或缺少定价时，费用为null，不记成零。检索、HyDE、重排和生成的本次调用都进入请求用量统计。
- 现有评估接口的avg_tokens已改为实际返回的用量均值；用量缺失时为null。原评估中的关键点匹配、引用非空等启发式不代表人工审定准确率，正式质量结论仍需金标集和人工复核。

指标通过单工作线程、2048条上限的异步缓冲尽力写入MySQL。缓冲满或写入失败会增加droppedMetricSamples，不阻塞客服主链路；宕机可能损失未落库指标，这些指标不承担财务账本职责。精确ROI需要人工/原系统的对照成本、解决率及相同口径样本，本次不会生成虚构收益。

## 本轮执行边界

只修改源码、生成迁移和文档，使用JDK21进行Maven编译与静态核对。没有新增或运行自动化测试，没有执行SQL，没有开启导入开关，没有调用硅基流动或生成网关，没有连接Qdrant执行写入，没有重启、部署、提交或推送本轮代码。原工作区已有日志改动保持保留。

Qdrant协议依据：[官方v1.9.0 OpenAPI](https://github.com/qdrant/qdrant/blob/v1.9.0/docs/redoc/master/openapi.json)。实际消息路由、数据库SQL执行、版本竞争和模型账单仍需环境联调后确认，编译通过不代表这些运行行为已经验收。
