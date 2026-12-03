# 评论与 VOD 接口说明

## 运行位置

实现位于当前使用的 `tingshu-server/service/service-album`，复用专辑、声音、用户 Feign、登录切面和 MongoDB。网关将 `/api/comment/**` 转发到 `service-album`，不新增微服务或容器。Vue 页面本轮没有新增评论 UI。

专辑服务已显式依赖 MongoDB starter。本地混合部署使用已有私有配置中的 `spring.data.mongodb.uri`；独立配置可通过 `MONGODB_URI` 覆盖。Docker apps overlay 同步透传该地址。新增依赖需要重新打包专辑服务；路由修改需要重新部署网关。

## VOD 应用范围

上传、查询、删除都使用 `vod.appId` 对应的 `SubAppId`。应用 ID 通过同一方法校验，要求为正整数；缺失或非法时返回业务码 503，不静默回退默认应用，也不在上传临时文件后才检查配置。

环境变量仍为 `VOD_APP_ID`、`VOD_SECRET_ID`、`VOD_SECRET_KEY`。不修改现有媒资 FileId，不跨应用搜索，不迁移或删除历史云媒资。Docker apps overlay 已补充 `VOD_APP_ID` 透传。

## 评论接口

所有响应沿用 `Result`。读接口允许匿名，携带有效登录凭据时返回本人点赞和删除权限；写接口必须登录，用户身份只取服务端认证上下文。

| 方法 | 路径 | 行为 |
| --- | --- | --- |
| GET | `/api/comment/findCommentPage/{albumId}/{trackId}/{page}/{limit}` | 一级评论分页，每条附最多 20 条直接回复预览 |
| GET | `/api/comment/replies/{albumId}/{commentId}/{page}/{limit}` | 指定评论的直接回复分页，可继续按回复 ID 查询下一层 |
| POST | `/api/comment/save` | 发布一级评论或回复 |
| PUT | `/api/comment/praise/{albumId}/{commentId}?praised=true` | 幂等设为点赞；`false` 为取消点赞 |
| DELETE | `/api/comment/remove/{albumId}/{commentId}` | 删除本人评论内容，保留线程占位 |
| GET | `/api/comment/praise/{albumId}/{commentId}` | 兼容旧客户端，切换点赞状态，不具有幂等语义 |
| GET | `/api/comment/remove/{albumId}/{commentId}` | 兼容旧客户端，删除本人评论内容 |

发布请求示例，具体专辑和声音须真实存在且相互归属：

```json
{
  "albumId": 1594,
  "trackId": 51945,
  "replyCommentId": "0",
  "content": "这段音频的讲述很清楚。",
  "albumCommentScore": 8
}
```

一级评论使用现有约定 `replyCommentId="0"`，回复使用目标评论 ID。每页 1～100 条，按创建时间和 ID 倒序稳定排序；评论内容限制 1～2000 字符，评分按模型含义为 1～10。服务端校验专辑、声音、回复目标的归属，不接受客户端传入的用户 ID、昵称或点赞数。

分页返回 `records/total/current/size/pages`。`replyCommentList` 是已加载的直接回复预览，不是整棵回复树；完整回复通过独立分页接口获取，避免一次加载无限层级。`parent` 为直接回复目标的展示数据，不继续递归展开。`deleteMark` 仍为 `"1"` 或 `"0"`。

## 存储、并发与删除

- 沿用 `MongoUtil`：按专辑 ID 分片到 `comment_{albumId % 100}` 和 `commentPraise_{albumId % 100}`，不改变现有实体字段。
- 第一次评论或点赞写入时按需建立线程分页索引及点赞唯一索引 `(albumId, commentId, userId)`；索引不在服务启动时批量创建。已有重复点赞数据导致唯一索引创建失败时，需要先审查重复记录，不自动删数据。
- 点赞关系为数量事实源，读取时按当前页面的评论及回复批量聚合点赞数、批量读取本人点赞记录和回复目标，避免逐条远程用户查询、逐条点赞计数。不会把 MongoDB 独立部署无法保障的跨集合更新声称为事务。
- 旧 GET 点赞保持切换语义，网络重试可能再次切换；新调用应传明确的 `praised` 状态使用 PUT。
- 删除仅清空当前用户自己那条评论的内容、昵称、头像及评分，`content=null` 表示已删除。返回时显示“该评论已删除”，点赞数为 0，不再允许点赞。保留 ID 和回复关系，避免删除他人的回复或产生失去父节点的回复。
- 点赞记录清理与评论内容置空不是跨集合事务。删除接口可重复调用；即使清理中断，已删除评论不会展示残余点赞，重试可继续清理。
- 用户资料仅提取昵称和头像，纯手机号昵称作掩码，不返回用户服务原始对象或 openId。

本轮不回填历史评论，不更新专辑综合评分或排行榜统计，不增加评论审核能力。是否能返回历史评论取决于原 MongoDB 分片集合数据是否存在。

## 验证范围

本轮只进行构建和静态核对，不启动容器，不执行数据库迁移或索引创建，不连接腾讯云查询/删除媒资，不发布评论或点赞，也不运行自动化测试。实际 MongoDB 索引、鉴权隔离、并发请求及 VOD 应用权限仍需环境就绪后另行联调。
