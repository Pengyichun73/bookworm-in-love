package com.peng.tingshu.order.service;

import com.alibaba.fastjson.JSONObject;
import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.order.adapter.impl.RechargePayWayImpl;
import com.peng.tingshu.user.client.UserInfoFeignClient;
import com.peng.tingshu.vo.order.OrderInfoVo;
import com.peng.tingshu.vo.user.UserPaidRecordVo;
import io.seata.spring.annotation.GlobalLock;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class BalanceCheckoutService {
    private final JdbcTemplate jdbc;
    private final RechargePayWayImpl balance;
    private final UserInfoFeignClient users;
    private final com.peng.tingshu.album.client.AlbumInfoFeignClient albums;
    private final com.peng.tingshu.search.client.SearchFeignClient search;

    public BalanceCheckoutService(JdbcTemplate jdbc, RechargePayWayImpl balance, UserInfoFeignClient users,
                                  com.peng.tingshu.album.client.AlbumInfoFeignClient albums,
                                  com.peng.tingshu.search.client.SearchFeignClient search) {
        this.jdbc = jdbc;
        this.balance = balance;
        this.users = users;
        this.albums = albums;
        this.search = search;
    }

    public void saveQuote(OrderInfoVo quote, Long userId) {
        quote.setTradeNo(UUID.randomUUID().toString());
        quote.setSign(UUID.randomUUID().toString());
        jdbc.update("INSERT IGNORE INTO balance_checkout_user(user_id) VALUES (?)", userId);
        jdbc.update("INSERT INTO balance_checkout(trade_no,user_id,quote_json,expires_at) VALUES (?,?,?,DATE_ADD(CURRENT_TIMESTAMP, INTERVAL 5 MINUTE))",
                quote.getTradeNo(), userId, JSONObject.toJSONString(quote));
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> submit(OrderInfoVo request, Long userId) {
        if (!"1103".equals(request.getPayWay())) {
            throw new GuiguException(400, "当前仅支持账户余额支付");
        }
        jdbc.queryForList("SELECT user_id FROM balance_checkout_user WHERE user_id=? FOR UPDATE", userId);
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT *,expires_at>CURRENT_TIMESTAMP AS valid FROM balance_checkout WHERE trade_no=? AND user_id=? FOR UPDATE", request.getTradeNo(), userId);
        if (rows.isEmpty()) {
            throw new GuiguException(403, "结算单不存在或不属于当前用户");
        }
        Map<String, Object> row = rows.get(0);
        OrderInfoVo quote = JSONObject.parseObject((String) row.get("quote_json"), OrderInfoVo.class);
        boolean sameItems = request.getOrderDetailVoList() != null
                && request.getOrderDetailVoList().size() == quote.getOrderDetailVoList().size();
        if (sameItems) {
            for (int index = 0; index < quote.getOrderDetailVoList().size(); index++) {
                var expected = quote.getOrderDetailVoList().get(index);
                var actual = request.getOrderDetailVoList().get(index);
                if (actual == null || !expected.getItemId().equals(actual.getItemId())
                        || actual.getItemPrice() == null || expected.getItemPrice().compareTo(actual.getItemPrice()) != 0) {
                    sameItems = false;
                    break;
                }
            }
        }
        if (!sameItems || !quote.getSign().equals(request.getSign())
                || !quote.getItemType().equals(request.getItemType())
                || !quote.getTimestamp().equals(request.getTimestamp())
                || request.getOriginalAmount() == null || quote.getOriginalAmount().compareTo(request.getOriginalAmount()) != 0
                || request.getDerateAmount() == null || quote.getDerateAmount().compareTo(request.getDerateAmount()) != 0
                || request.getOrderAmount() == null || quote.getOrderAmount().compareTo(request.getOrderAmount()) != 0) {
            throw new GuiguException(400, "结算信息已变更，请重新结算");
        }
        if (row.get("order_no") != null) {
            return Map.of("orderNo", row.get("order_no"), "fulfillmentStatus", ((Number) row.get("fulfilled")).intValue() == 1 ? "completed" : "pending");
        }
        if (((Number) row.get("valid")).intValue() != 1) {
            throw new GuiguException(400, "结算单已过期，请重新结算");
        }
        if (!"1003".equals(quote.getItemType())) {
            for (var detail : quote.getOrderDetailVoList()) {
                Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM order_info o JOIN order_detail d ON o.id=d.order_id WHERE o.user_id=? AND o.item_type=? AND o.order_status='0902' AND d.item_id=? AND o.is_deleted=0",
                        Integer.class, userId, quote.getItemType(), detail.getItemId());
                if (count != null && count > 0) {
                    throw new GuiguException(409, "该内容已购买，请刷新收听权限");
                }
            }
        }
        String orderNo = UUID.randomUUID().toString().replace("-", "");
        validatePublishedItems(quote);
        quote.setPayWay("1103");
        balance.dealPayWay(quote, userId, orderNo);
        if (jdbc.update("UPDATE order_info SET order_status='0902' WHERE order_no=? AND user_id=? AND order_status='0901'", orderNo, userId) != 1) {
            throw new GuiguException(409, "订单支付状态冲突");
        }
        jdbc.update("UPDATE balance_checkout SET order_no=? WHERE trade_no=?", orderNo, quote.getTradeNo());
        return Map.of("orderNo", orderNo, "fulfillmentStatus", "pending");
    }

    private void validatePublishedItems(OrderInfoVo quote) {
        if ("1003".equals(quote.getItemType())) return;
        for (var detail : quote.getOrderDetailVoList()) {
            Long albumId = detail.getItemId();
            if ("1002".equals(quote.getItemType())) {
                var trackResult = albums.getTrackInfoByTrackId(detail.getItemId());
                if (trackResult == null || !Integer.valueOf(200).equals(trackResult.getCode())) {
                    throw new GuiguException(503, "商品状态校验暂不可用");
                }
                var track = trackResult.getData();
                if (track == null || !"1".equals(track.getIsOpen()) || !"0501".equals(track.getStatus())) {
                    throw new GuiguException(409, "声音已下架或审核状态变化，请重新结算");
                }
                albumId = track.getAlbumId();
            }
            var albumResult = albums.getAlbumInfoAndAttrValue(albumId);
            if (albumResult == null || !Integer.valueOf(200).equals(albumResult.getCode())) {
                throw new GuiguException(503, "商品状态校验暂不可用");
            }
            var album = albumResult.getData();
            String expectedPriceType = "1002".equals(quote.getItemType()) ? "0201" : "0202";
            if (album == null || !"1".equals(album.getIsOpen()) || !"0301".equals(album.getStatus())
                    || "0101".equals(album.getPayType()) || !expectedPriceType.equals(album.getPriceType())
                    || album.getPrice() == null || album.getPrice().compareTo(detail.getItemPrice()) != 0) {
                throw new GuiguException(409, "专辑状态或价格变化，请重新结算");
            }
        }
    }

    public List<String> pending() {
        return jdbc.queryForList("SELECT trade_no FROM balance_checkout WHERE fulfilled=0 AND order_no IS NOT NULL ORDER BY create_time LIMIT 50", String.class);
    }

    public Map<String, Object> resultByTrade(String tradeNo, Long userId) {
        if (userId == null) throw new GuiguException(401, "请先登录");
        var rows = jdbc.queryForList("""
                SELECT o.order_no,o.order_status,c.fulfilled,c.expires_at<=CURRENT_TIMESTAMP AS expired
                FROM balance_checkout c LEFT JOIN order_info o
                  ON o.order_no=c.order_no AND o.user_id=c.user_id AND o.is_deleted=0
                WHERE c.user_id=? AND c.trade_no=?
                """, userId, tradeNo);
        if (rows.isEmpty()) return Map.of("status", "unknown");
        var row = rows.getFirst();
        // 结算提交可能还未提交事务，报价过期也不能据此断言未扣款。
        if (row.get("order_no") == null)
            return Map.of("status", "unknown", "quoteExpired", ((Number) row.get("expired")).intValue() == 1);
        return Map.of("status", "found", "orderNo", row.get("order_no"), "orderStatus", row.get("order_status"),
                "fulfillmentStatus", ((Number) row.get("fulfilled")).intValue() == 1 ? "completed" : "pending");
    }

    public Map<String, Object> status(String orderNo, Long userId) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT fulfilled FROM balance_checkout WHERE order_no=? AND user_id=?", orderNo, userId);
        if (rows.isEmpty()) {
            throw new GuiguException(404, "余额订单不存在");
        }
        return Map.of("orderNo", orderNo, "fulfillmentStatus", ((Number) rows.get(0).get("fulfilled")).intValue() == 1 ? "completed" : "pending");
    }

    @GlobalLock
    @Transactional(rollbackFor = Exception.class)
    public void fulfill(String tradeNo) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM balance_checkout WHERE trade_no=? AND fulfilled=0 FOR UPDATE", tradeNo);
        if (rows.isEmpty()) {
            return;
        }
        Map<String, Object> row = rows.get(0);
        String orderNo = (String) row.get("order_no");
        if (orderNo == null) {
            return;
        }
        Long userId = ((Number) row.get("user_id")).longValue();
        Integer paid = jdbc.queryForObject("SELECT COUNT(*) FROM order_info WHERE order_no=? AND user_id=? AND order_status='0902'", Integer.class, orderNo, userId);
        if (paid == null || paid != 1) {
            throw new GuiguException(409, "订单尚未完成支付");
        }
        OrderInfoVo quote = JSONObject.parseObject((String) row.get("quote_json"), OrderInfoVo.class);
        UserPaidRecordVo record = new UserPaidRecordVo();
        record.setUserId(userId);
        record.setOrderNo(orderNo);
        record.setItemType(quote.getItemType());
        record.setItemIdList(quote.getOrderDetailVoList().stream().map(detail -> detail.getItemId()).toList());
        Result result = users.fulfillPaidOrder(record);
        if (result == null || !Integer.valueOf(200).equals(result.getCode())) {
            throw new GuiguException(503, "支付成功，权益发放稍后重试");
        }
        Result<Long> albumResult = albums.recordPurchase(record);
        if (albumResult == null || !Integer.valueOf(200).equals(albumResult.getCode()) || albumResult.getData() == null) {
            throw new GuiguException(503, "购买统计等待重试");
        }
        if (albumResult.getData() > 0) {
            Result updated = search.refreshPurchase(albumResult.getData());
            if (updated == null || !Integer.valueOf(200).equals(updated.getCode())) {
                throw new GuiguException(503, "搜索购买统计等待同步");
            }
        }
        jdbc.update("UPDATE balance_checkout SET fulfilled=1 WHERE trade_no=?", tradeNo);
    }
}
