package com.peng.tingshu.ai.service;

import com.peng.tingshu.ai.vo.ChatRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 意图优先级链：各专项服务只声明自身能否处理，优先级只在此处定义，首个命中者生效。
 * 安全边界、实体冲突与多主题守卫在调用本路由之前完成。
 */
@Slf4j
@Component
public class IntentRouter {
    private final SongQuestionService songs;
    private final CreatorQuestionService creators;
    private final RankingQueryService rankings;
    private final FaqAnswerService faqs;
    private final AudioContentService audio;

    public IntentRouter(SongQuestionService songs, CreatorQuestionService creators, RankingQueryService rankings,
                        FaqAnswerService faqs, AudioContentService audio) {
        this.songs = songs;
        this.creators = creators;
        this.rankings = rankings;
        this.faqs = faqs;
        this.audio = audio;
    }

    public QuestionIntent route(ChatRequest request) {
        QuestionIntent intent = resolve(request);
        log.info("AI 意图路由完成 intent={}", intent);
        return intent;
    }

    private QuestionIntent resolve(ChatRequest request) {
        String question = request.getQuestion().trim();
        boolean explicitAnalysis = request.getAnalysisMode() != null || request.getSpoilerUntilMs() != null;
        boolean songAllowed = request.getSpoilerUntilMs() == null
                && (request.getAnalysisMode() == null || "question".equals(request.getAnalysisMode()));
        if (songAllowed && songs.supports(question)) return QuestionIntent.SONG;
        if (explicitAnalysis) return QuestionIntent.AUDIO_ANALYSIS;
        if (creators.supports(question, request.getCreatorId())) return QuestionIntent.CREATOR;
        if (rankings.supports(question, request.getRankingCategoryId())) return QuestionIntent.RANKING;
        if (faqs.supports(question)) return QuestionIntent.FAQ;
        if (audio.supports(question)) return QuestionIntent.AUDIO_CONTENT;
        return QuestionIntent.CATALOG_OR_KNOWLEDGE;
    }
}
