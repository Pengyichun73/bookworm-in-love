package com.peng.tingshu.ai.service;

import com.peng.tingshu.ai.vo.ChatRequest;

public final class NamedSongConversationChecks {
    private static int passed;

    private static void require(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
        passed++;
    }

    public static void main(String[] args) {
        require("追寻".equals(SongQuestionService.contentReference("追寻这首歌如何").title()), "named unquoted appraisal");
        require("周末画报".equals(SongQuestionService.contentReference("《周末画报》这首歌怎么样").title()), "other title is not hardcoded");
        require("这首歌如何".equals(SongQuestionService.contentReference("追寻这首歌如何").question()), "question preserved after binding");
        require(SongQuestionService.contentReference("这首歌如何") == null, "reference without name requires context");
        require(SongQuestionService.contentReference("有没有追寻这首歌") == null, "existence stays factual");
        require(SongQuestionService.contentReference("追寻这首歌的歌手是谁") == null, "performer not mistaken for appraisal");
        require(SongQuestionService.contentReference("追寻这首歌如何上传字幕") == null, "upload rule not mistaken for appraisal");
        require(SongQuestionService.contentReference("《追寻》的歌词表达什么情绪") != null, "named semantic content");
        require(SongQuestionService.contentReference("请根据字幕说明这首歌中出现的场景") == null, "instruction prefix is not a title");
        require(!SongQuestionService.appraisal("这首歌如何上传字幕"), "procedure does not become opinion");
        require(SongQuestionService.parse("有没有追寻这首歌") != null, "literal existence retained");
        var request = new ChatRequest();
        request.setQuestion("追寻这首歌如何");
        request.setAlbumId(123L);
        require(!QuestionScope.conflictingReference(request), "named song bypasses unrelated album conflict");
        var scoped = QuestionScope.resolve(request, new ChatSessionService.SessionState());
        require(scoped.getAlbumId() == null && scoped.getTrackId() == null, "named song clears stale page scope");
        request.setQuestion("这首歌如何");
        require(QuestionScope.conflictingReference(request), "unnamed song still requires track context");
        require(QuestionScope.parts("追寻这首歌如何？只按字幕回答").size() == 1, "constraint is not a new task");
        require(QuestionScope.parts("What feeling is expressed? Answer only from the published transcript.").size() == 1, "English evidence restriction remains one task");
        require(QuestionScope.parts("どんな感情ですか？歌詞だけに基づいて回答してください").size() == 1, "Japanese evidence restriction remains one task");
        require(QuestionScope.parts("Who sings this song? Is it in the catalog?").size() == 2, "independent English questions remain separate");
        require(AudioContentService.performanceQuestion("这首歌的歌手唱功怎么样"), "performance is not performer identity");
        require(AudioContentService.performanceQuestion("评价这段音频的录音质量"), "quality question with verb before subject");
        require(!AudioContentService.performanceQuestion("《唱功怎么样》这首歌是谁唱的"), "quality terms inside title do not change intent");
        require(!AudioContentService.performanceQuestion("这首歌的歌手是谁"), "performer fact stays supported");
        var audio = new AudioContentService(null, null, null, new com.fasterxml.jackson.databind.ObjectMapper(),
                null, null, null, true, 1000, 60);
        require("clarification".equals(audio.query("这首歌的歌手唱功怎么样", 7L, "question", null).getQueryStatus()),
                "unsupported audio quality is answered before reading lyrics or calling model");
        System.out.println(passed + " named-song checks passed; no network or files generated");
    }
}
