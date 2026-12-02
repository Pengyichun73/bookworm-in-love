# AI 客服功能说明（service-ai）

## 能力范围

| 能力 | 说明 |
| --- | --- |
| FAQ 知识问答 | 基于 `ai_kb_document` / `ai_kb_chunk`，Qdrant 向量检索 + 硅基流动重排 |
| 只读业务查询 | 我的订单、会员状态、专辑搜索/简介，全部复用现有 Feign |
| 多轮上下文 | Redis 保存最近 6 轮，TTL 30 分钟 |
| 用户反馈 | `helpful/not_helpful` 落 `ai_feedback` |
| 评估留档 | 金标集指标写入 `ai_eval_run` / `ai_eval_case_result`，只告警不阻断 |

## 检索链路

1. 向量召回 `candidate-k=16`（Qdrant + `Qwen/Qwen3-Embedding-0.6B`，1024 维）。
2. 硅基流动 `Qwen/Qwen3-Reranker-0.6B` 重排，`top_n=8`。
3. 动态 TopK：上限 4、下限 1，相邻分数绝对差 ≥0.5 或相对差 ≥25% 断崖截断。
4. **HyDE 兜底**：最高分 < 0.35 或有效片段 < 2 时，生成假设答案做二次召回，单次请求最多一次。
5. 答案中 6 位以上数字必须能在检索片段或工具结果中找到，否则降级为"未查到确切信息"。

## 环境变量

```
SILICONFLOW_API_KEY          # 必需，向量与重排共用（系统级已配置）
SILICONFLOW_BASE_URL         # 默认 https://api.siliconflow.cn/v1
SILICONFLOW_EMBEDDING_MODEL  # 默认 Qwen/Qwen3-Embedding-0.6B
SILICONFLOW_RERANK_MODEL     # 默认 Qwen/Qwen3-Reranker-0.6B
AI_CHAT_BASE_URL             # 默认 http://127.0.0.1:3425/v1（Magpie 网关）
AI_CHAT_MODEL                # 默认 auto
QDRANT_BASE_URL              # 默认 http://192.168.37.130:6333
```

任一能力缺失时的降级：无 embedding → 关键词检索；无 rerank → 用向量分数排序；无 chat → 返回检索原文并提示"智能回答暂不可用"。

## 接口

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | `/api/ai/chat` | 问答，允许匿名（匿名不查个人数据） |
| POST | `/api/ai/feedback` | 回答反馈 |
| GET | `/api/ai/kb/documents` | 知识库列表（内网） |
| POST | `/api/ai/kb/documents` | 新增 FAQ（内网） |
| POST | `/api/ai/kb/rebuild` | 全量重建索引（内网） |
| POST | `/api/ai/eval/run` | 运行金标集评估（内网） |

网关只放行 `/api/ai/chat` 与 `/api/ai/feedback`，知识库与评估接口不暴露公网。

## 部署

- Qdrant 已加入 `环境搭建/tinshu-docker-compose.yaml`（`6333/6334` + `qdrant-data` 卷）。
- 建表与初始 FAQ：`backend/sql/2026-12-02-ai客服知识库.sql`。
- 启动后 `KbIndexScheduler` 会补齐 pending/failed 切片；`POST /api/ai/kb/rebuild` 可强制全量重建。

## 已知限制

- 知识库只含 FAQ，不索引专辑正文、评论与用户隐私数据。
- 不含写操作（退款、订阅变更）、人工工单、语音问答。
- 金标集尚未构建，评估指标当前无历史基线。
