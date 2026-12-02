package com.peng.tingshu.user.vo;

import lombok.Data;

@Data
public class OAuthCallbackRequest {
    private String code;
    private String state;
}
