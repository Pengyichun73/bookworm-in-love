package com.peng.tingshu.vo.album;

import java.util.Map;

public record BatchCoverResult(Map<Long, String> albumCovers, Map<Long, TrackCover> trackCovers) {
    public record TrackCover(long albumId, String coverUrl, boolean inherited) {}
}
