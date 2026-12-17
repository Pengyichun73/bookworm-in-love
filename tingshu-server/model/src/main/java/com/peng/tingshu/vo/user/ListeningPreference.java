package com.peng.tingshu.vo.user;

import java.util.List;

public record ListeningPreference(int windowDays, int examined, int publicCount,
                                  List<Item> albumsWithMultipleTracks, List<Item> recentTracks) {
    public ListeningPreference {
        albumsWithMultipleTracks = albumsWithMultipleTracks == null ? List.of() : List.copyOf(albumsWithMultipleTracks);
        recentTracks = recentTracks == null ? List.of() : List.copyOf(recentTracks);
    }

    public record Item(long id, Long albumId, String title, String albumTitle, int count, String path) { }
}
