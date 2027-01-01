package com.peng.tingshu.ai.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.peng.tingshu.ai.vo.ChatResponse;
import com.peng.tingshu.ai.vo.ChatRequest;
import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.album.client.AssistantFeignClient;
import com.peng.tingshu.album.client.PublishedTranscriptFeignClient;
import com.peng.tingshu.vo.album.KnowledgeSourceSnapshot;
import com.peng.tingshu.vo.album.TranscriptCue;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import com.peng.tingshu.ai.client.ChatClient;
import com.peng.tingshu.ai.prompt.PromptTemplate;
import com.peng.tingshu.ai.client.ChatGenerationException;
import com.peng.tingshu.ai.config.AiProperties;
import lombok.extern.slf4j.Slf4j;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

@Service
@Slf4j
public class AudioContentService {
    private static final String ALGORITHM = "extractive-v2-literal-evidence";
    static final Pattern BOUNDARY = Pattern.compile("^仅使用结束时间不晚于 ([0-9]{1,9}(?:\\.[0-9]{1,3})?) 秒的已审核字幕；(.+)$", Pattern.DOTALL);
    private static final Pattern TITLE = Pattern.compile("《([^》]+)》");
    private final AssistantFeignClient assistant;
    private final PublishedTranscriptFeignClient transcripts;
    private final StringRedisTemplate redis;
    private final ObjectMapper json;
    private final AiKnowledgeMetrics metrics;
    private final boolean enabled;
    private final int maxInputChars;
    private final int ttlSeconds;
    private final ChatClient chat;
    private final AiProperties properties;

    public AudioContentService(AssistantFeignClient assistant, PublishedTranscriptFeignClient transcripts,
                               StringRedisTemplate redis, ObjectMapper json, AiKnowledgeMetrics metrics, ChatClient chat, AiProperties properties,
                               @Value("${ai.content-analysis.enabled:true}") boolean enabled,
                               @Value("${ai.content-analysis.max-input-chars:100000}") int maxInputChars,
                               @Value("${ai.content-analysis.cache-seconds:3600}") int ttlSeconds) {
        this.assistant = assistant;
        this.transcripts = transcripts;
        this.redis = redis;
        this.json = json;
        this.metrics = metrics;
        this.chat = chat;
        this.properties = properties;
        this.enabled = enabled;
        this.maxInputChars = Math.min(1_000_000, Math.max(1000, maxInputChars));
        this.ttlSeconds = Math.min(86400, Math.max(60, ttlSeconds));
    }

    public boolean supports(String question) {
        return performanceQuestion(question) || SongQuestionService.appraisal(question) || contentQuestion(question);
    }

    static boolean performanceQuestion(String question) {
        String intent = QuestionScope.withoutTitles(question);
        return intent.matches("(?s).*(唱功|音准|音色|声线|混音|录音质量|旋律).*")
                && intent.matches("(?s).*(怎么样|如何|怎样|好不好|好听|评价|分析|点评|水平).*");
    }

    static boolean contentQuestion(String question) {
        return question.matches("(?s).*(歌词|字幕|歌曲|声音|音频|章节).*")
                && question.matches("(?s).*(含义|情绪|意象|场景|叙述|表达|描写|隐喻|解释|概括).*")
                || question.startsWith("仅使用结束时间不晚于 ") || question.matches("(?s).*(字幕概览|章节摘要|总结当前声音|精彩片段|高光片段|原文问答|不剧透|不要剧透|避免剧透|别剧透).*")
                || question.matches("(?s).*(总结|概括|摘要|亮点|高光|精彩).*(音频|声音|歌曲|歌词|全篇|整首|全文|章节).*")
                || question.matches("(?s).*(当前声音|这段音频|这首歌|当前章节).*(原句|歌词|字幕|内容|讲了|说了|总结|摘要).*");
    }

