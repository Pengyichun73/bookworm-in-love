package com.peng.tingshu.common.login.service;

import com.alibaba.fastjson.JSONObject;
import com.peng.tingshu.common.constant.PublicConstant;
import com.peng.tingshu.common.constant.RedisConstant;
import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.common.result.ResultCodeEnum;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.jwt.Jwt;
import org.springframework.security.jwt.JwtHelper;
import org.springframework.security.jwt.crypto.sign.RsaVerifier;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.Map;

/**
 * 令牌校验，供 HTTP 切面与 WebSocket 握手共用。
 */
@Slf4j
@Component
public class LoginTokenVerifier {

    @Autowired
    private StringRedisTemplate redisTemplate;

    public LoginUser verify(String token) {
        if (StringUtils.isEmpty(token)) {
            throw new GuiguException(ResultCodeEnum.LOGIN_AUTH);
        }

        Jwt jwt = JwtHelper.decodeAndVerify(token, new RsaVerifier(PublicConstant.PUBLIC_KEY));
        Map claims = JSONObject.parseObject(jwt.getClaims(), Map.class);
        Object id = claims.get("id");
        Object openId = claims.get("openId");
        if (id == null || openId == null) {
            throw new GuiguException(ResultCodeEnum.LOGIN_AUTH);
        }

        String accessTokenKey = RedisConstant.USER_LOGIN_KEY_PREFIX + openId;
        String accessTokenFromRedis = redisTemplate.opsForValue().get(accessTokenKey);
        String refreshTokenKey = RedisConstant.USER_LOGIN_REFRESH_KEY_PREFIX + openId;
        String refreshTokenFromRedis = redisTemplate.opsForValue().get(refreshTokenKey);
        boolean accessMatched = !StringUtils.isEmpty(accessTokenFromRedis) && accessTokenFromRedis.equals(token);
        boolean refreshMatched = !StringUtils.isEmpty(refreshTokenFromRedis) && refreshTokenFromRedis.equals(token);
        if (!accessMatched && !refreshMatched) {
            throw new GuiguException(401, "accessToken已过期");
        }

        return new LoginUser(Long.parseLong(id.toString()), openId.toString());
    }

    @Getter
    public static class LoginUser {
        private final Long userId;
        private final String openId;

        public LoginUser(Long userId, String openId) {
            this.userId = userId;
            this.openId = openId;
        }
    }
}
