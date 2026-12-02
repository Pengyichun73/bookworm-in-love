package org.peng.cache;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;

/**
 * @author love_ovo
 * @ClassName CacheStarterApplication.java
 * @createTime 2025年07月14日 15:40:00
 */

@SpringBootApplication
public class CacheStarterApplication {
    public static void main(String[] args) {
        SpringApplication.run(CacheStarterApplication.class, args);
    }
}
