package com.peng.tingshu.common.login.aspect;

import com.alibaba.fastjson.JSONObject;
import com.peng.tingshu.common.constant.PublicConstant;
import com.peng.tingshu.common.constant.RedisConstant;
import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.common.login.annotation.TingshuLogin;
import com.peng.tingshu.common.result.ResultCodeEnum;
import com.peng.tingshu.common.util.AuthContextHolder;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.*;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.jwt.Jwt;
import org.springframework.security.jwt.JwtHelper;
import org.springframework.security.jwt.crypto.sign.RsaVerifier;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.lang.reflect.Method;
import java.util.Map;

/**
 * @author love_ovo
 * @ClassName LoginAspect.java
 * @createTime 2025年06月04日 20:53:00
 */
@Slf4j
@Aspect
@Component
public class LoginAspect {

    @Autowired
    private StringRedisTemplate redisTemplate;
    /*
    定义切面逻辑（判断请求的资源是否登录如果登录直接访问这个资源反之去登录）
    切入点表达式有9种

    通知类型：5种
    1.前置通知：
    特点：切面逻辑在执行目标方法之前执行到。
    用法：@Before

    2.返回通知（肯定获取不到执行目标方法期间出现异常对象但是可以拿到执行完目标方法的结果）
    特点：切面逻辑在执行完目标方法之后（执行目标方法期间不会出现异常）来执行到
    用法：@AfterReturning

    3.后置通知：（不能捕获到执行目标方法期间出现的异常对象）
    特点：切面逻辑在执行完目标方法之后（执行目标方法期间不管是否出现异常）来执行到
    用法：@After

    4.异常通知：（可以捕获到了执行目标方法期间出现的异常对象,获取不到目标方法的结果）
    特点：切面逻辑在执行完目标方法之后（执行目标方法期间不管是否出现异常）来执行到
    用法：@AfterThrowing

    5.环绕通知：（结果和异常都可以拿到，利用ProceedingJoinPoint类 来取）
    特点：目标方法执行前后以及执行目标方法期间是否出现异常都会执行切面逻辑
    用法：@Around
    */

    @Around(value = "@annotation(com.peng.tingshu.common.login.annotation.TingshuLogin)")
    public Object loginCheck(ProceedingJoinPoint pjp) throws Throwable {
        // 1.获取请求中的令牌
        String jsonWebToken = getJsonWebToken();

        // 2.获取目标方法的注解以及属性值
        Boolean isLogin = getMethodLoginAnnotationValue(pjp);
        if (!isLogin) {   // 不一定要登录
            // 如果你要登录了也即带了token  那么也要把用户id传过来
            if (StringUtils.isEmpty(jsonWebToken)) {
                return pjp.proceed();
            }
        }

        // 3. 判断是否携带了令牌（如果携带令牌还将载荷中的数据获取到）
        Long userId = checkTokenAndGetUserId(jsonWebToken);

        // 4. 将认证中心获取到的userId放到ThreadLocal中
        AuthContextHolder.setUserId(userId);

        Object retVal;
        try{
            retVal = pjp.proceed();
        }finally {
            //解决内存泄漏问题
            AuthContextHolder.removeUserId();
            AuthContextHolder.removeOpenId();
        }
        //返回方法执行结果
        return retVal;
    }

    private Boolean getMethodLoginAnnotationValue(ProceedingJoinPoint pjp) {

        // 1.获取方法签名对象
        MethodSignature methodSignature = (MethodSignature) pjp.getSignature();

        // 2.获取方法对象
        Method method = methodSignature.getMethod();

        // 3.获取方法上的TingshuLogin注解对象
        TingshuLogin annotation = method.getAnnotation(TingshuLogin.class);

        // 4.获取注解对象的属性值
        boolean required = annotation.required();

        // 5.返回
        return required;
    }

    private Long checkTokenAndGetUserId(String token) {
        // 1.校验是否该请求中携带了token
        if(StringUtils.isEmpty(token)){
            log.info("token为空");
            throw new GuiguException(ResultCodeEnum.LOGIN_AUTH);
        }

        // 2.校验token是否被篡改过(通过公钥验签)
        Jwt jwt = JwtHelper.decodeAndVerify(token, new RsaVerifier(PublicConstant.PUBLIC_KEY));
        String claims = jwt.getClaims();
        Map map = JSONObject.parseObject(claims, Map.class);
        Object id = map.get("id");
        Object openid = map.get("openId");

        // 4.比对Redis中是否存在jsonWebToken
        String accessTokenKey = RedisConstant.USER_LOGIN_KEY_PREFIX + openid;
        String accessTokenFromRedis = redisTemplate.opsForValue().get(accessTokenKey);
        String refreshTokenKey = RedisConstant.USER_LOGIN_REFRESH_KEY_PREFIX + openid;
        String jsonWebTokenFromRedis = redisTemplate.opsForValue().get(refreshTokenKey);
        if((StringUtils.isEmpty(accessTokenFromRedis) || !accessTokenFromRedis.equals(token))
        && ((StringUtils.isEmpty(jsonWebTokenFromRedis) || !jsonWebTokenFromRedis.equals(token)))){
            throw new GuiguException(401, "accessToken已过期");
        }

        // 将 openid 存入 ThreadLocal
        AuthContextHolder.setOpenId(openid.toString());

        return Long.parseLong(id.toString());
    }

    private static String getJsonWebToken() {
        log.info("获取token");
        //1. 获取用户的身份信息
        //1.1 获取目标请求属性对象
        ServletRequestAttributes requestAttributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        //1.2 获取请求对象
        HttpServletRequest request = requestAttributes.getRequest();
        //1.3获取请求头中的token
        String token = request.getHeader("token");
        log.info("token:{}",token);
        return token;
    }
}
