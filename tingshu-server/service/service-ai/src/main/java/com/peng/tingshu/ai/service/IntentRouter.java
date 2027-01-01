package com.peng.tingshu.ai.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.peng.tingshu.ai.client.ChatClient;
import com.peng.tingshu.ai.prompt.PromptTemplate;
import com.peng.tingshu.ai.vo.ChatRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.text.Normalizer;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.Map;
import java.util.List;

@Slf4j
@Component
public class IntentRouter {
    private final SongQuestionService songs;
    private final CreatorQuestionService creators;
    private final RankingQueryService rankings;
    private final FaqAnswerService faqs;
    private final AudioContentService audio;
    private final CatalogQuestionService catalog;
    private final ChatClient chat;
    private final ObjectMapper json;

    public IntentRouter(SongQuestionService songs, CreatorQuestionService creators, RankingQueryService rankings,
                        FaqAnswerService faqs, AudioContentService audio, CatalogQuestionService catalog, ChatClient chat, ObjectMapper json) {
        this.songs = songs;
        this.creators = creators;
        this.rankings = rankings;
        this.faqs = faqs;
        this.audio = audio;
        this.catalog = catalog;
        this.chat = chat;
        this.json = json;
    }

    public QuestionIntent route(ChatRequest request) {
        return decide(request, true).intent();
    }

    public record Decision(QuestionIntent intent, String question, String reason, boolean clarification) { }
    private record Rule(String id, boolean matches, QuestionIntent intent) { }

    private Decision first(String question, List<Rule> rules) {
        return rules.stream().filter(Rule::matches).findFirst()
                .map(rule -> decision(rule.intent(), question, rule.id(), false)).orElse(null);
    }

