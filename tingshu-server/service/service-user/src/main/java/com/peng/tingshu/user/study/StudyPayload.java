package com.peng.tingshu.user.study;

import java.util.*;
import org.springframework.stereotype.Component;
import static com.peng.tingshu.user.study.StudyCommand.*;
import static com.peng.tingshu.user.study.StudyRecords.*;
import static com.peng.tingshu.user.study.StudyError.*;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.core.JsonProcessingException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

@Component
@StudyEnabled
final class StudyPayload {
    private final ObjectMapper codec = new ObjectMapper()
            .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
            .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
            .enable(DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS)
            .enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
    private static final Set<String> COMMON = Set.of("requestId", "accountEpoch", "trackEpoch", "trackId");
    private static final Map<Operation, Set<String>> FIELDS = Map.of(
            Operation.PROGRESS, Set.of("revisionId", "cueIndex", "mode", "startIndex", "endIndex",
                    "completedRanges", "repeatCount", "intervalMs", "completedRepeats", "version", "status", "confirmed"),
            Operation.ATTEMPT, Set.of("revisionId", "cueIndex", "scoringVersion", "referenceLength",
                    "substitutions", "deletions", "insertions", "answerRevealed", "mode"),
            Operation.REVIEW, Set.of("revisionId", "cueIndex", "action"),
            Operation.REMOVE, Set.of("confirmed"),
            Operation.CLEAR, Set.of("confirmed", "scope"));

    StudyCommand parse(Operation operation, JsonNode body, Long pathTrack) {
        if (!(body instanceof ObjectNode object) || !body.path("requestId").isTextual()) throw INVALID_RANGE.failure();
        var fields = object.fieldNames();
        while (fields.hasNext()) {
            String field = fields.next();
            if (!COMMON.contains(field) && !FIELDS.get(operation).contains(field)) throw INVALID_RANGE.failure();
        }
        if (body.has("completedRanges")) {
            if (!body.get("completedRanges").isArray()) throw INVALID_RANGE.failure();
            var ranges = new ArrayList<Range>();
            for (var range : body.get("completedRanges")) {
                var start = range.path("startIndex");
                var end = range.path("endIndex");
                if (!start.isIntegralNumber() || !end.isIntegralNumber() || !start.canConvertToInt() || !end.canConvertToInt())
                    throw INVALID_RANGE.failure();
                StudyRanges.check(start.intValue(), end.intValue(), 5000);
                ranges.add(new Range(start.intValue(), end.intValue()));
            }
            object = object.deepCopy();
            object.set("completedRanges", codec.valueToTree(StudyRanges.union(List.of(), ranges)));
        }
        if (pathTrack != null) {
            if (body.has("trackId") && (!body.get("trackId").isIntegralNumber()
                    || !body.get("trackId").canConvertToLong() || body.get("trackId").longValue() != pathTrack))
                throw INVALID_RANGE.failure();
            object = object.deepCopy();
            object.put("trackId", pathTrack);
        }
        try {
            StudyCommand c = codec.treeToValue(object, StudyCommand.class);
            if (!c.requestId().matches("[a-zA-Z0-9_-]+") || c.accountEpoch() == null || c.accountEpoch() < 0)
                throw INVALID_RANGE.failure();
            if (operation == Operation.CLEAR && c.scope() == Scope.ACCOUNT) {
                if (c.trackId() != null || c.trackEpoch() != null) throw INVALID_RANGE.failure();
            } else if (c.trackId() == null || c.trackId() <= 0 || c.trackEpoch() == null || c.trackEpoch() < 0)
                throw INVALID_RANGE.failure();
            if ((operation == Operation.CLEAR || operation == Operation.REMOVE) && !Boolean.TRUE.equals(c.confirmed())
                    || operation == Operation.CLEAR && c.scope() == null) throw INVALID_RANGE.failure();
            return c;
        } catch (JsonProcessingException invalid) {
            throw (operation == Operation.ATTEMPT ? INVALID_SCORE : INVALID_RANGE).failure();
        }
    }

    String hash(long user, Operation operation, String target, StudyCommand command) {
        try {
            byte[] data = codec.writeValueAsBytes(new Object[] {user, operation, target, command});
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (JsonProcessingException | NoSuchAlgorithmException failure) {
            throw DEPENDENCY_UNAVAILABLE.failure();
        }
    }
}
