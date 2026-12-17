package com.peng.tingshu.vo.user;

import java.util.List;

public record OfficialPlaylist(
        String kind,
        String title,
        String basis,
        String explanation,
        Long category3Id,
        String categoryName,
        String periodKey,
        String generatedAt,
        boolean refreshed,
        boolean refreshAvailable,
        int examinedListens,
        List<Track> tracks
) {
    public OfficialPlaylist {
        tracks = tracks == null ? List.of() : List.copyOf(tracks);
    }

    public record Track(
            int rank,
            long trackId,
            long albumId,
            String title,
            String albumTitle,
            String coverUrl,
            String categoryName,
            String reason,
            String path
    ) { }

    public record StyleOption(long category3Id, String name, String category1Name, int publicTrackCount) { }
}
