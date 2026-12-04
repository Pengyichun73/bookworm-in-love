# 个人歌词管理框架

本机 Python CLI，负责歌词来源管理、LRCLIB 元数据查询、版本匹配、本地 LRC 批量解析、导入任务及现有字幕接口接入。使用 Python 3.11+ 标准库，不安装第三方包，不调用 LLM，不增加音乐服务的运行依赖，不启动 HTTP 服务或后台任务。

这是可继续扩展的管理框架，本轮没有导入真实歌词、提交字幕或执行审批，没有新增管理网页，也没有修改现有 Java 实体、表字段或公开字幕接口。

## 默认边界

- 原文、规范化 LRC、时间片段、授权声明和任务日志存放在 `.private/lyrics.sqlite3`。此目录以及实际使用的 `config.toml` 已在本模块内忽略，不进入 Git 或前端部署文件集。
- 配置中的 `personal.user_id=0` 表示尚未绑定账号，拒绝处理个人任务。上传前调用 `/api/user/auth/me`，实际登录身份必须与配置账号一致；不复用浏览器会话，不读取其他应用 Token，不自动切换账号。
- 默认只进行本地准备。平台原有待审版本允许提交人及内容管理员预览，所以提交须显式使用 `--share-with-reviewers`；不会将管理员可见描述为严格仅本人可见。
- 现有审核接口的 `approved` 会更新共享发布指针。默认 `allow_publish=false`，不会自动调用。发布需同时开启配置、来源发布授权，并在命令中指定 `--publish`。如果只需要个人保存和解析，停留在 `prepare` 阶段即可。
- 本模块的账号隔离不代替操作系统文件权限；SQLite 原文没有加密。应将私有目录放在个人 Windows 用户可访问的磁盘目录，避免共享目录和公开静态目录。
- LRCLIB 连接器仅查询元数据和歌词可用状态；不把 `has_synced_lyrics=true`、公开可下载或“由用户上传”推断为存储/发布许可。授权信息是操作者的明确声明和引用，不是程序作出的法律判断。

## 架构与决定

```mermaid
flowchart LR
  M[LRCLIB 元数据 MCP] --> C[确定性版本匹配]
  L[本地 LRC / 已授权 HTTPS 来源] --> A[来源授权记录]
  A --> P[LRC 解析与规范化]
  D[本地曲目目录 / 平台实际媒体信息] --> C
  C --> P
  P --> S[(本机 SQLite 任务与日志)]
  S --> U[显式提交：已有字幕上传接口]
  U --> R[显式发布：已有管理员审批接口]
```

| 决定 | 原因与取舍 |
|---|---|
| 独立本机 CLI，而不是新增公网管理 API | 默认无网络监听面，不扩展现有公网白名单；本轮不提供浏览器管理界面 |
| SQLite 单工作区锁，而不是新建云端业务表 | 保留持久任务和审计事件，不改实体字段；同一工作区命令串行执行 |
| LRCLIB 使用现有 Magpie 托管元数据工具 | 动态发现当前 Hub 和工具名称，复用托管认证；元数据查询依赖本机代理连接，音乐播放不依赖它 |
| 上传与发布分开 | 复用现有业务语义；私有保存不假装已经公开审批通过 |
| 不确定写入先核对 | 请求超时不能证明失败，禁止直接重发；平台只返回最近30个可见提交，未找到不等于未写入 |
| 严格元数据匹配 | 标题、全部歌手、专辑和时长均需有依据；保留 Live、版本等词，不猜测缺失字段 |

模块映射：`config.py` 配置和来源声明，`providers.py` 元数据与来源适配，`matching.py` 版本匹配，`lrc.py` 解析，`storage.py` 任务和事件，`platform.py` 现有接口客户端，`workflow.py` 编排，`cli.py` 命令入口。

## 初始化

从仓库根目录进入模块目录：

```powershell
Set-Location 'G:\代码\bookworm-in-love\tools\lyrics-manager'
Copy-Item config.example.toml config.toml
```

编辑 `config.toml`：将 `personal.user_id` 设为本人平台账号 ID；为实际使用的来源填写 `license`、`authorization_reference`，并显式设置 `storage_authorized=true`。授权引用可以是个人声明、许可文件路径或授权记录编号，不要放入密码、Cookie 或 API 密钥。

配置模板中的 `sources.personal_files` 是本地文件来源，`sources.licensed_https` 是 HTTPS 来源扩展点；两者默认都不启用存储或发布。`license` 和 `authorization_reference` 不能为空。

仅调用平台接口时需要当前本人账号 Token，保存在当前终端环境变量，不写入配置或日志：

