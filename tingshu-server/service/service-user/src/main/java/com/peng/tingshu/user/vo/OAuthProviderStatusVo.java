package com.peng.tingshu.user.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class OAuthProviderStatusVo {
    private String provider;
    private String name;
    private boolean configured;
    private String hint;
}
