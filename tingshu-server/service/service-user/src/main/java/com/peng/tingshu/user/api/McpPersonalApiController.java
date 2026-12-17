package com.peng.tingshu.user.api;

import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.user.service.McpPersonalFacade;
import com.peng.tingshu.user.service.McpOAuthService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/user/mcp/personal")
public class McpPersonalApiController {
    private final McpOAuthService oauth;
    private final McpPersonalFacade personal;

    public McpPersonalApiController(McpOAuthService oauth, McpPersonalFacade personal) {
        this.oauth = oauth;
        this.personal = personal;
    }

    @GetMapping("/recommendations/styles")
    public Result<?> styles(@RequestHeader("X-Bookworm-Mcp-Authorization") String authorization) {
        return Result.ok(personal.styles(subject(authorization, "recommendations:personalize")));
    }

    @GetMapping("/recommendations/daily")
    public Result<?> daily(@RequestHeader("X-Bookworm-Mcp-Authorization") String authorization) {
        return Result.ok(personal.recommendation(subject(authorization, "recommendations:personalize"), "daily", null));
    }

    @GetMapping("/recommendations/radar")
    public Result<?> radar(@RequestHeader("X-Bookworm-Mcp-Authorization") String authorization) {
        return Result.ok(personal.recommendation(subject(authorization, "recommendations:personalize"), "radar", null));
    }

    @GetMapping("/recommendations/style")
    public Result<?> style(@RequestHeader("X-Bookworm-Mcp-Authorization") String authorization, @RequestParam long category3Id) {
        return Result.ok(personal.recommendation(subject(authorization, "recommendations:personalize"), "style", category3Id));
    }

    @GetMapping("/bookshelf")
    public Result<?> bookshelf(@RequestHeader("X-Bookworm-Mcp-Authorization") String authorization) {
        return Result.ok(personal.bookshelf(subject(authorization, "library:read_self")));
    }

