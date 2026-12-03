package com.peng.tingshu.album.config;


import com.peng.tingshu.common.execption.GuiguException;
import lombok.Data;
import lombok.ToString;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConfigurationProperties(prefix="vod") //读取节点
@Data
@ToString(exclude = {"secretId", "secretKey", "environment"})
public class VodConstantProperties {

    @Autowired
    private Environment environment;

    private String appId;
    private String secretId;
    private String secretKey;
    //https://cloud.tencent.com/document/api/266/31756#.E5.9C.B0.E5.9F.9F.E5.88.97.E8.A1.A8
    private String region;
    private String procedure;
    private String tempPath;
    private String playKey;

    private String bucketPrivate;
    private String callbackUrl;

    public String getSecretId() {
        String canonical = environment == null ? null : environment.getProperty("VOD_SECRET_ID");
        return canonical == null ? secretId : canonical;
    }

    public String getSecretKey() {
        String canonical = environment == null ? null : environment.getProperty("VOD_SECRET_KEY");
        return canonical == null ? secretKey : canonical;
    }

    public Long requireSubAppId() {
        try {
            Long subAppId = Long.valueOf(appId == null ? "" : appId.trim());
            if (subAppId <= 0) {
                throw new NumberFormatException();
            }
            return subAppId;
        } catch (NumberFormatException exception) {
            throw new GuiguException(503, "VOD 应用 ID 未配置或格式不正确");
        }
    }
}
