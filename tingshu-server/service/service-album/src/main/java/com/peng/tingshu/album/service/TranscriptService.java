package com.peng.tingshu.album.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.peng.tingshu.album.mapper.AlbumInfoMapper;
import com.peng.tingshu.album.mapper.TrackInfoMapper;
import com.peng.tingshu.album.repository.TranscriptRepository;
import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.common.util.AuthContextHolder;
import com.peng.tingshu.model.album.TrackInfo;
import com.peng.tingshu.user.client.UserInfoFeignClient;
import com.peng.tingshu.vo.album.KnowledgeSourcePage;
import com.peng.tingshu.vo.album.KnowledgeSourceSnapshot;
import com.peng.tingshu.vo.album.TranscriptCue;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
public class TranscriptService {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSSSSS");
    private final TranscriptRepository repository;
    private final TranscriptParser parser;
    private final TrackInfoMapper tracks;
    private final AlbumInfoMapper albums;
    private final PlaybackService playback;
    private final UserInfoFeignClient users;
    private final ObjectMapper json;

    public TranscriptService(TranscriptRepository repository, TranscriptParser parser, TrackInfoMapper tracks,
                             AlbumInfoMapper albums, PlaybackService playback, UserInfoFeignClient users, ObjectMapper json) {
        this.repository = repository;
        this.parser = parser;
        this.tracks = tracks;
        this.albums = albums;
        this.playback = playback;
        this.users = users;
        this.json = json;
    }

    public Map<String, Object> published(long trackId) {
        TrackInfo track = track(trackId);
        requirePublishedTrack(track);
        playback.resolve(trackId);
        var row = repository.published(trackId);
        if (row == null || !Objects.equals(track.getMediaFileId(), row.get("media_file_id"))) {
            return Map.of("trackId", trackId, "available", false, "cues", List.of());
        }
        return Map.of("trackId", trackId, "available", true, "revisionId", row.get("id"),
                "sourceName", row.get("source_name"), "cues", cues(row));
    }

    public Map<String, Object> submissions(long trackId) {
        track(trackId);
        long userId = user();
        boolean admin = admin(userId);
        return Map.of("canReview", admin, "records", repository.revisions(trackId, userId, admin));
    }

    @Transactional
    public long submit(long trackId, String format, String source, String raw, boolean rightsConfirmed) {
        if (!rightsConfirmed) throw new GuiguException(400, "请确认有权提交该字幕或歌词");
        if (source == null || source.isBlank() || source.length() > 200) throw new GuiguException(400, "请填写 200 字以内的字幕来源");
        long userId = user();
        repository.lockTrack(trackId);
        TrackInfo track = track(trackId);
        requirePublishedTrack(track);
        playback.resolve(trackId);
        if (track.getMediaDuration() == null || track.getMediaFileId() == null) throw new GuiguException(400, "声音媒体尚未就绪");
        var cues = parser.parse(format, raw, track.getMediaDuration().multiply(java.math.BigDecimal.valueOf(1000)).longValue());
        String encoded;
        try { encoded = json.writeValueAsString(cues); }
        catch (com.fasterxml.jackson.core.JsonProcessingException failure) { throw new IllegalStateException("字幕编码失败", failure); }
        return repository.submit(trackId, track.getMediaFileId(), userId, format, source.trim(), raw, encoded, hash(encoded));
    }

    public Map<String, Object> preview(long id) {
        var row = requireRevision(id);
        long userId = user();
        boolean administrator = admin(userId);
        if (((Number) row.get("submitter_id")).longValue() != userId && !administrator) throw new GuiguException(403, "无权读取此字幕版本");
        TrackInfo track = track(((Number) row.get("track_id")).longValue());
        if (!administrator) playback.resolve(track.getId());
        return Map.of("id", id, "trackId", track.getId(), "status", row.get("status"), "sourceName", row.get("source_name"),
                "cues", cues(row));
    }

    @Transactional
    public void review(long id, String decision, String reason) {
        long userId = user();
        if (!admin(userId)) throw new GuiguException(403, "只有内容管理员可以审核字幕");
        if (!List.of("approved", "rejected", "withdrawn").contains(decision == null ? "" : decision)) throw new GuiguException(400, "审核操作无效");
        if (reason == null || reason.isBlank() || reason.length() > 500) throw new GuiguException(400, "请填写 500 字以内的审核说明");
        var initial = requireRevision(id);
        long trackId = ((Number) initial.get("track_id")).longValue();
        repository.lockTrack(trackId);
        var row = requireRevision(id);
        String state = (String) row.get("status");
        if (!("withdrawn".equals(decision) ? "approved".equals(state) : "pending".equals(state))) throw new GuiguException(409, "字幕状态已变化，请刷新");
        if ("approved".equals(decision)) {
            TrackInfo track = track(trackId);
            requirePublishedTrack(track);
            if (!Objects.equals(track.getMediaFileId(), row.get("media_file_id"))) throw new GuiguException(409, "音频已更换，请重新提交匹配字幕");
            parser.parse((String) row.get("format"), (String) row.get("raw_content"), track.getMediaDuration().multiply(java.math.BigDecimal.valueOf(1000)).longValue());
        }
        repository.review(id, trackId, userId, decision, reason.trim());
    }

