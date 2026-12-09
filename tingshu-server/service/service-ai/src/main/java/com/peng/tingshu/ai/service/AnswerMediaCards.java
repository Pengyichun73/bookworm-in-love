package com.peng.tingshu.ai.service;

import com.peng.tingshu.ai.vo.ChatResponse;
import com.peng.tingshu.ai.vo.MediaCardVo;
import com.peng.tingshu.ai.vo.MediaPatchVo;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class AnswerMediaCards {
    record Ref(String kind, long id) {
        static Ref from(MediaCardVo card) { return new Ref(card.kind(), card.id()); }
        String key() { return "media:cover:" + kind + ":" + id; }
        String path() { return "/" + kind + "/" + id; }
    }

    static List<MediaCardVo> extract(ChatResponse response) {
        Map<Ref, MediaCardVo> cards = new LinkedHashMap<>();
        if (response.getRanking() != null && response.getRanking().entries() != null) {
            var ranking = response.getRanking();
            for (var entry : ranking.entries()) {
                add(cards, "album", entry.albumId(), entry.path(), entry.title(), entry.creator(),
                        entry.value() == null ? null : ranking.dimensionLabel() + " " + entry.value());
            }
        }
        if (response.getBusinessEvidence() != null) {
            for (var item : response.getBusinessEvidence()) {
                if (item.path() == null || !("catalog".equals(item.source()) || "ranking".equals(item.source()))) continue;
                if (item.path().startsWith("/track/")) {
                    try {
                        add(cards, "track", Long.valueOf(item.path().substring(7)), item.path(), item.title(), null, null);
                    } catch (NumberFormatException ignored) {}
                } else {
                    add(cards, "album", item.albumId(), item.path(), item.title(), null, null);
                }
            }
        }
        if (response.getCitations() != null) {
            for (var citation : response.getCitations()) {
                String kind = citation.getSourceKind();
                Long id;
                if ("transcript".equals(kind) || kind == null && citation.getTrackId() != null) {
                    kind = "track";
                    id = citation.getTrackId() == null ? citation.getSourceId() : citation.getTrackId();
                    if (citation.getSourceId() != null && !citation.getSourceId().equals(id)) continue;
                } else if ("album".equals(kind)) id = citation.getSourceId();
                else continue;
                add(cards, kind, id, "/" + kind + "/" + id, citation.getTitle(), null, null);
            }
        }
        return List.copyOf(cards.values());
    }

    private static void add(Map<Ref, MediaCardVo> cards, String kind, Long id, String path, String title, String creator, String meta) {
        if (id == null || id <= 0 || title == null || title.isBlank() || cards.size() >= 50) return;
        Ref ref = new Ref(kind, id);
        if (ref.path().equals(path)) cards.putIfAbsent(ref, new MediaCardVo(kind, id, title, creator, meta, path, null, "loading"));
    }

    static List<MediaCardVo> merge(List<MediaCardVo> cards, Map<Ref, String> covers) {
        return cards.stream().map(card -> {
            String cover = covers.get(Ref.from(card));
            return new MediaCardVo(card.kind(), card.id(), card.title(), card.creator(), card.meta(), card.path(),
                    cover, cover == null ? "fallback" : "ready");
        }).toList();
    }

    static List<MediaPatchVo> patches(List<MediaCardVo> cards) {
        return cards.stream().map(card -> new MediaPatchVo(card.kind(), card.id(), card.coverUrl(), card.coverStatus())).toList();
    }
}
