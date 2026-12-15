# 本地向量样例与编译修复

## 2026-12-15 P1 源码能力（未启用）

新增可关闭的 GPU 长度分桶：`BOOKWORM_EMBEDDING_LENGTH_BUCKETING_ENABLED=false`，需同时启用原微批开关才生效；默认每桶 64 Token、最多 8 桶、最老输入重排等待上限 50 ms。复用原 tokenizer 锁和公平槽位，桶不匹配就提前派发，不新增 GPU 线程或等待窗口。鉴权 health 增加长度测量开销和 padding 估算指标。

Java 知识任务增加独立分类退避开关 `AI_KNOWLEDGE_CLASSIFIED_RETRY_ENABLED=false`，支持有界 Retry-After、永久失败终止和单次尝试预算；本地回填仍通过同一任务租约/重试时间领取，不在 HTTP 客户端叠加重试。详见 `backend/算法优化P1实施记录-20261215.md`。本次仅离线编译/静态检查，未调用模型、回填或重启；下文历史验证记录不代表本次验收。

## 全库仅本地 GPU 后台导入

### 批量加速版

旧的单来源流程已替换为：每轮事务认领最多 16 个来源，合并读取切片，每 32 个切片合并查询缓存、GPU 编码、批量写缓存、Qdrant 批量写入并按 point ID 回读全部 payload 校验。每个来源仍单独执行已有版本核对与激活事务。整批续租，租约失效立即停止激活；失败保留已成功来源并对未完成来源按原策略重试。没有远程编码回退。

处理间隔从每来源固定 1 秒改为每批 100ms；没有可处理任务时退避 2 秒，异常时退避 10 秒。扫描与编码由独立调度方法并行推进，复用现有调度线程池，不重置历史游标，不重建已完成数据；扫描首次追上当前资料后停止扫描，待队列排空才结束整轮。状态快照位于 tingshu-server/logs/service-ai/gpu-backfill-status.json，包含本轮完成数、切片数以及数据库各类型累计状态，避免把稀疏日志误当作实际总量。

```powershell
cd G:\代码\bookworm-in-love
.\tools\local-embedding\Start-Backfill.ps1
.\tools\local-embedding\Get-BackfillStatus.ps1
```

前 10 条有切片来源逐条记录成功，之后每批输出 GPU_BACKFILL_BATCH 累计数、批次数和耗时；Qdrant 校验改为每批按 ID 读取实际点并核对完整 payload，不再逐来源发 count 请求。第一批通过后启动命令退出，后续由容器继续；不依赖聊天进程。正常结束写入 finished；若尚有 dead 则明确标记 finished_with_failures，不能当作全部成功。

运行 `./tools/local-embedding/Start-Backfill.ps1`，构建并仅更新 service-ai。脚本复用当前 GPU 服务和原有知识扫描游标、来源版本、租约、切片缓存与 Qdrant 导入流程。后台由容器内 LocalGpuBackfill 持续处理，不依赖聊天或终端存活。全库指继续扫描符合既有公开/授权规则的资料，不扩大来源权限。

该模式强制 local-only，不受 300 阈值影响，不允许远程向量化回退；GPU 故障按既有任务退避重试，达到上限保留 dead 供排查，不伪造完成。此前已完成的 Qwen 数据保留，不强制重算或搬迁；继续先前取消的未完成任务和未扫描资料。普通定时索引与事件消费保持关闭，避免竞争。

前 10 条 active 且有切片的来源逐条记录 GPU_BACKFILL_SUCCESS（撤回记录不计入）；所有切片在独立 BGE 集合按 point ID 回读并核对 payload 后，才允许激活来源。之后每批记录累计进度。扫描完成且连续两次确认无待处理任务后记录 GPU_BACKFILL_FINISHED，独立报告 dead 数，dead 非零不等于全部成功。只要本机、云端中间件与 GPU 服务保持运行即可持续执行；容器不配置开机自动启动。

查看进度：`docker logs --since 30m bookworm-local-service-ai-1 2>&1 | Select-String GPU_BACKFILL`。
暂停：将忽略目录 docker-stack/features.json 中 ai.ingestion.local-batch-enabled 设为 false，运行 Prepare-DockerStack.py 后仅重启 service-ai；保留队列与向量。local-only 可保留，以防意外远程调用。恢复再运行 Start-Backfill.ps1。

