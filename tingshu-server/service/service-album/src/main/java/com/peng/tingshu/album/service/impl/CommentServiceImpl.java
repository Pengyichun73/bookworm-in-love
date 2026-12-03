package com.peng.tingshu.album.service.impl;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.peng.tingshu.album.mapper.AlbumInfoMapper;
import com.peng.tingshu.album.mapper.TrackInfoMapper;
import com.peng.tingshu.album.service.CommentService;
import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.common.util.AuthContextHolder;
import com.peng.tingshu.common.util.MongoUtil;
import com.peng.tingshu.model.album.TrackInfo;
import com.peng.tingshu.model.comment.Comment;
import com.peng.tingshu.model.comment.CommentPraise;
import com.peng.tingshu.user.client.UserInfoFeignClient;
import com.peng.tingshu.vo.comment.CommentVo;
import com.peng.tingshu.vo.user.UserInfoVo;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.aggregation.FacetOperation;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

@Service
public class CommentServiceImpl implements CommentService {

    private static final String ROOT_COMMENT = "0";
    private static final int REPLY_PREVIEW_LIMIT = 20;
    private static final Sort COMMENT_SORT = Sort.by(Sort.Order.desc("createTime"), Sort.Order.desc("_id"));

    private final MongoTemplate mongoTemplate;
    private final AlbumInfoMapper albumInfoMapper;
    private final TrackInfoMapper trackInfoMapper;
    private final UserInfoFeignClient userInfoFeignClient;
    private final Set<String> indexedCollections = ConcurrentHashMap.newKeySet();

    public CommentServiceImpl(MongoTemplate mongoTemplate, AlbumInfoMapper albumInfoMapper,
                              TrackInfoMapper trackInfoMapper, UserInfoFeignClient userInfoFeignClient) {
        this.mongoTemplate = mongoTemplate;
        this.albumInfoMapper = albumInfoMapper;
        this.trackInfoMapper = trackInfoMapper;
        this.userInfoFeignClient = userInfoFeignClient;
    }

    @Override
    public IPage<Comment> findCommentPage(Long albumId, Long trackId, long page, long limit) {
        validateScope(albumId, trackId);
        Criteria criteria = scope(albumId, trackId).and("replyCommentId").is(ROOT_COMMENT);
        IPage<Comment> result = readPage(albumId, criteria, page, limit);
        List<Comment> roots = result.getRecords();
        if (roots.isEmpty()) {
            return result;
        }
        List<String> rootIds = roots.stream().map(Comment::getId).toList();
        FacetOperation previews = Aggregation.facet();
        for (int index = 0; index < rootIds.size(); index++) {
            previews = previews.and(
                    Aggregation.match(Criteria.where("replyCommentId").is(rootIds.get(index))),
                    Aggregation.sort(COMMENT_SORT),
                    Aggregation.limit(REPLY_PREVIEW_LIMIT)
            ).as("replies" + index);
        }
        Aggregation aggregation = Aggregation.newAggregation(
                Aggregation.match(scope(albumId, trackId).and("replyCommentId").in(rootIds)), previews);
        Document replyGroups = mongoTemplate.aggregate(aggregation, comments(albumId), Document.class)
                .getUniqueMappedResult();
        List<Comment> visible = new ArrayList<>(roots);
        for (int index = 0; index < roots.size(); index++) {
            List<Document> documents = replyGroups == null ? null : replyGroups.getList("replies" + index, Document.class);
            List<Comment> replies = documents == null ? new ArrayList<>() : documents.stream()
                    .map(document -> mongoTemplate.getConverter().read(Comment.class, document))
                    .collect(Collectors.toCollection(ArrayList::new));
            roots.get(index).setReplyCommentList(replies);
            visible.addAll(replies);
        }
        decorate(albumId, visible);
        return result;
    }

    @Override
    public IPage<Comment> findReplyPage(Long albumId, String commentId, long page, long limit) {
        Comment parent = requireComment(albumId, commentId);
        validateScope(albumId, parent.getTrackId());
        IPage<Comment> result = readPage(albumId,
                scope(albumId, parent.getTrackId()).and("replyCommentId").is(commentId), page, limit);
        decorate(albumId, result.getRecords());
        return result;
    }

