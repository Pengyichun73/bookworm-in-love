package com.peng.tingshu.user.service;

import com.peng.tingshu.vo.user.UserPaidRecordVo;

/**
 * @author love_ovo
 * @ClassName MqOpsService.java
 * @createTime 2025年07月08日 22:59:00
 */
public interface MqOpsService {
    void listenUserPiedRecord(UserPaidRecordVo userPaidRecordVo);
}
