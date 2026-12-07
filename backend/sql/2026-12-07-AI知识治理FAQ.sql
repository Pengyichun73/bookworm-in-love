-- 仅数据修订，不创建表或字段。本轮不自动执行。
-- 前置：AI 基础表、增量同步、私有来源隔离与公开来源关联迁移已完成。
-- 执行前备份涉及的 FAQ；单会话执行，不与其他 FAQ 导入并发执行。
-- 已有同名文档不自动合并；只替换正文、分类、版本和状态均匹配的两份旧默认说明。
USE tingshu_ai;
SET NAMES utf8mb4;

SET @membership = '## 会员与收听资格
适用范围：当前平台公开内容的通用收听规则，不是个人会员状态查询。
标为“免费”的公开声音可按页面提示收听；“免费试听”仅表示专辑配置的前若干集可试听，不代表整辑免费。
“VIP 免费”内容需要有效会员或对应购买权益；VIP 不代表所有付费专辑和单曲都免费。实际能否播放以服务端收听权限结果为准。

## 订阅与购买
订阅用于把专辑加入书架，不等于购买收听权益。“已购买”表示对应声音或专辑的购买权益；“管理预览”是创作者或管理员的预览场景，不代表普通听众可免费收听。
本说明不包含个人订单、会员有效期、余额或购买记录。请在账号、会员、订单及已购内容页面核对个人状态。';

SET @payment = '## 购买范围与支付方式
适用范围：当前网页的账户余额结算流程，不是实际交易记录。
付费内容区分整专辑购买和单曲购买；会员套餐也使用对应商品报价。商品名称、购买范围、优惠及应付金额以本次结算页和服务端报价为准，不沿用历史价格。
当前网页使用账户余额付款。微信支付保留配置逻辑，不属于当前可用支付入口。本说明不提供扫码支付、自动充值或退款承诺。

## 余额不足与支付状态
普通账户余额不足时不能完成余额支付；请先核对账户和报价，不重复提交订单。
支付后若页面未显示权益，先查看订单及已购内容并刷新收听资格；状态不可用时保留追溯号，不把等待处理解释为未扣款或已退款。
公开资料助手不能查询个人订单、余额或会员状态，不办理扣款、退款，也不创建人工工单。';

SET @playback = '## 播放与加载排查
适用范围：页面操作建议，不代表系统已执行修复或已查明故障原因。
先查看声音的“免费”“免费试听”“VIP 免费”“需购买”“已购买”或预览标志，再核对当前账号与内容是否公开。内容暂不可用不等于已经购买失败。
如果封面、目录或音频加载失败，可检查网络、刷新页面并记录错误提示中的追溯号。不要因为加载慢就再次购买。
仅凭加载失败不能判断是 Cloudflare、数据库、存储或播放源的问题；需要结合对应请求和服务日志检查。

## 购买后仍不能播放
先核对订单和已购内容是否对应同一专辑或声音，再刷新页面。若仍异常，请保留作品、页面位置及追溯号供维护者排查，不在公开反馈中提交密码、Token、手机号或完整私人订单内容。';

SET @transcript = '## 字幕提交与审核
适用范围：人工字幕提交、审核和展示，不是自动转写或版权授权证明。
对有收听权限的已发布声音，登录后可提交 UTF-8 编码的 LRC、SRT 或 VTT，填写真实来源并确认有权提交。字幕文件不超过 1 MB，时间轴须位于音频时长内。
提交后等待内容管理员检查文字、来源说明和踩点，再决定通过或驳回。未通过审核的版本不会替代当前已发布版本；修改正文应重新提交。

## 版本和知识检索边界
字幕绑定具体音频版本；替换音频后需要匹配的新字幕版本。没有已审核字幕不表示声音是纯音乐，也不会自动生成替代歌词。
共享知识检索仅使用公开、审核有效、免费且音频版本匹配的字幕。付费或 VIP 正文不进入共享库；符合既定特征的“嘟嘟嘟嘟”演示字幕不作为音频内容知识。';

SET @assistant = '## 公开资料助手能查询什么
适用范围：当前助手已接入的公开资料能力，不是私人账号授权。
助手可查询公开创作者、专辑资料、现有分类榜单，以及有效的平台说明和审核字幕片段；不读取个人订单、余额、会员状态、私人专辑，不执行购买、退款或资料修改。
创作者排序依据公开专辑累计播放量，不代表粉丝数或月活听众。榜单按现有接口范围返回，累计榜不解释成日榜、周榜或全站榜。

