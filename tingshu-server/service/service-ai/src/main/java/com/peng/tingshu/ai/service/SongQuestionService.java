package com.peng.tingshu.ai.service;

import com.peng.tingshu.ai.vo.ChatResponse;
import com.peng.tingshu.album.client.AlbumInfoFeignClient;
import com.peng.tingshu.vo.album.CatalogEvidence;
import com.peng.tingshu.vo.album.PublicSongMatch;
import org.springframework.stereotype.Service;

import java.text.Normalizer;
import java.util.Set;
import java.util.List;
import java.util.regex.Pattern;

@Service
public class SongQuestionService {
    private static final Pattern COUNT = Pattern.compile("^(?:歌手)?(.{1,80}?)(?:的(?:歌(?:曲)?|作品)(?:当前平台|平台|曲库)?(?:一共|总共)?有|(?:在)?(?:当前平台|平台|曲库)?(?:一共|总共)?有)(?:多少|几)首(?:歌(?:曲)?|作品)?$");
    private static final Pattern TITLE = Pattern.compile("^(?:(?:当前)?(?:平台|曲库)(?:里|中)?)?(?:有没有|有)(.{1,180}?)(?:这首歌(?:曲)?)?(?:吗|么)?$");
    private static final Pattern CATALOG_SONG_EXISTENCE = Pattern.compile("^(?:(?:当前)?(?:平台|曲库)(?:里|中)?)(?:有没有|有)(.{1,180}?)(?:这首歌(?:曲)?)?(?:吗|么)$");
    private static final Pattern LYRIC = Pattern.compile("^(.{2,180}?)[，,。\\s]*(?:这(?:句|段)?(?:歌词)?)?(?:是|出自|来自)(?:哪(?:个|一)?(?:首)?(?:歌(?:曲)?|声音|曲目)|什么(?:歌(?:曲)?|声音))(?:里|中|中的)?(?:的(?:歌词)?)?$");
    private static final Pattern TITLE_EXISTENCE = Pattern.compile("^(.{2,180}?)\\s*(?:有收录吗|收录了吗|曲库里有吗|平台有吗|有没有收录)$");
    private static final Pattern QUOTED_LYRIC_SOURCE = Pattern.compile("^[‘“「\\\"](.{2,180}?)[’”」\\\"](?:是)?(?:哪(?:个|一)?(?:声音|曲目)(?:里|中)?|哪(?:一)?首歌(?:里|中的)?|什么歌(?:曲)?(?:里|中的)?)(?:的(?:歌词)?)?$");
    private static final Pattern ENGLISH_TITLE_PERFORMER = Pattern.compile("(?i)^(?:who\\s+(?:performs|sings)|who\\s+is\\s+the\\s+(?:singer|performer)\\s+of)\\s+(.{1,180})$");
    private static final Pattern ENGLISH_CONTEXT_PERFORMER = Pattern.compile(
            "(?i)^who\\s+(?:(?:sings|performs)\\s+|is\\s+the\\s+(?:singer|performer)(?:\\s+of\\s+|$))"
            + "(?:it|this\\s+(?:song|track)|the\\s+(?:song|track)\\s+(?:(?:currently|now)\\s+playing|on\\s+this\\s+page)|$)$");
    private static final Pattern JAPANESE_CONTEXT_PERFORMER = Pattern.compile("^(?:(?:この|今聴いている)?曲(?:の)?|現在再生中の曲の?)(?:歌手|歌い手|ボーカル)は誰(?:ですか)?$");
    private static final Pattern TITLE_PERFORMER = Pattern.compile("^(?:《([^》]{1,80})》里的)?[《“「\"]([^》”」\"]{1,180})[》”」\"]"
            + "(?:这首(?:公开)?曲目|这首歌(?:曲)?)?(?:的)?(?:(?:歌手|演唱者|原唱|平台署名|演唱署名|署名)(?:是谁|是哪位|是什么)|是?谁(?:演)?唱的)"
            + "(?:[，,]\\s*音频时长大约多久)?$");
    private static final Pattern NESTED_PAIR = Pattern.compile("^《([^》]{1,80})》里的《([^》\\r\\n]{1,80})》和《([^》\\r\\n]{1,80})》分别由谁演唱$");
    private static final Pattern PERFORMER = Pattern.compile(
            "^(?:(?:(?:当前|现在)?(?:正在播放|在播放|播放|正在听|在听|聆听)|播放器(?:中|里)?|当前页面(?:上)?|本页|当前)(?:的)?)?"
            + "(?:(?:这(?:首)?|该)?(?:歌(?:曲)?|声音|曲目)?(?:的)?)?(?:歌手是谁|演唱者是谁|谁唱的|是谁唱的|谁演唱的)$");
    private static final Pattern NAMED_CONTENT = Pattern.compile("^(?:请问|帮我看看|帮我了解一下|只根据|仅根据|请根据|根据|按照|请)?\\s*(?:[《“「\"]([^》”」\"]{1,80})[》”」\"](?:这首歌(?:曲)?)?|(.{1,80}?)这首歌(?:曲)?)(.+)$", Pattern.DOTALL);
    private static final Pattern APPRAISAL = Pattern.compile("(?s).*(?:这首歌(?:曲)?|歌曲|声音|音频)(?:你觉得|你认为)?(?:如何|怎么样|怎样|好听吗|值得听吗|适合我听吗)[？?。！!\\s]*$");

