package com.peng.tingshu.album.service;

import com.peng.tingshu.album.repository.CatalogAssistantRepository;
import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.common.util.MongoUtil;
import com.peng.tingshu.model.comment.Comment;
import com.peng.tingshu.vo.album.CatalogEvidence;
import com.peng.tingshu.vo.album.CatalogQuery;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Service
public class CatalogAssistantService {
    private final CatalogAssistantRepository repository;
    private final MongoTemplate mongo;

    public CatalogAssistantService(CatalogAssistantRepository repository, MongoTemplate mongo) {
        this.repository = repository;
        this.mongo = mongo;
    }

    public List<CatalogEvidence> query(CatalogQuery request) {
        if (request == null || (request.albumId() != null && request.albumId() <= 0)
                || (request.trackId() != null && request.trackId() <= 0)) throw new GuiguException(400, "专辑查询参数无效");
        Long albumId = request.albumId();
        if (request.trackId() != null) {
            Long parent = repository.albumForTrack(request.trackId());
            if (parent == null || (albumId != null && !albumId.equals(parent))) return List.of();
            albumId = parent;
        }
        List<CatalogEvidence> evidence = new ArrayList<>();
        for (var row : repository.find(request.keyword(), albumId, request.mode())) {
            long id = ((Number) row.get("id")).longValue();
            String text = "读取时间=" + Instant.now() + "；专辑ID=" + id + "；标题=" + plain(row.get("album_title"), 200)
                    + "；集数=" + row.get("include_track_count") + "；完结标记=" + row.get("is_finished")
                    + "；累计播放=" + row.get("plays") + "；分类=" + repository.category(((Number) row.get("category3_id")).longValue())
                    + "；标签=" + repository.tags(id) + "；简介=" + plain(row.get("album_intro"), 600);
            if ("ranking".equals(request.mode())) text = "当前可见专辑累计播放量降序结果（非日榜、非热度榜）：" + text;
            evidence.add(new CatalogEvidence(id, plain(row.get("album_title"), 200), "/album/" + id, text, "catalog"));
            if (request.comments() && evidence.stream().noneMatch(item -> "comments".equals(item.source()))) {
                try {
                    Criteria scope = Criteria.where("albumId").is(id).and("content").ne(null).and("replyCommentId").is("0");
                    if (request.trackId() != null) scope.and("trackId").is(request.trackId());
                    var samples = mongo.find(new Query(scope).with(Sort.by(Sort.Direction.DESC, "createTime", "_id")).limit(5),
                            Comment.class, MongoUtil.getCollectionName(MongoUtil.MongoCollectionEnum.COMMENT, id));
                    String opinions = samples.stream().map(item -> "[" + item.getCreateTime() + "] " + plain(item.getContent(), 200)).collect(java.util.stream.Collectors.joining("\n"));
                    evidence.add(new CatalogEvidence(id, "最新评论样本", "/album/" + id,
                            "仅为最多5条最新评论的用户观点，不能代表所有听众或作为剧情事实：\n" + (opinions.isBlank() ? "暂无评论" : opinions), "comments"));
                } catch (RuntimeException failure) {
                    evidence.add(new CatalogEvidence(id, "评论暂不可用", "/album/" + id, "评论读取失败，不能推断听众评价。", "comments"));
                }
            }
        }
        return evidence;
    }

    private String plain(Object value, int maximum) {
        String text = value == null ? "" : value.toString().replaceAll("<[^>]*>", "").replaceAll("[\\p{Cc}]", " ");
        return text.substring(0, Math.min(text.length(), maximum));
    }


    public List<CatalogEvidence> listeningContext(Long albumId, Long trackId, int limit) {
        if ((albumId != null && albumId <= 0) || (trackId != null && trackId <= 0) || limit < 1 || limit > 6) {
            throw new GuiguException(400, "收听上下文参数无效");
        }
        if (albumId == null && trackId == null) return List.of();
        List<CatalogEvidence> result = new ArrayList<>();
        Long resolvedAlbum = albumId;
        if (trackId != null) {
            var row = repository.publicTrack(trackId);
            if (row == null || (albumId != null && albumId != ((Number) row.get("album_id")).longValue())) return List.of();
            resolvedAlbum = ((Number) row.get("album_id")).longValue();
            result.add(new CatalogEvidence(resolvedAlbum, plain(row.get("track_title"), 200), "/track/" + trackId,
                    "当前公开声音；所在专辑=" + plain(row.get("album_title"), 200) + "；不能据此评价旋律或歌词。", "listening"));
        } else {
            var albums = repository.find(null, albumId, null);
            if (albums.isEmpty()) return List.of();
            result.add(new CatalogEvidence(albumId, plain(albums.get(0).get("album_title"), 200), "/album/" + albumId,
                    "当前公开专辑，未指定具体声音。", "listening"));
        }
        for (var row : repository.publicAlbumTracks(resolvedAlbum, trackId, limit)) {
            result.add(new CatalogEvidence(resolvedAlbum, plain(row.get("track_title"), 200), "/track/" + ((Number) row.get("id")).longValue(),
                    "同一公开专辑中的其他声音；不表示旋律相似，也不表示同一演唱者的全部作品。", "listening"));
        }
        return result;
    }

    public List<Long> publicTrackIds(List<Long> ids) {
        if (ids == null || ids.isEmpty() || ids.size() > 100 || ids.stream().anyMatch(id -> id == null || id <= 0)) throw new GuiguException(400, "声音编号范围无效");
        return repository.publicTrackIds(ids);
    }

    public List<com.peng.tingshu.vo.album.CatalogCategory> categories() { return repository.categories(); }
}
