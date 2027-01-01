package com.peng.tingshu.user.service;

import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.common.constant.SystemConstant;
import com.peng.tingshu.common.rabbit.constant.MqConst;
import com.peng.tingshu.common.rabbit.service.RabbitService;
import com.peng.tingshu.common.util.MongoUtil;
import com.peng.tingshu.model.user.UserCollect;
import com.peng.tingshu.model.user.UserListenProcess;
import com.peng.tingshu.model.user.UserSubscribe;
import com.peng.tingshu.model.comment.Comment;
import com.peng.tingshu.model.comment.CommentPraise;
import com.peng.tingshu.vo.user.OfficialPlaylist;
import com.peng.tingshu.vo.album.TrackStatMqVo;
import com.peng.tingshu.album.client.AssistantFeignClient;
import org.bson.types.ObjectId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Date;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.time.Duration;

@Service
public class McpPersonalFacade {
    private final OfficialPlaylistService playlists;
    private final BookshelfService bookshelves;
    private final PersonalProfileService profiles;
    private final MongoTemplate mongo;
    private final JdbcTemplate jdbc;
    private final McpActionPreviewService previews;
    private final RabbitService rabbit;
    private final StringRedisTemplate redis;
    private final TransactionTemplate transactions;
    private final AssistantFeignClient transcripts;
    private final String catalog;
    private final String aiSchema;
    @Value("${ai.sessions.retention-days:${AI_SESSION_RETENTION_DAYS:30}}")
    private int aiRetentionDays = 30;

    private java.time.LocalDateTime aiCutoff() {
        return java.time.LocalDateTime.now().minusDays(Math.max(1, aiRetentionDays));
    }

    public McpPersonalFacade(OfficialPlaylistService playlists, BookshelfService bookshelves, PersonalProfileService profiles,
                             MongoTemplate mongo, JdbcTemplate jdbc, McpActionPreviewService previews, RabbitService rabbit, StringRedisTemplate redis,
                             PlatformTransactionManager transactions, AssistantFeignClient transcripts,
                             @Value("${creator.catalog-schema:tingshu_album}") String schema,
                             @Value("${mcp.ai-schema:tingshu_ai}") String aiSchema) {
        if (!schema.matches("[a-zA-Z0-9_]{1,64}")) throw new IllegalArgumentException("Invalid catalog schema");
        if (!aiSchema.matches("[a-zA-Z0-9_]{1,64}")) throw new IllegalArgumentException("Invalid AI schema");
        this.playlists = playlists;
        this.bookshelves = bookshelves;
        this.profiles = profiles;
        this.mongo = mongo;
        this.jdbc = jdbc;
        this.previews = previews;
        this.rabbit = rabbit;
        this.redis = redis;
        this.transactions = new TransactionTemplate(transactions);
        this.transcripts = transcripts;
        this.catalog = "`" + schema + "`.";
        this.aiSchema = "`" + aiSchema + "`.";
    }

    public List<OfficialPlaylist.StyleOption> styles(long userId) { requireUser(userId); return playlists.styles(); }

    public Map<String, Object> recommendation(long userId, String kind, Long category3Id) {
        OfficialPlaylist value = playlists.playlist(userId, kind, category3Id, false);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("kind", value.kind()); result.put("title", value.title()); result.put("basis", value.basis());
        result.put("explanation", value.explanation()); result.put("generatedAt", value.generatedAt()); result.put("tracks", value.tracks());
        if (value.category3Id() != null) result.put("category3Id", value.category3Id());
        if (value.categoryName() != null) result.put("categoryName", value.categoryName());
        return result;
    }

    public Map<String, Object> bookshelf(long userId) {
        BookshelfService.Snapshot snapshot = bookshelves.read(userId);
        List<Map<String, Object>> shelves = snapshot.playlists().stream().map(shelf -> Map.<String, Object>of(
                "id", shelf.id(), "name", shelf.name(), "updatedAt", shelf.updatedAt(),
                "items", shelf.items().stream().map(item -> Map.of("kind", item.kind(), "id", item.id(), "albumId", item.albumId(),
                        "title", item.title(), "creator", item.creator(), "coverUrl", item.cover())).toList())).toList();
        return Map.of("revision", snapshot.revision(), "playlists", shelves);
    }

    public Map<String, Object> collections(long userId, int page, int size) {
        PageBounds bounds = bounds(page, size);
        Query query = Query.query(Criteria.where("userId").is(userId));
        String collection = MongoUtil.getCollectionName(MongoUtil.MongoCollectionEnum.USER_COLLECT, userId);
        long total = mongo.count(query.limit(-1), UserCollect.class, collection);
        List<UserCollect> rows = mongo.find(query.with(Sort.by(Sort.Direction.DESC, "createTime")).skip(bounds.skip()).limit(bounds.size()), UserCollect.class, collection);
        Map<Long, Map<String, Object>> tracks = publicTracks(rows.stream().map(UserCollect::getTrackId).toList());
        List<Map<String, Object>> items = new ArrayList<>();
        for (UserCollect row : rows) {
            Map<String, Object> track = tracks.get(row.getTrackId());
            if (track == null) continue;
            items.add(Map.of("trackId", track.get("id"), "albumId", track.get("album_id"), "title", plain(track.get("track_title")),
                    "albumTitle", plain(track.get("album_title")), "coverUrl", plain(track.get("cover_url")), "path", "/track/" + track.get("id")));
        }
        return page(items, total, bounds);
    }

