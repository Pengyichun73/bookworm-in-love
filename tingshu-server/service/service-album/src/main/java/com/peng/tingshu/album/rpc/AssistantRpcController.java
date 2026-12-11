package com.peng.tingshu.album.rpc;

import com.peng.tingshu.album.service.CatalogAssistantService;
import com.peng.tingshu.album.service.TranscriptService;
import com.peng.tingshu.album.service.TrackKnowledgeSourceService;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.vo.album.*;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;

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
}
