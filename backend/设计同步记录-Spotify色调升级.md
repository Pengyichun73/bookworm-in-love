# 设计同步记录：Spotify 中性石墨灰与亮色层级升级

## 设计映射（Spotify 实测 → Stitch → Figma → Vue 3）

- 参考站点实测（`https://open.spotify.com/`）：`--background-base: #121212`、`--background-elevated-base: #1f1f1f`、`--background-elevated-highlight: #2a2a2a`、`--text-base: #ffffff`、`--text-subdued: #b3b3b3`、`--essential-bright-accent: #1ed760`、`--text-warning: #ffa42b`、`--essential-negative: #ed2c3f`。
- Stitch 项目：`projects/13003187998099281395`（「恋上听书 · Web 音频内容平台」）
- Stitch 改版提案：
  - 发现页：`projects/13003187998099281395/screens/350ef547ddab40a5ba380751e6736cf3`（「恋上听书 - 发现 (Neutral Graphite)」）
  - 登录页：`projects/13003187998099281395/screens/51984dd5f287401c918d153dcc266481`（「恋上听书 - 账号登录 (Neutral Graphite)」）
  - 提案修正：仅采纳中性石墨灰、亮色内容层、白字对比与亮绿操作层级，不引入提案中虚构的评分、收听人次、进度百分比或会员标签。
- Figma 交付文件：`vPpYzEDllrg3x80eUU2It4`，交付页 `18:406`（「Stitch · 网页交付」）：
  - 已同步更新 19 个本地颜色变量（`VariableCollectionId:18:407` 与 `VariableCollectionId:4:2`）及页内 2 处未绑定填充、45 处未绑定描边。
  - 覆盖 5 个既有可编辑交付画板：`21:446`（发现 Desktop）、`24:300`（专辑详情 Desktop）、`24:389`（本地书架 Empty）、`24:795`（发现 Mobile）、`29:481`（登录与注册 Desktop）。

## 前端主题变量与视觉提亮要点

- 新增 `frontend/src/theme.css`，统一全站中性石墨灰语义变量，移除旧版暗蓝黑（`#0c0e10` / `#141a1e` / `#171c20`）与偏暗灰绿（`#97e6af` / `#8c9490`）硬编码：
  - 外壳与导航栏：`--side: #121212`、`--topbar-bg: rgba(18, 18, 18, 0.92)`、`--player-bg: rgba(24, 24, 24, 0.96)`
  - 主内容区提亮：`--bg: #181818` 搭配顶部 `#343434 → #242424 → #181818` 柔和亮灰过渡；卡片与面板统一提升至 `--surface: #242424`、悬停 `--hover: #333333`、输入框 `--input-bg: #1f1f1f`、边框 `--line: #383838`
  - 高对比文字与重点操作：`--text: #ffffff`、`--muted: #b3b3b3`、主操作绿 `--primary: #1ed760`（墨色 `#121212`）、选中分类胶囊与底部播放器主播放键采用纯白 `#ffffff` + 深黑 `#121212`
- 全站同步覆盖范围：`frontend/src/styles.css`、`frontend/index.html`、`frontend/public/favicon.svg`、`AiSupportDrawer.vue`、`LiveListView.vue`、`LiveRoomView.vue`、`LiveCreateView.vue`。
