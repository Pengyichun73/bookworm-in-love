import com.fasterxml.jackson.databind.ObjectMapper;
import com.peng.tingshu.ai.client.ChatClient;
import com.peng.tingshu.ai.config.AiProperties;
import com.peng.tingshu.ai.config.KnowledgeSyncProperties;
import com.peng.tingshu.ai.service.AiKnowledgeMetrics;
import com.peng.tingshu.ai.service.AudioContentService;
import com.peng.tingshu.album.client.AssistantFeignClient;
import com.peng.tingshu.album.client.PublishedTranscriptFeignClient;
import com.peng.tingshu.album.mapper.AlbumInfoMapper;
import com.peng.tingshu.album.mapper.TrackInfoMapper;
import com.peng.tingshu.album.repository.TranscriptRepository;
import com.peng.tingshu.album.service.TranscriptParser;
import com.peng.tingshu.album.service.TranscriptService;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.model.album.AlbumInfo;
import com.peng.tingshu.model.album.TrackInfo;
import com.peng.tingshu.vo.album.TranscriptCue;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import java.lang.reflect.Proxy;
import java.sql.DriverManager;
import java.util.*;

public class TranscriptIsolationChecks {
    private static int passed;
    private static void check(boolean condition, String name) {
        if (!condition) throw new AssertionError(name);
        passed++;
        System.out.println("PASS " + name);
    }

    private static void rejectsSource(java.lang.reflect.Method filter, Object knowledge, Map<String, Object> row,
                                      Map<Long, com.peng.tingshu.ai.client.QdrantClient.Hit> hits, String outcome, String name) throws Exception {
        try {
            filter.invoke(knowledge, List.of(row), hits);
            throw new AssertionError(name);
        } catch (java.lang.reflect.InvocationTargetException failure) {
            check(failure.getCause().getClass().getName().equals("com.peng.tingshu.ai.service.KnowledgeSourceException")
                    && failure.getCause().getMessage().equals(outcome), name);
        }
    }