    public Decision decide(ChatRequest request, boolean allowPlanning) {
        String question = request.getQuestion().trim();
        boolean explicitAnalysis = request.getSpoilerUntilMs() != null
                || request.getAnalysisMode() != null && !"question".equals(request.getAnalysisMode());
        boolean deterministicSongFact = SongQuestionService.isDeterministicFact(question);
        boolean songAllowed = request.getSpoilerUntilMs() == null
                && (request.getAnalysisMode() == null || "question".equals(request.getAnalysisMode()) || deterministicSongFact);
        Set<QuestionIntent> candidates = new LinkedHashSet<>();
        if (songAllowed && songs.supports(question)) candidates.add(QuestionIntent.SONG);
        Decision explicit = first(question, List.of(
                new Rule("unsupported_audio_capability", AudioContentService.performanceQuestion(question) && !candidates.contains(QuestionIntent.SONG), QuestionIntent.AUDIO_CONTENT),
                new Rule("explicit_scope", explicitAnalysis && !candidates.contains(QuestionIntent.SONG), QuestionIntent.AUDIO_ANALYSIS)));
        if (explicit != null) return explicit;
        if (creators.supports(question, request.getCreatorId())) candidates.add(QuestionIntent.CREATOR);
        if (rankings.supports(question, request.getRankingCategoryId())) candidates.add(QuestionIntent.RANKING);
        if (faqs.supports(question)) candidates.add(QuestionIntent.FAQ);
        if (audio.supports(question) || request.getTrackId() != null && "question".equals(request.getAnalysisMode())) {
            candidates.add(QuestionIntent.AUDIO_CONTENT);
        }
        if (catalog.isDirectQuestion(question, request.getAlbumId(), request.getTrackId())
                || catalog.isCommentQuestion(question, request.getAlbumId())) candidates.add(QuestionIntent.CATALOG_OR_KNOWLEDGE);
        if (candidates.contains(QuestionIntent.SONG)) {
            var song = SongQuestionService.parse(question);
            if (song != null && Set.of("performer", "titlePerformer", "titlePair", "lyric", "count").contains(song.mode())) {
                candidates.remove(QuestionIntent.CREATOR);
                candidates.remove(QuestionIntent.AUDIO_CONTENT);
                candidates.remove(QuestionIntent.CATALOG_OR_KNOWLEDGE);
            }
            if (song != null && "title".equals(song.mode()) && (question.contains("这首歌") || question.contains("歌曲")) && !question.contains("专辑")) {
                candidates.remove(QuestionIntent.CATALOG_OR_KNOWLEDGE);
            }
        }
        String intentText = QuestionScope.withoutTitles(question);
        boolean currentLyricQuestion = request.getTrackId() != null
                && (request.getAnalysisMode() == null || "question".equals(request.getAnalysisMode()))
                && audio.supports(question)
                && !candidates.contains(QuestionIntent.SONG);
        boolean scopedRanking = candidates.contains(QuestionIntent.RANKING)
                && rankings.supports(question, request.getRankingCategoryId());
        boolean scopedCreator = candidates.contains(QuestionIntent.CREATOR)
                && intentText.matches("(?s).*(创作者|主播|用户主页|用户排名).*");
        boolean ambiguousTitle = QuestionScope.title(question) != null && !songs.supports(question)
                && !currentLyricQuestion
                && !intentText.matches("(?s).*(专辑|合集|有声书).*") && !scopedRanking && !scopedCreator
                && !catalog.isCommentQuestion(question, request.getAlbumId());
        boolean contextualRule = request.getTrackId() != null && candidates.contains(QuestionIntent.FAQ);
        boolean currentTrackLyric = request.getTrackId() != null && "question".equals(request.getAnalysisMode())
                && question.matches("(?s).*(歌词|字幕|lyric|lyrics).*")
                && !SongQuestionService.isDeterministicFact(question)
                && !candidates.contains(QuestionIntent.RANKING)
                && !candidates.contains(QuestionIntent.FAQ);
        if (currentTrackLyric) return decision(QuestionIntent.AUDIO_CONTENT, question, "current_track_lyric_question", false);
        Decision literal = first(question, List.of(
                new Rule("scoped_chart_capability", scopedRanking && !candidates.contains(QuestionIntent.SONG)
                        && !candidates.contains(QuestionIntent.FAQ) && !candidates.contains(QuestionIntent.AUDIO_CONTENT), QuestionIntent.RANKING),
                new Rule("single_scoped_content_capability", candidates.equals(Set.of(QuestionIntent.AUDIO_CONTENT))
                        && request.getTrackId() != null
                        && (request.getAnalysisMode() == null || "question".equals(request.getAnalysisMode()))
                        && !ambiguousTitle, QuestionIntent.AUDIO_CONTENT),
                new Rule("literal_capability", candidates.size() == 1 && !ambiguousTitle && !contextualRule
                        && (!candidates.contains(QuestionIntent.CREATOR) || scopedCreator) && !candidates.contains(QuestionIntent.AUDIO_CONTENT),
                        candidates.size() == 1 ? candidates.iterator().next() : QuestionIntent.CATALOG_OR_KNOWLEDGE)));
        if (literal != null) return literal;
        String albumIntent = QuestionScope.withoutTitles(question);
        if (request.getTrackId() == null && QuestionScope.title(question) != null
                && albumIntent.matches("(?s).*(简介|听感|主题|氛围|特征|定位|概括|内容|适合).*")
                && !albumIntent.matches("(?s).*(歌词|字幕).*")) {
            return decision(QuestionIntent.CATALOG_OR_KNOWLEDGE, question, "album_public_intro", false);
        }
        if (allowPlanning && chat.isConfigured()) {
            Decision planned = planned(request, candidates);
            if (planned != null) return planned;
        }
        return decision(QuestionIntent.CATALOG_OR_KNOWLEDGE, question,
                candidates.isEmpty() && !ambiguousTitle ? "retrieval_fallback" : "unresolved_candidates", !candidates.isEmpty() || ambiguousTitle);
    }

    public Decision decide(AiRequestContext context, boolean allowPlanning) {
        if (context == null) throw new IllegalArgumentException("AI request context is required");
        return decide(context.toRequest(), allowPlanning);
    }

