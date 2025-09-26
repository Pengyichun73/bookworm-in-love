package com.peng.tingshu.album.service.impl;

import com.alibaba.fastjson.JSONObject;
import com.peng.tingshu.album.mapper.AlbumStatMapper;
import com.peng.tingshu.album.mapper.TrackInfoMapper;
import com.peng.tingshu.album.mapper.TrackStatMapper;
import com.peng.tingshu.album.service.MqOpsService;
import com.peng.tingshu.common.constant.SystemConstant;
import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.common.util.AuthContextHolder;
import com.peng.tingshu.model.album.TrackInfo;
import com.peng.tingshu.model.order.OrderInfo;
import com.peng.tingshu.order.client.OrderInfoFeignClient;
import com.peng.tingshu.vo.album.TrackStatMqVo;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.Assert;

/**
 * @author love_ovo
 * @ClassName MqOpsServiceImpl.java
 * @createTime 2025年06月30日 18:20:00
 */
@Service
@Slf4j
public class MqOpsServiceImpl implements MqOpsService {

    @Autowired
    private TrackStatMapper trackStatMapper;
    @Autowired
    private AlbumStatMapper albumStatMapper;
    @Autowired
    private OrderInfoFeignClient orderInfoFeignClient;
    @Autowired
    private TrackInfoMapper trackInfoMapper;
    @Autowired
    private StringRedisTemplate redisTemplate;

    @Transactional(rollbackFor = Exception.class)
    @Override
    public void trackStatTypeUpdate(TrackStatMqVo trackStatMqVo) {

        // 1.获取参数
        Long userId = AuthContextHolder.getUserId();
        Long trackId = trackStatMqVo.getTrackId();
        Long albumId = trackStatMqVo.getAlbumId();
        String statType = trackStatMqVo.getStatType();
        Integer count = trackStatMqVo.getCount();
        String bitMapKey = trackStatMqVo.getBigMapKey();

        try {
            if(albumId != null){
                // 2.更新专辑的播放量 0401 (如果没有给albumId 就是对声音收藏量的添加)
                int affectAlbumUpdateRows = albumStatMapper.updateAlbumNumByType(albumId, SystemConstant.ALBUM_STAT_PLAY, count);
                log.info("更新专辑的播放量:{}", affectAlbumUpdateRows > 0 ? "成功" : "失败");
            }
            // 3.更新声音的播放量或者收藏量
            int affectTrackUpdateRows = trackStatMapper.updateTrackNumByType(trackId, statType, count);
            log.info("更新声音的{}:{}", statType, affectTrackUpdateRows > 0 ? "成功" : "失败");
        } catch (Exception e) {
            if(bitMapKey != null){
                // 发生异常时，将bit位重置为false
                redisTemplate.opsForValue().setBit(bitMapKey, userId, false);
                log.error("更新播放量统计失败，已重置Redis bitmap状态", e);
            }
            throw new GuiguException(201, "专辑或声音统计量更新失败");
        }
    }

    @Override
    public void albumStatTypeUpdate(JSONObject jsonObject) {
        String orderNo = jsonObject.getString("orderNo");
        String userId = jsonObject.getString("userId");

        // 1.根据订单编号查询订单信息
        Result<OrderInfo> orderInfoByOrderNo = orderInfoFeignClient.getOrderInfoByOrderNo(orderNo, Long.valueOf(userId));
        OrderInfo orderInfoResultData = orderInfoByOrderNo.getData();
        Assert.notNull(orderInfoResultData, "远程查询订单微服务获取订单信息失败");

        // 2.获取付款项类型
        String itemType = orderInfoResultData.getItemType();
        Long albumId = null;

        if("1001".equals(itemType)){
            //处理专辑
            albumId = orderInfoResultData.getOrderDetailList().get(0).getItemId();
        } else if("1002".equals(itemType)){
            //处理声音
            Long trackId = orderInfoResultData.getOrderDetailList().get(0).getOrderId();
            TrackInfo trackInfo = trackInfoMapper.selectById(trackId);
            albumId = trackInfo.getAlbumId();
        } else{
            //vip不用管
            return;
        }

        albumStatMapper.updateAlbumNumByType(albumId, "0403", orderInfoResultData.getOrderDetailList().size());

    }
}
