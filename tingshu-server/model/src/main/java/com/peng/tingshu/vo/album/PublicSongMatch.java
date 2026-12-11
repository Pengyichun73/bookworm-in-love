package com.peng.tingshu.vo.album;

public record PublicSongMatch(long trackId, long albumId, String title, String performer, long total,
                              Long revisionId, Long startMs, Long endMs) {}
