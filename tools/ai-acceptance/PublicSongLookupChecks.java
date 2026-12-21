package com.peng.tingshu.ai.service;

import com.peng.tingshu.album.client.AlbumInfoFeignClient;
import com.peng.tingshu.album.service.PublicSongLookup;
import com.peng.tingshu.common.result.Result;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import java.lang.reflect.Proxy;
import java.sql.DriverManager;

public class PublicSongLookupChecks {
    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) throws Exception {
        if (args.length > 0 && "--parse-only".equals(args[0])) {
            require("performer".equals(SongQuestionService.parse("这首歌的歌手是谁").mode()), "track singer phrasing");
            require("performer".equals(SongQuestionService.parse("当前播放歌曲的演唱者是谁").mode()), "current player phrasing");
            require("lyric".equals(SongQuestionService.parse("清风中得出小女子对爱的总结，这是哪首歌的歌词").mode()), "lyric reverse lookup phrasing");
            require("count".equals(SongQuestionService.parse("异世界情绪的歌当前平台有多少首").mode()), "credited song count phrasing");
            require("title".equals(SongQuestionService.parse("有桜の子(Live)— ヰ世界情緒/花譜这首歌吗").mode()), "credited title phrasing");
            System.out.println("5 deterministic song-question parsing checks passed");
            return;
        }
        try (var connection = DriverManager.getConnection(System.getenv("SONG_CHECK_URL"),
                System.getenv("SONG_CHECK_USER"), System.getenv("SONG_CHECK_PASSWORD"))) {
            connection.setReadOnly(true);
            var jdbc = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
            var lookup = new PublicSongLookup(jdbc);
            var album = (AlbumInfoFeignClient) Proxy.newProxyInstance(AlbumInfoFeignClient.class.getClassLoader(),
                    new Class[]{AlbumInfoFeignClient.class}, (proxy, method, values) -> {
                        require("songs".equals(method.getName()), "unexpected RPC");
                        return Result.ok(lookup.find((String) values[0], (String) values[1], (Long) values[2]));
                    });
            var service = new SongQuestionService(album);
            var count = service.answer("异世界情绪的歌当前平台有多少首", null);
            require("ok".equals(count.getQueryStatus()) && count.getAnswer().contains("共 1 首"), "credited count");
            var title = service.answer("有桜の子(Live)— ヰ世界情緒/花譜这首歌吗", null);
            require("/track/51957".equals(title.getBusinessEvidence().get(0).path()), "qualified title");
            var lyrics = service.answer("清风中得出小女子对爱的总结，这是哪首歌的歌词", null);
            var cue = lyrics.getCitations().get(0);
            require(cue.getTitle().startsWith("周末画报") && cue.getStartMs()==21080 && cue.getRevisionId()>0, "live cue and revision");
            var performer = service.answer("这首歌的歌手是谁", 51974L);
            String storedTitle = jdbc.queryForObject("select track_title from track_info where id=51974",String.class);
            require(storedTitle.startsWith("人芝居 — ") && performer.getAnswer().contains(storedTitle.split(" — ")[1]), "player credit");
            require("clarification".equals(service.answer("这首歌的歌手是谁",null).getQueryStatus()), "missing context");
            require("empty".equals(service.answer("这首歌的歌手是谁",Long.MAX_VALUE).getQueryStatus()), "unknown context");
            require("empty".equals(service.answer("有《不存在的曲目zzx9087》这首歌吗",null).getQueryStatus()), "literal miss");
            require(service.answer("请总结这一段讲了什么",51974L)==null, "keep semantic route");
            var properties = new com.peng.tingshu.ai.config.AiProperties();
            var sessions = new ChatSessionService(null, null,
                    new org.springframework.jdbc.datasource.DataSourceTransactionManager(),
                    new com.fasterxml.jackson.databind.ObjectMapper(), 30) {
                @Override public boolean allow(Long userId, String ip, int userLimit, int ipLimit) { return true; }
                @Override public SessionState load(Long userId, String sessionId) { return new SessionState(); }
                @Override public void record(Long userId, String sessionId, String question, String traceId,
                                             String status, com.peng.tingshu.ai.vo.ChatResponse response, String partialAnswer) {
                    require("completed".equals(status), "completed history");
                }
            };
            var chat = new AiChatService(properties, null, null, sessions, null, null, null, null,
                    new FaqAnswerService(null));
            var field = AiChatService.class.getDeclaredField("songQuestions");
            field.setAccessible(true);
            field.set(chat,service);
            var audio = new AudioContentService(null, null, null, new com.fasterxml.jackson.databind.ObjectMapper(), null,
                    null, properties, true, 1000, 60);
            var router = new IntentRouter(service, new CreatorQuestionService(null),
                    new RankingQueryService(null), new FaqAnswerService(null), audio,
                    new CatalogQuestionService(null), null, new com.fasterxml.jackson.databind.ObjectMapper());
            var routerField = AiChatService.class.getDeclaredField("intentRouter");
            routerField.setAccessible(true);
            routerField.set(chat, router);
            var request = new com.peng.tingshu.ai.vo.ChatRequest();
            request.setQuestion("这首歌的歌手是谁");
            request.setTrackId(51974L);
            request.setAnalysisMode("question");
            require(chat.chat(request,null,"isolated-check").getAnswer().equals(performer.getAnswer()), "player question routing");
            request.setAnalysisMode(null);
            request.setTrackId(null);
            for (String question : new String[]{"异世界情绪的歌当前平台有多少首",
                    "有桜の子(Live)— ヰ世界情緒/花譜这首歌吗", "清风中得出小女子对爱的总结，这是哪首歌的歌词"}) {
                request.setQuestion(question);
                var response = chat.chat(request,null,"isolated-check");
                require("business".equals(response.getRetrievalMode()) && !response.isHydeUsed()
                        && "ok".equals(response.getQueryStatus()), "deterministic entry " + question);
            }
            var privateTrack = jdbc.queryForObject("select count(*) from track_info t join album_info a on a.id=t.album_id "
                    + "where t.id=51973 and a.pay_type='0101' and a.is_open='1' and t.is_open='1'",Long.class);
            require(privateTrack==1, "verified public free fixture");
            System.out.println("13 live-catalog and routing regression checks passed. " + count.getAnswer() + " " + performer.getAnswer()
                    + " lyric track=" + cue.getTrackId() + " revision=" + cue.getRevisionId() + " startMs=" + cue.getStartMs());
        }
    }
}
