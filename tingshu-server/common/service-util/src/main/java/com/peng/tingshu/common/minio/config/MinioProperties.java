package com.peng.tingshu.common.minio.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "minio") //读取节点
@Data
public class MinioProperties {

    private String endpointUrl;
    private String publicBaseUrl;
    private String accessKey;
    private String secretKey;
    private String bucketName;

    public String getObjectBaseUrl() {
        String baseUrl = publicBaseUrl == null || publicBaseUrl.isBlank() ? endpointUrl : publicBaseUrl;
        return baseUrl.replaceAll("/+$", "");
    }
}
