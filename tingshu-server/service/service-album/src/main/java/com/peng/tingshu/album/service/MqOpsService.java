package com.peng.tingshu.album.service;

import com.alibaba.fastjson.JSONObject;
import com.peng.tingshu.vo.album.TrackStatMqVo;

/**
 * @author love_ovo
 * @ClassName MqOpsService.java
 * @createTime 2025年06月30日 18:20:00
 */
public interface MqOpsService {

    /**
     * 更新声音不同维度的值
     *
     * @param trackStatMqVo
     */
    void trackStatTypeUpdate(TrackStatMqVo trackStatMqVo);

    /**
     * 更新专辑的购买量
     *
     * @param jsonObject
     */
    void albumStatTypeUpdate(JSONObject jsonObject);

}
