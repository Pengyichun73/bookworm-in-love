package com.peng.tingshu.user.study;

import java.util.*;
import org.springframework.stereotype.Component;
import static com.peng.tingshu.user.study.StudyCommand.*;
import static com.peng.tingshu.user.study.StudyRecords.*;
import static com.peng.tingshu.user.study.StudyError.*;
import com.peng.tingshu.album.client.AssistantFeignClient;
import com.peng.tingshu.album.client.PublishedTranscriptFeignClient;
import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.common.util.AuthContextHolder;
import java.util.function.Supplier;

@Component
@StudyEnabled
final class StudyAccess {
    private final AssistantFeignClient catalog;
    private final PublishedTranscriptFeignClient transcripts;

    StudyAccess(AssistantFeignClient catalog, PublishedTranscriptFeignClient transcripts) {
        this.catalog = catalog;
        this.transcripts = transcripts;
    }

    record Material(long revisionId, List<String> cues) {
        void check(Long revision, Integer cue) {
            if (revision == null || revision <= 0) throw INVALID_RANGE.failure();
            if (revision != revisionId) throw StudyError.changed(revisionId);
            StudyRanges.check(cue, cue, cues.size());
        }
    }

    record Availability(boolean available, Long currentRevisionId, StudyError errorType) {}

    // 仅本次 HTTP 请求内使用，不交给后台任务。
    final class Batch {
        private final long user;
        private final List<Long> ids;
        private Set<Long> visible;
        private final Map<Long, Material> loaded = new HashMap<>();
        private final Map<Long, Failure> failures = new HashMap<>();

        private Batch(long user, Collection<Long> ids) {
            this.user = user;
            this.ids = ids.stream().filter(Objects::nonNull).filter(id -> id > 0).distinct().toList();
        }

        Material require(Long trackId) {
            if (trackId == null || trackId <= 0 || !ids.contains(trackId)) throw INVALID_RANGE.failure();
            if (!Objects.equals(user, AuthContextHolder.getUserId())) throw PLAYBACK_FORBIDDEN.failure();
            if (visible == null) visible = new HashSet<>(call(() -> catalog.publicTracks(ids)));
            if (!visible.contains(trackId)) throw TRACK_UNAVAILABLE.failure();
            if (failures.containsKey(trackId)) throw failures.get(trackId);
            try {
                return loaded.computeIfAbsent(trackId, StudyAccess.this::load);
            } catch (Failure failure) {
                failures.put(trackId, failure);
                throw failure;
            }
        }

        Availability status(long trackId, Long revision) {
            try {
                var material = require(trackId);
                boolean ok = revision == null || material.revisionId == revision;
                return new Availability(ok, material.revisionId, ok ? null : TRANSCRIPT_CHANGED);
            } catch (Failure failure) {
                return new Availability(false, null, failure.detail.errorType());
            }
        }
    }

    Batch batch(long user, Collection<Long> ids) { return new Batch(user, ids); }

    private Material load(long trackId) {
        var data = call(() -> transcripts.published(trackId));
        if (integer(data.get("trackId")) != trackId) throw DEPENDENCY_UNAVAILABLE.failure();
        if (Boolean.FALSE.equals(data.get("available"))) throw TRANSCRIPT_CHANGED.failure();
        if (!Boolean.TRUE.equals(data.get("available")) || !(data.get("cues") instanceof List<?> list)
                || list.isEmpty() || list.size() > 5000) throw DEPENDENCY_UNAVAILABLE.failure();
        long revision = integer(data.get("revisionId"));
        if (revision <= 0) throw DEPENDENCY_UNAVAILABLE.failure();
        var cues = new ArrayList<String>(list.size());
        for (var item : list) {
            if (!(item instanceof Map<?, ?> cue) || !(cue.get("text") instanceof String text)
                    || integer(cue.get("startMs")) < 0 || integer(cue.get("endMs")) <= integer(cue.get("startMs")))
                throw DEPENDENCY_UNAVAILABLE.failure();
            cues.add(text);
        }
        return new Material(revision, List.copyOf(cues));
    }

    private long integer(Object value) {
        if (value instanceof Integer || value instanceof Long) return ((Number) value).longValue();
        if (value instanceof String text && text.matches("[0-9]{1,19}")) {
            try { return Long.parseLong(text); } catch (NumberFormatException ignored) { }
        }
        throw DEPENDENCY_UNAVAILABLE.failure();
    }

    private <T> T call(Supplier<Result<T>> rpc) {
        Result<T> result;
        try { result = rpc.get(); }
        catch (RuntimeException unavailable) { throw DEPENDENCY_UNAVAILABLE.failure(); }
        if (result == null || result.getCode() == null) throw DEPENDENCY_UNAVAILABLE.failure();
        switch (result.getCode()) {
            case 208, 401 -> throw new GuiguException(result.getCode(), "请重新登录");
            case 403 -> throw PLAYBACK_FORBIDDEN.failure();
            case 404 -> throw TRACK_UNAVAILABLE.failure();
            case 200 -> { if (result.getData() != null) return result.getData(); }
        }
        throw DEPENDENCY_UNAVAILABLE.failure();
    }
}
