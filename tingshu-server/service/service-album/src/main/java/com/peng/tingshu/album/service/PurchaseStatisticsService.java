package com.peng.tingshu.album.service;

import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.vo.user.UserPaidRecordVo;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PurchaseStatisticsService {
    private final JdbcTemplate jdbc;

    public PurchaseStatisticsService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(rollbackFor = Exception.class)
    public Long record(UserPaidRecordVo record) {
        if ("1003".equals(record.getItemType())) {
            return 0L;
        }
        Long itemId = record.getItemIdList().get(0);
        Long albumId = "1001".equals(record.getItemType()) ? itemId
                : jdbc.queryForObject("SELECT album_id FROM track_info WHERE id=?", Long.class, itemId);
        if (albumId == null || jdbc.queryForList("SELECT id FROM album_info WHERE id=? FOR UPDATE", albumId).isEmpty()) {
            throw new GuiguException(404, "专辑不存在");
        }
        if (jdbc.queryForList("SELECT order_no FROM album_purchase_event WHERE order_no=?", record.getOrderNo()).isEmpty()) {
            jdbc.update("INSERT INTO album_purchase_event(order_no,album_id,quantity) VALUES (?,?,?)", record.getOrderNo(), albumId, record.getItemIdList().size());
            if (jdbc.update("UPDATE album_stat SET stat_num=stat_num+? WHERE album_id=? AND stat_type='0403' AND is_deleted=0", record.getItemIdList().size(), albumId) != 1) {
                throw new GuiguException(409, "专辑购买统计异常");
            }
        }
        return albumId;
    }
}
