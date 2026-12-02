package com.peng.tingshu.ai.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.peng.tingshu.ai.client.QdrantClient;
import com.peng.tingshu.ai.client.SiliconFlowClient;
import com.peng.tingshu.ai.mapper.KbChunkMapper;
import com.peng.tingshu.ai.mapper.KbDocumentMapper;
import com.peng.tingshu.ai.model.KbChunk;
import com.peng.tingshu.ai.model.KbDocument;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.DigestUtils;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

@Slf4j
@Service
public class KnowledgeBaseService {

    private static final int MAX_CHUNK_LENGTH = 500;
    private static final int OVERLAP_LENGTH = 50;

    private final KbDocumentMapper documentMapper;
    private final KbChunkMapper chunkMapper;
    private final SiliconFlowClient siliconFlowClient;
    private final QdrantClient qdrantClient;

    public KnowledgeBaseService(KbDocumentMapper documentMapper,
                                KbChunkMapper chunkMapper,
                                SiliconFlowClient siliconFlowClient,
                                QdrantClient qdrantClient) {
        this.documentMapper = documentMapper;
        this.chunkMapper = chunkMapper;
        this.siliconFlowClient = siliconFlowClient;
        this.qdrantClient = qdrantClient;
    }

    public KbDocument saveDocument(String title, String category, String content) {
        KbDocument document = new KbDocument();
        document.setTitle(title);
        document.setCategory(category);
        document.setSourceType("faq");
        document.setStatus("active");
        document.setVersion("1");
        document.setContent(content);
        document.setCreateTime(new Date());
        document.setUpdateTime(new Date());
        document.setIsDeleted(0);
        documentMapper.insert(document);
        rebuildDocument(document);
        return document;
    }

    public void rebuildAll() {
        List<KbDocument> documents = documentMapper.selectList(new LambdaQueryWrapper<KbDocument>()
                .eq(KbDocument::getIsDeleted, 0));
        documents.forEach(this::rebuildDocument);
    }

    /**
     * 只补索引 pending/failed 的切片，启动时使用，避免重复调用嵌入 API。
     */
    public void indexPendingOnly() {
        List<KbDocument> documents = documentMapper.selectList(new LambdaQueryWrapper<KbDocument>()
                .eq(KbDocument::getIsDeleted, 0));
        for (KbDocument document : documents) {
            Long pending = chunkMapper.selectCount(new LambdaQueryWrapper<KbChunk>()
                    .eq(KbChunk::getDocumentId, document.getId())
                    .in(KbChunk::getEmbeddingStatus, "pending", "failed"));
            if (pending != null && pending > 0) {
                indexPendingChunks(document);
            }
        }
    }

    public void rebuildDocument(KbDocument document) {
        chunkMapper.delete(new LambdaQueryWrapper<KbChunk>().eq(KbChunk::getDocumentId, document.getId()));

        List<String> segments = split(document.getContent());
        for (int i = 0; i < segments.size(); i++) {
            String segment = segments.get(i);
            KbChunk chunk = new KbChunk();
            chunk.setDocumentId(document.getId());
            chunk.setChunkNo(i);
            chunk.setContent(segment);
            chunk.setTokenCount(segment.length());
            chunk.setContentHash(DigestUtils.md5DigestAsHex(segment.getBytes(StandardCharsets.UTF_8)));
            chunk.setEmbeddingStatus("pending");
            chunkMapper.insert(chunk);
        }
        indexPendingChunks(document);
    }

    public void indexPendingChunks(KbDocument document) {
        if (!siliconFlowClient.isEmbeddingConfigured() || !qdrantClient.isAvailable()) {
            return;
        }
        List<KbChunk> chunks = chunkMapper.selectList(new LambdaQueryWrapper<KbChunk>()
                .eq(KbChunk::getDocumentId, document.getId())
                .in(KbChunk::getEmbeddingStatus, "pending", "failed"));
        if (chunks.isEmpty()) {
            return;
        }

        List<String> texts = chunks.stream().map(KbChunk::getContent).toList();
        List<float[]> vectors = siliconFlowClient.embed(texts);
        for (int i = 0; i < chunks.size(); i++) {
            KbChunk chunk = chunks.get(i);
            if (i >= vectors.size() || vectors.get(i) == null) {
                chunk.setEmbeddingStatus("failed");
                chunkMapper.updateById(chunk);
                continue;
            }
            com.alibaba.fastjson.JSONObject payload = new com.alibaba.fastjson.JSONObject();
            payload.put("chunkId", chunk.getId());
            payload.put("documentId", document.getId());
            payload.put("title", document.getTitle());
            payload.put("content", chunk.getContent());
            qdrantClient.upsert(chunk.getId(), vectors.get(i), payload);
            chunk.setEmbeddingStatus("indexed");
            chunk.setQdrantPointId(String.valueOf(chunk.getId()));
            chunkMapper.updateById(chunk);
        }
    }

    public List<KbChunk> keywordSearch(String question, int limit) {
        if (!StringUtils.hasText(question)) {
            return new ArrayList<>();
        }
        return chunkMapper.selectList(new LambdaQueryWrapper<KbChunk>()
                .like(KbChunk::getContent, question)
                .last("limit " + limit));
    }

    public List<KbDocument> listDocuments() {
        return documentMapper.selectList(new LambdaQueryWrapper<KbDocument>()
                .eq(KbDocument::getIsDeleted, 0)
                .orderByDesc(KbDocument::getId));
    }

    /**
     * 按 Markdown 标题递归切分，单块不超过 500 字，相邻块重叠 50 字。
     */
    List<String> split(String content) {
        List<String> chunks = new ArrayList<>();
        if (!StringUtils.hasText(content)) {
            return chunks;
        }
        String[] sections = content.split("(?m)(?=^#{1,3}\\s)");
        for (String section : sections) {
            String trimmed = section.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            if (trimmed.length() <= MAX_CHUNK_LENGTH) {
                chunks.add(trimmed);
                continue;
            }
            int start = 0;
            while (start < trimmed.length()) {
                int end = Math.min(start + MAX_CHUNK_LENGTH, trimmed.length());
                chunks.add(trimmed.substring(start, end));
                if (end == trimmed.length()) {
                    break;
                }
                start = Math.max(end - OVERLAP_LENGTH, start + 1);
            }
        }
        return chunks;
    }
}