    public Map<String, Object> subscriptions(long userId, int page, int size) {
        PageBounds bounds = bounds(page, size);
        Query query = Query.query(Criteria.where("userId").is(userId));
        String collection = MongoUtil.getCollectionName(MongoUtil.MongoCollectionEnum.USER_SUBSCRIBE, userId);
        long total = mongo.count(query.limit(-1), UserSubscribe.class, collection);
        List<UserSubscribe> rows = mongo.find(query.with(Sort.by(Sort.Direction.DESC, "createTime")).skip(bounds.skip()).limit(bounds.size()), UserSubscribe.class, collection);
        Map<Long, Map<String, Object>> albums = publicAlbums(rows.stream().map(UserSubscribe::getAlbumId).toList());
        List<Map<String, Object>> items = new ArrayList<>();
        for (UserSubscribe row : rows) {
            Map<String, Object> album = albums.get(row.getAlbumId());
            if (album == null) continue;
            items.add(Map.of("albumId", album.get("id"), "title", plain(album.get("album_title")), "coverUrl", plain(album.get("cover_url")),
                    "trackCount", album.get("include_track_count"), "path", "/album/" + album.get("id")));
        }
        return page(items, total, bounds);
    }

    public Map<String, Object> listeningSummary(long userId) {
        PersonalProfileService.ListenPage page = profiles.listens(userId, 1, 8);
        List<Map<String, Object>> recent = page.records().stream().filter(PersonalProfileService.Listen::available).map(this::listen).toList();
        return Map.of("visibleRecentCount", recent.size(), "recent", recent);
    }

    public Map<String, Object> recentTrack(long userId) {
        UserListenProcess record = mongo.findOne(Query.query(Criteria.where("userId").is(userId).and("isShow").is(1).and("trackId").gt(0))
                .with(Sort.by(Sort.Direction.DESC, "updateTime")).limit(1), UserListenProcess.class,
                MongoUtil.getCollectionName(MongoUtil.MongoCollectionEnum.USER_LISTEN_PROCESS, userId));
        if (record == null) return Map.of("status", "empty");
        Map<Long, Map<String, Object>> tracks = publicTracks(List.of(record.getTrackId()));
        Map<String, Object> track = tracks.get(record.getTrackId());
        if (track == null) return Map.of("status", "unavailable");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", "ok");
        result.put("trackId", track.get("id"));
        result.put("albumId", track.get("album_id"));
        result.put("title", plain(track.get("track_title")));
        result.put("albumTitle", plain(track.get("album_title")));
        result.put("positionSeconds", record.getBreakSecond() == null ? BigDecimal.ZERO : record.getBreakSecond());
        if (record.getUpdateTime() != null) result.put("updatedAt", record.getUpdateTime());
        result.put("path", "/track/" + track.get("id"));
        return result;
    }

    public Map<String, Object> playback(long userId, long trackId) {
        requireUser(userId);
        if (trackId <= 0) throw new GuiguException(400, "声音编号无效");
        Map<String, Object> track = publicTracks(List.of(trackId)).get(trackId);
        if (track == null) return Map.of("status", "unavailable");
        UserListenProcess record = mongo.findOne(Query.query(Criteria.where("userId").is(userId).and("trackId").is(trackId).and("isShow").is(1)),
                UserListenProcess.class, MongoUtil.getCollectionName(MongoUtil.MongoCollectionEnum.USER_LISTEN_PROCESS, userId));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", record == null ? "empty" : "ok");
        result.put("trackId", track.get("id"));
        result.put("albumId", track.get("album_id"));
        result.put("title", plain(track.get("track_title")));
        result.put("positionSeconds", record == null || record.getBreakSecond() == null ? BigDecimal.ZERO : record.getBreakSecond());
        if (record != null && record.getUpdateTime() != null) result.put("updatedAt", record.getUpdateTime());
        result.put("path", "/track/" + track.get("id"));
        return result;
    }

    public Map<String, Object> profile(long userId) {
        requireUser(userId);
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT nickname,avatar_url AS avatarUrl,intro FROM user_info WHERE id=? AND is_deleted=0", userId);
        if (rows.isEmpty()) throw new GuiguException(404, "账号不可用");
        Map<String, Object> identity = rows.get(0);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("nickname", plain(identity.get("nickname")));
        result.put("avatarUrl", plain(identity.get("avatarUrl")));
        result.put("introduction", plain(identity.get("intro")));
        result.put("publicAlbumCount", jdbc.queryForObject("SELECT COUNT(*) FROM " + catalog
                + "album_info WHERE user_id=? AND is_deleted=0 AND is_open='1' AND status='0301'", Long.class, userId));
        result.put("collectionCount", mongo.count(Query.query(Criteria.where("userId").is(userId)),
                MongoUtil.getCollectionName(MongoUtil.MongoCollectionEnum.USER_COLLECT, userId)));
        result.put("subscriptionCount", mongo.count(Query.query(Criteria.where("userId").is(userId)),
                MongoUtil.getCollectionName(MongoUtil.MongoCollectionEnum.USER_SUBSCRIBE, userId)));
        return result;
    }

