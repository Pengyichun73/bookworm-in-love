package com.peng.tingshu.common.login.aspect;

import com.peng.tingshu.common.login.annotation.TingshuLogin;
import com.peng.tingshu.common.login.service.LoginTokenVerifier;
import com.peng.tingshu.common.util.AuthContextHolder;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.*;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.lang.reflect.Method;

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
    private LoginTokenVerifier loginTokenVerifier;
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
        LoginTokenVerifier.LoginUser loginUser = loginTokenVerifier.verify(jsonWebToken);
        Long userId = loginUser.getUserId();
        AuthContextHolder.setOpenId(loginUser.getOpenId());

        // 4. 将认证中心获取到的userId放到ThreadLocal中
        AuthContextHolder.setUserId(userId);
        String previousUserId = org.slf4j.MDC.get("userId");
        org.slf4j.MDC.put("userId", userId.toString());
        jakarta.servlet.http.HttpServletRequest authenticatedRequest =
                ((ServletRequestAttributes) RequestContextHolder.currentRequestAttributes()).getRequest();
        authenticatedRequest.setAttribute("trace.userId", userId.toString());

        Object retVal;
        try{
            retVal = pjp.proceed();
        }finally {
            //解决内存泄漏问题
            AuthContextHolder.removeUserId();
            AuthContextHolder.removeOpenId();
            if (previousUserId == null) org.slf4j.MDC.remove("userId");
            else org.slf4j.MDC.put("userId", previousUserId);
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

    private static String getJsonWebToken() {
        //1. 获取用户的身份信息
        //1.1 获取目标请求属性对象
        ServletRequestAttributes requestAttributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        //1.2 获取请求对象
        HttpServletRequest request = requestAttributes.getRequest();
        //1.3获取请求头中的token
        String token = request.getHeader("token");
        return token;
    }
}
