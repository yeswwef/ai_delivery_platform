package com.sky.config;

import io.qdrant.client.QdrantClient;
import io.qdrant.client.QdrantGrpcClient;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.qdrant.QdrantVectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * P2：Qdrant 持久化向量库。
 * host/port/collection 全部从配置读取，默认值用于本地演示。
 */
@Configuration
public class QdrantConfig {

    @Value("${sky.qdrant.host:127.0.0.1}")
    private String host;

    @Value("${sky.qdrant.grpc-port:6334}")
    private int grpcPort;

    @Value("${sky.qdrant.collection:sky_knowledge}")
    private String collection;

    @Bean(destroyMethod = "close")
    public QdrantClient qdrantClient() {
        return new QdrantClient(QdrantGrpcClient.newBuilder(host, grpcPort, false).build());
    }

    @Bean
    public VectorStore qdrantVectorStore(QdrantClient qdrantClient, EmbeddingModel embeddingModel) {
        return QdrantVectorStore.builder(qdrantClient, embeddingModel)
                .collectionName(collection)
                .initializeSchema(true)
                .build();
    }
}
