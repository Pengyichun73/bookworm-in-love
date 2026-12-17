package com.peng.tingshu.user.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.security.jwt.crypto.sign.RsaSigner;
import org.springframework.security.rsa.crypto.KeyStoreKeyFactory;
import org.springframework.util.StringUtils;
import com.peng.tingshu.user.config.properties.McpOAuthProperties;
import com.peng.tingshu.user.config.properties.WebOAuthProperties;

import java.security.KeyPair;
import java.security.interfaces.RSAPrivateKey;

@Configuration
@EnableConfigurationProperties({WebOAuthProperties.class, McpOAuthProperties.class})
public class WxAppAutoConfiguration {

    @Value("${AUTH_JKS_PATH:}")
    private String jksPath;

    @Value("${AUTH_JKS_PASSWORD:tingshu}")
    private String jksPassword;

    @Value("${AUTH_JKS_ALIAS:tingshu}")
    private String jksAlias;

    @Bean
    public RsaSigner rsaSigner(){
        Resource resource = StringUtils.hasText(jksPath)
                ? new FileSystemResource(jksPath)
                : new ClassPathResource("tingshu.jks");
        char[] secret = jksPassword.toCharArray();
        KeyStoreKeyFactory keyStoreKeyFactory = new KeyStoreKeyFactory(resource, secret);
        KeyPair keyPair = keyStoreKeyFactory.getKeyPair(jksAlias, secret);
        RSAPrivateKey privateKey = (RSAPrivateKey) keyPair.getPrivate();
        return new RsaSigner(privateKey);
    }
}