    public Map<String, Object> messages(long userId, String sessionId, int limit) {
        requireUser(userId);
        if (sessionId == null || !sessionId.matches("[a-zA-Z0-9_-]{1,100}")) throw new GuiguException(400, "会话标识无效");
        int bounded = Math.max(1, Math.min(20, limit));
        List<Map<String, Object>> sessions = jdbc.queryForList(
                "SELECT id FROM " + aiSchema + "ai_chat_session WHERE user_id=? AND session_id=? AND is_deleted=0 AND update_time>=?",
                userId, sessionId, aiCutoff());
        if (sessions.isEmpty()) return Map.of("status", "empty", "messages", List.of());
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT m.role,v.status,m.query_status AS queryStatus,m.content,m.create_time AS createdAt FROM " + aiSchema + "ai_chat_message m"
                        + " JOIN " + aiSchema + "ai_chat_attempt v ON m.user_id=v.user_id AND m.session_id=v.session_id AND m.trace_id=v.trace_id"
                        + " WHERE m.user_id=? AND m.session_id=? AND v.question_time>=?"
                        + " ORDER BY v.turn_no DESC,m.id DESC LIMIT ?", userId, sessionId, aiCutoff(), bounded);
        List<Map<String, Object>> messages = new ArrayList<>();
        for (int index = rows.size() - 1; index >= 0; index--) {
            Map<String, Object> row = rows.get(index);
            String content = plain(row.get("content"));
            boolean truncated = content.length() > 2000;
            Map<String, Object> message = new LinkedHashMap<>();
            message.put("role", plain(row.get("role")));
            message.put("status", plain(row.get("status")));
            message.put("queryStatus", plain(row.get("queryStatus")));
            message.put("content", truncated ? content.substring(0, 2000) : content);
            message.put("truncated", truncated);
            if (row.get("createdAt") != null) message.put("createdAt", row.get("createdAt"));
            messages.add(message);
        }
        return Map.of("status", messages.isEmpty() ? "empty" : "ok", "sessionId", sessionId, "messages", messages);
    }

    public Map<String, Object> previewCollection(long userId, long trackId, boolean collected) {
        Map<String, Object> track = requirePublicTrack(userId, trackId);
        return previews.create(userId, plan("set_track_collected", "收藏", collected ? "加入收藏" : "取消收藏",
                Map.of("trackId", trackId, "collected", collected, "title", plain(track.get("track_title")))));
    }

    public Map<String, Object> previewSubscription(long userId, long albumId, boolean subscribed) {
        Map<String, Object> album = requirePublicAlbum(userId, albumId);
        return previews.create(userId, plan("set_album_subscribed", "订阅", subscribed ? "订阅专辑" : "取消订阅",
                Map.of("albumId", albumId, "subscribed", subscribed, "title", plain(album.get("album_title")))));
    }

    public Map<String, Object> previewBookshelf(long userId, String shelfId, String kind, long contentId, boolean present) {
        if (shelfId != null && !shelfId.isBlank() && !shelfId.matches("[A-Za-z0-9_-]{1,80}")) throw new GuiguException(400, "书架编号无效");
        Map<String, Object> content = "track".equals(kind) ? requirePublicTrack(userId, contentId) : "album".equals(kind) ? requirePublicAlbum(userId, contentId) : null;
        if (content == null) throw new GuiguException(400, "书架内容类型无效");
        long albumId = "album".equals(kind) ? contentId : ((Number) content.get("album_id")).longValue();
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("shelfId", shelfId == null || shelfId.isBlank() ? "later" : shelfId);
        fields.put("kind", kind);
        fields.put("contentId", String.valueOf(contentId));
        fields.put("albumId", String.valueOf(albumId));
        fields.put("present", present);
        fields.put("title", plain(content.get("track".equals(kind) ? "track_title" : "album_title")));
        fields.put("creator", plain(content.get("creator")));
        fields.put("coverUrl", safeCover(plain(content.get("cover_url"))));
        return previews.create(userId, plan("set_bookshelf_item", "书架", present ? "加入书架" : "移出书架", fields));
    }
    public Map<String, Object> previewPlayback(long userId, long trackId, BigDecimal positionSeconds) {
        Map<String, Object> track = requirePublicTrack(userId, trackId);
        BigDecimal position = position(positionSeconds, track.get("media_duration"));
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("trackId", trackId); fields.put("albumId", ((Number) track.get("album_id")).longValue());
        fields.put("positionSeconds", position); fields.put("title", plain(track.get("track_title")));
        fields.put("warning", "只保存这一条播放进度，不增加播放量，也不重算推荐。");
        return previews.create(userId, plan("save_playback_position", "播放进度", "保存播放进度", fields));
    }
    public Map<String, Object> previewComment(long userId, long albumId, long trackId, String content, int score, String replyCommentId) {
        String text = commentText(content); String reply = commentId(replyCommentId, true);
        if (score < 1 || score > 10) throw new GuiguException(400, "评分须为 1～10");
        Map<String, Object> track = requirePublicTrack(userId, trackId);
        if (((Number) track.get("album_id")).longValue() != albumId) throw new GuiguException(400, "声音不属于该专辑");
        if (!"0".equals(reply)) requireOwnedOrPublicComment(albumId, trackId, reply, null);
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("albumId", albumId); fields.put("trackId", trackId); fields.put("content", text);
        fields.put("score", score); fields.put("replyCommentId", reply); fields.put("title", plain(track.get("track_title")));
        fields.put("warning", "评论会以你的脱敏昵称公开发表，并只代表个人观点。");
        return previews.create(userId, plan("create_comment", "评论", "0".equals(reply) ? "发表评论" : "回复评论", fields));
    }
    public Map<String, Object> previewCommentLike(long userId, long albumId, String commentId, boolean liked) {
        Comment comment = requireOwnedOrPublicComment(albumId, 0, commentId(commentId, false), null);
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("albumId", albumId); fields.put("commentId", comment.getId()); fields.put("liked", liked);
        fields.put("title", excerpt(comment.getContent())); fields.put("warning", "只改变你对这一条评论的点赞状态。");
        return previews.create(userId, plan("set_comment_liked", "评论点赞", liked ? "点赞评论" : "取消点赞", fields));
    }
    public Map<String, Object> previewCommentDelete(long userId, long albumId, String commentId) {
        Comment comment = requireOwnedOrPublicComment(albumId, 0, commentId(commentId, false), userId);
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("albumId", albumId); fields.put("commentId", comment.getId()); fields.put("title", excerpt(comment.getContent()));
        fields.put("warning", "删除后评论正文和点赞会移除，且不能撤销。");
        return previews.create(userId, plan("delete_my_comment", "我的评论", "删除评论", fields));
    }
    public Map<String, Object> previewSessionDelete(long userId, String sessionId) {
        String id = session(sessionId);
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT title,update_time AS updatedAt FROM " + aiSchema + "ai_chat_session WHERE user_id=? AND session_id=? AND is_deleted=0 AND update_time>=?", userId, id, aiCutoff());
        if (rows.isEmpty()) throw new GuiguException(404, "会话不存在");
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("sessionId", id); fields.put("title", plain(rows.get(0).get("title"))); fields.put("updatedAt", rows.get(0).get("updatedAt"));
        fields.put("warning", "将删除这个会话及其消息，且不能恢复。");
        return previews.create(userId, plan("delete_ai_session", "AI 会话", "删除会话", fields));
    }
    public Map<String, Object> previewRecommendationRefresh(long userId, String kind, Long category3Id) {
        requireUser(userId);
        if (!"daily".equals(kind) && !"radar".equals(kind) && !"style".equals(kind)) throw new GuiguException(400, "推荐类型无效");
        if ("style".equals(kind) && (category3Id == null || category3Id <= 0)) throw new GuiguException(400, "请选择已有三级分类");
        OfficialPlaylist current = playlists.playlist(userId, kind, "style".equals(kind) ? category3Id : null, false);
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("kind", kind); if ("style".equals(kind)) fields.put("category3Id", category3Id);
        fields.put("title", current.title()); fields.put("currentTracks", current.tracks().stream().map(OfficialPlaylist.Track::title).limit(20).toList());
        fields.put("warning", "确认后会替换这一组当前推荐；本周期只能替换一次。");
        return previews.create(userId, plan("refresh_recommendation", "官方推荐", "替换当前推荐", fields));
    }
    public Map<String, Object> ownAlbums(long userId, int page, int size) {
        requireUser(userId); PageBounds bounds = bounds(page, size);
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM " + catalog + "album_info WHERE user_id=? AND is_deleted=0", Long.class, userId);
        List<Map<String, Object>> items = jdbc.queryForList("SELECT id,album_title AS title,album_intro AS introduction,is_open AS openState,status FROM "
                + catalog + "album_info WHERE user_id=? AND is_deleted=0 ORDER BY id DESC LIMIT ? OFFSET ?", userId, bounds.size(), bounds.skip());
        return page(items, total == null ? 0 : total, bounds);
    }
    public Map<String, Object> ownTracks(long userId, long albumId, int page, int size) {
        requireOwnAlbum(userId, albumId); PageBounds bounds = bounds(page, size);
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM " + catalog + "track_info WHERE user_id=? AND album_id=? AND is_deleted=0", Long.class, userId, albumId);
        List<Map<String, Object>> items = jdbc.queryForList("SELECT id,album_id AS albumId,track_title AS title,track_intro AS introduction,is_open AS openState,status FROM "
                + catalog + "track_info WHERE user_id=? AND album_id=? AND is_deleted=0 ORDER BY order_num,id LIMIT ? OFFSET ?", userId, albumId, bounds.size(), bounds.skip());
        return page(items, total == null ? 0 : total, bounds);
    }
    public Map<String, Object> ownSubtitleSubmissions(long userId, long trackId) {
        requireUser(userId); requireOwnOrPublicTrack(userId, trackId);
        return Map.of("items", jdbc.queryForList("SELECT id,format,source_name AS sourceName,status,review_reason AS reviewReason,create_time AS createdAt FROM "
                + catalog + "track_transcript_revision WHERE track_id=? AND submitter_id=? ORDER BY id DESC LIMIT 30", trackId, userId));
    }
    public Map<String, Object> previewAlbumText(long userId, long albumId, String title, String introduction) {
        Map<String, Object> album = requireOwnAlbum(userId, albumId); String nextTitle = bounded(title, 2, 120, "标题"); String nextIntro = bounded(introduction, 0, 2000, "简介");
        return previews.create(userId, plan("update_album_text", "专辑文案", "修改标题和简介", Map.of("albumId", albumId, "title", nextTitle, "introduction", nextIntro, "previousTitle", plain(album.get("album_title")), "warning", "不会改变公开状态、价格或审核结果。")));
    }
    public Map<String, Object> previewTrackText(long userId, long trackId, String title, String introduction) {
        Map<String, Object> track = requireOwnTrack(userId, trackId); String nextTitle = bounded(title, 1, 120, "标题"); String nextIntro = bounded(introduction, 0, 2000, "简介");
        return previews.create(userId, plan("update_track_text", "声音文案", "修改标题和简介", Map.of("trackId", trackId, "title", nextTitle, "introduction", nextIntro, "previousTitle", plain(track.get("track_title")), "warning", "不会改变公开状态、音频或审核结果。")));
    }
    public Map<String, Object> previewSubtitle(long userId, long trackId, String format, String sourceName, String raw, boolean rightsConfirmed) {
        if (!rightsConfirmed) throw new GuiguException(400, "请确认有权提交该字幕或歌词");
        if (!List.of("lrc", "srt", "vtt").contains(format)) throw new GuiguException(400, "仅支持 LRC、SRT、VTT");
        String source = bounded(sourceName, 1, 200, "字幕来源"); String text = raw == null ? "" : raw.replace("\uFEFF", "");
        if (text.isBlank() || text.length() > 200_000 || text.indexOf('\0') >= 0) throw new GuiguException(400, "字幕为空、过大或包含无效字符");
        Map<String, Object> track = requireOwnOrPublicTrack(userId, trackId);
        Map<String, Object> fields = new LinkedHashMap<>(); fields.put("trackId", trackId); fields.put("format", format); fields.put("sourceName", source);
        fields.put("title", plain(track.get("track_title"))); fields.put("characters", text.length()); fields.put("_raw", text);
        fields.put("warning", "确认后只进入待审核，不会自动发布。");
        return previews.create(userId, plan("submit_subtitle", "字幕", "提交待审核字幕", fields));
    }

    public Map<String, Object> viewLibraryChange(long userId, String previewId) { return previews.view(userId, previewId); }

    public Map<String, Object> approveAndApplyLibraryChange(long userId, String previewId) {
        previews.approve(userId, previewId);
        return applyLibraryChange(userId, previewId);
    }

    public Map<String, Object> applyLibraryChange(long userId, String previewId) {
        Map<String, Object> plan = previews.consume(userId, previewId);
        String action = String.valueOf(plan.get("action"));
        boolean changed = switch (action) {
            case "set_track_collected" -> setCollected(userId, number(plan.get("trackId")), Boolean.TRUE.equals(plan.get("collected")));
            case "set_album_subscribed" -> setSubscribed(userId, number(plan.get("albumId")), Boolean.TRUE.equals(plan.get("subscribed")));
            case "set_bookshelf_item" -> setBookshelfItem(userId, plan);
            case "save_playback_position" -> savePlayback(userId, plan);
            case "create_comment" -> createComment(userId, plan);
            case "set_comment_liked" -> setCommentLiked(userId, plan);
            case "delete_my_comment" -> deleteComment(userId, plan);
            case "delete_ai_session" -> deleteSession(userId, plan);
            case "refresh_recommendation" -> refreshRecommendation(userId, plan);
            case "update_album_text" -> updateAlbumText(userId, plan);
            case "update_track_text" -> updateTrackText(userId, plan);
            case "submit_subtitle" -> submitSubtitle(userId, plan);
            default -> throw new GuiguException(400, "确认动作无效");
        };
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", "applied");
        result.put("changed", changed);
        result.put("action", action);
        result.put("title", plan.get("title"));
        if (plan.get("revisionId") != null) result.put("revisionId", plan.get("revisionId"));
        return result;
    }

    public List<Map<String, Object>> sessions(long userId, int limit) {
        int bounded = Math.max(1, Math.min(20, limit));
        return jdbc.queryForList("SELECT s.session_id AS sessionId,s.title,(SELECT COUNT(DISTINCT v.question_id)+COUNT(*) FROM "
                + aiSchema + "ai_chat_attempt v WHERE v.user_id=s.user_id AND v.session_id=s.session_id AND v.question_time>=?) AS messageCount,"
                + " CASE WHEN s.last_status='generating' AND s.update_time<DATE_SUB(CURRENT_TIMESTAMP(3),INTERVAL 120 SECOND)"
                + " THEN 'unknown' ELSE s.last_status END AS lastStatus,s.update_time AS updatedAt"
                + " FROM " + aiSchema + "ai_chat_session s WHERE s.user_id=? AND s.is_deleted=0 AND s.update_time>=?"
                + " ORDER BY s.update_time DESC,s.id DESC LIMIT ?", aiCutoff(), userId, aiCutoff(), bounded);
    }

    private Map<String, Object> listen(PersonalProfileService.Listen item) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("trackId", item.trackId()); result.put("albumId", item.albumId()); result.put("title", item.title());
        result.put("albumTitle", item.albumTitle()); result.put("path", "/track/" + item.trackId());
        if (item.coverUrl() != null) result.put("coverUrl", item.coverUrl());
        if (item.position() != null) result.put("positionSeconds", item.position());
        if (item.duration() != null) result.put("durationSeconds", item.duration());
        if (item.updatedAt() != null) result.put("updatedAt", item.updatedAt());
        return result;
    }

    private Map<Long, Map<String, Object>> publicTracks(List<Long> ids) {
        return rows("SELECT t.id,t.album_id,t.track_title,a.album_title,COALESCE(NULLIF(t.cover_url,''),a.cover_url) AS cover_url FROM "
                + catalog + "track_info t JOIN " + catalog + "album_info a ON a.id=t.album_id WHERE t.id IN (%s)"
                + " AND t.is_deleted=0 AND t.is_open='1' AND t.status='0501' AND a.is_deleted=0 AND a.is_open='1' AND a.status='0301'", ids);
    }

    private Map<Long, Map<String, Object>> publicAlbums(List<Long> ids) {
        return rows("SELECT id,album_title,cover_url,include_track_count FROM " + catalog + "album_info WHERE id IN (%s)"
                + " AND is_deleted=0 AND is_open='1' AND status='0301'", ids);
    }

    private Map<Long, Map<String, Object>> rows(String sql, List<Long> ids) {
        Map<Long, Map<String, Object>> result = new LinkedHashMap<>();
        List<Long> clean = ids.stream().filter(id -> id != null && id > 0).distinct().toList();
        if (clean.isEmpty()) return result;
        String placeholders = String.join(",", java.util.Collections.nCopies(clean.size(), "?"));
        for (Map<String, Object> row : jdbc.queryForList(sql.formatted(placeholders), clean.toArray())) result.put(((Number) row.get("id")).longValue(), row);
        return result;
    }

    private Map<String, Object> page(List<Map<String, Object>> items, long total, PageBounds bounds) {
        return Map.of("items", items, "page", bounds.page(), "pageSize", bounds.size(), "storedTotal", total, "returned", items.size());
    }

    private PageBounds bounds(int page, int size) {
        if (page < 1 || size < 1 || size > 20 || (long) page * size > 1000) throw new GuiguException(400, "分页参数无效");
        return new PageBounds(page, size);
    }

    private void requireUser(long userId) { if (userId <= 0) throw new GuiguException(401, "MCP 主体无效"); }
    private Map<String, Object> plan(String action, String target, String operation, Map<String, Object> fields) {
        Map<String, Object> plan = new LinkedHashMap<>();
        plan.put("action", action); plan.put("target", target); plan.put("operation", operation); plan.putAll(fields);
        return plan;
    }
    private Map<String, Object> requirePublicTrack(long userId, long trackId) {
        requireUser(userId);
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT t.id,t.album_id,t.track_title,a.album_title,COALESCE(u.nickname,'') AS creator,"
                + "COALESCE(NULLIF(t.cover_url,''),a.cover_url) AS cover_url,t.media_duration FROM " + catalog + "track_info t JOIN " + catalog
                + "album_info a ON a.id=t.album_id LEFT JOIN user_info u ON u.id=a.user_id WHERE t.id=? AND t.is_deleted=0 AND t.is_open='1'"
                + " AND t.status='0501' AND a.is_deleted=0 AND a.is_open='1' AND a.status='0301'", trackId);
        if (rows.isEmpty()) throw new GuiguException(404, "声音未公开");
        return rows.get(0);
    }
    private BigDecimal position(BigDecimal requested, Object durationValue) {
        if (requested == null || requested.signum() < 0 || requested.compareTo(new BigDecimal("86400")) > 0) throw new GuiguException(400, "播放进度无效");
        BigDecimal position = requested.setScale(3, RoundingMode.DOWN);
        if (durationValue instanceof BigDecimal duration && duration.signum() > 0 && position.compareTo(duration) > 0) throw new GuiguException(400, "播放进度超过音频时长");
        return position;
    }
    private boolean savePlayback(long userId, Map<String, Object> plan) {
        long trackId = number(plan.get("trackId")); Map<String, Object> track = requirePublicTrack(userId, trackId);
        BigDecimal position = position(decimal(plan.get("positionSeconds")), track.get("media_duration"));
        String limit = "mcp:playback:" + userId + ":" + trackId;
        if (!Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(limit, "1", Duration.ofSeconds(10)))) throw new GuiguException(429, "播放进度保存过于频繁");
        String collection = MongoUtil.getCollectionName(MongoUtil.MongoCollectionEnum.USER_LISTEN_PROCESS, userId);
        UserListenProcess row = mongo.findOne(Query.query(Criteria.where("userId").is(userId).and("trackId").is(trackId)), UserListenProcess.class, collection);
        boolean changed = row == null || row.getBreakSecond() == null || row.getBreakSecond().compareTo(position) != 0;
        if (row == null) { row = new UserListenProcess(); row.setId(ObjectId.get().toString()); row.setUserId(userId); row.setCreateTime(new Date()); }
        row.setAlbumId(number(track.get("album_id"))); row.setTrackId(trackId); row.setBreakSecond(position); row.setIsShow(1); row.setUpdateTime(new Date());
        mongo.save(row, collection); return changed;
    }
    private boolean createComment(long userId, Map<String, Object> plan) {
        long albumId = number(plan.get("albumId")); long trackId = number(plan.get("trackId"));
        String reply = commentId(String.valueOf(plan.get("replyCommentId")), true); String text = commentText(String.valueOf(plan.get("content")));
        int score = (int) number(plan.get("score")); Map<String, Object> track = requirePublicTrack(userId, trackId);
        if (((Number) track.get("album_id")).longValue() != albumId || score < 1 || score > 10) throw new GuiguException(400, "评论目标无效");
        if (!"0".equals(reply)) requireOwnedOrPublicComment(albumId, trackId, reply, null);
        List<Map<String, Object>> users = jdbc.queryForList("SELECT nickname,avatar_url FROM user_info WHERE id=? AND is_deleted=0", userId);
        if (users.isEmpty()) throw new GuiguException(503, "用户资料暂不可用，请稍后重试");
        Comment comment = new Comment(); comment.setId(ObjectId.get().toHexString()); comment.setAlbumId(albumId); comment.setTrackId(trackId);
        comment.setUserId(userId); comment.setNickname(mask(plain(users.get(0).get("nickname")))); comment.setAvatarUrl(plain(users.get(0).get("avatar_url")));
        comment.setContent(text); comment.setAlbumCommentScore(score); comment.setReplyCommentId(reply); comment.setCreateTime(new Date());
        mongo.insert(comment, comments(albumId)); return true;
    }
    private boolean setCommentLiked(long userId, Map<String, Object> plan) {
        long albumId = number(plan.get("albumId")); String commentId = commentId(String.valueOf(plan.get("commentId")), false); boolean liked = Boolean.TRUE.equals(plan.get("liked"));
        requireOwnedOrPublicComment(albumId, 0, commentId, null);
        Query query = Query.query(Criteria.where("albumId").is(albumId).and("commentId").is(commentId).and("userId").is(userId));
        boolean exists = mongo.exists(query, CommentPraise.class, praises(albumId)); if (exists == liked) return false;
        if (!liked) { mongo.remove(query, CommentPraise.class, praises(albumId)); return true; }
        CommentPraise reaction = new CommentPraise(); reaction.setId(ObjectId.get().toHexString()); reaction.setAlbumId(albumId);
        reaction.setCommentId(commentId); reaction.setUserId(userId); reaction.setCreateTime(new Date());
        try { mongo.insert(reaction, praises(albumId)); } catch (DuplicateKeyException ignored) { if (!mongo.exists(query, CommentPraise.class, praises(albumId))) throw ignored; }
        return true;
    }
    private boolean deleteComment(long userId, Map<String, Object> plan) {
        long albumId = number(plan.get("albumId")); String commentId = commentId(String.valueOf(plan.get("commentId")), false);
        requireOwnedOrPublicComment(albumId, 0, commentId, userId);
        Query owned = Query.query(Criteria.where("id").is(commentId).and("albumId").is(albumId).and("userId").is(userId).and("content").ne(null));
        Update tombstone = new Update().set("content", null).set("nickname", null).set("avatarUrl", null).set("albumCommentScore", null).set("praiseCount", 0);
        if (mongo.updateFirst(owned, tombstone, Comment.class, comments(albumId)).getMatchedCount() == 0) return false;
        mongo.remove(Query.query(Criteria.where("albumId").is(albumId).and("commentId").is(commentId)), CommentPraise.class, praises(albumId)); return true;
    }
    private boolean deleteSession(long userId, Map<String, Object> plan) {
        String sessionId = session(String.valueOf(plan.get("sessionId")));
        Integer changed = transactions.execute(status -> {
            jdbc.update("INSERT INTO " + aiSchema + "ai_chat_session(user_id,session_id,title,is_deleted) VALUES (?,?,'已删除会话',1) ON DUPLICATE KEY UPDATE id=id", userId, sessionId);
            jdbc.queryForList("SELECT id FROM " + aiSchema + "ai_chat_session WHERE user_id=? AND session_id=? FOR UPDATE", userId, sessionId);
            if (!jdbc.queryForList("SELECT 1 FROM " + aiSchema + "ai_chat_attempt WHERE user_id=? AND session_id=?"
                    + " AND status='generating' AND accepted_at>=DATE_SUB(CURRENT_TIMESTAMP(3),INTERVAL 120 SECOND) LIMIT 1",
                    userId, sessionId).isEmpty()) throw new GuiguException(409, "请先停止正在生成的回答");
            jdbc.update("DELETE FROM " + aiSchema + "ai_chat_attempt WHERE user_id=? AND session_id=?", userId, sessionId);
            int rows = jdbc.update("UPDATE " + aiSchema + "ai_chat_session SET is_deleted=1,title='已删除会话',message_count=0 WHERE user_id=? AND session_id=? AND is_deleted=0", userId, sessionId);
            jdbc.update("DELETE FROM " + aiSchema + "ai_chat_message WHERE user_id=? AND session_id=?", userId, sessionId); return rows;
        });
        redis.delete(List.of("ai:session:v4:" + userId + ":" + sessionId, "ai:session:v3:" + userId + ":" + sessionId, "ai:session:v2:" + userId + ":" + sessionId, "ai:session:" + userId + ":" + sessionId));
        return changed != null && changed > 0;
    }
    private boolean refreshRecommendation(long userId, Map<String, Object> plan) {
        String kind = String.valueOf(plan.get("kind")); Long category = plan.get("category3Id") == null ? null : number(plan.get("category3Id"));
        playlists.playlist(userId, kind, category, true); return true;
    }
    private boolean updateAlbumText(long userId, Map<String, Object> plan) {
        long albumId = number(plan.get("albumId")); requireOwnAlbum(userId, albumId);
        return jdbc.update("UPDATE " + catalog + "album_info SET album_title=?,album_intro=? WHERE id=? AND user_id=? AND is_deleted=0",
                bounded(String.valueOf(plan.get("title")), 2, 120, "标题"), bounded(String.valueOf(plan.get("introduction")), 0, 2000, "简介"), albumId, userId) > 0;
    }
    private boolean updateTrackText(long userId, Map<String, Object> plan) {
        long trackId = number(plan.get("trackId")); requireOwnTrack(userId, trackId);
        return jdbc.update("UPDATE " + catalog + "track_info SET track_title=?,track_intro=? WHERE id=? AND user_id=? AND is_deleted=0",
                bounded(String.valueOf(plan.get("title")), 1, 120, "标题"), bounded(String.valueOf(plan.get("introduction")), 0, 2000, "简介"), trackId, userId) > 0;
    }
    private boolean submitSubtitle(long userId, Map<String, Object> plan) {
        requireOwnOrPublicTrack(userId, number(plan.get("trackId")));
        var result = transcripts.submitTranscript(Map.of("userId", userId, "trackId", number(plan.get("trackId")), "format", plan.get("format"),
                "sourceName", plan.get("sourceName"), "raw", String.valueOf(plan.get("_raw")), "rightsConfirmed", true));
        if (result == null || result.getCode() == null || result.getCode() != 200 || result.getData() == null) throw new GuiguException(503, "字幕提交暂不可用");
        plan.put("revisionId", result.getData()); return true;
    }
    private Map<String, Object> requireOwnAlbum(long userId, long albumId) {
        requireUser(userId);
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT id,album_title FROM " + catalog + "album_info WHERE id=? AND user_id=? AND is_deleted=0", albumId, userId);
        if (rows.isEmpty()) throw new GuiguException(404, "专辑不存在或无权管理"); return rows.get(0);
    }
    private Map<String, Object> requireOwnTrack(long userId, long trackId) {
        requireUser(userId);
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT id,album_id,track_title FROM " + catalog + "track_info WHERE id=? AND user_id=? AND is_deleted=0", trackId, userId);
        if (rows.isEmpty()) throw new GuiguException(404, "声音不存在或无权管理"); return rows.get(0);
    }
    private Map<String, Object> requireOwnOrPublicTrack(long userId, long trackId) {
        requireUser(userId);
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT t.id,t.track_title,t.user_id FROM " + catalog + "track_info t JOIN " + catalog
                + "album_info a ON a.id=t.album_id WHERE t.id=? AND t.is_deleted=0 AND a.is_deleted=0 AND (t.user_id=? OR (t.is_open='1' AND t.status='0501' AND a.is_open='1' AND a.status='0301'))", trackId, userId);
        if (rows.isEmpty()) throw new GuiguException(404, "声音不可提交字幕"); return rows.get(0);
    }
    private String bounded(String value, int min, int max, String label) { String text = plain(value); if (text.length() < min || text.length() > max) throw new GuiguException(400, label + "长度无效"); return text; }
    private Comment requireOwnedOrPublicComment(long albumId, long trackId, String commentId, Long ownerId) {
        requireUser(albumId > 0 ? 1 : 0);
        Comment comment = mongo.findOne(Query.query(Criteria.where("id").is(commentId).and("albumId").is(albumId)), Comment.class, comments(albumId));
        if (comment == null || comment.getContent() == null) throw new GuiguException(404, "评论不存在");
        if (trackId > 0 && !Long.valueOf(trackId).equals(comment.getTrackId())) throw new GuiguException(400, "回复目标不属于当前声音");
        if (ownerId != null && !ownerId.equals(comment.getUserId())) throw new GuiguException(403, "只能删除本人评论");
        return comment;
    }
    private String comments(long albumId) { return MongoUtil.getCollectionName(MongoUtil.MongoCollectionEnum.COMMENT, albumId); }
    private String praises(long albumId) { return MongoUtil.getCollectionName(MongoUtil.MongoCollectionEnum.COMMENT_PRAISE, albumId); }
    private String commentText(String value) { String text = plain(value); if (text.isEmpty() || text.length() > 2000) throw new GuiguException(400, "评论内容须为 1～2000 字"); return text; }
    private String commentId(String value, boolean rootAllowed) { if (rootAllowed && "0".equals(value)) return value; if (value != null && value.matches("[A-Za-z0-9_-]{1,80}")) return value; throw new GuiguException(400, "评论编号无效"); }
    private String session(String value) { if (value != null && value.matches("[A-Za-z0-9_-]{1,100}")) return value; throw new GuiguException(400, "会话标识无效"); }
    private String excerpt(String value) { String text = plain(value); return text.length() <= 80 ? text : text.substring(0, 80); }
    private String mask(String nickname) { return nickname.matches("1[0-9]{10}") ? nickname.substring(0, 3) + "****" + nickname.substring(7) : nickname; }
    private BigDecimal decimal(Object value) { if (value instanceof BigDecimal decimal) return decimal; if (value instanceof Number number) return BigDecimal.valueOf(number.doubleValue()); throw new GuiguException(400, "播放进度无效"); }
    private Map<String, Object> requirePublicAlbum(long userId, long albumId) {
        requireUser(userId);
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT a.id,a.album_title,COALESCE(u.nickname,'') AS creator,a.cover_url FROM "
                + catalog + "album_info a LEFT JOIN user_info u ON u.id=a.user_id WHERE a.id=? AND a.is_deleted=0 AND a.is_open='1' AND a.status='0301'", albumId);
        if (rows.isEmpty()) throw new GuiguException(404, "专辑未公开");
        return rows.get(0);
    }
    private boolean setCollected(long userId, long trackId, boolean collected) {
        requirePublicTrack(userId, trackId);
        String collection = MongoUtil.getCollectionName(MongoUtil.MongoCollectionEnum.USER_COLLECT, userId);
        Query query = Query.query(Criteria.where("userId").is(userId).and("trackId").is(trackId));
        boolean exists = mongo.exists(query, UserCollect.class, collection);
        if (exists == collected) return false;
        if (collected) {
            UserCollect row = new UserCollect();
            row.setId(ObjectId.get().toString()); row.setUserId(userId); row.setTrackId(trackId); row.setCreateTime(new Date());
            mongo.save(row, collection);
        } else mongo.remove(query, UserCollect.class, collection);
        TrackStatMqVo stat = new TrackStatMqVo();
        stat.setBusinessNo(UUID.randomUUID().toString().replace("-", ""));
        stat.setTrackId(trackId); stat.setStatType(SystemConstant.TRACK_STAT_COLLECT); stat.setCount(collected ? 1 : -1);
        rabbit.sendMessage(MqConst.EXCHANGE_TRACK, MqConst.ROUTING_TRACK_STAT_UPDATE, com.alibaba.fastjson.JSONObject.toJSONString(stat));
        return true;
    }
    private boolean setSubscribed(long userId, long albumId, boolean subscribed) {
        requirePublicAlbum(userId, albumId);
        String collection = MongoUtil.getCollectionName(MongoUtil.MongoCollectionEnum.USER_SUBSCRIBE, userId);
        Query query = Query.query(Criteria.where("userId").is(userId).and("albumId").is(albumId));
        boolean exists = mongo.exists(query, UserSubscribe.class, collection);
        if (exists == subscribed) return false;
        if (!subscribed) { mongo.remove(query, UserSubscribe.class, collection); return true; }
        UserSubscribe row = new UserSubscribe();
        row.setId(ObjectId.get().toString()); row.setUserId(userId); row.setAlbumId(albumId); row.setCreateTime(new Date());
        mongo.save(row, collection);
        return true;
    }
    private boolean setBookshelfItem(long userId, Map<String, Object> plan) {
        BookshelfService.Snapshot current = bookshelves.read(userId);
        List<BookshelfService.Shelf> shelves = current.playlists() == null ? List.of() : current.playlists();
        String shelfId = String.valueOf(plan.get("shelfId"));
        String key = plan.get("kind") + ":" + plan.get("contentId");
        boolean present = Boolean.TRUE.equals(plan.get("present"));
        String title = String.valueOf(plan.get("title"));
        if (title.isBlank()) title = "未命名";
        if (title.length() > 512) title = title.substring(0, 512);
        String creator = String.valueOf(plan.get("creator"));
        if (creator.length() > 256) creator = creator.substring(0, 256);
        List<BookshelfService.Shelf> next = new ArrayList<>();
        boolean found = false; boolean changed = false;
        for (BookshelfService.Shelf shelf : shelves) {
            if (!shelf.id().equals(shelfId)) { next.add(shelf); continue; }
            found = true;
            List<BookshelfService.Item> items = new ArrayList<>(shelf.items() == null ? List.of() : shelf.items());
            boolean had = items.removeIf(item -> key.equals(item.kind() + ":" + item.id()));
            if (present) items.add(item(plan, title, creator));
            changed = had != present;
            next.add(new BookshelfService.Shelf(shelf.id(), shelf.name(), System.currentTimeMillis(), items));
        }
        if (!found && present) {
            changed = true;
            next.add(new BookshelfService.Shelf(shelfId, "稍后听", System.currentTimeMillis(), List.of(item(plan, title, creator))));
        }
        if (!changed) return false;
        bookshelves.save(userId, new BookshelfService.Change(current.revision(), next, null));
        return true;
    }
    private BookshelfService.Item item(Map<String, Object> plan, String title, String creator) {
        return new BookshelfService.Item(String.valueOf(plan.get("kind")), String.valueOf(plan.get("contentId")),
                String.valueOf(plan.get("albumId")), title, creator, String.valueOf(plan.get("coverUrl")));
    }
    private long number(Object value) { if (value instanceof Number number) return number.longValue(); throw new GuiguException(400, "确认目标无效"); }
    private String safeCover(String value) {
        return value.matches("(?i)/media/tingshu/(?:[\\w-]+/)*[\\w-]+\\.(png|jpe?g|gif|webp)") || value.matches("https://imagev2\\.xmcdn\\.com/[^?#\\\\\\s]*") ? value : "";
    }
    private String plain(Object value) { return value == null ? "" : value.toString().replaceAll("[\\p{Cc}]", " ").strip(); }
    private record PageBounds(int page, int size) { long skip() { return (long) (page - 1) * size; } }
}