    @Override
    public Comment save(CommentVo commentVo) {
        Long userId = requireUser();
        validateScope(commentVo.getAlbumId(), commentVo.getTrackId());
        if (!StringUtils.hasText(commentVo.getContent()) || commentVo.getContent().length() > 2000
                || commentVo.getAlbumCommentScore() == null || commentVo.getAlbumCommentScore() < 1
                || commentVo.getAlbumCommentScore() > 10 || !StringUtils.hasText(commentVo.getReplyCommentId())) {
            throw new GuiguException(400, "评论内容须为 1～2000 字，评分须为 1～10，回复目标不能为空");
        }
        if (!ROOT_COMMENT.equals(commentVo.getReplyCommentId())) {
            Comment target = requireComment(commentVo.getAlbumId(), commentVo.getReplyCommentId());
            if (!Objects.equals(target.getTrackId(), commentVo.getTrackId())) {
                throw new GuiguException(400, "回复目标不属于当前声音");
            }
        }
        Result<UserInfoVo> response = userInfoFeignClient.getUserInfo(userId);
        if (response == null || !Integer.valueOf(200).equals(response.getCode()) || response.getData() == null) {
            throw new GuiguException(503, "用户资料暂不可用，请稍后重试");
        }
        ensureIndexes(commentVo.getAlbumId());
        Comment comment = new Comment();
        comment.setId(new ObjectId().toHexString());
        comment.setAlbumId(commentVo.getAlbumId());
        comment.setTrackId(commentVo.getTrackId());
        comment.setUserId(userId);
        comment.setNickname(maskNickname(response.getData().getNickname()));
        comment.setAvatarUrl(response.getData().getAvatarUrl());
        comment.setContent(commentVo.getContent().strip());
        comment.setAlbumCommentScore(commentVo.getAlbumCommentScore());
        comment.setReplyCommentId(commentVo.getReplyCommentId());
        comment.setCreateTime(new Date());
        mongoTemplate.insert(comment, comments(comment.getAlbumId()));
        decorate(comment.getAlbumId(), List.of(comment));
        return comment;
    }

    @Override
    public boolean praise(Long albumId, String commentId, Boolean praised) {
        Long userId = requireUser();
        Comment comment = requireComment(albumId, commentId);
        if (comment.getContent() == null) {
            throw new GuiguException(404, "评论已删除");
        }
        ensureIndexes(albumId);
        Query query = new Query(Criteria.where("albumId").is(albumId)
                .and("commentId").is(commentId).and("userId").is(userId));
        boolean existing = mongoTemplate.exists(query, CommentPraise.class, praises(albumId));
        boolean desired = praised == null ? !existing : praised;
        if (desired && !existing) {
            CommentPraise reaction = new CommentPraise();
            reaction.setId(new ObjectId().toHexString());
            reaction.setAlbumId(albumId);
            reaction.setCommentId(commentId);
            reaction.setUserId(userId);
            reaction.setCreateTime(new Date());
            try {
                mongoTemplate.insert(reaction, praises(albumId));
            } catch (DuplicateKeyException exception) {
                if (!mongoTemplate.exists(query, CommentPraise.class, praises(albumId))) {
                    throw exception;
                }
            }
        } else if (!desired) {
            mongoTemplate.remove(query, CommentPraise.class, praises(albumId));
        }
        if (!mongoTemplate.exists(new Query(Criteria.where("id").is(commentId)
                .and("albumId").is(albumId).and("content").ne(null)), Comment.class, comments(albumId))) {
            mongoTemplate.remove(query, CommentPraise.class, praises(albumId));
            throw new GuiguException(404, "评论已删除");
        }
        return mongoTemplate.exists(query, CommentPraise.class, praises(albumId));
    }

    @Override
    public void remove(Long albumId, String commentId) {
        Long userId = requireUser();
        Comment comment = requireComment(albumId, commentId);
        if (!userId.equals(comment.getUserId())) {
            throw new GuiguException(403, "只能删除本人评论");
        }
        Query owned = new Query(Criteria.where("id").is(commentId).and("albumId").is(albumId)
                .and("userId").is(userId));
        Update tombstone = new Update().set("content", null).set("nickname", null).set("avatarUrl", null)
                .set("albumCommentScore", null).set("praiseCount", 0);
        if (mongoTemplate.updateFirst(owned, tombstone, Comment.class, comments(albumId)).getMatchedCount() == 0) {
            throw new GuiguException(404, "评论不存在");
        }
        mongoTemplate.remove(new Query(Criteria.where("albumId").is(albumId).and("commentId").is(commentId)),
                CommentPraise.class, praises(albumId));
    }

    private IPage<Comment> readPage(Long albumId, Criteria criteria, long page, long limit) {
        if (page < 1 || limit < 1 || limit > 100 || page - 1 > Long.MAX_VALUE / limit) {
            throw new GuiguException(400, "分页参数不正确，每页应为 1～100 条");
        }
        long total = mongoTemplate.count(new Query(criteria), Comment.class, comments(albumId));
        List<Comment> records = total == 0 ? new ArrayList<>() : mongoTemplate.find(new Query(criteria)
                .with(COMMENT_SORT).skip((page - 1) * limit).limit((int) limit), Comment.class, comments(albumId));
        return new Page<Comment>(page, limit, total).setRecords(records);
    }

