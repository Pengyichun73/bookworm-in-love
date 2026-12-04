# 创作者主页设计与数据契约

参考：https://open.spotify.com/artist/0ZTvnZCr6Njbsmn9Xx4Y0U 。2026-12-05 经 Firecrawl 实时读取 markdown、branding 和完整截图，并查看截图像素。浏览器独立访问超时，不作为布局证据。截图保存于本地忽略目录 `frontend/.design/spotify-artist-reference.png`。

## 学习结果

页面是 Isekaijoucho 的艺人页。观察到大幅人物背景、靠下的大字号姓名、绿色圆形主操作、热门声音排行、作品卡片、简介和圆形艺人头像。字体元数据为 SpotifyMixUI/SpotifyMixUITitle，主背景 #121212，文字 #ffffff，绿色 #1ed760；提取器的 h1=16px 与截图视觉不一致，不直接采用其字号。Spotify 专有字体和人物图片不复制到本项目。

实现沿用本项目有效 theme.css 色板及字体，姓名字号 clamp(36px,5.5vw,86px)，这是适配值而非参考页精确CSS。桌面热门声音与简介两列，小屏单列；作品分页12张。没有横幅字段，因此用现有头像和中性绿色背景，不把头像伪装成新上传横幅。

状态组件 AccessBadge 使用 Lucide：Headphones 免费、PlayCircle 试听、Crown VIP、Lock 购买/不可用、CheckCircle2 已购买、Eye 管理预览。图标搭配文字与 title/aria-label；颜色只是辅助，不单独表达权限。公开创作者页的徽标是作品收费政策，个人已购/VIP/管理预览状态仍从原播放和目录接口获取。

## 公开用户范围与排名

本轮将可搜索用户限定为“正常、未删除，且至少有一张公开且审核通过专辑的创作者”。只选择 id、nickname、avatar_url、intro，加公开专辑数、公开声音数、公开专辑累计播放。不会返回 username、手机号、openId、密码、生日、余额、角色或会员期限。缺失创作者与被锁定账号不补造主页。

热门依据 album_stat 的0401累计播放量，单曲排行依据 track_stat 的0701累计播放量；采用MAX防止同类型重复统计行造成重复累计，排序同分时用ID固定顺序。不是月活听众、粉丝数、认证或个性推荐。没有实现关注、私信、粉丝、演出或认证功能。

## 查询与微服务取舍

公共接口位于 service-user：GET `/api/user/creators?q=&page=1&size=20`，以及 `/{id}`、`/{id}/albums`、`/{id}/tracks`。昵称参数化包含匹配，转义LIKE通配符，最长80字；页大小最多50，偏移上限10000。声音列表不包含media_url/media_file_id，不签发音频地址，最终播放继续走service-album鉴权。

当前个人项目 MySQL 业务库位于同一实例，用户服务采用只读跨schema组合 user_info 与 tingshu_album 的公开数据，避免前端N+1、失真分页及把完整用户实体送往搜索/AI。这是明确的部署耦合：service-user 数据库账户需对 album_info、track_info、album_stat、track_stat 有SELECT权限；可用 `creator.catalog-schema` / `CREATOR_CATALOG_SCHEMA` 覆盖目录库名。所有写操作仍由原微服务拥有。未来分库到不同实例时应迁移为事件驱动的独立公开创作者读模型，不能直接使用当前SQL。

索引脚本 `2026-12-05-创作者公开查询索引.sql` 仅添加索引，不改实体字段或业务记录，本轮不自动执行。统计SQL读取与匹配用户相关的公开专辑，复合索引支持按创作者过滤和统计查找；未宣称已有压力测试结果。热门查询没有随机热度或虚构加权，也没有引入新的ES索引和同步任务。昵称搜索目前为MySQL包含匹配，不宣称ES语义召回。

## 搜索和 AI

搜索框250ms防抖并行读取原ES专辑联想及新创作者结果，分类型展示，保留中文输入法、键盘选择和过期响应保护；任一路故障不阻断另一路。搜索结果单独显示创作者区，`/creators` 提供分页热门/昵称查询。专辑页增加主页入口。

AI 的 queryPublicCreators 使用同一用户服务，先于专辑排行榜分流。支持热门创作者、按昵称查询和主页上下文；单一匹配时可返回最多5张最新公开专辑。返回主页/专辑证据链接，不调用大模型生成或为用户资料做Embedding，不把简介当指令；缺失资料和上游失败分别表示empty/unavailable。涉及登录、密码、订单、余额等问题保留原客服范围。同名账号用ID与主页区分。自由文本意图目前是保守规则路由，复杂指代和任意名称解析仍需人工验收。

Cloudflare入口源代码增加对应只读白名单，内部RPC未放行。此文件修改不代表已发布Worker。

## 本轮交付边界

完成参考学习与代码接入，保留工作区其他任务改动。按当前约束只进行编译/构建与静态核对，不执行新接口、模型调用、SQL、自动测试或服务重启。未提交、推送或发布Vercel/Cloudflare。Stitch/Figma未在本轮新增画板，参考到代码的实际依据为上述网页截图与现有主题。
