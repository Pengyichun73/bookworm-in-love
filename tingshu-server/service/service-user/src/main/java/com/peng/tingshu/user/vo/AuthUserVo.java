package com.peng.tingshu.user.vo;

import lombok.Data;

import java.util.Date;
import java.util.List;

@Data
public class AuthUserVo {
    private Long id;
    private String username;
    private String phoneMasked;
    private String nickname;
    private String avatarUrl;
    private String heroBgUrl;
    private String heroBgType;
    private String intro;
    private Integer isVip;
    private Date vipExpireTime;
    private Boolean hasPassword;
    private List<String> boundProviders;
    private List<String> roles;
}
