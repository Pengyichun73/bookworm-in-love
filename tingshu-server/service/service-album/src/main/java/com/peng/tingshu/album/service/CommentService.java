package com.peng.tingshu.album.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.peng.tingshu.model.comment.Comment;
import com.peng.tingshu.vo.comment.CommentVo;

public interface CommentService {

    IPage<Comment> findCommentPage(Long albumId, Long trackId, long page, long limit);

    IPage<Comment> findReplyPage(Long albumId, String commentId, long page, long limit);

    Comment save(CommentVo commentVo);

    boolean praise(Long albumId, String commentId, Boolean praised);

    void remove(Long albumId, String commentId);
}
