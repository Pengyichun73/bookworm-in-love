package com.peng.tingshu.common.login.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * @author love_ovo
 * @ClassName TingshuLogin.java
 * @createTime 2025年06月04日 20:54:00
 */
@Target(ElementType.METHOD) // 注解作用在方法上
@Retention(RetentionPolicy.RUNTIME) // 注解保留到运行时
public @interface TingshuLogin {
    boolean required() default true;
}
