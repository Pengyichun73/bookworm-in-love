package com.peng.tingshu.ai.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.peng.tingshu.ai.model.KbChunk;
import com.peng.tingshu.ai.mapper.KbChunkMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class KbIndexScheduler {

    private final KnowledgeBaseService knowledgeBaseService;
    private final KbChunkMapper chunkMapper;

    public KbIndexScheduler(KnowledgeBaseService knowledgeBaseService, KbChunkMapper chunkMapper) {
        this.knowledgeBaseService = knowledgeBaseService;
        this.chunkMapper = chunkMapper;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void rebuildOnStartup() {
        try {
            Long pending = chunkMapper.selectCount(new LambdaQueryWrapper<KbChunk>()
                    .in(KbChunk::getEmbeddingStatus, "pending", "failed"));
            if (pending != null && pending > 0) {
                log.info("检测到 {} 个待索引知识片段，开始补齐", pending);
                knowledgeBaseService.indexPendingOnly();
            }
        } catch (Exception e) {
            log.warn("启动时知识库索引重建跳过（数据库或 Qdrant 未就绪）", e);
        }
    }

    @Scheduled(fixedDelay = 300_000L)
    public void retryFailedChunks() {
        try {
            Long failed = chunkMapper.selectCount(new LambdaQueryWrapper<KbChunk>()
                    .eq(KbChunk::getEmbeddingStatus, "failed"));
            if (failed != null && failed > 0) {
                log.info("检测到 {} 个失败片段，尝试补齐", failed);
                knowledgeBaseService.indexPendingOnly();
            }
        } catch (Exception e) {
            log.debug("知识库重试任务跳过", e);
        }
    }
}