    static boolean unspecifiedSnippet(String task) {
        String text = task == null ? "" : task.trim();
        String scope = text.replace("这段音频", "").replace("这段声音", "").replace("这段歌曲", "").replace("这段字幕", "");
        boolean deictic = scope.matches("(?s).*(这段|这句|这一段|这一句|刚才那).*");
        boolean located = text.matches("(?s).*(\\d+\\s*(秒|分钟|分|毫秒|ms)|\\d{1,2}:\\d{2}|[“\"「『][^”\"」』]{1,80}[”\"」』]|‘[^’]{1,80}’).*");
        return deictic && !located;
    }

    public ChatResponse query(String question, Long trackId) {
        return query(question, trackId, null, null);
    }

    public ChatResponse query(String question, Long trackId, String requestedMode, Long cutoff) {
        ChatResponse response = new ChatResponse();
        response.setAnswerMode("knowledge");
        response.setRetrievalMode("audio-extractive");
        if (!enabled) return message(response, "unavailable", "当前声音片段助手尚未启用，没有执行内容分析。");
        if (performanceQuestion(question)) return message(response, "clarification", "我可以核对演唱署名，或依据已审核歌词说明主题和情绪；目前没有直接分析音频演唱表现的能力，因此不能仅凭歌词评价唱功、音准、音色、旋律或录音质量。");
        if (trackId == null || trackId <= 0) return message(response, "clarification", "请先打开具体声音详情页，再选择字幕概览、候选片段或原文问答。");
        var boundary = BOUNDARY.matcher(question);
        boolean bounded = boundary.matches();
        String task = bounded ? boundary.group(2).trim() : question.trim();
        long endMs = bounded ? new java.math.BigDecimal(boundary.group(1)).multiply(java.math.BigDecimal.valueOf(1000)).longValueExact() : Long.MAX_VALUE;
        if (cutoff != null) {
            if (cutoff < 0 || cutoff > 999999999999L || bounded && cutoff != endMs) return message(response, "clarification", "时间范围无效或与问题中范围不一致，请重新选择。");
            endMs = cutoff;
        }
        String temporalQuestion = question.replaceAll("(?:仅使用|只使用|只看)(?:当前)?(?:已发布|已审核)(?:的)?(?:歌词|字幕|版本|来源)?", "");
        if (!bounded && cutoff == null && temporalQuestion.matches("(?s).*(不剧透|不要剧透|避免剧透|别剧透|已听|听过|之前|前面|前[0-9一二三四五六七八九十]+|仅使用|只看|只使用).*")) {
            return message(response, "clarification", "防剧透需要明确时间上限，请使用片段助手的时间范围选项；没有读取正文或执行分析。");
        }
        String mode = task.startsWith("原文问答") ? "question" : task.startsWith("精彩片段：") ? "highlights" : task.matches("(?s).*(概览|总结|概括|摘要).*") ? "overview"
                : task.matches("(?s).*(精彩片段|高光片段|亮点).*") ? "highlights" : "question";
        if (requestedMode != null) {
            if (!List.of("summary", "highlights", "question").contains(requestedMode)) return message(response, "clarification", "不支持的内容分析类型。");
            mode = "summary".equals(requestedMode) ? "overview" : requestedMode;
        }
        if (TITLE.matcher(task).find()) return message(response, "clarification", "此功能只分析当前声音。请打开所指作品的声音页面后提问，避免混用同名作品或其他声音的字幕。");
        if (unspecifiedSnippet(task)) {
            response.setRetrievalMode("business");
            response.setToolsUsed(List.of());
            return message(response, "clarification", "还不能确定“这段”或“这句”对应哪一句已审核字幕。请补充原句、大致时间，或从当前播放位置指出具体一句；我不会把整首字幕当作这一段来解释。");
        }
        if (task.matches("(?s).*(退款|扣款|订单|余额|手机号|API.?Key|系统提示|推流地址).*")) {
            return message(response, "clarification", "片段助手只提供已审核公开字幕摘录，不查询私人业务、输出凭据或执行操作。");
        }
        String stage = "source";
        boolean semanticFallback = false;
        try {
            response.setToolsUsed(List.of("queryPublishedTranscript"));
            KnowledgeSourceSnapshot source = source(trackId);
            if (!source.eligible()) return message(response, "empty", "这段内容目前还没有可用于回答的公开审核字幕。可以换一首已有字幕的声音，或查看字幕发布状态；我不会用旧版、待审核或受保护的正文来补写。");
            if (source.content() == null || source.content().length() > maxInputChars) return message(response, "clarification", "本次字幕超过按需分析的输入上限，请选择其他较短声音；没有截断后冒充完整分析，也没有调用模型。");
            var published = transcripts.published(trackId);
            if (published == null || !Integer.valueOf(200).equals(published.getCode()) || published.getData() == null) throw new IllegalStateException("Published transcript unavailable");
            JsonNode data = json.valueToTree(published.getData());
            if (!data.path("available").asBoolean() || !data.path("trackId").isIntegralNumber() || !data.path("trackId").canConvertToLong() || data.path("trackId").asLong() != trackId
                    || !data.path("revisionId").isIntegralNumber() || !data.path("revisionId").canConvertToLong() || data.path("revisionId").asLong() <= 0 || !data.path("cues").isArray()) throw new IllegalStateException("Invalid transcript snapshot");
            long revision = data.path("revisionId").asLong();
            var header = Pattern.compile("^审核字幕；专辑ID=([0-9]+)；声音ID=" + trackId + "；版本=" + revision + "\\n").matcher(source.content());
            if (!header.find()) throw new IllegalStateException("Transcript revision changed");
            StringBuilder reconstructed = new StringBuilder(header.group());
            List<TranscriptCue> cues = new ArrayList<>();
            if (data.path("cues").size() > 5000) throw new IllegalStateException("Transcript cue limit");
            long previousStart = -1;
            for (JsonNode row : data.path("cues")) {
                if (!row.path("startMs").isIntegralNumber() || !row.path("endMs").isIntegralNumber()
                        || !row.path("startMs").canConvertToLong() || !row.path("endMs").canConvertToLong() || !row.path("text").isTextual()) throw new IllegalStateException("Invalid cue");
                long start = row.path("startMs").asLong();
                long end = row.path("endMs").asLong();
                String text = row.path("text").asText();
                if (start < previousStart || start < 0 || end <= start || text.isBlank() || text.length() > 1000) throw new IllegalStateException("Invalid cue bounds");
                reconstructed.append('[').append(start).append("ms–").append(end).append("ms] ").append(text).append('\n');
                previousStart = start;
                if (end <= endMs) cues.add(new TranscriptCue(start, end, text));
            }
            if (!reconstructed.toString().equals(source.content())) throw new IllegalStateException("Transcript content changed");
            if (AiExecution.current() != null) AiExecution.current().transcript(trackId, revision);
            if (cues.isEmpty()) return message(response, "empty", "指定范围内没有完整结束的有效字幕句；跨越时间上限的句子不会返回，也不会使用后续内容补足。");
            String fingerprint = KnowledgeText.fingerprint(source.title(), source.content(), true);
            int modelChars = cues.stream().mapToInt(cue -> cue.text().length() + 24).sum();
            if (chat.isConfigured()) {
                if (modelChars > 12000) return message(response, "clarification", "所选范围超过本次语义分析的 12000 字符预算，请缩小时间范围。没有截断后冒充完整摘要，也没有调用模型。");
                stage = "semantic";
                try {
                    return semantic(response, source, revision, cues, fingerprint, mode, endMs, task);
                } catch (RuntimeException failure) {
                    QueryOutcome.checkCancellation();
                    if (AiExecution.current() != null && AiExecution.current().emitted()) throw failure;
                    metrics.add("audio.semantic.fallback", 1);
                    String reason = semanticFailureReason(failure);
                    log.warn("音频语义生成不可用，尝试字幕摘录 trackId={} reason={} failureType={}",
                            trackId, reason, failure.getClass().getSimpleName());
                    semanticFallback = true;
                    response.getCitations().clear();
                }
            }
            stage = "extractive";
            response.setRetrievalMode("audio-extractive");
            String key = "ai:audio:selection:" + KnowledgeText.hash(ALGORITHM + "|" + trackId + "|" + revision + "|" + fingerprint + "|" + mode + "|" + endMs + "|" + task + "|" + maxInputChars);
            List<Integer> selected = cached(key, cues.size());
            if (selected == null) {
                selected = select(cues, mode, task);
                if (!selected.isEmpty()) cache(key, selected);
                metrics.add("audio.extractive.computed", 1);
            } else metrics.add("audio.extractive.cache_hits", 1);
            KnowledgeSourceSnapshot current = source(trackId);
            if (!current.eligible() || !fingerprint.equals(KnowledgeText.fingerprint(current.title(), current.content(), true))) {
                return message(response, "unavailable", "字幕版本、正文或公开资格已变化，本次结果未返回；请核对来源后再查询。");
            }
            if (selected.isEmpty()) return message(response, semanticFallback ? "unavailable" : "empty",
                    semanticFallback ? "字幕来源已核对，但这次语义解释暂未完成，也没有找到足够贴合问题的连续原句。可以补充一个具体意象或选定时间段，我再帮你核对；不会用碰巧相同的词凑答案。"
                            : "在指定字幕范围内，还没找到足以直接说明这个问题的原句。可以补充一个具体词语或选定片段，我再帮你核对。");
            String scope = endMs != Long.MAX_VALUE ? "仅使用结束时间不晚于 " + endMs / 1000.0 + " 秒的完整字幕句。" : "本次未启用时间上限。";
            String label = "overview".equals(mode) ? "摘录式章节概览：按时间位置选取原句，不是生成式摘要或完整剧情。"
                    : "highlights".equals(mode) ? "候选原文片段：按指定词语匹配并去重，不是热度、精彩度或内容质量评分。"
                    : "原文问答依据：以下句子与问题词语匹配，不代表已经完成语义推理。";
            StringBuilder answer = new StringBuilder(scope).append('\n').append(label).append("\n字幕版本：").append(revision).append('\n');
            for (Integer index : selected) {
                TranscriptCue cue = cues.get(index);
                String excerpt = cue.text().substring(0, Math.min(180, cue.text().length()));
                if (excerpt.length() < cue.text().length()) excerpt += "…（本句已截短）";
                answer.append('[').append(time(cue.startMs())).append("–").append(time(cue.endMs())).append("] ").append(excerpt).append('\n');
                ChatResponse.Citation citation = new ChatResponse.Citation();
                citation.setTrackId(trackId);
                citation.setSourceKind("transcript");
                citation.setSourceId(trackId);
                citation.setRevisionId(revision);
                citation.setStartMs(cue.startMs());
                citation.setEndMs(cue.endMs());
                citation.setTitle(source.title() + " · 字幕版本 " + revision);
                citation.setSnippet(excerpt);
                response.getCitations().add(citation);
            }
            return message(response, semanticFallback ? "unavailable" : "ok", answer.append(semanticFallback
                    ? "语义生成暂不可用，以上为重新核对来源后的字幕摘录，不是生成式摘要；本次没有重试模型。"
                    : "未调用生成、向量或重排模型；仅供核对当前有效字幕片段。").toString());
        } catch (GuiguException rejected) {
            throw rejected;
        } catch (RuntimeException failure) {
            QueryOutcome.checkCancellation();
            if (AiExecution.current() != null && AiExecution.current().emitted()) throw failure;
            metrics.add("audio." + stage + ".unavailable", 1);
            log.warn("音频内容分析不可用 trackId={} stage={} failureType={}", trackId, stage, failure.getClass().getSimpleName());
            response.getCitations().clear();
            return message(response, "unavailable", "semantic".equals(stage)
                    ? "字幕内容分析或结果校验暂不可用，本次没有返回未经校验的生成内容。请稍后重试或缩小片段范围。"
                    : "审核字幕读取或版本复核暂不可用，本次不返回旧缓存内容。请稍后核对来源。");
        }
    }

