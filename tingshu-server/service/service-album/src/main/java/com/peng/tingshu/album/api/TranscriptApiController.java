package com.peng.tingshu.album.api;

import com.peng.tingshu.album.service.TranscriptService;
import com.peng.tingshu.common.execption.GuiguException;
import com.peng.tingshu.common.login.annotation.TingshuLogin;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.common.trace.AuditLog;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;

@RestController
@RequestMapping("/api/album/transcripts")
public class TranscriptApiController {
    private final TranscriptService service;

    public TranscriptApiController(TranscriptService service) { this.service = service; }

    @GetMapping("/tracks/{trackId}")
    @TingshuLogin(required = false)
    public Result<Map<String, Object>> published(@PathVariable long trackId) { return Result.ok(service.published(trackId)); }

    @GetMapping("/tracks/{trackId}/submissions")
    @TingshuLogin
    public Result<Map<String, Object>> submissions(@PathVariable long trackId) { return Result.ok(service.submissions(trackId)); }

    @PostMapping("/tracks/{trackId}")
    @TingshuLogin
    @AuditLog(action = "TRANSCRIPT_SUBMIT", resourceType = "track", resourceId = "#p0")
    public Result<Long> submit(@PathVariable long trackId, @RequestParam MultipartFile file,
                               @RequestParam String sourceName, @RequestParam boolean rightsConfirmed) throws java.io.IOException {
        if (file.isEmpty() || file.getSize() > 1024 * 1024) throw new GuiguException(400, "字幕文件不能超过 1 MB");
        String name = file.getOriginalFilename();
        String format = name == null || !name.contains(".") ? "" : name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        String raw;
        try { raw = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(file.getBytes())).toString(); }
        catch (java.nio.charset.CharacterCodingException failure) { throw new GuiguException(400, "请使用 UTF-8 编码的字幕文件"); }
        return Result.ok(service.submit(trackId, format, sourceName, raw, rightsConfirmed));
    }

    @GetMapping("/revisions/{id}")
    @TingshuLogin
    public Result<Map<String, Object>> preview(@PathVariable long id) { return Result.ok(service.preview(id)); }

    @PostMapping("/revisions/{id}/review")
    @TingshuLogin
    @AuditLog(action = "TRANSCRIPT_REVIEW", resourceType = "transcript", resourceId = "#p0")
    public Result<Void> review(@PathVariable long id, @RequestBody ReviewRequest request) {
        service.review(id, request.decision(), request.reason());
        return Result.ok();
    }

    public record ReviewRequest(String decision, String reason) { }
}