    @GetMapping("/collections")
    public Result<?> collections(@RequestHeader("X-Bookworm-Mcp-Authorization") String authorization,
                                 @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "10") int size) {
        return Result.ok(personal.collections(subject(authorization, "library:read_self"), page, size));
    }

    @GetMapping("/subscriptions")
    public Result<?> subscriptions(@RequestHeader("X-Bookworm-Mcp-Authorization") String authorization,
                                   @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "10") int size) {
        return Result.ok(personal.subscriptions(subject(authorization, "library:read_self"), page, size));
    }

    @GetMapping("/listening/summary")
    public Result<?> listening(@RequestHeader("X-Bookworm-Mcp-Authorization") String authorization) {
        return Result.ok(personal.listeningSummary(subject(authorization, "history:read_self")));
    }

    @GetMapping("/listening/recent")
    public Result<?> recent(@RequestHeader("X-Bookworm-Mcp-Authorization") String authorization) {
        return Result.ok(personal.recentTrack(subject(authorization, "history:read_self")));
    }

    @GetMapping("/sessions")
    public Result<?> sessions(@RequestHeader("X-Bookworm-Mcp-Authorization") String authorization,
                              @RequestParam(defaultValue = "10") int limit) {
        return Result.ok(personal.sessions(subject(authorization, "history:read_self"), limit));
    }

    @GetMapping("/playback/{trackId}")
    public Result<?> playback(@RequestHeader("X-Bookworm-Mcp-Authorization") String authorization,
                              @org.springframework.web.bind.annotation.PathVariable long trackId) {
        return Result.ok(personal.playback(subject(authorization, "playback:read_self"), trackId));
    }

    @GetMapping("/profile")
    public Result<?> profile(@RequestHeader("X-Bookworm-Mcp-Authorization") String authorization) {
        return Result.ok(personal.profile(subject(authorization, "profile:read_self")));
    }

    @GetMapping("/sessions/{sessionId}/messages")
    public Result<?> messages(@RequestHeader("X-Bookworm-Mcp-Authorization") String authorization,
                              @org.springframework.web.bind.annotation.PathVariable String sessionId,
                              @RequestParam(defaultValue = "10") int limit) {
        return Result.ok(personal.messages(subject(authorization, "assistant:messages_read"), sessionId, limit));
    }

    @PostMapping("/library/collection")
    public Result<?> previewCollection(@RequestHeader("X-Bookworm-Mcp-Authorization") String authorization,
                                       @RequestParam long trackId, @RequestParam boolean collected) {
        return Result.ok(personal.previewCollection(subject(authorization, "library:write"), trackId, collected));
    }

    @PostMapping("/library/subscription")
    public Result<?> previewSubscription(@RequestHeader("X-Bookworm-Mcp-Authorization") String authorization,
                                         @RequestParam long albumId, @RequestParam boolean subscribed) {
        return Result.ok(personal.previewSubscription(subject(authorization, "library:write"), albumId, subscribed));
    }

    @PostMapping("/library/bookshelf")
    public Result<?> previewBookshelf(@RequestHeader("X-Bookworm-Mcp-Authorization") String authorization,
                                      @RequestParam(required = false) String shelfId, @RequestParam String kind,
                                      @RequestParam long contentId, @RequestParam boolean present) {
        return Result.ok(personal.previewBookshelf(subject(authorization, "library:write"), shelfId, kind, contentId, present));
    }

    @PostMapping("/playback")
    public Result<?> previewPlayback(@RequestHeader("X-Bookworm-Mcp-Authorization") String authorization,
                                     @RequestParam long trackId, @RequestParam java.math.BigDecimal positionSeconds) {
        return Result.ok(personal.previewPlayback(subject(authorization, "playback:write_self"), trackId, positionSeconds));
    }
    @PostMapping("/comments")
    public Result<?> previewComment(@RequestHeader("X-Bookworm-Mcp-Authorization") String authorization,
                                    @RequestParam long albumId, @RequestParam long trackId,
                                    @RequestParam int score, @RequestParam(defaultValue = "0") String replyCommentId,
                                    @RequestBody CommentDraft draft) {
        return Result.ok(personal.previewComment(subject(authorization, "community:write"), albumId, trackId, draft.content(), score, replyCommentId));
    }
    @PostMapping("/comments/like")
    public Result<?> previewCommentLike(@RequestHeader("X-Bookworm-Mcp-Authorization") String authorization,
                                        @RequestParam long albumId, @RequestParam String commentId, @RequestParam boolean liked) {
        return Result.ok(personal.previewCommentLike(subject(authorization, "community:write"), albumId, commentId, liked));
    }
    @PostMapping("/comments/delete")
    public Result<?> previewCommentDelete(@RequestHeader("X-Bookworm-Mcp-Authorization") String authorization,
                                          @RequestParam long albumId, @RequestParam String commentId) {
        return Result.ok(personal.previewCommentDelete(subject(authorization, "community:write"), albumId, commentId));
    }
    @PostMapping("/sessions/delete")
    public Result<?> previewSessionDelete(@RequestHeader("X-Bookworm-Mcp-Authorization") String authorization,
                                          @RequestParam String sessionId) {
        return Result.ok(personal.previewSessionDelete(subject(authorization, "assistant:history_delete"), sessionId));
    }
    @PostMapping("/recommendations/refresh")
    public Result<?> previewRecommendationRefresh(@RequestHeader("X-Bookworm-Mcp-Authorization") String authorization,
                                                 @RequestParam String kind, @RequestParam(required = false) Long category3Id) {
        return Result.ok(personal.previewRecommendationRefresh(subject(authorization, "recommendations:refresh"), kind, category3Id));
    }
    @GetMapping("/creator/albums")
    public Result<?> ownAlbums(@RequestHeader("X-Bookworm-Mcp-Authorization") String authorization,
                               @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "10") int size) {
        return Result.ok(personal.ownAlbums(subject(authorization, "creator:read_own"), page, size));
    }
    @GetMapping("/creator/tracks")
    public Result<?> ownTracks(@RequestHeader("X-Bookworm-Mcp-Authorization") String authorization, @RequestParam long albumId,
                               @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "10") int size) {
        return Result.ok(personal.ownTracks(subject(authorization, "creator:read_own"), albumId, page, size));
    }
    @GetMapping("/creator/subtitles")
    public Result<?> ownSubtitles(@RequestHeader("X-Bookworm-Mcp-Authorization") String authorization, @RequestParam long trackId) {
        return Result.ok(personal.ownSubtitleSubmissions(subject(authorization, "creator:read_own"), trackId));
    }
    @PostMapping("/creator/album-text")
    public Result<?> previewAlbumText(@RequestHeader("X-Bookworm-Mcp-Authorization") String authorization,
                                      @RequestParam long albumId, @RequestBody TextChange change) {
        return Result.ok(personal.previewAlbumText(subject(authorization, "creator:metadata_write"), albumId, change.title(), change.introduction()));
    }
    @PostMapping("/creator/track-text")
    public Result<?> previewTrackText(@RequestHeader("X-Bookworm-Mcp-Authorization") String authorization,
                                      @RequestParam long trackId, @RequestBody TextChange change) {
        return Result.ok(personal.previewTrackText(subject(authorization, "creator:metadata_write"), trackId, change.title(), change.introduction()));
    }
    @PostMapping("/creator/subtitles")
    public Result<?> previewSubtitle(@RequestHeader("X-Bookworm-Mcp-Authorization") String authorization,
                                     @RequestParam long trackId, @RequestBody SubtitleSubmission submission) {
        return Result.ok(personal.previewSubtitle(subject(authorization, "creator:subtitle_submit"), trackId, submission.format(), submission.sourceName(), submission.raw(), submission.rightsConfirmed()));
    }
    private long subject(String authorization, String scope) {
        if (authorization == null || !authorization.startsWith("Bearer ")) throw new com.peng.tingshu.common.execption.GuiguException(401, "MCP 授权缺失");
        return oauth.subject(authorization.substring(7).trim(), scope);
    }
    public record CommentDraft(String content) {}
    public record TextChange(String title, String introduction) {}
    public record SubtitleSubmission(String format, String sourceName, String raw, boolean rightsConfirmed) {}
}
