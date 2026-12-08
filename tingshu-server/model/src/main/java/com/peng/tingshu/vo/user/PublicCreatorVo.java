package com.peng.tingshu.vo.user;

public record PublicCreatorVo(Long id, String nickname, String avatarUrl, String intro,
                              long albumCount, long trackCount, long playCount, String heroBgUrl, String heroBgType) {}