    private void decorate(Long albumId, List<Comment> records) {
        if (records.isEmpty()) {
            return;
        }
        Set<String> parentIds = records.stream().map(Comment::getReplyCommentId)
                .filter(parentId -> StringUtils.hasText(parentId) && !ROOT_COMMENT.equals(parentId))
                .collect(Collectors.toCollection(HashSet::new));
        Map<String, Comment> parents = parentIds.isEmpty() ? Collections.emptyMap() : mongoTemplate.find(
                        new Query(Criteria.where("albumId").is(albumId).and("id").in(parentIds)),
                        Comment.class, comments(albumId)).stream().collect(Collectors.toMap(Comment::getId, parent -> parent));
        List<Comment> visible = new ArrayList<>(records);
        visible.addAll(parents.values());
        List<String> ids = visible.stream().map(Comment::getId).distinct().toList();
        Criteria matching = Criteria.where("albumId").is(albumId).and("commentId").in(ids);
        List<Document> counts = mongoTemplate.aggregate(Aggregation.newAggregation(
                Aggregation.match(matching), Aggregation.group("commentId").count().as("total")),
                praises(albumId), Document.class).getMappedResults();
        Map<String, Integer> praiseCounts = new HashMap<>();
        for (Document count : counts) {
            praiseCounts.put(count.getString("_id"), ((Number) count.get("total")).intValue());
        }
        Long userId = AuthContextHolder.getUserId();
        Set<String> liked = userId == null ? Collections.emptySet() : mongoTemplate.find(new Query(
                        Criteria.where("albumId").is(albumId).and("commentId").in(ids).and("userId").is(userId)),
                CommentPraise.class, praises(albumId)).stream().map(CommentPraise::getCommentId).collect(Collectors.toSet());
        for (Comment comment : visible) {
            prepareView(comment, userId, praiseCounts.getOrDefault(comment.getId(), 0), liked.contains(comment.getId()));
        }
        for (Comment comment : records) {
            comment.setParent(parents.get(comment.getReplyCommentId()));
        }
    }

    private void prepareView(Comment comment, Long userId, int praiseCount, boolean praised) {
        boolean deleted = comment.getContent() == null;
        if (deleted) {
            comment.setContent("该评论已删除");
            comment.setNickname(null);
            comment.setAvatarUrl(null);
            comment.setAlbumCommentScore(null);
        }
        comment.setPraiseCount(deleted ? 0 : praiseCount);
        comment.setIsPraise(!deleted && praised);
        comment.setDeleteMark(!deleted && userId != null && userId.equals(comment.getUserId()) ? "1" : "0");
        if (comment.getReplyCommentList() == null) {
            comment.setReplyCommentList(new ArrayList<>());
        }
    }

    private void validateScope(Long albumId, Long trackId) {
        if (albumId == null || albumId <= 0 || trackId == null || trackId <= 0) {
            throw new GuiguException(400, "专辑和声音 ID 必须为正整数");
        }
        TrackInfo track = trackInfoMapper.selectById(trackId);
        if (albumInfoMapper.selectById(albumId) == null || track == null || !albumId.equals(track.getAlbumId())) {
            throw new GuiguException(404, "声音不存在或不属于当前专辑");
        }
    }

    private Comment requireComment(Long albumId, String commentId) {
        if (albumId == null || albumId <= 0 || !StringUtils.hasText(commentId)) {
            throw new GuiguException(400, "专辑和评论参数不完整");
        }
        Comment comment = mongoTemplate.findOne(new Query(Criteria.where("id").is(commentId)
                .and("albumId").is(albumId)), Comment.class, comments(albumId));
        if (comment == null) {
            throw new GuiguException(404, "评论不存在");
        }
        return comment;
    }

    private void ensureIndexes(Long albumId) {
        String collection = comments(albumId);
        if (indexedCollections.contains(collection)) {
            return;
        }
        synchronized (indexedCollections) {
            if (indexedCollections.contains(collection)) {
                return;
            }
            mongoTemplate.indexOps(collection).ensureIndex(new Index().on("albumId", Sort.Direction.ASC)
                    .on("trackId", Sort.Direction.ASC).on("replyCommentId", Sort.Direction.ASC)
                    .on("createTime", Sort.Direction.DESC).on("_id", Sort.Direction.DESC).named("idx_comment_thread"));
            mongoTemplate.indexOps(praises(albumId)).ensureIndex(new Index().on("albumId", Sort.Direction.ASC)
                    .on("commentId", Sort.Direction.ASC).on("userId", Sort.Direction.ASC)
                    .unique().named("uniq_comment_user_praise"));
            indexedCollections.add(collection);
        }
    }

    private Long requireUser() {
        Long userId = AuthContextHolder.getUserId();
        if (userId == null) {
            throw new GuiguException(208, "请先登录");
        }
        return userId;
    }

    private Criteria scope(Long albumId, Long trackId) {
        return Criteria.where("albumId").is(albumId).and("trackId").is(trackId);
    }

    private String comments(Long albumId) {
        return MongoUtil.getCollectionName(MongoUtil.MongoCollectionEnum.COMMENT, albumId);
    }

    private String praises(Long albumId) {
        return MongoUtil.getCollectionName(MongoUtil.MongoCollectionEnum.COMMENT_PRAISE, albumId);
    }

    private String maskNickname(String nickname) {
        return nickname != null && nickname.matches("1[0-9]{10}")
                ? nickname.substring(0, 3) + "****" + nickname.substring(7) : nickname;
    }
}
