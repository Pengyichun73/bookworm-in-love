# AI 客服：证据驱动的查询路由与回答（2026-12-14）

## 目标与数据职责

客服需要理解口语和同义表达，但不能用语义相似度证明身份、歌曲数量、上架状态或歌词出处。本轮沿用现有服务与表，不新增 Agent 框架、数据库、实体字段、公开接口或索引迁移。

| 数据 | 真实关系与用途 | 回答边界 |
|---|---|---|
| album_info | 专辑及公开、审核状态 | 实时存在性、属性以业务服务为准 |
| track_info | album_id 指向专辑；track_name 为规范曲名，track_title 保留旧展示值 | 声音 ID 与专辑 ID 不可互换 |
| track_performer | track_id 多对多关联 performer_name/performer_normalized，含角色、顺序与来源 | 演唱署名优先读取结构化关系；没有有效关系才兼容旧标题署名 |
| user_info / 公开创作者接口 | 作品上传者与平台公开主页 | 上传者不是演唱者或原作者，不共享别名假设 |
| track_transcript_publication / revision | 当前发布版本、审核状态、media_file_id、时间轴正文 | 仅使用符合现有权限和公开资格的版本；歌词反查继续限制免费公开正文 |
| ai_kb_source_state / revision / revision_chunk | 期望版本、激活版本与知识切片 | active 标志不能替代实际向量覆盖或业务来源复核 |
| Qdrant / 关键词召回 | 同义语义候选、关联资料与解释依据 | Qwen 与 BGE 分别编码、检索后融合；向量不能承担 COUNT 或证明两个实体相同 |

本轮不改 track_performer 表及其来源数据。该表是现有 `tingshu-server/docs/sql/20261212_public_catalog_search.sql` 中的既有结构，不是新增迁移。维护者仍需按真实来源维护署名，系统不自动猜测真实艺人身份或写入别名。

## 决策过程

1. 先执行鉴权范围、私人数据、凭据与代操作边界。安全政策可确定性处理；这是权限约束，不是用固定答案覆盖普通业务问题。
2. 沿用多问题拆分和实体上下文隔离。明确作品名不继承另一个播放器实体；防剧透上限不可被规划器删除或扩大。
3. 收集歌曲、创作者、榜单、FAQ、字幕内容、公开目录候选能力，不再按枚举顺序取第一个命中。
4. 精确署名/原句查询、明确规则和明确目录操作可直接执行；“歌手是谁”不自动等同于平台创作者搜索。宽泛创作者/内容问题及候选冲突进入受限语义规划。
5. 规划器只能输出 `{tool,term}`。每轮普通问题最多一次规划请求，320 输出 token、8 秒超时、温度 0，取消时中断实际 HTTP Future；用量沿用原指标如实记账。组合问题的确定性子任务不自动增加规划调用。
6. 工具名白名单固定，问题和实体可变。term 必须来自用户原文连续片段，经 NFKC/大小写归一核对，不能生成译名、实体 ID、SQL、URL 或动作。歌名/歌词抽取由后端重新组成受控查询，模型没有数据库或网络执行权限。
7. 未知工具、结构不合法、参数不在原文、上下文不满足或规划不可用：有冲突则澄清，没有明确候选则走现有受来源校验的知识检索。模型自信分不作为授权或事实依据。

规划白名单包括 song_title、song_count、song_performer、lyric_lookup、album_lookup、creator_profile、ranking、faq、audio_question、knowledge、clarify。创作者/榜单/FAQ 的规划结果仍须通过现有专项服务的适用性约束；未命中的同义规则可从通用混合知识检索回答，不能伪造一个 FAQ 匹配。

## 工具与实际调用

| 工具能力 | 复用调用 | 结果处理 |
|---|---|---|
| 曲名、数量、署名、歌词出处 | AlbumInfoFeignClient → GET /rpc/inner/albuminfo/songs | 参数化 SQL、公开审核过滤；count 按已有同名同署名口径去重，合作署名包含在内 |
| 专辑属性与目录 | AssistantFeignClient → POST /rpc/inner/album-assistant/catalog | 保留精确实体/候选区分，不用静态知识推断实时上架 |
| 创作者 | UserInfoFeignClient 现有公开主页/搜索 | 严格保留上传者语义与公开字段范围 |
| 榜单 | RankingQueryService 现有分类、维度与榜单接口 | 不从向量排序推出播放量、粉丝或不存在的时间范围 |
| 平台规则 | FaqAnswerService / 当前公开 FAQ 来源版本 | 适用性与来源校验通过才直引原文；没有规则就不固定补答 |
| 字幕解释 | Assistant / PublishedTranscriptFeignClient 当前版本快照 | 版本、正文、媒体绑定、时间范围校验；不访问未授权正文 |
| 未识别名称的相关候选 | RetrievalService 关键词与两套向量空间、RRF、已有 Reranker | 仅提供已复核 track 来源，最多四项，不生成结论，关闭该路径的 HyDE |

