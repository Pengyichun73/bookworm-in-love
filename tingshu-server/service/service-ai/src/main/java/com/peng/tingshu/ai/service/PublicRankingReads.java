package com.peng.tingshu.ai.service;

import com.peng.tingshu.album.client.AssistantFeignClient;
import com.peng.tingshu.search.client.RankingFeignClient;
import com.peng.tingshu.vo.album.CatalogCategory;
import org.springframework.stereotype.Service;
import java.time.Instant;
import java.util.List;

@Service
public final class PublicRankingReads {
    private final AssistantFeignClient categories;
    private final RankingFeignClient rankings;
    private final PublicReadSingleflight shared;

    public PublicRankingReads(AssistantFeignClient categories, RankingFeignClient rankings, PublicReadSingleflight shared) {
        this.categories = categories;
        this.rankings = rankings;
        this.shared = shared;
    }

    public List<CatalogCategory> categories() {
        return shared.read(key("categories", "current"), () -> {
            var result = categories.categories();
            if (result == null || !Integer.valueOf(200).equals(result.getCode()) || result.getData() == null) {
                throw new IllegalStateException("Public categories unavailable");
            }
            return List.copyOf(result.getData());
        });
    }

    public Snapshot ranking(Long categoryId, String dimension) {
        if (categoryId == null || categoryId <= 0 || !java.util.Set.of("playStatNum", "hotScore", "subscribeStatNum", "buyStatNum", "commentStatNum").contains(dimension)) {
            throw new IllegalArgumentException("Invalid public ranking parameters");
        }
        return shared.read(key("ranking", categoryId + ":" + dimension + ":current"), () -> {
            var result = rankings.ranking(categoryId, dimension);
            if (result == null || !Integer.valueOf(200).equals(result.getCode()) || result.getData() == null) {
                throw new IllegalStateException("Public ranking unavailable");
            }
            var rows = result.getData().stream().map(album -> new Row(album.getId(), album.getAlbumTitle(), album.getAnnouncerName(),
                    album.getIncludeTrackCount(), switch (dimension) {
                        case "playStatNum" -> album.getPlayStatNum();
                        case "subscribeStatNum" -> album.getSubscribeStatNum();
                        case "buyStatNum" -> album.getBuyStatNum();
                        case "commentStatNum" -> album.getCommentStatNum();
                        default -> null;
                    })).toList();
            return new Snapshot(rows, Instant.now().toString());
        });
    }

    private PublicReadSingleflight.Key key(String operation, String parameters) {
        return new PublicReadSingleflight.Key(operation, parameters, "global-public", "public-ranking-inflight-v1");
    }

    public record Row(Long id, String title, String creator, Integer trackCount, Integer value) { }
    public record Snapshot(List<Row> rows, String retrievedAt) { }
}
