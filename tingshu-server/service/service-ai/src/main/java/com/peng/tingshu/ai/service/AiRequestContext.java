package com.peng.tingshu.ai.service;

import com.peng.tingshu.ai.vo.ChatRequest;

import java.text.Normalizer;

public record AiRequestContext(
        Long userId,
        String ip,
        String sessionId,
        String originalQuestion,
        String question,
        String language,
        String pagePath,
        String pageTitle,
        Long albumId,
        Long trackId,
        Long creatorId,
        Long rankingCategoryId,
        String rankingDimension,
        String analysisMode,
        Long playbackPositionMs,
        Long spoilerUntilMs,
        String traceId,
        String sourceVersion
) {
    public static AiRequestContext from(ChatRequest request, Long userId, String ip, String traceId) {
        String original = request == null || request.getQuestion() == null ? "" : request.getQuestion();
        String normalized = normalizeQuestion(original);
        return new AiRequestContext(userId, ip,
                request == null ? null : request.getSessionId(), original, normalized,
                detectLanguage(normalized), request == null ? null : request.getPagePath(),
                request == null ? null : request.getPageTitle(), request == null ? null : request.getAlbumId(),
                request == null ? null : request.getTrackId(), request == null ? null : request.getCreatorId(),
                request == null ? null : request.getRankingCategoryId(), request == null ? null : request.getRankingDimension(),
                request == null ? null : request.getAnalysisMode(), request == null ? null : request.getPlaybackPositionMs(),
                request == null ? null : request.getSpoilerUntilMs(), traceId,
                request == null ? null : request.getSourceVersion());
    }

    public ChatRequest toRequest() {
        ChatRequest request = new ChatRequest();
        request.setSessionId(sessionId);
        request.setQuestion(question);
        request.setPagePath(pagePath);
        request.setPageTitle(pageTitle);
        request.setAlbumId(albumId);
        request.setTrackId(trackId);
        request.setCreatorId(creatorId);
        request.setRankingCategoryId(rankingCategoryId);
        request.setRankingDimension(rankingDimension);
        request.setAnalysisMode(analysisMode);
        request.setPlaybackPositionMs(playbackPositionMs);
        request.setSpoilerUntilMs(spoilerUntilMs);
        request.setSourceVersion(sourceVersion);
        return request;
    }

    static String normalizeQuestion(String value) {
        if (value == null) return "";
        return Normalizer.normalize(value, Normalizer.Form.NFKC)
                .replace('\u00a0', ' ').replace("\r\n", "\n").replace('\r', '\n')
                .replaceAll("\\h+", " ").trim();
    }

    private static String detectLanguage(String value) {
        if (value.isBlank()) return "unknown";
        boolean chinese = value.codePoints().anyMatch(c -> c >= 0x4e00 && c <= 0x9fff);
        boolean japanese = value.codePoints().anyMatch(c -> (c >= 0x3040 && c <= 0x30ff) || (c >= 0x31f0 && c <= 0x31ff));
        boolean latin = value.codePoints().anyMatch(c -> (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z'));
        if (chinese && japanese) return "zh-ja-mixed";
        if (chinese) return "zh";
        if (japanese) return "ja";
        if (latin) return "en-or-latin";
        return "other";
    }
}
