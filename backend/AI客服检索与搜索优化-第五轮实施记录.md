# AI 客服、向量检索与 ES 优化：第五轮实施记录

记录日期：2026-12-11（Asia/Hong_Kong）。承接前四轮未提交修改。本轮范围为 ES-04、ES-05 与 ES-03 同步前置条件复核；完成可安全实施的消费者补强，以下未完成项继续保留，不自动执行第六轮。

## 1. 实际环境证据

通过现有 Docker 容器清单与挂载定位当前 service-search 配置，使用既有 SSH 通道、项目服务账号读取 RabbitMQ 管理 API，没有创建连接、服务或修改外部配置。凭据仅在进程内使用，未打印或写入本文。

本机管理端口读取未连通；云端部署账号无 Docker socket 权限，非交互 sudo 也不可用。随后通过同一 SSH 连接在云端回环地址读取 RabbitMQ 管理 API 成功；没有修改账号权限或更换账号。

| 队列 | 类型 / 持久化 | arguments | policy / operator_policy | effective_policy_definition | ready / unacked / consumers |
| --- | --- | --- | --- | --- | --- |
| tingshu.album.upper | classic / true | 空 | null / null | 空 | 0 / 0 / 1 |
| tingshu.album.lower | classic / true | 空 | null / null | 空 | 0 / 0 / 1 |
| es.album.stat.update.queue | classic / true | 空 | null / null | 空 | 0 / 0 / 1 |

以上为本轮读取时的运行快照：三条队列均未设置死信参数或有效死信策略。此配置下 nack 且 requeue=false 不会保存到死信队列；空队列不证明历史从未失败，也不证明历史已丢失多少条消息。当前运行容器仍为原版本，本轮源码尚未发布。

## 2. 已实施的最小补强（ES-04 部分完成）

### 消费确认、计数与有界留痕

修改 `SearchInfoListener.java`，不改队列名、绑定或声明参数，避免现有队列参数不一致引发声明失败。

- 上下架计数改为 `search:mq:retry:{operation}:{hash}`；hash 优先使用发布器已有 messageId，缺失时退回消息正文哈希。不同操作、不同消息不再共用原先按专辑 ID 的计数；旧消息无 messageId 时，同操作同专辑并发仍可能共享计数，属于兼容边界。
- 计数与 24 小时 TTL 通过单个 Redis Lua 调用完成；共允许三次处理失败，普通业务、Feign 或 ES 异常均进入有限重试。没有增加重试退避。
- 成功后清理计数，清理失败只记录摘要并等待 TTL；ack 放在业务异常捕获范围外，避免 ack 网络失败被当作业务失败计数。ack 丢失仍可能造成 RabbitMQ 重投。
- 空白、非数值、非正数专辑消息与非法统计消息不再静默 return；先保存失败摘要，再 nack 且不重入队。
- 计数不可用或失败摘要保存失败时显式 nack 且重新入队，避免依赖未核实的容器异常策略直接拒绝。Redis 长时间故障时可能持续重投，需要运维介入；本轮未引入熔断、延迟队列或新平台。

失败摘要保存在现有 Redis 的 `search:mq:failures` List：单次 Lua 原子执行 LPUSH、LTRIM 至最近 200 条、EXPIRE 7 天。7 天为整个列表自最后写入的滑动 TTL，持续有失败时旧记录可保留更久，直到被 200 条上限淘汰；不表示每条严格在 7 天删除。

记录包含 operation、messageId、recordedAt、failureType、最多 4096 字符的 payload 与 truncated 标记。常规日志不打印正文、订单号、用户编号或异常 message。恢复记录中的统计正文可能包含订单号与用户编号，只能通过现有受限运维连接查看，不得导入公共知识库或评价报告。此记录有数量、长度和时效上限，依赖现有 Redis 持久化与淘汰配置，不等同于可靠 Outbox 或永久死信存储。

人工入口为受限 Redis 会话中的 `LRANGE search:mq:failures 0 199`（不要把含凭据的连接命令或原始结果写入 Git）。上下架有效数字 ID 可在核对来源后使用既有管理员索引入口定向恢复；统计记录只能先核对订单及当前计数，不能直接盲重放。truncated=true 的记录不具备完整重放条件。本轮没有执行上述恢复写入，没有新增管理 API。

### 上下架按当前状态同步

修改 `MqOpsServiceImpl.java`：上下架消息均调用同一内部同步方法，在 `search:album:sync:{albumId}` Redisson 锁内读取已有 `knowledgeSnapshot` 接口。

- 仅接受成功返回、非空且 ID 对应的来源结果，降级失败不能当作“不存在”执行删除。
- 当前 eligible=true 时调用既有上架实现；否则调用既有下架实现。迟到的下架消息遇到当前已公开专辑时重新同步当前内容，不再无条件删除。
- 完成后再次读取当前状态；资格变化或公开专辑更新时间变化时抛出可重试异常。已删除来源的 snapshot 使用当前时间作为更新时间，因此双方均不合格时不比较更新时间，避免无意义的永久重试。
- 同专辑 MQ 消费者在同一锁下串行处理。锁竞争不阻塞，按普通失败进入有限重试；持续竞争可能进入失败记录，不能声称保证最终同步。

此补强不构成严格的事件有序或最终一致性保证：上游仍在数据库事务内直接发送 ES 消息，事务尚未提交时可能读到旧状态；没有事务后发布或 ES Outbox、单调事件版本和自动补偿扫描。人工管理员上/下架接口、批量任务及其他写入方不使用此 MQ 锁；统计更新也未纳入此锁。最后一次复核之后仍有并发变更窗口。重复消息可重建当前文档，但不能宣称所有竞态都已消除。