```powershell
$env:BOOKWORM_LYRICS_TOKEN = [System.Net.NetworkCredential]::new('', (Read-Host '输入当前个人账号 Token' -AsSecureString)).Password
```

不提供自动登录、验证码绕过、角色提升或云端凭据导入。绑定账号若要执行最终审批，还必须具有平台原有内容管理员权限。

## LRCLIB 元数据查询

无需平台 Token，不获取歌词正文。读取当前 `~/.codex/config.toml` 中的 Magpie Hub，通过 `tools/list` 精确发现 LRCLIB 的 `search_tracks`、`get_track`；连接不存在或存在歧义时明确失败，不切换认证方式。

```powershell
python -m lyrics_manager --config config.toml metadata search --title 'またたび' --artist '佐藤千亜妃'
python -m lyrics_manager --config config.toml metadata get 34772970
```

输出只保留记录 ID、歌曲、歌手、专辑、时长、纯音乐标记、歌词可用标记及来源链接。同步歌词可用状态不是该项目已有字幕或已有授权的证明。

## 建立目标曲目目录

复用项目已有的音频及平台导入映射，无需重新下载或上传音频：

```powershell
python -m lyrics_manager --config config.toml catalog-from-import --selected '../../downloads/netease/manifests/selected-30.json' --platform-manifest '../../downloads/netease/manifests/platform-import-30.json'
python -m lyrics_manager --config config.toml catalog-refresh --catalog '.private/catalog.json'
```

第一步只读取现有本机清单，生成 `.private/catalog.json`；第二步以本人身份读取现有 `getTrackInfo` 接口，生成 `.private/catalog-current.json`，记录平台当前媒体文件标识、毫秒时长、所属专辑及显示标题，不下载音频。

上传使用刷新后的目录。LRC 自报时长与曲目目录允许配置内的容差；真正上传时，媒体标识、平台实际时长和已解析的最后片段必须仍一致。音频替换、时长或所属专辑变化会停止上传，要求重新准备任务。

其他项目可直接提供同结构目录：顶层 `tracks` 数组，每项包含 `track_id`、`title`、`artists`（字符串数组）、`album`、`duration_ms`。上传还需要可信 `media_file_id`，可通过 `catalog-refresh` 填入；`album_id`、`platform_title` 在存在时也参与防漂移校验。

## 本地 LRC 批量准备

支持两种输入方式，默认仅保存本地解析任务，不调用上传、审批接口。

### 目录方式

```powershell
python -m lyrics_manager --config config.toml prepare --directory '.private/inbox' --source personal_files --catalog '.private/catalog-current.json'
```

递归读取目录中的 `.lrc`。歌曲信息优先来自同名伴随文件 `歌曲.lrc.json`，缺少时使用 LRC 的 `[ti:]`、`[ar:]`、`[al:]`、`[length:]` 标签。缺少用于核对的字段会进入 `needs_review`，不根据文件名或目标信息自证匹配。

伴随文件与清单条目使用相同字段，可指定 `track_id`、`source_id`、`metadata` 和可选 `lrclib_id`。指定 `lrclib_id` 时仅补充缺失的元数据，若与本地声明冲突则保留待确认，不覆盖或忽略冲突。

### 清单方式

```powershell
python -m lyrics_manager --config config.toml prepare --manifest '.private/inbox/manifest.json' --catalog '.private/catalog-current.json'
```

`manifest.json` 的格式如下。例子只是已知曲目的元数据映射，不包含歌词正文；相应 LRC 由操作者提供。

```json
{
  "items": [
    {
      "file": "またたび.lrc",
      "track_id": 51955,
      "source_id": "personal_files",
      "metadata": {
        "title": "またたび",
        "artists": ["佐藤千亜妃"],
        "album": "またたび",
        "duration_seconds": 250
      }
    }
  ]
}
```

每批 1 至 1000 项。相对文件路径不能越过输入目录，目录外链接和非 UTF-8 文件会被拒绝；不安装解码或语音识别依赖。

## 已授权来源扩展

来源适配入口是 `AuthorizedSourceLoader.load`，返回 `原始LRC + 来源授权快照`。当前实现本地文件和已授权 HTTPS 下载两类；不内置任意歌曲的商业歌词复制流程。

HTTPS 来源须填写精确 `allowed_hosts`、存储许可与授权引用。清单中使用 `url` 代替 `file`，`source_id` 指向该来源。不跟随重定向，不允许 HTTP、地址内登录凭据、本机、私网或保留地址，文件上限 1 MB；保留来源地址时去掉查询参数，避免把签名链接参数写入日志或来源记录。

接入新来源时沿用这个返回契约，并先完成来源授权配置，不将源站密码或 MCP SDK 加到音乐业务服务。

## 解析与匹配规则

