package com.peng.tingshu.es.demo;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;

/**
 * @author love_ovo
 * @ClassName EsDemoApplication.java
 * @createTime 2025年07月02日 23:40:00
 */
@SpringBootApplication(exclude = DataSourceAutoConfiguration.class)
public class EsDemoApplication {
    public static void main(String[] args) {
        SpringApplication.run(EsDemoApplication.class,args);
    }
}
