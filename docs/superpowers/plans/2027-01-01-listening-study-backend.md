> 历史设计记录，保留原批次的范围与限制。当前实现与发布说明见 [归并设计书](./2027-01-01-workspace-integration.md)。

# 精听后端 Implementation Plan

> 按 executing-plans 在现有发布工作区逐批实施。以 HANDOFF_BACKEND.md 为实施记录。用户已授权直接执行，禁止生成或运行测试、修改前端、提交、推送和部署。

**目标** 为本人提供逐句练习、听写、复习、离线受理及可清除的学习统计。

**架构** 在 service-user 内用 MongoDB 单文档条件更新、持久化请求和有期限的处理租约协调写入。复用 Feign 的当前登录上下文、Redis、定时调度和原统计的合格区间。

**技术栈** Java 21、Spring Boot 3.0.5、MongoTemplate、MongoDB 4.2。

**依据** [Q1～Q48 已确认设计](../specs/2027-01-01-listening-study-backend-design.md)

勾选表示源码已实施和静态核对，未执行运行时验收。

## 全局约束

- 下文 Java 路径以 `tingshu-server/service/service-user/src/main/java/com/peng/tingshu/user/` 为根，未注目录为 `study/`。全部公开接口在 `/api/user/study`，使用 TingshuLogin 和 AuthContextHolder。仅保存结构化结果。
- 每组 4～6 文件，回读符号、执行 `git diff --stat` 和 `git status --short -uall` 核对新旧文件。只编译主源码，禁止执行测试。保留旧工作区差异。
- 进度版本、账号与声音清除版本、字幕版本和统计版本分别比较。新写入必须经过统一受理，恢复不依赖原登录态。

## 复核重点

1. 无练习字段时原事件摘要不变，关闭总开关不读写学习集合。
2. 管理预览、媒体更换、依赖不可用不得视为可练习。
3. 租约接管、重复提交及部分写入不重复加分或覆盖新进度。
4. 清除先使旧数据失效，旧任务不能恢复记录，普通清除仅撤销派生时长。
5. 跨日与跨声音重复区间按并集统计，缺少覆盖不得填零。

### Task 1 基础配置和模型

- [x] 在 `src/main/resources/application.yaml` 和 StudySettings.java 设置三个默认 false 的开关。用 StudyError.java 表达第 5.3 节的局部 Result 错误。
- [x] 在 StudyRecords.java、StudyCommand.java 定义八个集合及白名单操作，StudyIndexes.java 仅在启用时建索引。账号范围使用空 trackId，账号与单声音均从版本 0 开始。请求终态后 30 天、听写受理后 365 天、日末后 365 天过期。

### Task 2 权限与字幕

- [x] StudyAccess.java 在一次请求内批量核对公开声音，按需查 published，严格区分无权、下架、字幕变更和依赖故障。StudyRanges.java 核对包含两端的片段索引并合并相邻区间。

### Task 3 精听进度

- [x] StudyStore.java 读取范围版本并提供条件写入。StudyProgress.java 按模式校验版本、位置、复读设置和增量完成区间。听写完成只合并范围。
- [x] StudyController.java 提供 GET、PUT progress/{trackId}。写入由第 5 批统一接线，冲突仅返回已授权的当前版本。

### Task 4 听写与错句

- [x] StudyScoring.java 实现 v1 码点计长、数值复核和分子计算。StudyPractice.java 分组长期成绩、自动收录、手工收藏与掌握，按已应用顺序去重。
- [x] StudyHistory.java 和 StudyController.java 实现 attempts、reviews 及按 id 移除。时间和 _id 双键游标，默认 20 条，最多 50 条。

### Task 5 受理和恢复

- [x] StudyRequests.java 使用本人编号及规范化摘要，按受理顺序处理。StudyWorker.java 领取、恢复和按处理标识发布，租约 60 秒，每次扫描最多 50 项。GET requests/{requestId} 只核对。
- [x] StudySync.java 和 StudyController.java 逐项受理最多 20 条，不补传清除和删除。冲突仅暂停有依赖的后续项。

### Task 6 统计

- [x] 在 service/ListeningActivityService.java 与 StudyListening.java 复用连续性判断后的裁剪区间，保留原事件摘要。按原时区和 7 天窗口处理。
- [x] StudyStatistics.java、StudyDaily.java 按首次受理日更新声音贡献，按版本每分钟重算，GET statistics 和 overview 只读聚合。限制 366 日，跨日重新按片段去重。

### Task 7 生命周期

- [x] StudyErasure.java 和 StudyController.java 实现 DELETE records。确认范围、推进版本、分批清理旧数据和标记、恢复受影响日。清除回执不得保留业务正文。
- [x] 在 StudyListening.java 和普通 erase 路径处理反向清除及截止时间，保留独立成果。对照全部读、写、恢复和过期过滤路径。

### Task 8 接口保护和网关

- [x] StudyLimits.java、StudyFilter.java 按第 5.4 节执行账号限流和 64 / 512 KiB 实际体积限制、private, no-store。清除分别记录受理及完成。
- [x] 核对 server-gateway 与 `环境搭建/cloud/public-access/{routes,worker,cache-policy}.mjs`、`环境搭建/cloud/gateway/bookworm.caddy` 的 12 项精确方法和依赖路径。保留原内部限制与第一阶段改动。
- [x] 核对完整 Git 差异、新文件和交接。源码编译结果与未执行的运行时验收分开报告。
