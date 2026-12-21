package com.peng.tingshu.search.service;

import com.alibaba.fastjson.JSONObject;


public interface MqOpsService {
    /**
     * 上架专辑到es
     *
     * @param albumId
     */
    void albumUpper(String albumId);

    /**
     * 从es中下架专辑
     *
     * @param albumId
     */
    void albumLower(String albumId);

    void creatorChanged(String userId, boolean refreshWorks);

    /**
     * 更新专辑的购买量
     *
     * @param map
     */
    void updateAlbumStatNum(JSONObject jsonObject);
}
