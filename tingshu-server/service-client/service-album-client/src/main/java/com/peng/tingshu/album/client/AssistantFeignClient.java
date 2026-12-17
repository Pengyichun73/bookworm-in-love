package com.peng.tingshu.album.client;

import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.vo.album.*;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@FeignClient(value = "service-album", contextId = "albumAssistant", path = "/rpc/inner/album-assistant")
public interface AssistantFeignClient {
    @PostMapping("/catalog")
    Result<List<CatalogEvidence>> catalog(@RequestBody CatalogQuery request);

    @GetMapping("/listening-context")
    Result<List<CatalogEvidence>> listeningContext(@RequestParam(value = "albumId", required = false) Long albumId,
                                                   @RequestParam(value = "trackId", required = false) Long trackId,
                                                   @RequestParam(value = "limit", defaultValue = "6") int limit);

    @PostMapping("/tracks/public")
    Result<List<Long>> publicTracks(@RequestBody List<Long> ids);

    @GetMapping("/categories")
    Result<List<CatalogCategory>> categories();

    @GetMapping("/transcripts/changes")
    Result<KnowledgeSourcePage> changes(@RequestParam("afterTime") String afterTime, @RequestParam("afterId") long afterId,
                                       @RequestParam(value = "upperTime", required = false) String upperTime, @RequestParam("limit") int limit);

    @GetMapping("/tracks/changes")
    Result<KnowledgeSourcePage> trackChanges(@RequestParam("afterTime") String afterTime, @RequestParam("afterId") long afterId,
                                             @RequestParam(value = "upperTime", required = false) String upperTime,
                                             @RequestParam("limit") int limit);

    @PostMapping("/transcripts/snapshots")
    Result<List<KnowledgeSourceSnapshot>> snapshots(@RequestBody List<Long> ids);

    @PostMapping("/tracks/snapshots")
    Result<List<KnowledgeSourceSnapshot>> trackSnapshots(@RequestBody List<Long> ids);
    @PostMapping("/transcripts/submissions")
    Result<Long> submitTranscript(@RequestBody Map<String, Object> request);
}
