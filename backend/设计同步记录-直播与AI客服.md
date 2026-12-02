# 设计同步记录：直播与 AI 客服

## Stitch 项目

- 项目：`projects/13003187998099281395`「恋上听书 · Web 音频内容平台」
- 设计系统：`assets/3749333228065683968`「恋上听书 · Listening Room」
- 主题：DARK，主色 `#97E6AF`，中性色 `#0B0D0C`，次要色 `#D4BB8C`，圆角 12

## 屏幕映射

| 屏幕 | Stitch screen | 对应代码 |
| --- | --- | --- |
| 发现（既有） | `b41a9be0870c4cd886f7858f2305a25c` | `frontend/src/views/DiscoveryView.vue` |
| 直播电台列表 | `fe50a29f870244c7839ee51a62354070` | `frontend/src/views/LiveListView.vue` |
| 直播间观看 | `3d70ae21222a433babbd183b47875dc6` | `frontend/src/views/LiveRoomView.vue` |
| AI 客服抽屉 | `4ada2357e5f44541b337a1b02dcc1ff7` | `frontend/src/components/AiSupportDrawer.vue` |

## 落到代码的设计要点

- 直播列表：卡片改为整卡容器（`#141A1E` 底 + `#22272B` 1px 边框 + 14px 圆角），16:10 封面，红色「直播中」带呼吸点，不可播卡片降透明度并显示「推流未配置 / 直播已结束」，右下角音频律动条。
- 直播间：16:9 播放区左上角 LIVE 徽标；未配置时使用圆形图标 + 「推拉流未配置」文案，不渲染假画面；标题下方主播行带头像环。
- AI 客服：抽屉头加在线绿点；用户气泡深绿底带主色文字；助手气泡 `#1B2427` + 1px 边框；检索模式提示改为琥珀色小胶囊；操作行加分隔线。

## 直播补充能力（已落地）

- 今日排班：`GET /api/live/liveRoom/schedule/today`，只返回当天 `live_room` 的真实创建记录，按时间升序；无数据时前端不渲染区块，不生成虚构场次。
- 主播昵称：`LiveRoomVo` 增加 `hostNickname`、`hostAvatarUrl`，由 `service-user` 的 `UserInfoFeignClient` 查询；查询失败时前端回退为「主播」，不显示 `userId` 作为昵称。
- 关注主播：`POST/DELETE /api/live/follow/{hostId}`、`GET /api/live/follow/status/{hostId}`，使用 `live_follow` 唯一键保证幂等。
- 连麦申请：`POST /api/live/mic/apply/{roomId}`、`GET /api/live/mic/current/{roomId}`；仅直播中的房间可申请，重复申请复用同一记录。
- 主播审批：`GET /api/live/mic/pending/{roomId}`、`POST /api/live/mic/handle/{requestId}?approve=`；仅房主可查看和处理。
- 房主视角：`LiveRoomVo.owner` 标记当前登录用户是否房主；另提供 `GET /api/live/liveRoom/currentUserId`，在 WebSocket 尚未建立时也能识别房主并加载待处理申请。
- 状态通知：连麦申请/审批通过 Spring 事件解耦后，经 `LiveChatWebSocketHandler` 广播 `msgType=6`（新申请）与 `msgType=7`（处理结果）。
- 范围边界：连麦只覆盖申请、审批与状态同步，不建立 WebRTC 音视频媒体通道；前端明确标注「媒体通道待接入」。
