package com.peng.tingshu.payment.config;

import com.wechat.pay.java.core.RSAAutoCertificateConfig;
import lombok.Data;
import com.peng.tingshu.common.execption.GuiguException;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

@Configuration
@ConfigurationProperties(prefix="wechat.v3pay") //读取节点
@Data
public class WxPayV3Config {

    private boolean enabled;
    private volatile RSAAutoCertificateConfig sdkConfig;
    private String appid;
    /** 商户号 */
    public String merchantId;
    /** 商户API私钥路径 */
    public String privateKeyPath;
    /** 商户证书序列号 */
    public String merchantSerialNumber;
    /** 商户APIV3密钥 */
    public String apiV3key;
    /** 回调地址 */
    private String notifyUrl;

    public RSAAutoCertificateConfig getConfig(){
        if (!enabled || !StringUtils.hasText(appid) || !StringUtils.hasText(merchantId)
                || !StringUtils.hasText(privateKeyPath) || !StringUtils.hasText(merchantSerialNumber)
                || !StringUtils.hasText(apiV3key) || !StringUtils.hasText(notifyUrl)) {
            throw new GuiguException(503, "微信支付暂未启用或商户配置不完整");
        }
        if (sdkConfig == null) {
            synchronized (this) {
                if (sdkConfig == null) {
                    sdkConfig = new RSAAutoCertificateConfig.Builder()
                            .merchantId(merchantId)
                            .privateKeyFromPath(privateKeyPath)
                            .merchantSerialNumber(merchantSerialNumber)
                            .apiV3Key(apiV3key)
                            .build();
                }
            }
        }
        return sdkConfig;
    }

}
