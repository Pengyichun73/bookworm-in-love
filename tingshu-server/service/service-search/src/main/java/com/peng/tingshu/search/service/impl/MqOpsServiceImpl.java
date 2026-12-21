package com.peng.tingshu.search.service.impl;

import com.alibaba.fastjson.JSONObject;
import com.peng.tingshu.album.client.AlbumInfoFeignClient;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.common.rabbit.constant.MqConst;
import com.peng.tingshu.common.rabbit.service.RabbitService;
import com.peng.tingshu.model.album.TrackInfo;
import com.peng.tingshu.model.order.OrderInfo;
import com.peng.tingshu.model.search.AlbumInfoIndex;
import com.peng.tingshu.order.client.OrderInfoFeignClient;
import com.peng.tingshu.search.repository.AlbumInfoIndexRepository;
import com.peng.tingshu.search.service.ItemService;
import com.peng.tingshu.search.service.MqOpsService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.Assert;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import com.peng.tingshu.vo.album.KnowledgeSourceSnapshot;

import java.util.Objects;
import java.util.Optional;

/**
 * @author love_ovo
 * @ClassName MqOpsServiceImpl.java
 * @createTime 2025年06月30日 18:24:00
 */
@Service
@Slf4j
public class MqOpsServiceImpl implements MqOpsService {

    @Autowired
    private ItemService itemService;

    @Autowired
    private OrderInfoFeignClient orderInfoFeignClient;

    @Autowired
    private AlbumInfoFeignClient albumInfoFeignClient;

    @Autowired
    private AlbumInfoIndexRepository albumInfoIndexRepository;

    @Autowired
    private RedissonClient redissonClient;

    @Autowired
    private RabbitService rabbitService;

    @Override
    public void albumUpper(String albumId) {
        synchronizeAlbum(Long.parseLong(albumId));
    }

    @Override
    public void albumLower(String albumId) {
        synchronizeAlbum(Long.parseLong(albumId));
    }

    @Override
    public void creatorChanged(String userId, boolean refreshWorks) {
        long creatorId = Long.parseLong(userId);
        RLock lock = redissonClient.getLock("search:creator:sync:" + creatorId);
        if (!lock.tryLock()) throw new GuiguException(503, "创作者索引同步正在执行");
        try {
            itemService.refreshCreatorSuggestion(creatorId);
            if (refreshWorks) {
                long afterId = 0;
                while (true) {
                    Result<java.util.List<Long>> response = albumInfoFeignClient.creatorSearchAlbumIds(creatorId, afterId, 100);
                    if (response == null || !Integer.valueOf(200).equals(response.getCode()) || response.getData() == null) {
                        throw new GuiguException(503, "创作者公开作品索引列表暂不可用");
                    }
                    var ids = response.getData();
                    if (ids.isEmpty()) break;
                    for (Long albumId : ids) {
                        if (albumId == null || albumId <= afterId) throw new GuiguException(503, "创作者索引分页未前进");
                        if (!rabbitService.sendMessage(MqConst.EXCHANGE_ALBUM,
                                MqConst.ROUTING_ALBUM_UPPER, albumId.toString())) {
                            throw new GuiguException(503, "创作者作品索引通知未发送");
                        }
                        afterId = albumId;
                    }
                    if (ids.size() < 100) break;
                }
            }
            itemService.refreshCreatorSuggestion(creatorId);
        } finally {
            lock.unlock();
        }
    }

    private void synchronizeAlbum(Long albumId) {
        RLock lock = redissonClient.getLock("search:album:sync:" + albumId);
        if (!lock.tryLock()) {
            throw new GuiguException(503, "专辑索引同步正在执行");
        }
        try {
            KnowledgeSourceSnapshot before = currentSnapshot(albumId);
            if (before.eligible()) {
                itemService.albumOnSale(albumId);
            } else {
                itemService.albumOffSale(albumId);
            }
            KnowledgeSourceSnapshot after = currentSnapshot(albumId);
            if (before.eligible() != after.eligible()
                    || (before.eligible() && !Objects.equals(before.updatedAt(), after.updatedAt()))) {
                throw new GuiguException(503, "专辑状态在同步期间变化，请重新同步");
            }
            log.info("专辑 ES 消息同步完成，albumId={}，eligible={}", albumId, after.eligible());
        } finally {
            lock.unlock();
        }
    }

    private KnowledgeSourceSnapshot currentSnapshot(Long albumId) {
        Result<KnowledgeSourceSnapshot> result = albumInfoFeignClient.knowledgeSnapshot(albumId);
        if (result == null || !Integer.valueOf(200).equals(result.getCode()) || result.getData() == null
                || !Objects.equals(albumId, result.getData().id())) {
            throw new GuiguException(503, "专辑当前状态暂不可用");
        }
        return result.getData();
    }

    @Override
    public void updateAlbumStatNum(JSONObject jsonObject) {
        String orderNo = jsonObject.getString("orderNo");
        Long userId = jsonObject.getLong("userId");

        // 1.根据订单编号查询订单信息
        Result<OrderInfo> orderInfoByOrderNo = orderInfoFeignClient.getOrderInfoByOrderNo(orderNo, userId);
        OrderInfo orderInfo = orderInfoByOrderNo.getData();
        Assert.notNull(orderInfo, "远程查询订单微服务获取订单信息失败");

        // 2.获取付款项类型
        String itemType = orderInfo.getItemType();
        Long albumId = null;
        if ("1001".equals(itemType)) {
            // 专辑
            albumId = orderInfo.getOrderDetailList().get(0).getItemId();
        } else if ("1002".equals(itemType)) {
            // 声音
            Long trackId = orderInfo.getOrderDetailList().get(0).getItemId();
            Result<TrackInfo> trackInfoResult = albumInfoFeignClient.getTrackInfoByTrackId(trackId);
            TrackInfo trackInfoResultData = trackInfoResult.getData();
            Assert.notNull(trackInfoResultData, "远程查询专辑微服务获取声音信息失败");
            albumId = trackInfoResultData.getAlbumId();
        } else {
            // vip 不用管
            return;
        }

        // 修改es
        Optional<AlbumInfoIndex> albumInfoIndexOptional = albumInfoIndexRepository.findById(albumId);
        albumInfoIndexOptional.ifPresent(albumInfoIndex -> {
            Integer buyStatNum = albumInfoIndex.getBuyStatNum();
            albumInfoIndex.setBuyStatNum(buyStatNum + orderInfo.getOrderDetailList().size());
            albumInfoIndexRepository.save(albumInfoIndex);   // 修改es中的购买量
        });

    }
}
