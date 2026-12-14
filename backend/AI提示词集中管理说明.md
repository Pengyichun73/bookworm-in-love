# AI 提示词集中管理

## 本次调整

此前模型提示词分散在客服问答、只读工具规划、字幕内容分析、HyDE 查询扩展、标签分类、本地 BGE 查询及知识来源包装中，分别以 Java 文本块或字符串拼接维护。

现统一使用 `tingshu-server/service/service-ai/src/main/resources/prompts/`，按 `chat`、`intent`、`audio`、`retrieval`、`knowledge` 五类保存 22 个 UTF-8 文本模板。目录内 `README.md` 是完整的用途、参数约定与调用位置索引。

## 文件与职责

| 文件 | 调整内容 |
| --- | --- |
| `prompt/PromptTemplate.java` | 模板枚举、固定 classpath 路径、UTF-8 读取、不可变文本缓存、参数严格校验、单次安全替换及版本指纹 |
| `service/AiChatService.java` | 客服系统规则、历史轮次、知识与业务结果组合改为模板调用 |
| `service/IntentRouter.java` | 工具规划系统说明、问题与候选上下文改为模板调用 |
| `service/AudioContentService.java` | 字幕系统规则、范围限制、三种任务与用户输入改为模板调用；语义缓存键加入提示词指纹 |
| `service/RetrievalService.java` | HyDE 系统与用户提示词改为模板调用 |
| `client/ChatClient.java` | 标签分类入口改为统一模板 |
| `client/LocalEmbeddingClient.java` | 既有 BGE 查询指令原文迁入模板 |
| `service/KnowledgeGovernance.java` | 知识片段包装及来源适用范围迁入模板 |

表中 Java 路径均相对于 `tingshu-server/service/service-ai/src/main/java/com/peng/tingshu/ai/`。

## 使用和边界

业务代码通过 `PromptTemplate` 注册项调用。无参数使用 `text()`，有参数使用 `render(Map.of(...))`。仅模板原文中的 `{{name}}` 会被替换，动态值不会被递归解释，也不支持脚本、表达式或环境变量求值。

模板加载后按进程缓存，修改后需重新构建并更新 AI 服务。本次没有引入在线编辑、额外配置服务、热加载或新依赖。字幕分析缓存按提示词内容区分版本，不依赖手工清理历史缓存。

既有中文指令、引用编号、任务含义和公开资料边界保留；部分原来连续拼接的说明改为多行排版。Java 继续负责工具白名单、参数原文验证、权限、来源版本复核、取消、输出格式和引用检查。修改提示词不能绕过这些检查；增删工具时，必须同步审查 Java 工具契约。

确定性回答、用户界面文案、退役知识种子、词法路由与历史测试问题不属于模型提示词，不为本次整理搬离原有职责。没有修改数据库、向量数据、API 或前端。

## 本轮检查结果（2026-12-14）

- Maven 离线 reactor `package` 已通过：目标 `service/service-ai`，包含依赖模块，使用 JDK 21，显式 `-Dmaven.test.skip=true`。
- 可执行 `service-ai.jar` 中包含全部 22 个模板，缺失数为 0。
- `git diff --check` 已通过。
- 已静态检查模型调用位置；业务服务中的相关模型指令改由统一模板读取。
- 按当前项目要求，没有新增或运行测试，没有调用真实模型，没有启动或重启容器，没有提交、推送或部署。

本轮结果证明编译和资源打包通过，不代表已经完成线上问答回归。正式发布前如需验证回答行为，应另行授权受限问答验收。
