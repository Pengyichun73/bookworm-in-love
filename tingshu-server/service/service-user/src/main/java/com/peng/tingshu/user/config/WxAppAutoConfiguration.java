package com.peng.tingshu.user.config;

import cn.binarywang.wx.miniapp.api.WxMaService;
import cn.binarywang.wx.miniapp.api.impl.WxMaServiceImpl;
import cn.binarywang.wx.miniapp.config.WxMaConfig;
import cn.binarywang.wx.miniapp.config.impl.WxMaDefaultConfigImpl;
import com.peng.tingshu.user.config.properties.WxAutoProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.security.jwt.crypto.sign.RsaSigner;
import org.springframework.security.rsa.crypto.KeyStoreKeyFactory;

import java.security.KeyPair;
import java.security.PrivateKey;
import java.security.interfaces.RSAPrivateKey;

/**
 * @author love_ovo
 * @ClassName WxAppAutoConfiguration.java
 * @createTime 2025年06月04日 17:05:00
 */
@Configuration //微信的自动配置类
@EnableConfigurationProperties(WxAutoProperties.class)
public class WxAppAutoConfiguration {

    @Autowired
    private WxAutoProperties wxAutoProperties;

    @Bean
    public WxMaService wxMaService(){
        System.out.println(wxAutoProperties.getAppId());
        //1.创建WxMaService接口的对象出来
        WxMaService wxMaService = new WxMaServiceImpl();
        //2.创建一个微信配置对象
        WxMaDefaultConfigImpl wxMaDefaultConfig = new WxMaDefaultConfigImpl();
        wxMaDefaultConfig.setAppid(wxAutoProperties.getAppId());
        wxMaDefaultConfig.setSecret(wxAutoProperties.getAppSecret());
        //3.将配置对象放到WxMaService接口的对象中
        wxMaService.setWxMaConfig(wxMaDefaultConfig);
        return wxMaService;
    }

    @Bean
    public RsaSigner rsaSigner(){
        //1.读取tingshu.jks证书
        ClassPathResource classPathResource = new ClassPathResource("tingshu.jks");
        //2.创建一个工厂对象
        KeyStoreKeyFactory keyStoreKeyFactory = new KeyStoreKeyFactory(classPathResource, "tingshu".toCharArray());
        //3.从工厂中读取公钥和私钥
        KeyPair keyPair = keyStoreKeyFactory.getKeyPair("tingshu","tingshu".toCharArray());
        //4.获取公钥

        //5.获取私钥
        RSAPrivateKey privateKey = (RSAPrivateKey)keyPair.getPrivate();

        RsaSigner rsaSigner = new RsaSigner(privateKey);
        return rsaSigner;
    }
}
