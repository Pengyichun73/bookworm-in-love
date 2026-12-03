# 轻量日志系统 Implementation Plan

**Goal:** 保留 SLF4J、Logback 和 JSON 文件日志，完成容量控制、安全兜底、审计边界与手动检索。

**Architecture:** 复用现有 common-util、service-util 和 rabbit-util。新增一个公共审计写入组件，供注解切面和需要覆盖自调用的方法共用；业务服务不依赖集中日志后端。前端复用现有提示入口，可选 Logstash 仅修改配置，不启动。

**Tech Stack:** Spring Boot 3.0.5、Java 21、Logback、Jackson、Spring AOP、Vue 3、TypeScript、PowerShell。

**Spec:** `backend/日志系统评估与轻量化设计.md`。

**Execution:** 用户已明确授权完成设计计划后直接实施；在当前工作区按本计划顺序执行，不重复请求确认。

## Global Constraints

- 首次实现阶段不运行测试。用户随后明确要求验证用例和实际校验，本轮允许日志模块的隔离测试；不扩大为真实支付、上传或其他业务套件。
- 不更改业务实体、数据库、支付、消息 ACK/NACK、接口权限与状态含义。
- 保留所有现有未提交改动；账户和搜索文件仅修改必要日志行。
- 不安装依赖，不新增常驻服务，不启动现有业务应用、采集器或 ES 初始化，不提交或推送。隔离验证的临时本机 HTTP 服务在测试结束关闭。
- 技术日志 20MB/文件、7 天、300MB 归档上限；审计 10MB/文件、180 天最长保留、100MB 归档上限。容量优先，当前不手动清理日志。
- 不新增异步 appender；异常堆栈不包含异常 message；原始 DTO、搜索关键词、缓存正文、令牌不写日志。
- 首次实现阶段仅静态检查；后续授权的动态验证与结果见 `backend/日志系统验证用例与完整度报告.md`。

## Review Focus

- 日志格式化、MDC 或 JSON 编码失败：兜底仍包含时间、服务、事件 ID，不输出原始失败数据。
- 自调用与真实事务：流水方法显式埋点，活动事务结束后记录结果；未观察到提交时仅记录 RETURNED。
- 超过容量：归档可能早于保留天数被清理；活动文件与异步清理不构成即时硬配额。
- 多服务与大文件：检索流式读取、全局选择最近 N 条，跳过半行/坏行并报告数量，不把整个目录载入内存。
- 前端未知异常：只展示通用提示与真实服务端追溯号，开发诊断不输出错误对象、输入、请求或令牌。

## Task 1: 容量与编码安全

Files: 修改 `common-util` 下 `logback-spring.xml`、`TraceJsonEncoder.java`。

- [x] 增加可覆盖的文件大小、最长保留期和归档总容量配置，保持未压缩格式。
- [x] 将事件读取和格式化纳入异常兜底，校验 MDC 字段类型与长度。
- [x] 兜底只输出安全最小 JSON 信封，同时通过 Logback 状态报告编码失败。
- [x] 限制完整异常链输出长度，继续省略异常 message。

## Task 2: 审计边界

Files: 新增 `service-util/.../trace/AuditLogWriter.java`；修改 `AuditLogAspect.java`、`TraceAutoConfiguration.java`、`UserAccountServiceImpl.java`。

Interface: `AuditLogWriter.record(Map<String, String> fields, String result, String reason)`；只接受既有审计白名单字段，不接受 DTO。

- [x] 将上下文捕获、事务完成回调和安全写入收敛到公共组件。
- [x] 注解切面复用公共组件，保持 FAILED、RETURNED、ROLLED_BACK 语义；不调整事务 advisor 顺序。
- [x] 流水方法在插入返回后显式写入事件，移除该方法的重复注解，覆盖自调用和代理调用。
- [x] 日志组件异常不改变业务返回或事务结果。
- [x] 在专辑/声音/评论 API 上补充已知写操作审计，仅提取现有资源 ID。

