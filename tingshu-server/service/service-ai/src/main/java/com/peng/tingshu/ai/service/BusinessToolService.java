package com.peng.tingshu.ai.service;

import com.peng.tingshu.ai.model.KbChunk;
import com.peng.tingshu.album.client.AlbumInfoFeignClient;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.model.album.AlbumInfo;
import com.peng.tingshu.model.order.OrderInfo;
import com.peng.tingshu.order.client.OrderInfoFeignClient;
import com.peng.tingshu.vo.order.OrderPageVo;
import com.peng.tingshu.user.client.UserInfoFeignClient;
import com.peng.tingshu.vo.user.UserInfoVo;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * 客服可用的只读业务工具，全部走现有 Feign，且只返回白名单字段。
 */
@Slf4j
@Service
public class BusinessToolService {

    private final OrderInfoFeignClient orderInfoFeignClient;
    private final UserInfoFeignClient userInfoFeignClient;
    private final AlbumInfoFeignClient albumInfoFeignClient;

    public BusinessToolService(OrderInfoFeignClient orderInfoFeignClient,
                               UserInfoFeignClient userInfoFeignClient,
                               AlbumInfoFeignClient albumInfoFeignClient) {
        this.orderInfoFeignClient = orderInfoFeignClient;
        this.userInfoFeignClient = userInfoFeignClient;
        this.albumInfoFeignClient = albumInfoFeignClient;
    }

    public String getMyOrders(Long userId, int page, int size) {
        if (userId == null) {
            return null;
        }
        try {
            Result<OrderPageVo> result = orderInfoFeignClient.findUserPage(userId, (long) page, (long) size);
            if (result == null || result.getData() == null) {
                return null;
            }
            List<String> lines = new ArrayList<>();
            result.getData().getRecords().forEach(order -> lines.add(String.format(
                    "- 订单号 %s，%s，金额 %s 元，状态 %s",
                    order.getOrderNo(), order.getOrderTitle(), order.getOrderAmount(), order.getOrderStatusName())));
            return lines.isEmpty() ? "当前账号没有订单记录。" : String.join("\n", lines);
        } catch (Exception e) {
            log.warn("查询用户订单失败, userId={}", userId, e);
            return null;
        }
    }

    public String getVipStatus(Long userId) {
        if (userId == null) {
            return null;
        }
        try {
            Result<UserInfoVo> result = userInfoFeignClient.getUserInfo(userId);
            if (result == null || result.getData() == null) {
                return null;
            }
            UserInfoVo user = result.getData();
            if (Integer.valueOf(1).equals(user.getIsVip()) && user.getVipExpireTime() != null
                    && user.getVipExpireTime().after(new java.util.Date())) {
                return "当前是会员，到期时间 " + user.getVipExpireTime() + "。";
            }
            return "当前不是会员。";
        } catch (Exception e) {
            log.warn("查询会员状态失败, userId={}", userId, e);
            return null;
        }
    }

    public String searchAlbums(String keyword) {
        try {
            Result<List<AlbumInfo>> result = albumInfoFeignClient.searchAlbumBrief(keyword, 5);
            if (result == null || result.getData() == null || result.getData().isEmpty()) {
                return null;
            }
            List<String> lines = new ArrayList<>();
            result.getData().forEach(album -> lines.add(String.format(
                    "- 《%s》，共 %s 集，%s",
                    album.getAlbumTitle(), album.getIncludeTrackCount(),
                    album.getIsFinished() != null && album.getIsFinished() == 1 ? "已完结" : "连载中")));
            return String.join("\n", lines);
        } catch (Exception e) {
            log.warn("搜索专辑失败，不记录查询正文", e);
            return null;
        }
    }

    public String getAlbumBrief(Long albumId) {
        try {
            var result = albumInfoFeignClient.knowledgeSnapshot(albumId);
            if (result == null || !Integer.valueOf(200).equals(result.getCode()) || result.getData() == null || !result.getData().eligible()) {
                return null;
            }
            var album = result.getData();
            return String.format("《%s》，简介：%s", album.title(), album.content());
        } catch (Exception e) {
            log.warn("查询专辑简介失败, albumId={}", albumId, e);
            return null;
        }
    }

    public String formatChunks(List<KbChunk> chunks) {
        if (chunks == null || chunks.isEmpty()) {
            return null;
        }
        List<String> lines = new ArrayList<>();
        chunks.forEach(chunk -> lines.add("- " + chunk.getContent()));
        return String.join("\n", lines);
    }
}
