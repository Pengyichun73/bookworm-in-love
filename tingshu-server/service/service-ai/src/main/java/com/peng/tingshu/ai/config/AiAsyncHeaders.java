package com.peng.tingshu.ai.config;

import com.peng.tingshu.ai.service.AiExecution;
import feign.RequestInterceptor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AiAsyncHeaders {
    @Bean
    public RequestInterceptor aiAsyncToken() {
        return request -> {
            AiExecution execution = AiExecution.current();
            if (execution != null && execution.token() != null && !execution.token().isBlank()) request.header("token", execution.token());
        };
    }
}