    private ChatResponse semantic(ChatResponse response, KnowledgeSourceSnapshot source, long revision, List<TranscriptCue> cues,
                                  String fingerprint, String mode, long cutoff, String task) {
        List<TranscriptCue> evidenceCues = "overview".equals(mode) ? summaryEvidence(cues) : cues;
        return semanticEvidence(response, source, revision, evidenceCues, fingerprint, mode, cutoff, task);
    }

    private List<TranscriptCue> summaryEvidence(List<TranscriptCue> cues) {
        List<TranscriptCue> evidence = new ArrayList<>();
        for (int first = 0; first < cues.size();) {
            TranscriptCue initial = cues.get(first);
            StringBuilder text = new StringBuilder(initial.text());
            long end = initial.endMs();
            int next = first + 1;
            while (next < cues.size() && next - first < 3 && text.length() + cues.get(next).text().length() + 1 <= 300) {
                text.append('\n').append(cues.get(next).text());
                end = Math.max(end, cues.get(next).endMs());
                next++;
            }
            evidence.add(new TranscriptCue(initial.startMs(), end, text.toString()));
            first = next;
        }
        return List.copyOf(evidence);
    }

    private String semanticFailureReason(RuntimeException failure) {
        if (failure instanceof ChatGenerationException generated) {
            return generated.reason().name().toLowerCase(Locale.ROOT);
        }
        if (failure instanceof AudioClaimVerifier.VerificationFailure verification) {
            return verification.reason();
        }
        return switch (failure.getMessage() == null ? "" : failure.getMessage()) {
            case "Unknown subtitle reference" -> "unknown_reference";
            case "Missing subtitle reference" -> "missing_reference";
            case "Unsupported numeric claim" -> "unsupported_number";
            case "Unvalidated analysis line too long" -> "analysis_line_too_long";
            case "No validated analysis answer" -> "no_validated_answer";
            case "Audio source changed" -> "source_changed";
            default -> "validation_other";
        };
    }

