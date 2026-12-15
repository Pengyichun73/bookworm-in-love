package com.peng.tingshu.ai.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.peng.tingshu.ai.client.ChatClient;
import com.peng.tingshu.ai.prompt.PromptTemplate;
import com.peng.tingshu.vo.album.TranscriptCue;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

final class AudioClaimVerifier {
    private static final Pattern REFERENCE = Pattern.compile("【([1-9][0-9]*)】");
    private static final Set<String> REASONS = Set.of("unsupported_action", "unsupported_person", "unsupported_time",
            "unsupported_place", "unsupported_cause", "unsupported_attribution", "unsupported_structure",
            "unsupported_paraphrase", "evidence_ambiguous", "other");

    private AudioClaimVerifier() { }

    static final class VerificationFailure extends IllegalStateException {
        private final String reason;

        VerificationFailure(String reason) {
            super("Subtitle claim verification failed");
            this.reason = reason;
        }

        String reason() {
            return reason;
        }
    }

    record ClaimDecision(int id, boolean supported, List<Integer> evidenceRefs, List<String> reasons) { }

    static int referenceNumber(String digits, int count) {
        if (digits.length() > 10) throw new VerificationFailure("unknown_reference");
        long number = Long.parseLong(digits);
        if (number < 1 || number > count) throw new VerificationFailure("unknown_reference");
        return (int) number;
    }

    static List<ClaimDecision> verify(String answer, List<TranscriptCue> cues, ChatClient chat, ObjectMapper json) {
        QueryOutcome.checkCancellation();
        List<Map<String, Object>> claims = new ArrayList<>();
        List<List<Integer>> referencesByClaim = new ArrayList<>();
        for (String line : answer.lines().filter(value -> !value.isBlank()).toList()) {
            var matcher = REFERENCE.matcher(line);
            var references = new LinkedHashSet<Integer>();
            while (matcher.find()) {
                references.add(referenceNumber(matcher.group(1), cues.size()));
            }
            if (references.isEmpty()) continue;
            int id = claims.size() + 1;
            claims.add(Map.of("id", id, "claim", REFERENCE.matcher(line).replaceAll(""),
                    "evidence", references.stream().map(index -> cues.get(index - 1).text()).toList()));
            referencesByClaim.add(List.copyOf(references));
        }
        if (claims.isEmpty()) return List.of();
        try {
            String raw = chat.verifyClaims(PromptTemplate.AUDIO_VERIFY_SYSTEM.text(),
                    PromptTemplate.AUDIO_VERIFY_USER.render(Map.of("claims", json.writeValueAsString(claims))));
            if (raw == null) throw new VerificationFailure("verifier_unavailable");
            if (raw.length() > 4096) throw new VerificationFailure("verifier_response_too_long");
            var result = json.reader()
                    .with(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .with(com.fasterxml.jackson.core.JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                    .readTree(raw);
            var rows = result == null ? null : result.get("claims");
            if (result == null || !result.isObject() || result.size() != 1 || rows == null || !rows.isArray()
                    || rows.size() != claims.size()) throw new VerificationFailure("verifier_schema_mismatch");
            List<ClaimDecision> decisions = new ArrayList<>();
            for (int index = 0; index < rows.size(); index++) {
                var row = rows.get(index);
                var reasons = row.path("reasons");
                if (!row.isObject() || row.size() != 3 || !row.path("id").isIntegralNumber()
                        || !row.path("id").canConvertToInt()
                        || row.path("id").asInt() != index + 1 || !row.path("supported").isBoolean()
                        || !reasons.isArray() || reasons.size() > REASONS.size()) {
                    throw new VerificationFailure("verifier_schema_mismatch");
                }
                List<String> codes = new ArrayList<>();
                for (var reason : reasons) {
                    if (!reason.isTextual() || !REASONS.contains(reason.asText()) || codes.contains(reason.asText())) {
                        throw new VerificationFailure("verifier_schema_mismatch");
                    }
                    codes.add(reason.asText());
                }
                boolean supported = row.path("supported").booleanValue();
                if (supported != codes.isEmpty()) throw new VerificationFailure("verifier_schema_mismatch");
                decisions.add(new ClaimDecision(index + 1, supported, referencesByClaim.get(index), List.copyOf(codes)));
            }
            QueryOutcome.checkCancellation();
            return List.copyOf(decisions);
        } catch (java.io.IOException failure) {
            throw new VerificationFailure("verifier_invalid_json");
        }
    }
}
