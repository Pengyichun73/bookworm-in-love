package com.peng.tingshu.vo.user;

import java.util.List;

public record CreatorPageVo(List<PublicCreatorVo> records, long total, int current, int size, long pages) {}