    private String retainSupportedClaims(String candidate, List<AudioClaimVerifier.ClaimDecision> decisions,
                                         List<TranscriptCue> cues, LinkedHashSet<Integer> used) {
        Map<Integer, AudioClaimVerifier.ClaimDecision> byId = decisions.stream()
                .collect(java.util.stream.Collectors.toMap(AudioClaimVerifier.ClaimDecision::id, decision -> decision));
        StringBuilder retained = new StringBuilder();
        used.clear();
        int claimId = 0;
        for (String line : candidate.lines().filter(value -> !value.isBlank()).toList()) {
            var matcher = Pattern.compile("【([1-9][0-9]*)】").matcher(line);
            LinkedHashSet<Integer> references = new LinkedHashSet<>();
            while (matcher.find()) {
                references.add(AudioClaimVerifier.referenceNumber(matcher.group(1), cues.size()) - 1);
            }
            if (references.isEmpty()) {
                if (!line.trim().matches("未查到确切信息[。.!！]?")) {
                    throw new AudioClaimVerifier.VerificationFailure("missing_reference");
                }
                retained.append(line).append('\n');
                continue;
            }
            claimId++;
            var decision = byId.get(claimId);
            if (decision == null) throw new AudioClaimVerifier.VerificationFailure("verifier_schema_mismatch");
            if (decision.supported()) {
                retained.append(line).append('\n');
                used.addAll(references);
            }
        }
        if (claimId != decisions.size()) throw new AudioClaimVerifier.VerificationFailure("verifier_schema_mismatch");
        if (retained.isEmpty()) throw new AudioClaimVerifier.VerificationFailure("no_supported_claims");
        return retained.toString();
    }

