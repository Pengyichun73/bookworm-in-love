package com.peng.tingshu.account.service;

import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.user.client.UserInfoFeignClient;
import com.peng.tingshu.vo.account.AccountLockVo;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@Service
public class BalancePaymentService {
    private final JdbcTemplate jdbc;
    private final UserInfoFeignClient users;
    private final UserAccountService accounts;

    public BalancePaymentService(JdbcTemplate jdbc, UserInfoFeignClient users, UserAccountService accounts) {
        this.jdbc = jdbc;
        this.users = users;
        this.accounts = accounts;
    }

    public Map<String, Object> summary(Long userId) {
        return Map.of("availableAmount", accounts.getAvailableAmount(userId), "unlimited", unlimited(userId));
    }

    private boolean unlimited(Long userId) {
        Result<Boolean> result = users.isContentAdmin(userId);
        if (result == null || !Integer.valueOf(200).equals(result.getCode()) || result.getData() == null) {
            throw new GuiguException(503, "账户资格校验暂不可用");
        }
        return Boolean.TRUE.equals(result.getData());
    }

    @Transactional(rollbackFor = Exception.class)
    @com.peng.tingshu.common.trace.AuditLog(action = "BALANCE_PAY", resourceType = "order", resourceId = "#p0.orderNo", actorId = "#p0.userId", amount = "#p0.amount")
    public void pay(AccountLockVo request) {
        if (request.getUserId() == null || request.getOrderNo() == null || request.getAmount() == null
                || request.getAmount().signum() <= 0 || request.getAmount().scale() > 2) {
            throw new GuiguException(400, "余额支付参数无效");
        }
        List<Map<String, Object>> account = jdbc.queryForList(
                "SELECT id FROM user_account WHERE user_id=? AND is_deleted=0 FOR UPDATE", request.getUserId());
        if (account.size() != 1) {
            throw new GuiguException(503, "账户尚未初始化");
        }
        List<Map<String, Object>> payments = jdbc.queryForList("SELECT user_id,amount FROM balance_payment WHERE order_no=?", request.getOrderNo());
        if (!payments.isEmpty()) {
            Map<String, Object> previous = payments.get(0);
            if (((Number) previous.get("user_id")).longValue() != request.getUserId()
                    || ((BigDecimal) previous.get("amount")).compareTo(request.getAmount()) != 0) {
                throw new GuiguException(409, "支付订单不一致");
            }
            return;
        }
        boolean unlimited = unlimited(request.getUserId());
        int changed = unlimited
                ? jdbc.update("UPDATE user_account SET total_pay_amount=total_pay_amount+? WHERE user_id=? AND is_deleted=0", request.getAmount(), request.getUserId())
                : jdbc.update("UPDATE user_account SET total_amount=total_amount-?,available_amount=available_amount-?,total_pay_amount=total_pay_amount+? WHERE user_id=? AND is_deleted=0 AND available_amount>=?",
                    request.getAmount(), request.getAmount(), request.getAmount(), request.getUserId(), request.getAmount());
        if (changed != 1) {
            throw new GuiguException(409, "账户余额不足");
        }
        jdbc.update("INSERT INTO balance_payment(order_no,user_id,amount,unlimited) VALUES (?,?,?,?)",
                request.getOrderNo(), request.getUserId(), request.getAmount(), unlimited);
        accounts.log(request.getUserId(), request.getAmount(),
                (unlimited ? "超管测试额度消费：" : "消费：") + request.getContent(), request.getOrderNo(), "1204");
    }
}
