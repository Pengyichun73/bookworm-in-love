package com.peng.tingshu.ai.vo;

import java.util.List;

public record RankingSnapshot(Long categoryId, String categoryName, String dimension, String dimensionLabel,
                              String retrievedAt, boolean defaultCategory, int fetchedCount, List<Entry> entries) {
    public record Entry(int rank, Long albumId, String title, String creator, Integer trackCount, Integer value, String path) { }
}
