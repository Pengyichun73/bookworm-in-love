# AI 提示词目录

所有业务运行时模型提示词集中保存在此目录，按用途分组。服务代码仅负责取得可信数据、选择模板、传入参数、检查模型输出；不再内联维护模型指令正文。

## 用途与调用位置

| 目录 / 文件 | 用途 | 调用位置 |
| --- | --- | --- |
| `chat/system.txt` | 客服回答规则、权限边界、逐行引用要求 | `AiChatService` |
| `chat/user.txt` | 当前问题、知识与业务证据的组合模板 | `AiChatService.buildPrompt` |
| `chat/history.txt`、`chat/turn.txt` | 最近已完成轮次的上下文格式 | `AiChatService.buildPrompt` |
| `intent/system.txt` | 只读工具规划说明、可选工具及参数限制 | `IntentRouter` |
| `intent/user.txt` | 当前问题、上下文存在性与字面候选 | `IntentRouter` |
| `intent/classifier.txt` | 原有标签分类入口的系统指令 | `ChatClient.classify` |
| `audio/system.txt`、`audio/user.txt` | 已审核字幕的语义回答规则与输入模板 | `AudioContentService` |
| `audio/scope-published.txt`、`audio/scope-cutoff.txt` | 完整发布范围或防剧透时间边界 | `AudioContentService` |
| `audio/overview.txt`、`audio/highlights.txt`、`audio/question.txt` | 概览、亮点、问答三种任务指令 | `AudioContentService` |
| `audio/verify-system.txt`、`audio/verify-user.txt` | 逐行核对每个事实子句是否由该行引用证据支持；失败时禁止发布生成稿 | `AudioClaimVerifier` |
| `retrieval/hyde-system.txt`、`retrieval/hyde-user.txt` | HyDE 假设性查询扩展；输出不作为事实证据 | `RetrievalService` |
| `retrieval/embedding-query.txt` | BGE 查询侧既有检索指令 | `LocalEmbeddingClient.embedQuery` |
| `knowledge/evidence.txt` | 来源标识、适用范围、标题与正文包装 | `KnowledgeGovernance.describe` |
| `knowledge/*-scope.txt` | FAQ、专辑、字幕与未知来源的适用范围 | `KnowledgeGovernance.describe` |

共 24 个模板。统一注册与加载入口为 `com.peng.tingshu.ai.prompt.PromptTemplate`。

## 调用与维护

无参数模板使用 `PromptTemplate.CHAT_SYSTEM.text()`；带参数模板使用 `render(Map.of(...))`。注册项声明相对文件路径和完整参数集合，参数名称必须与文件中的 `{{name}}` 一致。新增模板必须同时更新枚举和本表，再绑定实际调用位置。

- 采用 UTF-8 纯文本，读取时统一 CRLF 为 LF，移除模板文件末尾空白；传入的动态内容不做裁剪或二次解释。
- 仅从固定 classpath 路径读取，支持 Spring Boot 可执行 JAR；不拼接用户提供的文件名，不访问任意本机路径或远端 URL。
- 首次使用时加载并检查缺失文件、空文件和参数声明，随后缓存不可变模板文本。缺少或多余参数会明确失败，不静默返回空提示词。
- 占位符只替换一遍。问题、字幕、资料中的 `{{...}}`、`$`、反斜杠均作为参数原文保留，不执行脚本、表达式、环境变量或嵌套模板。
- 修改模板后需要重新构建并更新 `service-ai`；不提供在线热更新、管理接口或额外配置平台。
- 字幕语义回答缓存键包含相关提示词的 SHA-256 指纹，模板变化后不再命中旧版本回答；旧缓存自然过期，不全库清缓存。
- BGE 查询指令影响向量检索行为，应与现有模型及独立向量空间一起维护，不能当作普通文案随意修改。本次仅迁移原指令，不重建或迁移向量。

## 保留在代码中的内容

权限判断、工具白名单与参数验证、路由决策、字幕版本复核、引用校验、取消处理和确定性业务回答仍在原服务中。它们是业务规则或用户可见结果，不因提示词外置而交给模型控制。

`tools/ai-acceptance` 内的测试问题、历史设计文档和私有 `.design` 产物不属于线上提示词，不随本次重构搬移或运行。退役知识种子保留原文匹配逻辑，避免改变知识治理行为。

本次不新增依赖、不改 API 或数据库结构、不启动服务、不运行测试、不调用真实模型、不提交或部署。编译与资源检查结果见 `backend/AI提示词集中管理说明.md`。