## 编译方式

## 仅补齐字幕向量

`Start-Backfill.ps1 -SourceKind transcript` 将扫描、任务认领与完成判定限制到字幕，不会继续专辑、声音或 FAQ 任务；默认 `-SourceKind all` 保持原有全库行为。任务范围保存在私有 features.json 的 `ai.ingestion.local-batch-source-kind`，重启后仍生效。进度会输出范围、扫描完成状态，空队列也会更新快照，避免将旧的 running 快照当作当前仍在处理。

active 是知识版本状态，不保证同一版本已在 BGE 空间导入。迁移或补齐前应按当前 desired revision 核对 BGE 点数，仅将确认缺失的有效字幕版本重新排队；缓存可复用，写入相同 point ID，不制造新来源或重复点。字幕重新扫描仍复用原公开、免费、审核、媒体版本及非演示内容的资格校验。撤回、不符合条件的字幕不会被强制向量化。其他来源的 dead 不会阻塞字幕任务的完成判定，但仍保留供后续排查。

2026-12-13 实际执行根 POM reactor 构建，AI、专辑、搜索及其依赖共 17 个模块 clean install 成功。此前在 service-ai 子目录单独构建引用了本机 Maven 仓库的旧 model/client，缺失 CatalogEvidence、KnowledgeEvents 等新类型；同包辅助类不需要改为 public。依赖已经安装到当前 Maven settings 指定的本地仓库。

```powershell
cd G:\代码\bookworm-in-love
mvn -f tingshu-server/pom.xml -pl service/service-ai,service/service-album,service/service-search -am clean install '-DskipTests' --no-transfer-progress
```

不要从聚合 reactor 对所有模块执行 spring-boot:run；不要把 LocalEmbeddingSample.main 当成 PowerShell 命令。

## 离线 GPU 样例

复用 G:\my_envs\rag0521（PyTorch 2.6.0+cu124、Transformers）和已存在的 BGE-large-zh-v1.5 完整快照，不安装依赖，不下载模型。服务仅监听本机回环地址，强制 CUDA，CPU 不可用时直接失败；实际推理子批为 8，输入最多 32 条，最大 512 token。

```powershell
cd G:\代码\bookworm-in-love
$env:HF_HUB_OFFLINE='1'
$env:TRANSFORMERS_OFFLINE='1'
& G:\my_envs\rag0521\python.exe tools/local-embedding/server.py --model-path 'G:\models\huggingface\hub\models--BAAI--bge-large-zh-v1.5\snapshots\79e7739b6ab944e86d6171e44d24c997fc1e0116' --port 18081
```

另一个 PowerShell 中运行：

```powershell
cd G:\代码\bookworm-in-love
.\tools\local-embedding\Run-Sample.ps1
```

样例是纯 Java 调用，不加载 Spring、Nacos、数据库或后台索引，不会改变正式服务。脚本由项目 JDK 配置和现有 Maven 执行构建，失败返回非零。

## 正式接入：双向量空间

1024 维相同不等于向量空间相同。当前默认远程模型是 Qwen/Qwen3-Embedding-0.6B，本机已有 BGE；不能将 BGE 输出写入既有 Qwen collection/cache，也不能仅为启用本地而修改远程模型名。

正式接入已经改为独立空间：Qwen 仍使用原 ai.qdrant.collection；本地 BGE 使用 bookworm_bge_large_zh_v15。两者共享业务来源与版本校验，但不共享向量或缓存键。禁止把 local-collection 设置为远程集合；当前本地适配器仅允许 BAAI/bge-large-zh-v1.5、1024 维和固定 CLS / FP32 / 512-token 预处理。

全局计数覆盖 faq/album/track/transcript 当前 desired revision 中来源与版本均未 withdrawn 的 pending/working 任务：大于 300 选择 BGE，小于等于 300 选择原远程。计数口径是来源任务，不是切片总数；每个已认领任务固定一次选择。BGE 暂不可用时，整批重新按远程缓存、远程编码、远程集合处理，不会将远程向量错误写到 BGE 库。线程中断保留取消状态。重排序不变。