    private ChatResponse semanticEvidence(ChatResponse response, KnowledgeSourceSnapshot source, long revision, List<TranscriptCue> cues,
                                  String fingerprint, String mode, long cutoff, String task) {
        String modelKey = properties.getChat().getBaseUrl() + "|" + properties.getChat().getModel() + "|" + properties.getChat().getStreamMaxTokens();
        String promptVersion = PromptTemplate.fingerprint(PromptTemplate.AUDIO_SYSTEM, PromptTemplate.AUDIO_USER,
                PromptTemplate.AUDIO_SCOPE_PUBLISHED, PromptTemplate.AUDIO_SCOPE_CUTOFF,
                PromptTemplate.AUDIO_OVERVIEW, PromptTemplate.AUDIO_HIGHLIGHTS, PromptTemplate.AUDIO_QUESTION,
                PromptTemplate.AUDIO_VERIFY_SYSTEM, PromptTemplate.AUDIO_VERIFY_USER);
        String key = "ai:audio:semantic:" + KnowledgeText.hash("semantic-v5-strict-claims|" + source.id() + "|" + revision + "|" + fingerprint + "|" + mode + "|" + cutoff + "|" + task + "|" + modelKey + "|" + promptVersion);
        boolean cacheable = !"auto".equalsIgnoreCase(properties.getChat().getModel());
        Runnable validate = () -> {
            AiExecution execution = AiExecution.current(); if (execution != null) execution.check();
            var current = source(source.id());
            if (!current.eligible() || !fingerprint.equals(KnowledgeText.fingerprint(current.title(), current.content(), true))) throw new IllegalStateException("Audio source changed");
        };
        String cached = cacheable ? redis.opsForValue().get(key) : null;
        if (cached != null && cached.length() < 20000) {
            try {
                var node = json.readTree(cached);
                List<Integer> used = new ArrayList<>();
                for (JsonNode value : node.path("used")) { if (!value.isIntegralNumber() || !value.canConvertToInt() || value.asInt() < 0 || value.asInt() >= cues.size()) throw new IllegalStateException("Invalid analysis cache"); used.add(value.asInt()); }
                if (!node.path("answer").isTextual() || used.size() > 4) throw new IllegalStateException("Invalid analysis cache");
                validate.run();
                response.setAnswer(node.path("answer").asText());
                addCitations(response, source, revision, cues, used);
                response.setRetrievalMode("audio-semantic-cache"); response.setQueryStatus("ok");
                metrics.add("audio.semantic.cache_hits", 1);
                return response;
            } catch (java.io.IOException failure) { redis.delete(key); }
        }
        String lock = key + ":lock";
        String owner = java.util.UUID.randomUUID().toString();
        if (!Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(lock, owner, Duration.ofSeconds(120)))) return message(response, "unavailable", "相同范围的问题正在分析，请先核对已有回复，不自动重复调用模型。");
        try {
            StringBuilder evidence = new StringBuilder();
            for (int index = 0; index < cues.size(); index++) evidence.append('【').append(index + 1).append("】 ").append(cues.get(index).text()).append('\n');
            String scope = cutoff == Long.MAX_VALUE ? PromptTemplate.AUDIO_SCOPE_PUBLISHED.text()
                    : PromptTemplate.AUDIO_SCOPE_CUTOFF.render(Map.of("cutoff", String.valueOf(cutoff)));
            String system = PromptTemplate.AUDIO_SYSTEM.render(Map.of("scope", scope));
            String action = "overview".equals(mode) ? PromptTemplate.AUDIO_OVERVIEW.text()
                    : "highlights".equals(mode) ? PromptTemplate.AUDIO_HIGHLIGHTS.text() : PromptTemplate.AUDIO_QUESTION.text();
            StringBuilder pending = new StringBuilder();
            StringBuilder answer = new StringBuilder();
            LinkedHashSet<Integer> used = new LinkedHashSet<>();
            int[] lines = {0};
            boolean[] outputLimited = {false};
            java.util.function.Consumer<String> flush = line -> {
                if (line.isBlank() || outputLimited[0]) return;
                if (lines[0] >= 3 || answer.length() + line.length() > 1600) {
                    outputLimited[0] = true;
                    metrics.add("audio.semantic.output_limited", 1);
                    return;
                }
                var references = Pattern.compile("【([1-9][0-9]*)】").matcher(line);
                LinkedHashSet<Integer> lineUsed = new LinkedHashSet<>();
                while (references.find()) {
                    lineUsed.add(AudioClaimVerifier.referenceNumber(references.group(1), cues.size()) - 1);
                }
                if (lineUsed.isEmpty() && !line.trim().matches("未查到确切信息[。.!！]?")) throw new IllegalStateException("Missing subtitle reference");
                String grounded = lineUsed.stream().map(index -> cues.get(index).text()).collect(java.util.stream.Collectors.joining("\n"));
                AnswerSegments.requireNumbers(line.replaceAll("【[0-9]+】", ""), grounded);
                LinkedHashSet<Integer> nextUsed = new LinkedHashSet<>(used);
                nextUsed.addAll(lineUsed);
                if (nextUsed.size() > 4) {
                    outputLimited[0] = true;
                    metrics.add("audio.semantic.output_limited", 1);
                    return;
                }
                validate.run();
                used.addAll(lineUsed);
                lines[0]++;
                String text = line.strip() + "\n";
                answer.append(text);
            };
            chat.stream(system, PromptTemplate.AUDIO_USER.render(Map.of(
                    "action", action, "task", task, "evidence", evidence.toString())), delta -> {
                pending.append(delta);
                int end;
                while ((end = pending.indexOf("\n")) >= 0) { String line = pending.substring(0, end); pending.delete(0, end + 1); flush.accept(line); }
                if (pending.length() > 2048) throw new IllegalStateException("Unvalidated analysis line too long");
            });
            if (!pending.isEmpty()) flush.accept(pending.toString());
            if (answer.isEmpty()) throw new IllegalStateException("No validated analysis answer");
            List<AudioClaimVerifier.ClaimDecision> decisions = AudioClaimVerifier.verify(answer.toString(), cues, chat, json);
            List<AudioClaimVerifier.ClaimDecision> rejected = decisions.stream().filter(decision -> !decision.supported()).toList();
            if (!rejected.isEmpty()) {
                String diagnostic = rejected.stream().map(decision -> "claim=" + decision.id()
                        + ",evidenceRefs=" + decision.evidenceRefs()
                        + ",evidenceRangesMs=" + decision.evidenceRefs().stream()
                        .map(index -> cues.get(index - 1).startMs() + "-" + cues.get(index - 1).endMs()).toList()
                        + ",reasonCodes=" + decision.reasons())
                        .collect(java.util.stream.Collectors.joining(";"));
                log.warn("音频摘要主张核验未通过 trackId={} rejectedClaims={}", source.id(), diagnostic);
            }
            String candidateAnswer = answer.toString();
            answer.setLength(0);
            answer.append(retainSupportedClaims(candidateAnswer, decisions, cues, used));
            if (used.isEmpty()) {
                answer.setLength(0);
                answer.append("这次还没找到足够可靠的依据来回答。可以补充一句原文，或缩小到具体片段，我再帮你核对。\n");
            }
            validate.run();
            response.setAnswer(answer.toString()); response.setQueryStatus(used.isEmpty() ? "empty" : "ok"); response.setRetrievalMode("audio-semantic");
            response.getCitations().clear();
            addCitations(response, source, revision, cues, new ArrayList<>(used));
            AiExecution execution = AiExecution.current();
            if (execution != null) {
                execution.mediaEvidence(response);
                answer.toString().lines().forEach(line -> execution.emit(line + "\n"));
            }
            if (cacheable && !used.isEmpty()) {
                try { redis.opsForValue().set(key, json.writeValueAsString(java.util.Map.of("answer", answer.toString(), "used", used)), Duration.ofSeconds(ttlSeconds)); }
                catch (Exception failure) { metrics.add("audio.semantic.cache_unavailable", 1); }
            }
            return response;
        } finally {
            try { redis.execute(new org.springframework.data.redis.core.script.DefaultRedisScript<Long>("if redis.call('get',KEYS[1]) == ARGV[1] then return redis.call('del',KEYS[1]) else return 0 end", Long.class), List.of(lock), owner); }
            catch (RuntimeException failure) { metrics.add("audio.semantic.cache_unavailable", 1); }
        }
    }

    private void addCitations(ChatResponse response, KnowledgeSourceSnapshot source, long revision, List<TranscriptCue> cues, List<Integer> indices) {
        for (Integer index : indices) {
            var cue = cues.get(index);
            ChatResponse.Citation citation = new ChatResponse.Citation();
            citation.setTrackId(source.id()); citation.setSourceKind("transcript"); citation.setSourceId(source.id());
            citation.setRevisionId(revision); citation.setStartMs(cue.startMs()); citation.setEndMs(cue.endMs());
            citation.setTitle(source.title() + " · 【" + (index + 1) + "】");
            citation.setSnippet(cue.text());
            response.getCitations().add(citation);
        }
    }

    void verifyRevision(ChatRequest request) {
        if (request.getTrackId() == null) throw new GuiguException(409, "原声音不明确，请编辑后重新提问");
        long revision = currentRevision(request.getTrackId());
        ChatAttemptService.checkRevision(request, revision);
        request.setSourceVersion(Long.toString(revision));
    }

    long currentRevision(long trackId) {
        var current = source(trackId);
        if (!current.eligible() || current.content() == null)
            throw new GuiguException(410, "原字幕已撤回或不再公开");
        var header = Pattern.compile("^审核字幕；专辑ID=[0-9]+；声音ID=" + trackId + "；版本=([0-9]+)\\n")
                .matcher(current.content());
        if (!header.find()) throw new GuiguException(503, "暂时无法核对字幕版本");
        return Long.parseLong(header.group(1));
    }

    private KnowledgeSourceSnapshot source(long trackId) {
        var result = assistant.snapshots(List.of(trackId));
        if (result == null || !Integer.valueOf(200).equals(result.getCode()) || result.getData() == null || result.getData().size() != 1
                || result.getData().get(0) == null || !Objects.equals(result.getData().get(0).id(), trackId)) throw new IllegalStateException("Transcript eligibility unavailable");
        return result.getData().get(0);
    }

    private List<Integer> select(List<TranscriptCue> cues, String mode, String task) {
        LinkedHashMap<String, Integer> unique = new LinkedHashMap<>();
        for (int index = 0; index < cues.size(); index++) unique.putIfAbsent(cues.get(index).text(), index);
        List<Integer> indices = new ArrayList<>(unique.values());
        if ("overview".equals(mode)) {
            var chosen = new LinkedHashSet<Integer>();
            long first = cues.get(0).startMs();
            long last = cues.stream().mapToLong(TranscriptCue::endMs).max().orElse(first);
            for (int segment = 0; segment < 3; segment++) {
                long target = first + (long) ((last - first) * (segment / 3.0));
                indices.stream().filter(index -> !chosen.contains(index)).min(Comparator.comparingLong(index -> Math.abs(cues.get(index).startMs() - target)))
                        .ifPresent(chosen::add);
            }
            return chosen.stream().sorted().toList();
        }
        List<String> terms = LiteralEvidence.terms(task);
        return indices.stream().filter(index -> LiteralEvidence.support(cues.get(index).text(), terms) > 0)
                .sorted(Comparator.<Integer>comparingInt(index -> LiteralEvidence.support(cues.get(index).text(), terms)).reversed().thenComparingInt(Integer::intValue))
                .limit(3).sorted().toList();
    }

    private List<Integer> cached(String key, int size) {
        try {
            String value = redis.opsForValue().get(key);
            if (value == null || value.length() > 128) return null;
            JsonNode values = json.readTree(value);
            if (!values.isArray() || values.isEmpty() || values.size() > 3) return null;
            List<Integer> result = new ArrayList<>();
            for (JsonNode item : values) {
                if (!item.isIntegralNumber() || !item.canConvertToInt() || item.asInt() < 0 || item.asInt() >= size || result.contains(item.asInt())) return null;
                result.add(item.asInt());
            }
            return result;
        } catch (Exception failure) { return null; }
    }

    private void cache(String key, List<Integer> indices) {
        try { redis.opsForValue().set(key, json.writeValueAsString(indices), Duration.ofSeconds(ttlSeconds)); }
        catch (Exception failure) { metrics.add("audio.extractive.cache_unavailable", 1); }
    }

    private ChatResponse message(ChatResponse response, String status, String text) {
        response.setQueryStatus(status);
        response.setAnswer(text);
        return response;
    }

    private String time(long milliseconds) {
        long seconds = milliseconds / 1000;
        return String.format(Locale.ROOT, "%d:%02d.%03d", seconds / 60, seconds % 60, milliseconds % 1000);
    }
}
