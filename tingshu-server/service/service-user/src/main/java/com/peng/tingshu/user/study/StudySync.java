package com.peng.tingshu.user.study;

import java.util.*;
import org.springframework.stereotype.Component;
import static com.peng.tingshu.user.study.StudyCommand.*;
import static com.peng.tingshu.user.study.StudyRecords.*;
import static com.peng.tingshu.user.study.StudyError.*;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.dao.DataAccessException;

@Component
@StudyEnabled
final class StudySync {
    private final StudyRequests requests;
    private final StudyAccess access;
    private final StudySettings settings;
    private final StudyLimits limits;

    StudySync(StudyRequests requests, StudyAccess access, StudySettings settings, StudyLimits limits) {
        this.requests = requests;
        this.access = access;
        this.settings = settings;
        this.limits = limits;
    }

    record Outcome(String requestId, String status, StudyRequests.Receipt result, StudyError.Detail error) {}

    List<Outcome> sync(long user, JsonNode body) {
        if (!settings.offlineSync()) throw DEPENDENCY_UNAVAILABLE.failure();
        var items = body.path("items");
        if (!items.isArray() || items.isEmpty() || items.size() > 20) throw INVALID_RANGE.failure();
        limits.take(user, "sync", 20);
        var tracks = new HashSet<Long>();
        for (var item : items) {
            long track = item.path("data").path("trackId").asLong();
            if (track > 0) tracks.add(track);
        }
        var batch = access.batch(user, tracks);
        var outcomes = new ArrayList<Outcome>();
        var blocked = new HashMap<String, Failure>();
        for (var item : items) {
            var data = item.path("data");
            String id = data.path("requestId").asText(null);
            String target = data.path("trackId").asLong() + ":" + data.path("revisionId").asLong();
            try {
                var op = switch (item.path("operation").asText()) {
                    case "PROGRESS" -> Operation.PROGRESS;
                    case "ATTEMPT" -> Operation.ATTEMPT;
                    case "REVIEW" -> Operation.REVIEW;
                    default -> throw INVALID_RANGE.failure();
                };
                limits.write(user, op);
                target += op == Operation.PROGRESS ? ":progress:" + data.path("mode").asText()
                        : ":cue:" + data.path("cueIndex").asInt();
                if (blocked.containsKey(target)) throw blocked.get(target);
                var result = requests.write(user, op, null, null, data, batch);
                String status = result.duplicate() ? "DUPLICATE" : switch (result.status()) {
                    case "COMPLETED", "RETRY_PENDING", "REJECTED" -> result.status();
                    default -> "ACCEPTED";
                };
                outcomes.add(new Outcome(id, status, result, null));
                if (!"COMPLETED".equals(result.status()))
                    blocked.put(target, Objects.requireNonNullElse(result.errorType(), DEPENDENCY_UNAVAILABLE).failure());
            } catch (Failure failure) {
                int code = failure.detail.errorType().code;
                String status = code == 409 ? "CONFLICT" : code == 429 || code >= 500 ? "RETRY_PENDING" : "REJECTED";
                outcomes.add(new Outcome(id, status, null, failure.detail));
                if (code == 409 || code == 429 || code >= 500) blocked.put(target, failure);
            } catch (DataAccessException unavailable) {
                var failure = DEPENDENCY_UNAVAILABLE.failure();
                blocked.put(target, failure);
                outcomes.add(new Outcome(id, "RETRY_PENDING", null, failure.detail));
            }
        }
        return outcomes;
    }
}