    public KnowledgeSourceSnapshot knowledge(long trackId) {
        return knowledge(trackId, repository.clock());
    }

    private KnowledgeSourceSnapshot knowledge(long trackId, String updatedAt) {
        TrackInfo track = tracks.selectById(trackId);
        var row = repository.published(trackId);
        var album = track == null ? null : albums.selectById(track.getAlbumId());
        boolean eligible = row != null && track != null && album != null && "1".equals(track.getIsOpen())
                && "0501".equals(track.getStatus()) && "1".equals(album.getIsOpen()) && "0301".equals(album.getStatus())
                && "0101".equals(album.getPayType()) && Objects.equals(track.getMediaFileId(), row.get("media_file_id"));
        boolean demonstration = eligible && String.valueOf(row.get("source_name")).contains("演示")
                && cues(row).stream().allMatch(cue -> "嘟嘟嘟嘟".equals(cue.text()));
        if (demonstration) eligible = false;
        String title = eligible ? album.getAlbumTitle() + " · " + track.getTrackTitle()
                : demonstration ? "原创演示字幕（不用于知识检索）" : "不可索引字幕";
        if (title.length() > 200) title = title.substring(0, 200);
        StringBuilder content = new StringBuilder();
        if (eligible) {
            content.append("审核字幕；专辑ID=").append(album.getId()).append("；声音ID=").append(trackId).append("；版本=").append(row.get("id")).append('\n');
            for (var cue : cues(row)) {
                content.append('[').append(cue.startMs()).append("ms–").append(cue.endMs()).append("ms] ").append(cue.text()).append('\n');
            }
        }
        return new KnowledgeSourceSnapshot(trackId, title, content.toString(), updatedAt, eligible);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<KnowledgeSourceSnapshot> snapshots(List<Long> ids) {
        if (ids == null || ids.isEmpty() || ids.size() > 100 || ids.stream().anyMatch(id -> id == null || id <= 0)) throw new GuiguException(400, "字幕编号无效");
        String observedAt = repository.clock();
        return ids.stream().map(id -> knowledge(id, observedAt)).toList();
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public KnowledgeSourcePage changes(String afterTime, long afterId, String upperTime, int limit) {
        LocalDateTime.parse(afterTime, TIME);
        String upper = upperTime == null ? repository.clock() : upperTime;
        LocalDateTime.parse(upper, TIME);
        if (afterId < 0 || limit < 1 || limit > 100) throw new GuiguException(400, "字幕扫描范围无效");
        return new KnowledgeSourcePage(upper, repository.changed(afterTime, afterId, upper, limit).stream()
                .map(change -> knowledge(change.trackId(), change.updatedAt())).toList());
    }

    private void requirePublishedTrack(TrackInfo track) {
        var album = albums.selectById(track.getAlbumId());
        if (album == null || !"0301".equals(album.getStatus()) || !"0501".equals(track.getStatus())) throw new GuiguException(404, "声音尚未发布");
    }

    private TrackInfo track(long id) {
        var track = tracks.selectById(id);
        if (track == null) throw new GuiguException(404, "声音不存在");
        return track;
    }

    private Map<String, Object> requireRevision(long id) {
        var row = repository.revision(id);
        if (row == null) throw new GuiguException(404, "字幕版本不存在");
        return row;
    }

    private long user() {
        Long userId = AuthContextHolder.getUserId();
        if (userId == null) throw new GuiguException(208, "请先登录");
        return userId;
    }

    private boolean admin(long id) {
        var result = users.isContentAdmin(id);
        if (result == null || !Integer.valueOf(200).equals(result.getCode())) throw new GuiguException(503, "权限校验暂不可用");
        return Boolean.TRUE.equals(result.getData());
    }

    private String hash(String text) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8))); }
        catch (java.security.NoSuchAlgorithmException failure) { throw new IllegalStateException(failure); }
    }

    private List<TranscriptCue> cues(Map<String, Object> row) {
        try { return json.readValue((String) row.get("cues_json"), new TypeReference<List<TranscriptCue>>() { }); }
        catch (com.fasterxml.jackson.core.JsonProcessingException failure) { throw new IllegalStateException("字幕版本数据无效", failure); }
    }
}
