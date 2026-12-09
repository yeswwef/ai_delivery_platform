package com.sky.ai.rag;

import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 把现有 Ollama EmbeddingService 适配成 Spring AI EmbeddingModel。
 * 这样 SimpleVectorStore、未来的 Redis/Qdrant VectorStore 都能复用同一个 embedding。
 */
@Primary
@Component
public class OllamaEmbeddingModel implements EmbeddingModel {

    @Autowired
    private EmbeddingService embeddingService;

    @Override
    public EmbeddingResponse call(EmbeddingRequest request) {
        List<Embedding> embeddings = new ArrayList<>();
        int index = 0;
        for (String text : request.getInstructions()) {
            EmbeddingService.Vector vector = embeddingService.embed(text);
            embeddings.add(new Embedding(vector.getValues(), index++));
        }
        return new EmbeddingResponse(embeddings);
    }

    @Override
    public float[] embed(Document document) {
        return embeddingService.embed(document.getText()).getValues();
    }

    @Override
    public int dimensions() {
        // mxbai-embed-large 为 1024 维；Ollama 不可用时降级为 512 维 hash 向量。
        return 1024;
    }
}