## Task 3: 日志归一与可选采集

Files: `GlobalExceptionHandler.java`、搜索日志、缓存 `Jsons.java`、`ResponseUtil.java`、`IpUtil.java`、`observability/logstash.conf`、`cloud/compose.local.yaml`。

- [x] 参数校验使用简短 WARN，保留统一返回结构，未知异常仍记录 ERROR。
- [x] 搜索仅记录固定调试事件，缓存异常不输出对象、正文或原始异常消息。
- [x] 实际工具路径的 printStackTrace 改为 SLF4J；不重构独立演示程序。
- [x] 本地 Logstash 配置有界持久队列；坏记录改为固定安全诊断，不上传原始坏行。

## Task 4: 手动检索

Files: 新增 `环境搭建/observability/Read-ProjectLogs.ps1`。

Interface: `-Service`、`-TraceId`、`-Level`、`-Event`、`-Category`、`-Since`、`-Until`、`-Tail`、`-SummaryOnly`、`-AsJson`。

- [x] 固定读取项目日志目录，或当前 TRACE_LOG_DIR 配置；不提供任意单文件参数。
- [x] 不跟随符号链接/目录联接；共享只读打开文件，处理活跃文件写入中的半行。
- [x] 根据文件和时间预筛选，使用有界集合按 UTC 时间选择全局最近 N 条。
- [x] 摘要与错误计数走辅助输出，结构化结果走成功流，不写日志或状态文件。

## Task 5: 前端异常入口

Files: 新增 `frontend/src/utils/errors.ts`；修改 `main.ts`、`request.ts`、`stores/library.ts`、`App.vue`。

- [x] 请求错误保留独立的、合法的服务端 traceId，兼容现有 error.message 用法。
- [x] 注册 Vue 与未处理 Promise 错误入口，开发控制台只记录安全元信息。
- [x] 复用现有通知，错误使用不同图标并允许复制追溯号；不增加远程上报 API。

## Task 6: 静态检查与交付

- [x] 使用现有依赖进行受影响 Java 模块离线 compile，显式跳过测试。
- [x] 使用现有 vue-tsc 进行 noEmit 类型检查。
- [x] 静态解析 PowerShell、XML 与 Compose；不执行新检索脚本或 Logstash 管道。
- [x] 更新原设计与使用说明，区分源码实现、静态检查和未执行的运行验收。
- [x] 审阅最终差异，确认本任务未触及实体、测试、启动与部署；记录实际检查结果。

## 首次实现执行记录（验证授权前）

- Java：`mvn -o -Dmaven.test.skip=true -DskipTests=true -pl common/service-util,peng-cache-starter,service/service-account,service/service-album,service/service-search -am compile`，17 个 reactor 项目 BUILD SUCCESS；既有 Druid POM 警告未修改。
- 前端：使用现有 `vue-tsc --noEmit`，退出码 0。
- 静态检查：PowerShell Parser、Logback XML、本地 Compose 解析通过，差异空白检查通过。
- 没有执行测试、新脚本、应用启动、ES 初始化、真实业务、部署、Git 暂存、提交或推送。工作区中其他并行改动均保留，不纳入本任务成果。

## 后续验证追补

- [x] 先设计编码、审计、事务、传播、文件、检索和前端验证矩阵。
- [x] 新增可执行 Java、PowerShell、Node 用例和手动统一运行入口，不新增运行依赖。
- [x] 复现并修复凭据脱敏遗漏、毫秒精度丢失、审计配置错误阻断业务三个问题。
- [x] 当前 58 个独立用例，含 PowerShell 双版本复跑共 74 次执行全部通过。
- [x] 现有网关→用户服务一次只读 GET 的响应头、响应体和两端日志追溯号一致。
- [x] 明确记录包内类未与本轮编译同步、集中采集未启用；未重启服务或启用集中采集。
