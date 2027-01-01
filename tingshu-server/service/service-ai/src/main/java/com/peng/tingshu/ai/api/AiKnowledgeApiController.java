package com.peng.tingshu.ai.api;

import com.peng.tingshu.ai.model.KbDocument;
import com.peng.tingshu.ai.service.KnowledgeBaseService;
import com.peng.tingshu.common.result.Result;
import jakarta.validation.Valid;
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
    private final com.peng.tingshu.ai.service.KnowledgeOperations operations;
    private final com.peng.tingshu.ai.service.KnowledgeLexicalProjection lexicalProjection;
    private final com.peng.tingshu.ai.service.KnowledgeMaintenance maintenance;

    public AiKnowledgeApiController(KnowledgeBaseService knowledgeBaseService, com.peng.tingshu.ai.service.KnowledgeSyncStore store,
                                     com.peng.tingshu.ai.service.AiKnowledgeMetrics metrics, com.peng.tingshu.ai.service.KnowledgeOperations operations,
                                     com.peng.tingshu.ai.service.KnowledgeLexicalProjection lexicalProjection,
                                     com.peng.tingshu.ai.service.KnowledgeMaintenance maintenance) {
        this.knowledgeBaseService = knowledgeBaseService;
        this.store = store;
        this.metrics = metrics;
        this.operations = operations;
        this.lexicalProjection = lexicalProjection;
        this.maintenance = maintenance;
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

    @GetMapping("/configuration")
    public Result<Map<String, Object>> configuration() { return Result.ok(maintenance.configuration()); }

    @GetMapping("/maintenance")
    public Result<Map<String, Object>> maintenanceStatus() { return Result.ok(maintenance.status()); }

    @PostMapping("/maintenance/scan")
    public Result<Map<String, Object>> scan(@Valid @RequestBody MaintenanceScanRequest request) {
        return Result.ok(maintenance.scan(request.kind(), request.limit()));
    }

    public record MaintenanceScanRequest(@jakarta.validation.constraints.NotNull @jakarta.validation.constraints.Pattern(regexp = "faq|album|track|transcript") String kind,
                                         @jakarta.validation.constraints.Min(1) @jakarta.validation.constraints.Max(10) int limit) { }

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

    @PostMapping("/sources/track/{id}/refresh")
    public Result<Void> refreshTrack(@PathVariable long id) {
        knowledgeBaseService.stageTrack(id);
        return Result.ok();
    }

    @PostMapping("/sources/faq/{id}/refresh")
    public Result<Void> refreshFaq(@PathVariable long id) {
        knowledgeBaseService.stageFaq(id);
        return Result.ok();
    }

    @GetMapping("/sources")
    public Result<List<Map<String, Object>>> sources(@RequestParam(required = false) String kind,
                                                     @RequestParam(required = false) Long sourceId,
                                                     @RequestParam(defaultValue = "1") int page,
                                                     @RequestParam(defaultValue = "50") int size) {
        return Result.ok(operations.sources(kind, sourceId, page, size));
    }

    @GetMapping("/revisions")
    public Result<List<Map<String, Object>>> revisions(@RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "50") int size) { return Result.ok(operations.revisions(page, size)); }

    @GetMapping("/feedback")
    public Result<List<Map<String, Object>>> feedback(@RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "50") int size) { return Result.ok(operations.feedback(page, size)); }

    @PutMapping("/feedback/{id}/resolution")
    public Result<Void> resolve(@PathVariable long id, @RequestBody Resolution body) { operations.resolve(id, body.state(), body.note(), body.faqId()); return Result.ok(); }

    public record Resolution(String state, String note, Long faqId) { }

    @org.springframework.beans.factory.annotation.Autowired
    private com.peng.tingshu.ai.service.KnowledgeIndexWorker indexWorker;


    @PostMapping("/sources/{kind}/{id}/build")
    public Result<Map<String, Object>> build(@PathVariable String kind, @PathVariable long id) {
        return Result.ok(Map.of("claimed", indexWorker.processSource(kind, id), "note", "只处理该来源一个任务，实际成功与否请核对版本状态；可能产生Embedding费用"));
    }

    @PostMapping("/gpu-batch")
    public Result<Map<String, Object>> gpuBatch() {
        var receipts = indexWorker.processLocalBatch();
        int activated = 0;
        for (var receipt : receipts) if ("active".equals(receipt.get("state"))) activated++;
        return Result.ok(Map.of("claimed", receipts.size(), "activated", activated));
    }

    @PostMapping("/revisions/{id}/cleanup")
    public Result<Map<String, Object>> cleanupRevision(@PathVariable long id) {
        return Result.ok(Map.of("revisionId", id, "cleaned", indexWorker.cleanupRevision(id)));
    }

    @GetMapping("/embedding-routing")
    public Result<Map<String, Object>> embeddingRouting() {
        return Result.ok(indexWorker.embeddingRouting());
    }

    @PostMapping("/bm25/project")
    public Result<Map<String, Object>> projectBm25(@Valid @RequestBody Bm25ProjectionRequest request) {
        return Result.ok(lexicalProjection.projectActiveBatch(request.afterRevisionId(), request.limit()));
    }

    public record Bm25ProjectionRequest(@jakarta.validation.constraints.Min(0) long afterRevisionId,
                                        @jakarta.validation.constraints.Min(1) @jakarta.validation.constraints.Max(100) int limit) { }
}
