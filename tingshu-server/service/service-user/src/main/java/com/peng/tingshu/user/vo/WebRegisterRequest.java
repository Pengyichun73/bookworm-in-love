package com.peng.tingshu.user.vo;

import lombok.Data;

@Data
public class WebRegisterRequest {
    private String turnstileToken;
    private String account;
    private String password;
    private String confirmPassword;
    private String nickname;
}