    private final AlbumInfoFeignClient albums;

    public SongQuestionService(AlbumInfoFeignClient albums) { this.albums = albums; }

    record Query(String mode, String term, String albumTitle) {
        Query(String mode, String term) { this(mode, term, null); }
    }

    record ContentReference(String title, String question) {}

    static boolean appraisal(String question) {
        return APPRAISAL.matcher(question).matches();
    }

    static ContentReference contentReference(String question) {
        if (question == null || parse(question) != null) return null;
        var named = NAMED_CONTENT.matcher(question.strip());
        if (!named.matches()) return null;
        String title = unquote(named.group(1) == null ? named.group(2) : named.group(1));
        String scoped = "这首歌" + named.group(3);
        if (named.group(2) != null && !appraisal(scoped)) return null;
        if (named.group(1) != null && !question.contains("这首歌")
                && !AudioContentService.contentQuestion(named.group(3))) return null;
        if (title.isBlank() || title.matches("(?s).*[《》“”「」\\r\\n].*")
                || !appraisal(scoped) && !AudioContentService.contentQuestion(scoped)) return null;
        return new ContentReference(title, scoped);
    }

    static Query parse(String text) {
        String question = Normalizer.normalize(text.strip(), Normalizer.Form.NFKC)
                .replaceFirst("^(?:请问|帮我查一下)[,，\\s]*","").replaceFirst("[?？。！!]+$","").strip();
        var titledPerformer = TITLE_PERFORMER.matcher(question);
        if (titledPerformer.matches() && !titledPerformer.group(2).isBlank()) {
            String album = titledPerformer.group(1);
            return new Query("titlePerformer", titledPerformer.group(2).strip(), album == null ? null : album.strip());
        }
        if (ENGLISH_CONTEXT_PERFORMER.matcher(question).matches()) return new Query("performer", "");
        var englishPerformer = ENGLISH_TITLE_PERFORMER.matcher(question);
        if (englishPerformer.matches() && !englishPerformer.group(1).isBlank()) return new Query("titlePerformer", englishPerformer.group(1).strip());
        var pair = NESTED_PAIR.matcher(question);
        if (pair.matches()) return new Query("titlePair", pair.group(2).strip() + "\n" + pair.group(3).strip(), pair.group(1).strip());
        if (PERFORMER.matcher(question).matches() || JAPANESE_CONTEXT_PERFORMER.matcher(question).matches()) return new Query("performer","");
        var quotedLyric = QUOTED_LYRIC_SOURCE.matcher(question);
        if (quotedLyric.matches()) return new Query("lyric", unquote(quotedLyric.group(1)));
        var lyrics = LYRIC.matcher(question);
        if (lyrics.matches()) return new Query("lyric", unquote(lyrics.group(1).replaceFirst("[，,。\\s]+$", "")));
        var count = COUNT.matcher(question);
        if (count.matches()) return new Query("count", credit(unquote(count.group(1))));
        var catalogExistence = CATALOG_SONG_EXISTENCE.matcher(question);
        if (catalogExistence.matches()) return new Query("title", unquote(catalogExistence.group(1)));
        var existence = TITLE_EXISTENCE.matcher(question);
        if (existence.matches()) return new Query("title", unquote(existence.group(1)));
        var title = TITLE.matcher(question);
        if (!QuestionScope.withoutTitles(question).matches("(?s).*(专辑|合集|有声书).*") && title.matches() && (question.contains("这首歌") || question.contains("歌曲")
                || question.contains("《") || question.contains("—"))) {
            String name = unquote(title.group(1));
            int separator = name.indexOf('—');
            if (separator >= 0) name = name.substring(0,separator) + "—" + credit(name.substring(separator + 1));
            return new Query("title",name);
        }
        return null;
    }