所有 RPC 仍位于现有内网路径；没有增加公网路由。service-ai 不跨库读取业务表。真实数据、私有账号状态和业务操作权限不交给模型。

## 字面与语义配合

- 曲名先精确查询，无结果时查询转义后的字面包含候选。即使只出现一个部分匹配，也返回 clarification，不能自动断言它就是用户说的作品。
- 署名优先 track_performer；缺少结构化关系才回退旧标题。数量匹配结构化规范署名，不把平台用户昵称当歌手。
- 字面无结果后允许语义检索相关曲目，但不凭相似度确认别名、歌词出处或总数；需要用户确认具体候选后再次执行实时查询。
- 不因精确查询服务异常而改用向量猜数量。未查到、依赖不可用、来源失效和待澄清保持不同状态。
- 检索词组分离“歌手/演唱者”与“创作者/上传者”，以及“订阅”与“书架收藏”。保留同义召回，避免把不同业务实体当作等价词。
- 原有阈值、TopK 与双空间 RRF 保持不变，不降低阈值凑通过率，不做全库重算。

## 生成与安全降级

通用生成把知识编号为 K1…、业务证据编号为 B1…。模型按行输出带来源编号的结论；后端在输出该行前检查编号是否存在、该行数字是否在实际引用的资料内，并再次校验业务/知识来源。未知编号或无引用结论拒绝输出。只有明确不足时允许不带引用，转成温和的补充信息提示，标为空结果并清除答案引用。

这不是完整的语义蕴含证明。有效编号和数字检查能减少无证据输出，不能自动证明每个中文子句被引用充分支持；仍需真实问法回归和逐主张审核，不能据此宣称零幻觉。

字幕生成不可用时，只允许有实质字面支撑的摘录。新增 LiteralEvidence 去掉提问框架、指令及泛词；保留明确引用短语和有区分度的词项，要求连续较长命中或多个词项支撑，避免仅“没有”“内容”等碰巧相同就返回 ok。算法版本变化使旧摘录选择缓存自然失效，不删除历史数据。无充分匹配时返回 unavailable/empty 的温和提示，不用专辑简介代答正文。

原有 SSE、历史留存、取消、账号隔离、来源变更验证保留。模型规划无 delta，最终答案仍按原 SSE 输出；已输出文本不再改写，避免最终 answer 与 delta 不一致。查询详情单列“模型规划”，不将其伪装为数据来源或零模型调用。

## 本轮实施与验证边界

修改范围：IntentRouter、AiChatService、ChatClient、QuestionIntent、SongQuestionService、CatalogQuestionService、KnowledgeKeywords、AnswerSegments、AudioContentService、RetrievalService、PublicSongLookup；新增 LiteralEvidence；前端 AiQueryDetails 补足规划与数据源说明。

仅进行后端依赖链编译、前端类型检查/生产构建及差异静态检查。不新增、修改或运行测试，不调用真实模型，不执行数据库迁移、回填、向量重建、容器更新或 Git 发布。本轮代码完成不等于当前正式容器已生效。

实际结果：JDK 21 下 `mvn -o -f tingshu-server/pom.xml -pl service/service-ai,service/service-album -am compile -Dmaven.test.skip=true --no-transfer-progress` 的 15 个模块成功；`npm --prefix frontend run build` 的 vue-tsc 与 Vite 成功；`git diff --check` 通过。构建日志保存在 Git 忽略的 `frontend/.design/ai-evaluation/routing-redesign-*-build.log`。这不是功能回归、准确率或供应商连通性验证。

后续获授权后应覆盖：同一事实多种口语问法；曲名与专辑同名；演唱者与上传者不同；译名/错字只有候选不得自动合并；统计包含合作与去重；精确歌词与释义问法分离；模糊当前歌手询问不能落创作者；多主题不能悄悄丢项；规划未知工具/伪造参数/超时/取消；无正文、撤回和换媒体；生成引用编号合法但语义不支持；模型流 INVALID_STREAM 的供应商协议定位。此前真实验收暴露的流协议问题，本轮未进行供应商重测，不宣称已经恢复。
