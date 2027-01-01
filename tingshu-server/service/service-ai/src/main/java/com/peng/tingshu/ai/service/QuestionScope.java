package com.peng.tingshu.ai.service;

import com.alibaba.fastjson.JSONObject;
import com.peng.tingshu.ai.vo.ChatRequest;
import com.peng.tingshu.ai.vo.ChatResponse;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.regex.Pattern;

final class QuestionScope {
    private static final Pattern TITLE = Pattern.compile("《([^》]{1,80})》");
    private static final Pattern QUOTE = Pattern.compile("[“‘「\"]([^”’」\"]{1,180})[”’」\"]");
    private static final Pattern FOLLOW_UP = Pattern.compile("(?s).*(当前|正在播放|这首|这张|这段|这句|这个声音|该声音|该专辑|这位|这个用户|他的|她的|它的|刚才|谁唱的|介绍一下|多少集).*");
    private static final Pattern QUESTION_START = Pattern.compile("^(?:请问|帮我)?(?:怎么|如何|能否|是否|有没有|介绍|查找|搜索|谁唱的|这首|这张|这位|他的|她的|《)");

    private QuestionScope() { }

    static String withoutTitles(String question) {
        return QUOTE.matcher(TITLE.matcher(question).replaceAll("")).replaceAll("");
    }

    static String title(String question) {
        var title = TITLE.matcher(question);
        if (title.find()) return title.group(1).trim();
        String intent = QUOTE.matcher(question).replaceAll("");
        if (intent.matches(".*(原文|歌词|字幕|这句|这段|解释|什么意思|为什么).*")) return null;
        var quote = QUOTE.matcher(question);
        return intent.matches(".*(查找|搜索|有没有|介绍|简介|作者|分类|标签|上架).*") && quote.find()
                ? quote.group(1).trim() : null;
    }

    static List<String> parts(String question) {
        var boundary = AudioContentService.BOUNDARY.matcher(question);
        if (boundary.matches()) {
            List<String> tasks = new ArrayList<>(parts(boundary.group(2)));
            tasks.set(0, question.substring(0, boundary.start(2)) + tasks.get(0));
            return tasks;
        }
        List<String> parts = new ArrayList<>();
        StringBuilder part = new StringBuilder();
        char closing = 0;
        int parentheses = 0;
        for (int index = 0; index < question.length(); index++) {
            char character = question.charAt(index);
            if (closing != 0) {
                part.append(character);
                if (character == closing) closing = 0;
                continue;
            }
            if (character == '《' || character == '“' || character == '‘' || character == '"' || character == '「') {
                closing = character == '《' ? '》' : character == '“' ? '”' : character == '‘' ? '’' : character == '「' ? '」' : '"';
                part.append(character);
                continue;
            }
            if (character == '(' || character == '（') parentheses++;
            if (character == ')' || character == '）') parentheses = Math.max(0, parentheses - 1);
            int separator = 0;
            if (parentheses == 0) {
                if ("；;？?\n".indexOf(character) >= 0) separator = 1;
                else {
                    for (String connector : List.of("并且", "还有", "另外", "顺便")) {
                        if (question.startsWith(connector, index)
                                && QUESTION_START.matcher(question.substring(index + connector.length()).stripLeading()).find()) {
                            separator = connector.length(); break;
                        }
                    }
                    if (separator == 0) {
                        for (String connector : List.of("以及", "同时", "和", "与", "及")) {
                            if (question.startsWith(connector, index) && QUESTION_START.matcher(question.substring(index + connector.length()).stripLeading()).find()) {
                            String remainder = question.substring(index + connector.length()).stripLeading();
                            if (List.of("和", "与", "及").contains(connector) && remainder.matches("(?s)^《[^》]{1,80}》分别由谁演唱.*")) break;
                                separator = connector.length();
                                break;
                            }
                        }
                    }
                    if (separator == 0 && "，,".indexOf(character) >= 0
                            && !question.substring(index + 1).stripLeading().matches("(?s)^(?:是否|是不是|能否|能不能|就|也就)?(?:说明|代表|意味着|等于|保证|证明).*")
                            && question.substring(index + 1).stripLeading().matches("(?s)^(请|帮我|怎么|如何|能否|是否|有没有|介绍|查找|搜索|我还|它|这首|这张|他的|她的|字幕|歌词|会员|订单|余额|退款|支付).+")) separator = 1;
                }
            }
            if (separator > 0) {
                addPart(parts, part);
                index += separator - 1;
            } else part.append(character);
        }
        addPart(parts, part);
        return parts.isEmpty() ? List.of(question) : parts;
    }

    private static void addPart(List<String> parts, StringBuilder part) {
        String value = part.toString().replaceAll("^[，,。\\s]+|[，,。\\s]+$", "");
        if (!value.isBlank()) {
            boolean constraint = value.matches("(?s)^(?:请)?(?:只|仅|不要|别|避免|务必|必须|用|以|按).*(?:回答|回复|说明|解释|引用|原文|字幕|推测|推断|猜测|编造|简短|简洁|剧透).*")
                    && !value.matches("(?s).*(?:是谁|多少|哪首|能否|是否|有没有|怎么|如何|为什么|什么场景).*");
            constraint |= value.matches("(?is)^(?:please\\s+)?(?:(?:answer|respond|reply|explain|use|cite)\\s+(?:only|solely|exclusively)\\b|(?:do not|don't|never)\\s+(?:guess|invent|speculate)\\b).*")
                    || value.matches("(?s)^(?:字幕|歌詞|原文|公開資料)(?:だけ|のみ|に基づいて).*");
            constraint |= value.matches("(?s)^(?:没有|缺少|不足|无法确认).*(?:证据|依据|原文|章节).*(?:不要|不得|不能|不应|就说|说明|标明).*");
            if (constraint && !parts.isEmpty()) parts.set(parts.size() - 1, parts.getLast() + "；" + value);
            else parts.add(value);
        }
        part.setLength(0);
    }

