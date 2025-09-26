package com.peng.tingshu.user.strategy;

import com.peng.tingshu.vo.user.UserPaidRecordVo;

/**
 * @author love_ovo
 * @ClassName ProcessPaidRecord.java
 * @createTime 2025年08月03日 22:13:00
 */
public interface ProcessPaidRecord {
    /**
     * 对于不同付款项类型的流水处理方法
     */
    void processDiffItemTypePaidRecord(UserPaidRecordVo userPaidRecordVo);
}