查询不按队列阈值选择一个空间，否则队列下降后 BGE 数据会无法检索。每次查询分别用 BGE 和 Qwen 编码、查询对应集合，按 RRF 排名融合及来源/内容去重，不直接比较模型分数；之后仍复用来源/权限/版本校验与原重排序。BGE 查询使用模型建议的中文检索前缀。撤回/淘汰版本时同步清理两库；历史 Qwen 向量不搬迁、不覆盖、不全库重建。

## 启停与配置

```powershell
cd G:\代码\bookworm-in-love
.\tools\local-embedding\Start-Service.ps1
.\tools\local-embedding\Run-Sample.ps1
```

Start-Service 使用已有 Python/模型，离线启动隐藏进程，强制 CUDA、禁止 CPU 回退，不新增下载。私有 local-embedding.json 保存启用开关、地址、模型、独立集合、阈值及随机强服务令牌；令牌不进入命令行、Git 或聊天。正式服务绑定宿主机 18081，所有请求需 Bearer 令牌；Docker 通过 host.docker.internal 访问，不新增公网路由。

Prepare-DockerStack.py 将私有配置注入 AI 挂载配置，并保留既有 Compose 凭据。后续 Start-DockerStack.ps1 会在配置启用时启动 GPU 服务；Stop-DockerStack.ps1 会核对记录 PID 的命令行后停止本项目 GPU 进程。不会配置开机自动启动。启动失败不占用未知进程，也不杀其他服务。

内网运维新增只读 GET /api/ai/kb/embedding-routing，返回待处理数、阈值、配置状态、workerEnabled、selected 与本地集合，沿用 X-AI-Ops-Key 认证，不加入公网白名单。selected 是路由决策，不代表后台已经恢复运行或 GPU 健康；GPU 健康由带服务令牌的 /health 和实际推理确认。

按先前取消要求，ai.ingestion.enabled=false 和 events-enabled=false 仍保留，本轮没有恢复全库任务。已更新正式 AI 容器和独立 BGE 集合，但不会悄悄重新扫描历史内容。需要恢复批处理时，修改私有 features.json 的 ai.ingestion.enabled 为 true 并通过现有部署启动流程应用；不需要重建已有 Qwen 数据。

## 已执行验证与任务暂停

- 17 模块 clean install、随后 Maven test 均成功；当前相关模块没有 src/test 自动化用例，不能把 Maven 成功宣称为大量单测通过。
- 全后端 reactor 的 test-compile（26 模块）成功，包括用户、订单、网关等下游模块；只编译直播模块，没有启用直播服务。
- 独立执行 LocalEmbeddingChecks：模型一致性、乱序结果、重复 index、维度错误、非有限值、null 值共 6 项通过。
- 真实 GPU：RTX 4050，模型参数与输出 tensor 均 cuda:0，两条 1024 维归一化有限向量；Java 样例真实调用成功。没有向数据库/Qdrant 写入样例数据。
- 按用户取消要求，将现有挂载配置 ai.ingestion.enabled 与 events-enabled 设为 false，并仅重启 service-ai；原队列与完成数据保留，不删除、不伪造完成。私有 features.json 同步设为 false，Prepare-DockerStack.py 下次生成配置仍保留暂停。
- 后续正式接入验证：299、300、301、1000 四个边界输入，300 走远程替身、301 走真实 BGE GPU；实际写入、检索独立测试 Qdrant 集合，验证独立缓存、本地失败远程替身回退、双库版本删除。测试集合随后精确删除，不改生产业务数据，不调用付费远程模型。
- 正式 AI 容器到宿主机 GPU 的鉴权请求成功；无令牌返回 401；参数和推理输出均 cuda:0。正式 GPU 服务保持运行，AI 容器健康。Python FP32 推理内部分批 8，单请求最多 32；Java 索引仍沿用现有 batch-size=16，避免额外增加显存峰值。
- 无 commit/push；本次仅更新 service-ai 镜像及运行配置，没有部署其他业务服务或前端。未恢复全量索引、未重跑客服 100 题，也未宣称 BGE 与 Qwen 的答案质量相同。

构建日志：frontend/.design/ai-compilation-final.log、ai-test-final.log；GPU 证据：frontend/.design/local-embedding-check/gpu-evidence.json（均为忽略目录）。