    private Decision planned(ChatRequest request, Set<QuestionIntent> candidates) {
        String question = request.getQuestion();
        Set<String> allowedTools = planningTools(request, candidates);
        String context = PromptTemplate.INTENT_USER.render(Map.of(
                "question", question,
                "hasTrack", String.valueOf(request.getTrackId() != null),
                "hasCreator", String.valueOf(request.getCreatorId() != null),
                "candidates", candidates + "; allowedTools=" + allowedTools));
        String raw = chat.plan(PromptTemplate.INTENT_SYSTEM.text(), context);
        if (raw == null || raw.length() > 2048) return null;
        try {
            JsonNode plan = json.readTree(raw);
            if (!plan.isObject() || plan.size() != 2 || !plan.path("tool").isTextual() || !plan.path("term").isTextual()) return null;
            String tool = plan.path("tool").asText();
            if (!allowedTools.contains(tool)) {
                log.info("AI 查询规划拒绝 reason=outside_candidate_tools");
                return null;
            }
            String term = plan.path("term").asText().strip();
            if (term.length() > 180 || term.chars().anyMatch(Character::isISOControl)) return null;
            if (!term.isEmpty() && !normalize(question).contains(normalize(term))) return null;
            String canonical;
            QuestionIntent intent;
            switch (tool) {
                case "song_title", "song_count", "lyric_lookup", "song_performer" -> {
                    if (request.getSpoilerUntilMs() != null || request.getAnalysisMode() != null && !"question".equals(request.getAnalysisMode())) return null;
                    if (term.isEmpty() && (!"song_performer".equals(tool) || request.getTrackId() == null)) return null;
                    if (term.contains("《") || term.contains("》")) return null;
                    canonical = switch (tool) {
                        case "song_title" -> "有" + term + "这首歌吗";
                        case "song_count" -> term + "的歌有多少首";
                        case "lyric_lookup" -> term + "，这是哪首歌的歌词";
                        default -> term.isEmpty() ? "这首歌的歌手是谁" : "《" + term + "》的歌手是谁";
                    };
                    if (!songs.supports(canonical)) return null;
                    intent = QuestionIntent.SONG;
                }
                case "album_lookup" -> {
                    if (term.isEmpty() || term.contains("《") || term.contains("》")) return null;
                    canonical = "有没有《" + term + "》专辑";
                    intent = QuestionIntent.CATALOG_OR_KNOWLEDGE;
                }
                case "audio_question" -> {
                    if (request.getTrackId() == null || !term.isEmpty()) return null;
                    canonical = question;
                    intent = QuestionIntent.AUDIO_CONTENT;
                }
                case "creator_profile", "ranking", "faq" -> {
                    if (!term.isEmpty()) return null;
                    intent = "creator_profile".equals(tool) ? QuestionIntent.CREATOR : "ranking".equals(tool) ? QuestionIntent.RANKING : QuestionIntent.FAQ;
                    if (!candidates.contains(intent)) return null;
                    canonical = question;
                }
                case "knowledge" -> {
                    if (!term.isEmpty() || !candidates.isEmpty() && !candidates.equals(Set.of(QuestionIntent.CATALOG_OR_KNOWLEDGE))) return null;
                    canonical = question;
                    intent = QuestionIntent.CATALOG_OR_KNOWLEDGE;
                }
                case "clarify" -> { return decision(QuestionIntent.CATALOG_OR_KNOWLEDGE, question, "semantic_ambiguity", true); }
                default -> { return null; }
            }
            return decision(intent, canonical, "validated_semantic_plan", false);
        } catch (java.io.IOException | RuntimeException failure) {
            QueryOutcome.checkCancellation();
            return null;
        }
    }

    private Set<String> planningTools(ChatRequest request, Set<QuestionIntent> candidates) {
        Set<String> tools = new LinkedHashSet<>(Set.of("clarify"));
        if (candidates.contains(QuestionIntent.SONG) && request.getSpoilerUntilMs() == null
                && (request.getAnalysisMode() == null || "question".equals(request.getAnalysisMode()))) {
            tools.addAll(List.of("song_title", "song_count", "lyric_lookup", "song_performer"));
        }
        if (candidates.contains(QuestionIntent.CATALOG_OR_KNOWLEDGE) || candidates.isEmpty()) tools.add("album_lookup");
        if (candidates.contains(QuestionIntent.AUDIO_CONTENT) && request.getTrackId() != null) tools.add("audio_question");
        if (candidates.contains(QuestionIntent.CREATOR)) tools.add("creator_profile");
        if (candidates.contains(QuestionIntent.RANKING)) tools.add("ranking");
        if (candidates.contains(QuestionIntent.FAQ)) tools.add("faq");
        if (candidates.isEmpty() || candidates.equals(Set.of(QuestionIntent.CATALOG_OR_KNOWLEDGE))) tools.add("knowledge");
        return tools;
    }

    private String normalize(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFKC).toLowerCase(java.util.Locale.ROOT);
    }

    private Decision decision(QuestionIntent intent, String question, String reason, boolean clarification) {
        log.info("AI 查询决策 intent={} reason={} clarification={}", intent, reason, clarification);
        return new Decision(intent, question, reason, clarification);
    }
}