    static boolean explicitSubject(String question) {
        return withoutTitles(question).matches("(?is).*(?:当前页面|本页|播放器[中里]?|(?:正在|现在|当前)(?:在)?(?:播放(?!列表)|听|聆听)|今聴いている|現在再生中|now playing|currently playing|on this page).*");
    }

    static boolean followUp(String question) { return FOLLOW_UP.matcher(question).matches(); }

    static boolean conflictingReference(ChatRequest request) {
        String question = request.getQuestion();
        if (title(question) != null || SongQuestionService.contentReference(question) != null) return false;
        return question.matches("(?s).*(这位|这个用户|他的|她的).*") && request.getCreatorId() == null
                && (request.getAlbumId() != null || request.getTrackId() != null)
                || question.matches("(?s).*(这首|这句|这个声音|该声音|谁唱的).*") && request.getTrackId() == null
                && (request.getAlbumId() != null || request.getCreatorId() != null)
                || question.matches("(?s).*(这张|该专辑).*") && request.getAlbumId() == null && request.getCreatorId() != null;
    }

    static boolean multipleTitles(String question) {
        var titles = TITLE.matcher(question);
        return titles.find() && titles.find();
    }

    static ChatRequest resolve(ChatRequest original, ChatSessionService.SessionState session) {
        ChatRequest scoped = copy(original, original.getQuestion());
        String question = original.getQuestion().trim();
        if (original.getRetryTraceId() != null && (original.getTrackId() != null
                || original.getAlbumId() != null || original.getCreatorId() != null)) return scoped;
        SongQuestionService.ContentReference namedContent = SongQuestionService.contentReference(question);
        if (title(question) != null || namedContent != null) {
            Long currentTrack = namedContent == null ? null : scoped.getTrackId();
            clearEntities(scoped);
            if (currentTrack != null && currentTrack > 0) scoped.setTrackId(currentTrack);
        } else if (!explicitSubject(question) && followUp(question) && original.getAlbumId() == null && original.getTrackId() == null
                && original.getCreatorId() == null && original.getRankingCategoryId() == null) {
            JSONObject slots = session.getSlots();
            if (slots != null) {
                scoped.setAlbumId(slots.getLong("albumId"));
                scoped.setTrackId(slots.getLong("trackId"));
                scoped.setCreatorId(slots.getLong("creatorId"));
            }
        }
        return scoped;
    }

    static void clearEntities(ChatRequest request) {
        request.setAlbumId(null);
        request.setTrackId(null);
        request.setPlaybackPositionMs(null);
        request.setSourceVersion(null);
        request.setCreatorId(null);
        request.setRankingCategoryId(null);
        request.setRankingDimension(null);
    }

    static ChatRequest copy(ChatRequest original, String question) {
        ChatRequest scoped = new ChatRequest();
        scoped.setQuestion(question);
        scoped.setSessionId(original.getSessionId());
        scoped.setRetryTraceId(original.getRetryTraceId());
        scoped.setAlbumId(original.getAlbumId());
        scoped.setTrackId(original.getTrackId());
        scoped.setCreatorId(original.getCreatorId());
        scoped.setRankingCategoryId(original.getRankingCategoryId());
        scoped.setRankingDimension(original.getRankingDimension());
        scoped.setAnalysisMode(original.getAnalysisMode());
        scoped.setPagePath(original.getPagePath());
        scoped.setPageTitle(original.getPageTitle());
        scoped.setPlaybackPositionMs(original.getPlaybackPositionMs());
        scoped.setSourceVersion(original.getSourceVersion());
        scoped.setSpoilerUntilMs(original.getSpoilerUntilMs());
        return scoped;
    }

    static JSONObject slots(ChatResponse payload, String question) {
        JSONObject slots = new JSONObject();
        if (payload == null || !"ok".equals(payload.getQueryStatus())) return slots;
        String intent = QUOTE.matcher(TITLE.matcher(question).replaceAll("")).replaceAll("");
        if (parts(question).size() > 1 || intent.matches("(?s).*(多少首|几首|有哪些|有什么|列表|列出|推荐|热门|最新|排行|排名|榜单).*")) return slots;
        var tracks = new LinkedHashSet<Long>();
        var albums = new LinkedHashSet<Long>();
        var creators = new LinkedHashSet<Long>();
        for (var item : payload.getBusinessEvidence()) {
            if (item == null) continue;
            String path = item.path();
            if (path == null) continue;
            if ("catalog".equals(item.source())) {
                if (path.matches("/track/[1-9][0-9]*")) tracks.add(Long.valueOf(path.substring(7)));
                if (path.matches("/album/[1-9][0-9]*")) albums.add(Long.valueOf(path.substring(7)));
            } else if ("creator".equals(item.source()) && path.matches("/creator/[1-9][0-9]*")) {
                creators.add(Long.valueOf(path.substring(9)));
            }
        }
        for (var item : payload.getCitations()) {
            if (item != null && "transcript".equals(item.getSourceKind())) {
                Long trackId = item.getTrackId();
                if (trackId != null && trackId > 0) tracks.add(trackId);
            }
        }
        if (creators.size() == 1 && tracks.isEmpty()) slots.put("creatorId", creators.iterator().next());
        else if (creators.isEmpty() && tracks.size() == 1 && albums.size() <= 1) slots.put("trackId", tracks.iterator().next());
        else if (creators.isEmpty() && tracks.isEmpty() && albums.size() == 1) slots.put("albumId", albums.iterator().next());
        return slots;
    }
}
