package com.peng.tingshu.album.rpc;

import com.peng.tingshu.album.service.CatalogAssistantService;
import com.peng.tingshu.album.service.TranscriptService;
import com.peng.tingshu.album.service.TrackKnowledgeSourceService;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.vo.album.*;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/rpc/inner/album-assistant")
public class AssistantRpcController {
    private final CatalogAssistantService catalog;
    private final TranscriptService transcripts;
    private final TrackKnowledgeSourceService tracks;

    public AssistantRpcController(CatalogAssistantService catalog, TranscriptService transcripts, TrackKnowledgeSourceService tracks) {
        this.catalog = catalog;
        this.transcripts = transcripts;
        this.tracks = tracks;
    }

    @PostMapping("/catalog")
    public Result<List<CatalogEvidence>> catalog(@Valid @RequestBody CatalogQuery request) { return Result.ok(catalog.query(request)); }

    @GetMapping("/listening-context")
    public Result<List<CatalogEvidence>> listeningContext(@RequestParam(required = false) Long albumId,
                                                         @RequestParam(required = false) Long trackId,
                                                         @RequestParam(defaultValue = "6") int limit) {
        return Result.ok(catalog.listeningContext(albumId, trackId, limit));
    }

    @PostMapping("/tracks/public")
    public Result<List<Long>> publicTracks(@RequestBody List<Long> ids) { return Result.ok(catalog.publicTrackIds(ids)); }

    @GetMapping("/categories")
    public Result<List<CatalogCategory>> categories() { return Result.ok(catalog.categories()); }

    @GetMapping("/transcripts/changes")
    public Result<KnowledgeSourcePage> changes(@RequestParam String afterTime, @RequestParam long afterId,
                                               @RequestParam(required = false) String upperTime, @RequestParam(defaultValue = "100") int limit) {
        return Result.ok(transcripts.changes(afterTime, afterId, upperTime, limit));
    }

    @GetMapping("/tracks/changes")
    public Result<KnowledgeSourcePage> trackChanges(@RequestParam String afterTime, @RequestParam long afterId,
                                                    @RequestParam(required = false) String upperTime,
                                                    @RequestParam(defaultValue = "100") int limit) {
        return Result.ok(tracks.changes(afterTime, afterId, upperTime, limit));
    }

    @PostMapping("/transcripts/snapshots")
    public Result<List<KnowledgeSourceSnapshot>> snapshots(@RequestBody List<Long> ids) { return Result.ok(transcripts.snapshots(ids)); }

    @PostMapping("/tracks/snapshots")
    public Result<List<KnowledgeSourceSnapshot>> trackSnapshots(@RequestBody List<Long> ids) { return Result.ok(tracks.snapshots(ids)); }

    @PostMapping("/transcripts/submissions")
    public Result<Long> submitTranscript(@RequestBody Map<String, Object> request) {
        long userId = request.get("userId") instanceof Number number ? number.longValue() : 0;
        if (userId <= 0) throw new com.peng.tingshu.common.execption.GuiguException(400, "字幕提交主体无效");
        com.peng.tingshu.common.util.AuthContextHolder.setUserId(userId);
        try {
            return Result.ok(transcripts.submit(longValue(request.get("trackId")), String.valueOf(request.get("format")),
                    String.valueOf(request.get("sourceName")), String.valueOf(request.get("raw")), Boolean.TRUE.equals(request.get("rightsConfirmed"))));
        } finally { com.peng.tingshu.common.util.AuthContextHolder.removeUserId(); }
    }
    private long longValue(Object value) { return value instanceof Number number ? number.longValue() : 0; }

}
