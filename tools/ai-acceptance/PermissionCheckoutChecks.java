import com.alibaba.fastjson.JSONObject;
import com.peng.tingshu.album.service.ContentPermissionService;
import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.common.util.AuthContextHolder;
import com.peng.tingshu.order.service.BalanceCheckoutService;
import com.peng.tingshu.user.client.UserInfoFeignClient;
import com.peng.tingshu.vo.order.OrderInfoVo;
import org.springframework.jdbc.core.JdbcTemplate;

import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class PermissionCheckoutChecks {
    private static int passed;
    private static boolean admin;
    private static boolean unavailable;

    private static void check(boolean valid, String label) {
        if (!valid) throw new AssertionError(label);
        passed++;
    }

    private static void rejects(Runnable operation, int code, String label) {
        try { operation.run(); throw new AssertionError(label); }
        catch (GuiguException failure) { check(failure.getCode() == code, label); }
    }

    private static final class CheckoutJdbc extends JdbcTemplate {
        private final Map<String, Object> row = new HashMap<>();
        private boolean missing;
        private int writes;
        @Override public List<Map<String, Object>> queryForList(String sql, Object... values) {
            if (!sql.contains("user_id=?")) throw new AssertionError("missing account scope");
            if (sql.contains("balance_checkout_user")) return List.of();
            check(values.length == 2 && values[1].equals(71L), "quote scoped to authenticated user");
            return missing ? List.of() : List.of(row);
        }
        @Override public int update(String sql, Object... values) { writes++; throw new AssertionError("unexpected money write"); }
    }

    public static void main(String[] args) {
        UserInfoFeignClient users = (UserInfoFeignClient) Proxy.newProxyInstance(UserInfoFeignClient.class.getClassLoader(),
                new Class<?>[]{UserInfoFeignClient.class}, (proxy, method, values) -> {
                    if (!method.getName().equals("isContentAdmin")) throw new AssertionError("unexpected permission RPC");
                    return unavailable ? Result.fail() : Result.ok(admin);
                });
        var permissions = new ContentPermissionService(users, null);
        try {
            AuthContextHolder.removeUserId();
            rejects(() -> permissions.requireOwnerOrAdmin(71L), 208, "anonymous denied");
            AuthContextHolder.setUserId(71L);
            permissions.requireOwnerOrAdmin(71L); check(true, "uploader manages own content");
            rejects(() -> permissions.requireOwnerOrAdmin(72L), 403, "ordinary and certified non-admin cannot manage others");
            admin = true;
            permissions.requireOwnerOrAdmin(72L); check(true, "content super admin allowed");
            admin = false; unavailable = true;
            rejects(() -> permissions.requireOwnerOrAdmin(72L), 503, "permission RPC failure closes access");
        } finally { AuthContextHolder.removeUserId(); }
        var jdbc = new CheckoutJdbc();
        var checkout = new BalanceCheckoutService(jdbc, null, null, null, null);
        OrderInfoVo quote = new OrderInfoVo();
        quote.setTradeNo("isolated-quote"); quote.setSign("isolated-sign"); quote.setItemType("1001");
        quote.setTimestamp(1L); quote.setOriginalAmount(BigDecimal.TEN); quote.setDerateAmount(BigDecimal.ZERO);
        quote.setOrderAmount(BigDecimal.TEN); quote.setOrderDetailVoList(List.of());
        quote.setPayWay("1103");
        jdbc.row.put("quote_json", JSONObject.toJSONString(quote)); jdbc.row.put("valid", 1);
        jdbc.row.put("order_no", "isolated-order"); jdbc.row.put("fulfilled", 1);
        OrderInfoVo request = JSONObject.parseObject(JSONObject.toJSONString(quote), OrderInfoVo.class);
        request.setPayWay("1101");
        rejects(() -> checkout.submit(request, 71L), 400, "unsupported payment rejected before writes");
        request.setPayWay("1103"); jdbc.missing = true;
        rejects(() -> checkout.submit(request, 71L), 403, "missing or foreign quote denied");
        jdbc.missing = false; request.setSign("changed");
        rejects(() -> checkout.submit(request, 71L), 400, "tampered signature rejected");
        request.setSign(quote.getSign()); request.setOrderAmount(BigDecimal.ONE);
        rejects(() -> checkout.submit(request, 71L), 400, "tampered payable rejected");
        request.setOrderAmount(BigDecimal.TEN);
        check("isolated-order".equals(checkout.submit(request, 71L).get("orderNo")), "duplicate completed quote idempotent");
        jdbc.row.put("order_no", null); jdbc.row.put("valid", 0);
        rejects(() -> checkout.submit(request, 71L), 400, "expired quote rejected");
        check(jdbc.writes == 0, "no funds or database writes");
        System.out.println(passed + " permission/checkout checks passed; isolated substitutes, no transactions performed");
    }
}