- 使用 Unicode NFKC 及大小写规范化比较名称，忽略标点、空白和符号；保留版本文字，不做模糊推荐式匹配。
- 核对标题、完整歌手集合、原专辑及音频时长。默认时长容差为 2 秒，可在配置中修改。多版本命中、字段缺失或冲突均保留 `needs_review`。
- LRC 支持一行多个时间标签、同一时间的多行文本、1至3位毫秒精度、UTF-8 BOM、换行规范化及 `[offset:]`。offset 确定性合并后移除，不调用模型修复正文。
- 片段结构与现有 `TranscriptCue` 一致：`startMs`、`endMs`、`text`。结束时间取下一个不同的起始时间，最后片段取音频实际时长。
- 保留现有 1 MB 文件、500000 字符、5000 片段和单句1000字限制；负时间、越界、无时间戳正文或逐字时间轴不伪造、补齐或强行截断。
- 来源元数据与 LRC 标签冲突时不静默覆盖。人工确定版本后修正清单或伴随文件，重新 `prepare`；框架不让 LLM 决定版本、授权或审批结论。

## 查看、导出与日志

```powershell
python -m lyrics_manager --config config.toml list
python -m lyrics_manager --config config.toml list --state needs_review
python -m lyrics_manager --config config.toml logs
```

`inspect TASK_ID` 默认只显示任务状态、匹配原因、哈希和片段数；显式加 `--include-cues` 才输出已导入的本机片段。`export TASK_ID --output exports/result.json` 导出完整的本地记录与来源快照，输出只能位于私有工作区。`TASK_ID` 使用准备命令实际返回的完整任务 ID。

去重键包含个人账号、目标媒体快照、匹配元数据、规范化片段哈希及来源许可快照。重复执行不会重复插入同一任务；来源许可变化形成可追溯的新任务，不覆盖旧记录。日志只记录阶段、任务ID和错误码，不写 Token、认证头、原始歌词或完整敏感回包。

## 显式上传与审批

只有 `ready` 任务可以提交。以下命令中的 `TASK_ID` 应取自本机准备结果。

```powershell
python -m lyrics_manager --config config.toml submit --id TASK_ID --share-with-reviewers
python -m lyrics_manager --config config.toml submit --all-ready --share-with-reviewers
```

复用 `POST /api/album/transcripts/tracks/{trackId}`，提交规范化 LRC、来源标识和已配置的授权声明，得到待审 `revisionId`；不会自动调用审批。提交前后保留本地任务状态，内容和媒体校验仍由后端执行。

审批会发布，默认拒绝。确需沿用现有共享发布功能时，先确保来源允许相应发布、设置 `publication_authorized=true` 和 `[platform].allow_publish=true`，再显式执行：

```powershell
python -m lyrics_manager --config config.toml approve TASK_ID --publish --reason '填写本次真实的音频版本、时间轴和文本核对结论'
```

复用 `POST /api/album/transcripts/revisions/{id}/review`，不直接更新数据库。平台原有管理员校验、音频替换校验、字幕格式校验及审核日志继续生效。模块不增加普通账号权限，不把本地标记当成服务器审批成功。

## 幂等、重试及故障恢复

```mermaid
stateDiagram-v2
  [*] --> needs_review: 信息不完整或版本不明确
  [*] --> ready: 校验及解析完成
  needs_review --> ready: 修正依据后重新准备
  ready --> submitting: 显式上传
  submitting --> submitted: 平台返回版本编号
  submitting --> submission_unknown: 超时或进程中断
  submitting --> failed: 确定失败
  failed --> ready: retry且错误可重试
  submission_unknown --> submitted: reconcile找到同一版本
  submitted --> approving: 显式授权发布
  approving --> approved: 平台确认审批完成
  approving --> approval_unknown: 超时或进程中断
  approval_unknown --> approved: reconcile确认已发布
  approval_unknown --> submitted: reconcile确认仍待审
```

`retry TASK_ID` 只恢复确定失败且标记为可重试的上传，不自动执行网络写入。`reconcile TASK_ID` 使用现有提交列表及预览接口，按稳定来源标识和规范化片段核对远端结果。平台列表仅提供最近30个可见版本，未找到时保持未知，不把它解释为“上传失败”。未知结果不得直接重发。

工作区使用操作系统文件锁，锁在命令退出或进程终止时释放；没有后台守护程序。下次获得独占锁后，将遗留 `submitting/approving` 状态转为对应未知状态，要求核对。不要手动删除 SQLite 来重试，否则会丢失幂等与来源记录。

本轮仅做语法编译检查，不生成、修改或运行测试，不执行真实歌词导入、HTTP 上传、审批或 LLM 调用。
