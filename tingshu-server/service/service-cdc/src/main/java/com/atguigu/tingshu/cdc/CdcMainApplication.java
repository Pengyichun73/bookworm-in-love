package com.atguigu.tingshu.cdc;

//import com.peng.tingshu.common.rabbit.service.RabbitService;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

@SpringBootApplication
//@Import(RabbitService.class)
public class CdcMainApplication {
    public static void main(String[] args) {
        SpringApplication.run(CdcMainApplication.class, args);
    }
}