## 如何理解引用
专辑简介只能说明公开资料，不能作为完整音频正文；评论只是有限听众观点，不能作为剧情事实。字幕引用只覆盖标注片段，不能代表已经理解整段音频。
“场景示例”是假设，不是实际订单、评论或审核记录。同名作品应补充完整名称或当前页面；资料不足或来源不可用时不能编造答案。';

SET @legacy_membership = '## 会员权益
会员可以免费收听标注为 VIP 免费的专辑。

## 订阅与购买
订阅是把专辑加入书架，购买是获得付费专辑的收听权限，两者不同。

## 退款
虚拟内容一经购买不支持无理由退款，若支付异常请联系人工客服。';

SET @legacy_payment = '## 支付方式
支持微信支付与账户余额支付。

## 订单状态
未支付订单会在一段时间后自动关闭，已支付订单可在“我的订单”查看。

## 支付未到账
若扣款成功但订单未更新，请稍后刷新；仍未更新请提供订单号联系人工客服。';

START TRANSACTION;

UPDATE ai_kb_document SET content=@membership,version='2',update_time=CURRENT_TIMESTAMP
WHERE BINARY title=BINARY '会员与订阅说明' AND BINARY content=BINARY @legacy_membership
  AND category='membership' AND version='1' AND source_type='faq' AND status='active' AND is_deleted=0
  AND owner_user_id IS NULL AND source_album_id IS NULL AND source_track_id IS NULL;
SELECT ROW_COUNT() AS revised_membership_defaults;

UPDATE ai_kb_document SET content=@payment,version='2',update_time=CURRENT_TIMESTAMP
WHERE BINARY title=BINARY '订单与支付常见问题' AND BINARY content=BINARY @legacy_payment
  AND category='order' AND version='1' AND source_type='faq' AND status='active' AND is_deleted=0
  AND owner_user_id IS NULL AND source_album_id IS NULL AND source_track_id IS NULL;
SELECT ROW_COUNT() AS revised_payment_defaults;

INSERT INTO ai_kb_document(title,category,source_type,status,version,content)
SELECT '会员与订阅说明','membership','faq','active','1',@membership
WHERE NOT EXISTS (SELECT 1 FROM ai_kb_document WHERE title='会员与订阅说明');

INSERT INTO ai_kb_document(title,category,source_type,status,version,content)
SELECT '订单与支付常见问题','order','faq','active','1',@payment
WHERE NOT EXISTS (SELECT 1 FROM ai_kb_document WHERE title='订单与支付常见问题');

INSERT INTO ai_kb_document(title,category,source_type,status,version,content)
SELECT '播放与加载问题排查','troubleshooting','faq','active','1',@playback
WHERE NOT EXISTS (SELECT 1 FROM ai_kb_document WHERE title='播放与加载问题排查');

INSERT INTO ai_kb_document(title,category,source_type,status,version,content)
SELECT '字幕提交与知识范围','transcript','faq','active','1',@transcript
WHERE NOT EXISTS (SELECT 1 FROM ai_kb_document WHERE title='字幕提交与知识范围');

INSERT INTO ai_kb_document(title,category,source_type,status,version,content)
SELECT '公开资料助手能力与引用说明','assistant','faq','active','1',@assistant
WHERE NOT EXISTS (SELECT 1 FROM ai_kb_document WHERE title='公开资料助手能力与引用说明');

COMMIT;

-- 以下为核对清单，不代表已暂存切片或已完成向量构建。
SELECT id,title,category,status,version,owner_user_id,source_album_id,source_track_id,
       CASE WHEN BINARY content=BINARY @membership OR BINARY content=BINARY @payment
              OR BINARY content=BINARY @playback OR BINARY content=BINARY @transcript
              OR BINARY content=BINARY @assistant THEN 'matches_a1_text' ELSE 'manual_review_required' END AS text_review,
       update_time
FROM ai_kb_document
WHERE title IN ('会员与订阅说明','订单与支付常见问题','播放与加载问题排查','字幕提交与知识范围','公开资料助手能力与引用说明')
ORDER BY id;