### 统计消息保留原有非幂等边界

统计更新现有实现是读文档后累加购买量，没有消费幂等账本。本轮不为此路径增加业务自动重试；失败先留痕后拒绝，ack 位于业务捕获外。Redis 留痕失败时重新入队、ack 丢失、发布端重复发送或更新已提交但响应丢失都仍有重复累加风险。并发统计与整篇专辑覆盖也仍可能丢失增量，后续应优先采用可信统计源绝对值同步，而非为个人项目增加独立账本系统。

同时将内部 userId 读取由 Integer 改为 Long，与现有订单查询接口的 Long 参数一致，不改变消息字段或接口协议。

## 3. ES-03 与 ES-05 的审查结论

### 完整声音快照与清理仍未完成

已确认 `getTrackListByIds` 最终执行 `trackInfoMapper.selectBatchIds(trackIdList)`，参数是声音 ID 列表，不能传入专辑 ID 并把结果当作该专辑的全部声音。第二轮跨专辑防护保留。本轮没有根据不完整列表进行差集删除，也没有声称声音建议已完整同步；下架关联声音建议残留仍未清理。

后续需先选定已有可遍历且能证明完成的专辑声音来源；如现有接口无法提供，单独设计完整快照契约并获得授权。只有完成态快照才可删差集；依赖失败、中途分页失败、空的降级结果不能触发清理。下架清理需按 type=track 与 albumId 双条件限定，保留其他专辑和创作者；实施前核实运行 mapping 与旧文档字段覆盖，不能对字段缺失的历史记录推测归属。

### 相关性设计保留待核，不修改 mapping

本轮采用 `elasticsearch-index-design` 技能的访问模式审查。Windows 当前 PATH 中未找到该技能要求的 `elastic` CLI，未安装新工具，也未绕过技能改用直接 HTTP 读取 ES。现有部署文档记录 ES 8.5.0 与 IK，但属于历史部署记录，不能替代本轮实际 mapping/分析器证据。

| 字段 / 路径 | 源码确认 | 最小设计决策 |
| --- | --- | --- |
| albumTitle / albumIntro | Text，ik_max_word，关键词 match | 保持；待实际 mapping 与中文输入预期证据后决定是否调整 |
| announcerName | Keyword，查询使用 match | 查询合法，姓名片段匹配能力待核；先确认是否确有片段匹配需求，不能把 Keyword 上的 match 当作语法错误修复 |
| suggestinfo.title | Text，standard，作为 completion 不足时的 match/phrase 补充 | 保持；先核对中文分词、同名输入与现有配额，不盲加 wildcard |
| keyword / keywordPinyin / keywordSequence | completion，standard，maxInputLength=20 | 记录长输入/拼音截断风险；未核实际长度分布与预期，不直接调高长度 |
| type / albumId / refId | Java 字段存在，未显式 Field 注解 | 为后续定向清理核对实际 mapping 和旧文档覆盖；不直接修改实体定义 |

后续在现有环境提供技能支持的 CLI 后，先只读 `elastic es info`、`elastic es indices get-mapping --index albuminfo` 与 `elastic es indices get-mapping --index suggestinfo`，并确认实际连接目标。姓名是否需任意片段、长标题是否需超过当前前缀长度、中文/拼音排序如何取舍，需要源于真实需求与授权读取的查询样本。若最终需要改变类型或分析器，另建具体索引迁移、切换、回滚方案后实施；本轮不创建索引或执行 reindex。

## 4. 实际编译与检查

本机 JDK 21，执行：

```powershell
mvn -o -f tingshu-server/pom.xml -pl service/service-search -am '-Dmaven.test.skip=true' '-DskipTests' compile
```

15 个 reactor 模块全部 SUCCESS，service-search 编译 18 个源文件，BUILD SUCCESS；耗时 7.970 秒，结束于 2026-12-11 23:17:07 +08:00。已有过时 API、unchecked 编译提示保留。`git -c core.safecrlf=false diff --check` 无空白错误（Git 提示已有文件后续可能转换为 CRLF）。

未生成、修改或运行测试，未执行业务消息投递、故障注入、失败重放或实际索引写入；未启动、重启或更新服务，未调用模型，未修改队列策略、索引、数据库或外部配置，未提交、推送、部署。Redis 新键和同步逻辑尚未运行验收，编译不证明消息恢复、并发时序或搜索效果已通过。

## 5. 风险、回滚与下一步

本轮代码仅修改 SearchInfoListener 与 MqOpsServiceImpl；前四轮改动保持。回滚仅撤销这两个文件的第五轮增量与相应记录。没有外部 schema 或配置变更；若未来部署后需回滚，新 Redis 键可按 TTL 自然过期，人工保留必要失败记录，不清理共享 Redis 或其他轮次代码。

ES-04 完成部分消费者补强，运行部署和业务验收仍缺失；ES-03 完整快照/差集/历史残留、ES-05 实际 mapping 与相关性证据继续未完成。发布事务时序、统计幂等、Redis 不可用时持续重投与有界恢复记录淘汰风险均已登记。

下一轮按既有计划进入 OPS-01、RAG-02 的反馈与质量闭环时，先读取真实授权范围和最新状态，将本轮未完成项列入前置风险。历史 15 题覆盖缺口和独立人工审核缺失保持原状态；不因本轮编译或队列读取成功记为通过。第五轮到此停止，不自动进入第六轮。
