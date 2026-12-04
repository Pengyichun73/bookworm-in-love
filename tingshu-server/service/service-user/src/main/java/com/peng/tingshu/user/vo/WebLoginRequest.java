package com.peng.tingshu.user.vo;

import lombok.Data;

@Data
public class WebLoginRequest {
    private String turnstileToken;
    private String account;
    private String password;
}