    private static String unquote(String value) {
        return value.strip().replaceFirst("^[《“「\"]","").replaceFirst("[》”」\"]$","").strip();
    }

    private static String credit(String value) {
        return value.replace("异世界情绪","ヰ世界情緒").replace("异世界情緒","ヰ世界情緒");
    }

    private static String normalizedName(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFKC).replaceAll("\\s+", "").toLowerCase(java.util.Locale.ROOT);
    }

    private static boolean sharedCredit(List<PublicSongMatch> rows) {
        return rows.getFirst().total() == rows.size()
                && rows.stream().allMatch(row -> row.performer() != null && !row.performer().isBlank())
                && rows.stream().map(row -> normalizedName(row.performer())).distinct().count() == 1;
    }

    static boolean sameTitle(String requested, String actual) {
        if (requested == null || requested.isBlank() || actual == null) return false;
        String term = normalizedName(requested);
        return normalizedName(actual).equals(term) || normalizedName(actual.split(" — ", 2)[0]).equals(term);
    }

    public boolean supports(String text) {
        return text != null && parse(text) != null;
    }

    static boolean isDeterministicFact(String text) {
        Query query = parse(text);
        return query != null && Set.of("performer", "titlePerformer", "titlePair", "lyric", "count", "title")
                .contains(query.mode());
    }

    public ChatResponse answer(String text, Long trackId) {
        Query query = parse(text);
        if (query == null) return null;
        return answer(query, trackId, text.contains("音频时长"));
    }

    private ChatResponse answer(Query query, Long trackId, boolean includeDuration) {
        ChatResponse response = new ChatResponse();
        response.setRetrievalMode("business");
        response.setAnswerMode("business");
        if ("titlePair".equals(query.mode())) return pair(query, response);
        if (query.mode().equals("performer") && (trackId == null || trackId <= 0)) {
            response.setQueryStatus("clarification");
            response.setAnswer("请选择播放器中的声音，或从声音详情页提问，我可以帮你核对演唱署名。");
            return response;
        }
        response.setToolsUsed(List.of("queryPublicSongs"));
        List<PublicSongMatch> rows;
        try {
            String rpcMode = query.mode().equals("titlePerformer") ? "title" : query.mode();
            var result = query.albumTitle() == null
                    ? albums.songs(rpcMode, query.term(), trackId == null ? 0 : trackId)
                    : albums.songsInAlbum("albumTitle", query.term(), 0, query.albumTitle());
            if (result == null || !Integer.valueOf(200).equals(result.getCode()) || result.getData() == null)
                throw new IllegalStateException("Catalog unavailable");
            rows = result.getData();
        } catch (RuntimeException failure) {
            QueryOutcome.checkCancellation();
            response.setQueryStatus("unavailable");
            response.setAnswer("曲库查询暂时未能完成，请稍后重试。");
            return response;
        }
        if (rows.isEmpty()) {
            response.setQueryStatus("empty");
            response.setAnswer(query.albumTitle() != null ? "在公开专辑《" + query.albumTitle() + "》范围内未查到《" + query.term() + "》的对应记录。"
                    : query.mode().equals("lyric") ? "在当前可公开查询的已审核字幕中没有找到这句原文。可以换一句连续歌词再试。"
                    : "当前公开曲库中没有查到对应记录。可以补充完整曲名或原文署名。");
            return response;
        }
        PublicSongMatch first = rows.get(0);
        boolean partialTitle = (query.mode().equals("title") || query.mode().equals("titlePerformer"))
                && rows.stream().anyMatch(row -> !sameTitle(query.term(), row.title()));
        response.setQueryStatus("ok");
        response.setBusinessEvidence(rows.stream().map(row -> new CatalogEvidence(row.albumId(),row.title(),
                "/track/" + row.trackId(),"公开曲目署名：" + (row.performer()==null ? "未标注" : row.performer()),"catalog")).toList());
        switch (query.mode()) {
            case "performer" -> response.setAnswer(first.performer()==null || first.performer().isBlank()
                    ? "当前声音没有独立演唱署名，可以从详情页核对来源。" : "《" + first.title().split(" — ",2)[0] + "》的演唱署名是 " + first.performer() + "。");
            case "titlePerformer" -> {
                if (partialTitle || (first.total() > 1 && !sharedCredit(rows))) {
                    response.setQueryStatus("clarification");
                    response.setAnswer((first.total() > rows.size() ? "仅展示前 " + rows.size() + " 条候选。" : "")
                            + "尚未唯一确认你指的版本。候选演唱署名分别为：" + rows.stream()
                            .map(row -> "《" + row.title().split(" — ",2)[0] + "》：" + (row.performer()==null || row.performer().isBlank() ? "未标注" : row.performer()))
                            .distinct().collect(java.util.stream.Collectors.joining("；")) + "。请从下方选择具体曲目。");
                } else {
                    String name = first.title().split(" — ",2)[0];
                    response.setAnswer(first.performer()==null || first.performer().isBlank()
                            ? "《" + name + "》在公开曲库中没有独立演唱署名，可以从声音详情页核对来源。"
                            : "《" + name + "》的演唱署名是 " + first.performer() + "。");
                }
                if (includeDuration) response.setAnswer(response.getAnswer() + "公开曲目署名查询不包含音频时长，请打开对应声音详情核对。");
            }
            case "count" -> response.setAnswer("按公开曲目署名（含合作演唱）查询，" + query.term() + " 共 " + first.total()
                    + " 首。同名同署名合并，演示片段除外。" + (first.total()>rows.size() ? "下方列出部分曲目。" : ""));
            default -> {
                if (first.total() > 1 || partialTitle) response.setQueryStatus("clarification");
                response.setAnswer(first.total()>1 || partialTitle ? "找到相关候选曲目，尚未唯一确认完整名称与版本，请从下方选择。" :
                        (query.mode().equals("lyric") ? "这句歌词出自 " : "曲库收录了 ") + first.title() + "。");
            }
        }
        if (query.mode().equals("lyric")) {
            for (var row : rows) {
                var citation = new ChatResponse.Citation();
                citation.setTitle(row.title());
                citation.setSourceKind("transcript");
                citation.setTrackId(row.trackId());
                citation.setSourceId(row.trackId());
                citation.setRevisionId(row.revisionId());
                citation.setStartMs(row.startMs());
                citation.setEndMs(row.endMs());
                citation.setSnippet(query.term());
                response.getCitations().add(citation);
            }
        }
        return response;
    }

    private ChatResponse pair(Query query, ChatResponse response) {
        String[] names = query.term().split("\n", 2);
        ChatResponse firstSong = answer(new Query("titlePerformer", names[0], query.albumTitle()), null, false);
        ChatResponse secondSong = answer(new Query("titlePerformer", names[1], query.albumTitle()), null, false);
        response.setToolsUsed(List.of("queryPublicSongs"));
        response.getBusinessEvidence().addAll(firstSong.getBusinessEvidence());
        response.getBusinessEvidence().addAll(secondSong.getBusinessEvidence());
        var statuses = List.of(firstSong.getQueryStatus(), secondSong.getQueryStatus());
        response.setQueryStatus(statuses.contains("unavailable") ? "unavailable"
                : statuses.stream().allMatch("ok"::equals) ? "ok"
                : statuses.stream().allMatch("empty"::equals) ? "empty" : "clarification");
        response.setAnswer(firstSong.getAnswer() + "\n" + secondSong.getAnswer());
        return response;
    }
}