    @SuppressWarnings("unchecked")
    private static <Type> Type proxy(Class<Type> type, java.lang.reflect.InvocationHandler handler) {
        return (Type) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler);
    }

    private static class MemoryRedis extends StringRedisTemplate {
        final Map<String, String> cache = new HashMap<>();
        final ValueOperations<String, String> values = proxy(ValueOperations.class, (instance, method, arguments) -> {
            return switch (method.getName()) {
                case "get" -> cache.get(arguments[0]);
                case "set" -> { cache.put((String) arguments[0], (String) arguments[1]); yield null; }
                default -> throw new UnsupportedOperationException(method.getName());
            };
        });
        @Override public ValueOperations<String, String> opsForValue() { return values; }
    }

    private static void shadow(JdbcTemplate jdbc, String table, String condition) {
        List<Map<String, Object>> originals = jdbc.queryForList("SELECT * FROM " + table + " WHERE " + condition);
        if (originals.isEmpty()) throw new IllegalStateException("Fixture source missing");
        String definition = (String) jdbc.queryForMap("SHOW CREATE TABLE " + table).get("Create Table");
        jdbc.execute(definition.replaceFirst("CREATE TABLE", "CREATE TEMPORARY TABLE"));
        for (Map<String, Object> original : originals) {
            String columns = String.join(",", original.keySet().stream().map(column -> "`" + column + "`").toList());
            String placeholders = String.join(",", Collections.nCopies(original.size(), "?"));
            jdbc.update("INSERT INTO " + table + " (" + columns + ") VALUES (" + placeholders + ")", original.values().toArray());
        }
    }

    public static void main(String[] arguments) throws Exception {
        var json = new ObjectMapper();
        var properties = new AiProperties();
        var metrics = new AiKnowledgeMetrics(null, new KnowledgeSyncProperties()) {
            @Override public void add(String name, double amount) { }
        };
        try (var connection = DriverManager.getConnection(System.getenv("TRANSCRIPT_CHECK_JDBC"), System.getenv("TRANSCRIPT_CHECK_USER"), System.getenv("TRANSCRIPT_CHECK_PASSWORD"))) {
            var jdbc = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
            long trackId = 51983L;
            long albumId = jdbc.queryForObject("SELECT album_id FROM track_info WHERE id=?", Long.class, trackId);
            long revisionId = jdbc.queryForObject("SELECT revision_id FROM track_transcript_publication WHERE track_id=?", Long.class, trackId);
            shadow(jdbc, "track_info", "id=" + trackId);
            shadow(jdbc, "album_info", "id=" + albumId);
            shadow(jdbc, "track_transcript_revision", "id=" + revisionId);
            shadow(jdbc, "track_transcript_publication", "track_id=" + trackId);
            String originalMedia = jdbc.queryForObject("SELECT media_file_id FROM track_info WHERE id=?", String.class, trackId);
            var tracks = proxy(TrackInfoMapper.class, (instance, method, values) -> {
                if (!method.getName().equals("selectById")) throw new UnsupportedOperationException(method.getName());
                var row = jdbc.queryForMap("SELECT * FROM track_info WHERE id=? AND is_deleted=0", values[0]);
                var track = new TrackInfo();
                track.setId(((Number) row.get("id")).longValue()); track.setAlbumId(((Number) row.get("album_id")).longValue());
                track.setTrackTitle((String) row.get("track_title")); track.setMediaFileId((String) row.get("media_file_id"));
                track.setIsOpen((String) row.get("is_open")); track.setStatus((String) row.get("status"));
                return track;
            });
            var albums = proxy(AlbumInfoMapper.class, (instance, method, values) -> {
                if (!method.getName().equals("selectById")) throw new UnsupportedOperationException(method.getName());
                var row = jdbc.queryForMap("SELECT * FROM album_info WHERE id=? AND is_deleted=0", values[0]);
                var album = new AlbumInfo(); album.setId(((Number) row.get("id")).longValue());
                album.setAlbumTitle((String) row.get("album_title")); album.setPayType((String) row.get("pay_type"));
                album.setIsOpen((String) row.get("is_open")); album.setStatus((String) row.get("status"));
                return album;
            });
            var repository = new TranscriptRepository(jdbc);
            var source = new TranscriptService(repository, new TranscriptParser(), tracks, albums, null, null, json);
            var sourceUnavailable = new java.util.concurrent.atomic.AtomicBoolean();
            var assistant = proxy(AssistantFeignClient.class, (instance, method, values) -> {
                if (sourceUnavailable.get()) throw new IllegalStateException("isolated source outage");
                if (method.getName().equals("snapshots")) {
                    return Result.ok(List.of(source.knowledge(trackId)));
                }
                throw new UnsupportedOperationException(method.getName());
            });
            var published = proxy(PublishedTranscriptFeignClient.class, (instance, method, values) -> {
                var row = repository.published(trackId);
                return Result.ok(Map.of("trackId", trackId, "available", true, "revisionId", row.get("id"), "cues", json.readTree((String) row.get("cues_json"))));
            });
            var redis = new MemoryRedis();
            var audio = new AudioContentService(assistant, published, redis, json, metrics, new ChatClient(properties, metrics), properties, true, 100000, 3600);
            check(source.knowledge(trackId).eligible(), "published-baseline-eligible");
            var initialSource = source.knowledge(trackId);
            var transactionManager = new org.springframework.jdbc.datasource.DataSourceTransactionManager(jdbc.getDataSource());
            var chunker = new com.peng.tingshu.ai.service.KnowledgeChunker(
                    new com.peng.tingshu.ai.config.KnowledgeRetrievalProperties(), null, properties);
            var store = new com.peng.tingshu.ai.service.KnowledgeSyncStore(
                    jdbc, transactionManager, new KnowledgeSyncProperties(), properties, chunker);
            var knowledge = new com.peng.tingshu.ai.service.KnowledgeBaseService(
                    store, null, null, transactionManager, metrics, assistant, null,
                    new com.peng.tingshu.ai.config.KnowledgeRetrievalProperties());
            var filter = com.peng.tingshu.ai.service.KnowledgeBaseService.class.getDeclaredMethod("currentCandidates", List.class, Map.class);
            filter.setAccessible(true);
            var staleRow = Map.<String, Object>of("id", 1L, "revision_id", revisionId, "point_id", "isolated-previous-point", "source_kind", "transcript", "source_id", trackId,
                    "content", initialSource.content(), "document_hash", com.peng.tingshu.ai.service.KnowledgeText.fingerprint(initialSource.title(), initialSource.content(), true));
            var hits = Map.of(1L, new com.peng.tingshu.ai.client.QdrantClient.Hit(
                    "isolated-previous-point", .99, 1L, initialSource.title(), initialSource.content()));
            check(((List<?>) filter.invoke(knowledge, List.of(staleRow), hits)).size() == 1, "baseline-vector-candidate-accepted");
            var baseline = audio.query("字幕概览", trackId, "summary", null);
            check("ok".equals(baseline.getQueryStatus()) && !baseline.getCitations().isEmpty(), "baseline-produces-current-evidence");
            check(!redis.cache.isEmpty(), "baseline-populates-isolated-cache");
            jdbc.update("UPDATE track_info SET media_file_id=? WHERE id=?", "isolated-media-version-v2", trackId);
            check(!source.knowledge(trackId).eligible(), "T16-old-publication-media-mismatch-ineligible");
            rejectsSource(filter, knowledge, staleRow, hits, "SOURCE_INVALID", "T16-stale-vector-candidate-rejected");
            var changed = audio.query("字幕概览", trackId, "summary", null);
            check("empty".equals(changed.getQueryStatus()) && changed.getCitations().isEmpty(), "T16-no-stale-cached-answer");
            jdbc.update("UPDATE track_info SET media_file_id=? WHERE id=?", originalMedia, trackId);
            check(source.knowledge(trackId).eligible(), "isolated-media-restored");
            sourceUnavailable.set(true);
            var unavailable = audio.query("字幕概览", trackId, "summary", null);
            check("unavailable".equals(unavailable.getQueryStatus()) && unavailable.getCitations().isEmpty(), "U10-source-outage-does-not-reuse-cache");
            rejectsSource(filter, knowledge, staleRow, hits, "SOURCE_UNAVAILABLE", "U10-source-outage-rejects-vector-candidate");
            sourceUnavailable.set(false);
            repository.review(revisionId, trackId, 11L, "withdrawn", "仅限数据库连接内临时表的隔离验收");
            check(jdbc.queryForObject("SELECT revision_id FROM track_transcript_publication WHERE track_id=?", Long.class, trackId) == null, "T17-publication-pointer-cleared");
            check("withdrawn".equals(jdbc.queryForObject("SELECT status FROM track_transcript_revision WHERE id=?", String.class, revisionId)), "T17-revision-withdrawn");
            check(!source.knowledge(trackId).eligible(), "T17-withdrawn-source-ineligible");
            rejectsSource(filter, knowledge, staleRow, hits, "SOURCE_INVALID", "T17-stale-vector-candidate-rejected");
            var withdrawn = audio.query("字幕概览", trackId, "summary", null);
            check("empty".equals(withdrawn.getQueryStatus()) && withdrawn.getCitations().isEmpty(), "T17-no-stale-cached-answer");
            var grouping = AudioContentService.class.getDeclaredMethod("summaryEvidence", List.class);
            grouping.setAccessible(true);
            var units = (List<TranscriptCue>) grouping.invoke(audio, List.of(new TranscriptCue(0, 1000, "两人"), new TranscriptCue(1000, 2000, "一起寻找花"), new TranscriptCue(2000, 3000, "低头落泪"), new TranscriptCue(3000, 4000, "后续")));
            check(units.size() == 2 && units.get(0).text().contains("两人\n一起寻找花\n低头落泪"), "summary-joins-adjacent-support");
            check(units.get(0).startMs() == 0 && units.get(0).endMs() == 3000, "summary-preserves-evidence-range");
            var bounded = (List<TranscriptCue>) grouping.invoke(audio, List.of(new TranscriptCue(0, 1000, "已结束")));
            check(bounded.size() == 1 && !bounded.get(0).text().contains("后续"), "summary-does-not-add-out-of-scope-cues");
            var overlapping = (List<TranscriptCue>) grouping.invoke(audio, List.of(new TranscriptCue(0, 10000, "较长句"), new TranscriptCue(1000, 2000, "重叠短句")));
            check(overlapping.get(0).endMs() == 10000, "summary-retains-overlapping-evidence-end");
        } finally { metrics.close(); }
        System.out.println("PASSED=" + passed);
        System.out.println("Temporary tables disappear with this JDBC connection; real media and publication unchanged.");
    }
}
