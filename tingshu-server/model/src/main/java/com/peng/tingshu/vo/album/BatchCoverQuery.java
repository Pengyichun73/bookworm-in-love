package com.peng.tingshu.vo.album;

import java.util.List;

public record BatchCoverQuery(List<Long> albumIds, List<Long> trackIds) {}
