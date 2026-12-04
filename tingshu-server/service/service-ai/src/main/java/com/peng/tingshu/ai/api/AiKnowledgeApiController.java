package com.peng.tingshu.ai.api;

import com.peng.tingshu.ai.model.KbDocument;
import com.peng.tingshu.ai.service.KnowledgeBaseService;
import com.peng.tingshu.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@Tag(name = "AI 知识库管理（内网）")
@RestController
@RequestMapping("api/ai/kb")
@SuppressWarnings({"unchecked", "rawtypes"})
public class AiKnowledgeApiController {

    private final KnowledgeBaseService knowledgeBaseService;
    private final com.peng.tingshu.ai.service.KnowledgeSyncStore store;
    private final com.peng.tingshu.ai.service.AiKnowledgeMetrics metrics;

    public AiKnowledgeApiController(KnowledgeBaseService knowledgeBaseService, com.peng.tingshu.ai.service.KnowledgeSyncStore store,
                                     com.peng.tingshu.ai.service.AiKnowledgeMetrics metrics) {
        this.knowledgeBaseService = knowledgeBaseService;
        this.store = store;
        this.metrics = metrics;
    }

    @GetMapping("/documents")
    @Operation(summary = "知识库文档列表")
    public Result<List<KbDocument>> documents() {
        return Result.ok(knowledgeBaseService.listDocuments());
    }

    @PostMapping("/documents")
    @Operation(summary = "新增知识库文档")
    public Result<KbDocument> save(@RequestBody Map<String, String> body) {
        return Result.ok(knowledgeBaseService.saveDocument(
                body.get("title"), body.get("category"), body.get("content")));
    }

    @PostMapping("/rebuild")
    @Operation(summary = "重建全部向量索引")
    public Result<Void> rebuild(@RequestParam(defaultValue = "false") boolean restoreVectors) {
        knowledgeBaseService.rebuildAll();
        if (restoreVectors) store.rebuildVectors();
        return Result.ok();
    }

    @PutMapping("/documents/{id}")
    public Result<Void> update(@PathVariable long id, @RequestBody Map<String, String> body) {
        knowledgeBaseService.updateDocument(id, body.get("title"), body.get("category"), body.get("content"), !"inactive".equals(body.get("status")));
        return Result.ok();
    }

    @DeleteMapping("/documents/{id}")
    public Result<Void> delete(@PathVariable long id) {
        knowledgeBaseService.deleteDocument(id);
        return Result.ok();
    }

    @GetMapping("/metrics")
    public Result<Map<String, Object>> metrics() {
        return Result.ok(metrics.snapshot());
    }

    @PostMapping("/revisions/{id}/retry")
    public Result<Void> retry(@PathVariable long id) {
        store.retry(id);
        return Result.ok();
    }

    @PostMapping("/sources/album/{id}/refresh")
    public Result<Void> refreshAlbum(@PathVariable long id) {
        knowledgeBaseService.stageAlbum(id);
        return Result.ok();
    }

    @PostMapping("/sources/faq/{id}/cleanup/retry")
    public Result<Void> retryLegacyCleanup(@PathVariable long id) {
        store.retryLegacy(id);
        return Result.ok();
    }

    @PostMapping("/sources/transcript/{id}/refresh")
    public Result<Void> refreshTranscript(@PathVariable long id) {
        knowledgeBaseService.stageTranscript(id);
        return Result.ok();
    }

    @PostMapping("/sources/faq/{id}/refresh")
    public Result<Void> refreshFaq(@PathVariable long id) {
        knowledgeBaseService.stageFaq(id);
        return Result.ok();
    }
}
