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

    public AiKnowledgeApiController(KnowledgeBaseService knowledgeBaseService) {
        this.knowledgeBaseService = knowledgeBaseService;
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
    public Result<Void> rebuild() {
        knowledgeBaseService.rebuildAll();
        return Result.ok();
    }
}
