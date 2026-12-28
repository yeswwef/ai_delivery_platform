package com.sky.ai.rag;

import com.sky.entity.AiKnowledgeChunk;
import com.sky.mapper.AiMapper;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * P2：RAG 检索使用 Spring AI VectorStore（Qdrant 持久化）。
 * 集合与连接参数通过 spring.ai.vectorstore.qdrant.* 外置配置；
 * Qdrant 不可用时 vectorStore 为空，RagRetriever 自动回退到 MySQL 余弦检索。
 */
@Slf4j
@Component
public class SpringAiVectorStore {

    private final EmbeddingModel embeddingModel;
    private final AiMapper aiMapper;
    private final VectorStore vectorStore;

    public SpringAiVectorStore(EmbeddingModel embeddingModel,
                               AiMapper aiMapper,
                               ObjectProvider<VectorStore> vectorStoreProvider) {
        this.embeddingModel = embeddingModel;
        this.aiMapper = aiMapper;
        this.vectorStore = vectorStoreProvider.getIfAvailable();
    }

    @PostConstruct
    public void init() {
        if (vectorStore == null) {
            log.warn("Qdrant VectorStore 未装配，RAG 将回退到 MySQL 检索");
            return;
        }
        try {
            rebuild();
        } catch (Exception e) {
            log.warn("Qdrant 初始化失败，将由 RagRetriever 回退: {}", e.getMessage());
        }
    }

    public synchronized Map<String, Object> rebuild() {
        Map<String, Object> result = new LinkedHashMap<>();
        if (vectorStore == null) {
            result.put("documents", 0);
            result.put("type", "none");
            result.put("ready", false);
            return result;
        }
        List<AiKnowledgeChunk> chunks = aiMapper.listChunks();
        List<Document> documents = new ArrayList<>();
        for (AiKnowledgeChunk chunk : chunks) {
            Map<String, Object> metadata = new LinkedHashMap<>();
            metadata.put("chunkId", chunk.getId());
            metadata.put("title", chunk.getTitle());
            metadata.put("keywords", chunk.getKeywords());
            metadata.put("merchantId", chunk.getMerchantId());
            metadata.put("storeId", chunk.getStoreId());
            String pointId = UUID.nameUUIDFromBytes(
                    ("sky-chunk-" + chunk.getId()).getBytes(StandardCharsets.UTF_8)).toString();
            documents.add(new Document(pointId,
                    chunk.getTitle() + "\n" + chunk.getContent(), metadata));
        }
        if (!documents.isEmpty()) {
            vectorStore.add(documents);
        }
        result.put("documents", documents.size());
        result.put("dimension", embeddingModel.dimensions());
        result.put("type", vectorStore.getClass().getSimpleName());
        result.put("ready", true);
        log.info("Qdrant VectorStore rebuilt: documents={}, dimension={}",
                documents.size(), embeddingModel.dimensions());
        return result;
    }

    public List<Document> search(String query, int topK) {
        if (vectorStore == null || query == null || query.trim().isEmpty()) {
            return new ArrayList<>();
        }
        try {
            return vectorStore.similaritySearch(SearchRequest.builder()
                    .query(query)
                    .topK(Math.max(1, topK))
                    .build());
        } catch (Exception e) {
            log.warn("Qdrant search failed: {}", e.getMessage());
            return new ArrayList<>();
        }
    }

    public Map<String, Object> stats() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("type", vectorStore == null ? "none" : vectorStore.getClass().getSimpleName());
        result.put("ready", vectorStore != null);
        result.put("dimension", embeddingModel.dimensions());
        result.put("collection", "sky_knowledge");
        return result;
    }
}
