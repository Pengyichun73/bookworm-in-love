package com.peng.tingshu.ai.service;

import com.peng.tingshu.ai.client.DependencyFailure;
import com.peng.tingshu.ai.client.LocalEmbeddingClient;
import com.peng.tingshu.ai.config.AiProperties;
import com.peng.tingshu.ai.config.KnowledgeRetrievalProperties;
import com.peng.tingshu.ai.config.KnowledgeSyncProperties;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class KnowledgeFairSchedulingSyntheticGoldTest {
    @Test
    void rotatesAcrossSourceKindsWhileEveryQueueHasBacklog() {
        var jdbc = mock(JdbcTemplate.class);
        var manager = mock(PlatformTransactionManager.class);
        when(manager.getTransaction(any(TransactionDefinition.class))).thenReturn(new SimpleTransactionStatus());
        when(jdbc.update(anyString(), any(), any(), any())).thenAnswer(invocation ->
                invocation.<String>getArgument(0).contains("SET state='working'") ? 1 : 0);
        when(jdbc.queryForList(anyString(), org.mockito.ArgumentMatchers.<Object[]>any())).thenAnswer(invocation -> {
            String kind = (String) invocation.getArgument(3);
            return List.of(revision(kind));
        });

        var config = new KnowledgeSyncProperties();
        config.setFairSchedulingEnabled(true);
        var store = new KnowledgeSyncStore(jdbc, manager, config, new AiProperties(),
                new KnowledgeChunker(new KnowledgeRetrievalProperties(), mock(LocalEmbeddingClient.class), new AiProperties()));

        var claimed = List.of(store.claim(true), store.claim(true), store.claim(true), store.claim(true), store.claim(true));

        assertEquals(List.of("faq", "album", "track", "transcript", "faq"),
                claimed.stream().map(job -> job.get("source_kind")).toList());
    }

    @Test
    void classifiedRetryHonorsRetryAfterAndConfiguredCeiling() {
        var config = new KnowledgeSyncProperties.Retry();
        config.setBaseDelaySeconds(10);
        config.setMaxDelaySeconds(60);
        var retryable = KnowledgeFailurePolicy.classify(DependencyFailure.temporary("synthetic_503"));
        var delay = KnowledgeFailurePolicy.delaySeconds(2,
                new KnowledgeFailurePolicy.Decision(retryable.retryable(), retryable.code(), 100), config);

        assertTrue(retryable.retryable());
        assertEquals(60, delay);
    }

    private static Map<String, Object> revision(String kind) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", 100L + List.of("faq", "album", "track", "transcript").indexOf(kind));
        row.put("source_kind", kind);
        return row;
    }
}
