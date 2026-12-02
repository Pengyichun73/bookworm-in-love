package com.peng.tingshu.account.service;

/**
 * Author:huzhongkui
 * Date: 2025-03-12 星期三 09:55:12
 * Description:
 */
public interface MqOpsService {

    /**
     * 用户账户初始化
     *
     * @param content
     */
    void userAccountRegister(String content);

    void listenUserAccountMinus(String orderNo);

    void listenUserAccountUnlock(String orderNo);

    void userAccountOpsRecharge(long l, String orderNo);
}
