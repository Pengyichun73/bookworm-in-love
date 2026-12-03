package com.peng.tingshu.album.api;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.peng.tingshu.album.service.CommentService;
import com.peng.tingshu.common.login.annotation.TingshuLogin;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.common.trace.AuditLog;
import com.peng.tingshu.model.comment.Comment;
import com.peng.tingshu.vo.comment.CommentVo;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/comment")
@Tag(name = "声音评论")
public class CommentApiController {

    private final CommentService commentService;

    public CommentApiController(CommentService commentService) {
        this.commentService = commentService;
    }

    @GetMapping("/findCommentPage/{albumId}/{trackId}/{page}/{limit}")
    @TingshuLogin(required = false)
    @Operation(summary = "分页读取一级评论及回复预览")
    public Result<IPage<Comment>> findCommentPage(@PathVariable Long albumId, @PathVariable Long trackId,
                                                @PathVariable long page, @PathVariable long limit) {
        return Result.ok(commentService.findCommentPage(albumId, trackId, page, limit));
    }

    @GetMapping("/replies/{albumId}/{commentId}/{page}/{limit}")
    @TingshuLogin(required = false)
    @Operation(summary = "分页读取指定评论的直接回复")
    public Result<IPage<Comment>> findReplyPage(@PathVariable Long albumId, @PathVariable String commentId,
                                              @PathVariable long page, @PathVariable long limit) {
        return Result.ok(commentService.findReplyPage(albumId, commentId, page, limit));
    }

    @PostMapping("/save")
    @TingshuLogin
    @Operation(summary = "发布评论或回复")
    @AuditLog(action = "COMMENT_CREATE", resourceType = "comment", resourceId = "#result.data.id")
    public Result<Comment> save(@Valid @RequestBody CommentVo commentVo) {
        return Result.ok(commentService.save(commentVo));
    }

    @GetMapping("/praise/{albumId}/{commentId}")
    @TingshuLogin
    @Operation(summary = "切换点赞状态，兼容旧客户端")
    public Result<Boolean> togglePraise(@PathVariable Long albumId, @PathVariable String commentId) {
        return Result.ok(commentService.praise(albumId, commentId, null));
    }

    @PutMapping("/praise/{albumId}/{commentId}")
    @TingshuLogin
    @Operation(summary = "幂等设置点赞状态")
    public Result<Boolean> praise(@PathVariable Long albumId, @PathVariable String commentId,
                                  @RequestParam boolean praised) {
        return Result.ok(commentService.praise(albumId, commentId, praised));
    }

    @GetMapping("/remove/{albumId}/{commentId}")
    @TingshuLogin
    @Operation(summary = "删除本人评论，兼容旧客户端")
    @AuditLog(action = "COMMENT_REMOVE", resourceType = "comment", resourceId = "#p1")
    public Result<Void> removeLegacy(@PathVariable Long albumId, @PathVariable String commentId) {
        commentService.remove(albumId, commentId);
        return Result.ok();
    }

    @DeleteMapping("/remove/{albumId}/{commentId}")
    @TingshuLogin
    @Operation(summary = "删除本人评论并保留回复占位")
    @AuditLog(action = "COMMENT_REMOVE", resourceType = "comment", resourceId = "#p1")
    public Result<Void> remove(@PathVariable Long albumId, @PathVariable String commentId) {
        commentService.remove(albumId, commentId);
        return Result.ok();
    }
}
