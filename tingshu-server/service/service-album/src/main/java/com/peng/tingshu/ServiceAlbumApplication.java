package com.peng.tingshu;

import com.peng.tingshu.common.minio.annotation.EnableMinioManagement;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.EnableAspectJAutoProxy;

@SpringBootApplication
@EnableFeignClients
@EnableMinioManagement
// 启用Spring AOP自动代理功能
// exposeProxy = true 表示暴露代理对象到AopContext
// 允许通过AopContext.currentProxy()获取当前代理对象
// 主要用于解决同类方法自调用时事务/切面失效的问题
@EnableAspectJAutoProxy(exposeProxy = true)
public class ServiceAlbumApplication {

    public static void main(String[] args) {
        SpringApplication.run(ServiceAlbumApplication.class, args);
    }

}
