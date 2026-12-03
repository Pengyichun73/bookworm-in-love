package com.peng.tingshu.common.util;

import com.peng.tingshu.common.result.Result;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

import java.io.IOException;

public class ResponseUtil {
    private static final org.slf4j.Logger logger = org.slf4j.LoggerFactory.getLogger(ResponseUtil.class);

    public static void out(HttpServletResponse response, Result r) {
        ObjectMapper mapper = new ObjectMapper();
        response.setStatus(HttpStatus.OK.value());
        response.setContentType(MediaType.APPLICATION_JSON_UTF8_VALUE);
        try {
            mapper.writeValue(response.getWriter(), r);
        } catch (IOException e) {
            logger.warn("响应写入失败，异常类型={}", e.getClass().getSimpleName());
        }
    }
}
