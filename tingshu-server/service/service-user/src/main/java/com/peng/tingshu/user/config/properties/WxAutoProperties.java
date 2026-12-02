package com.peng.tingshu.user.config.properties;

import lombok.Data;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * @author love_ovo
 * @ClassName WxAutoProperties.java
 * @createTime 2025年06月04日 17:41:00
 */
//完成配置文件中的配置信息
@Data
@Component
@ConfigurationProperties(prefix = "wx.login") //只要配置的元素名和属性名一致，就可以直接注入
public class WxAutoProperties {
    private String appId;
    private String appSecret;
}
