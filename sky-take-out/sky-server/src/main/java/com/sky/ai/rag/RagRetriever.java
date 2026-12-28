package com.sky.ai.rag;

import com.sky.entity.AiKnowledgeChunk;
import com.sky.entity.Store;
import com.sky.mapper.AiMapper;
import com.sky.mapper.StoreMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.HashSet;
import java.util.stream.Collectors;

/**
 * 混合检索：dense（Ollama embedding + cosine）+ sparse（BM25）+ RRF 融合。
 * 语料只有十几条 FAQ，进程内缓存足够；不引入 Chroma/Qdrant，2C2G 可直接跑。
 */
@Slf4j
@Component
public class RagRetriever {

    private static final double RRF_K = 60d;

    @Autowired
    private AiMapper aiMapper;

    @Autowired
    private StoreMapper storeMapper;

    @Autowired
    private EmbeddingService embeddingService;

    @Autowired
    private SpringAiVectorStore springAiVectorStore;

    @Autowired
    private RagReranker ragReranker;

    private volatile List<AiKnowledgeChunk> chunks = Collections.emptyList();
    private volatile Map<Long, float[]> vectors = Collections.emptyMap();
    private volatile Bm25Index bm25;
    private volatile long loadedAt = 0L;

    public synchronized Map<String, Object> rebuild() {
        List<AiKnowledgeChunk> all = aiMapper.listChunks();
        int rebuilt = 0;
        int skipped = 0;
        String model = null;
        for (AiKnowledgeChunk chunk : all) {
            String hash = embeddingService.md5(chunk.getTitle() + "\n" + chunk.getContent());
            float[] existing = embeddingService.fromCsv(chunk.getEmbedding());
            boolean need = existing == null
                    || chunk.getEmbeddingModel() == null
                    || !hash.equals(chunk.getContentHash());
            if (!need) {
                skipped++;
                continue;
            }
            EmbeddingService.Vector vector = embeddingService.embed(chunk.getTitle() + "\n" + chunk.getContent());
            chunk.setEmbedding(embeddingService.toCsv(vector.getValues()));
            chunk.setEmbeddingModel(vector.getModel());
            chunk.setContentHash(hash);
            aiMapper.updateChunkEmbedding(chunk.getId(), chunk.getEmbedding(), vector.getModel(), hash);
            model = vector.getModel();
            rebuilt++;
        }
        load();
        try {
            springAiVectorStore.rebuild();
        } catch (Exception e) {
            log.warn("Spring AI VectorStore rebuild failed: {}", e.getMessage());
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total", all.size());
        result.put("rebuilt", rebuilt);
        result.put("skipped", skipped);
        result.put("embedded", vectors.size());
        result.put("model", model == null ? modelOfFirst() : model);
        result.put("dimension", dimension());
        return result;
    }

    public synchronized void load() {
        List<AiKnowledgeChunk> all = aiMapper.listChunks();
        Map<Long, float[]> map = new HashMap<>();
        for (AiKnowledgeChunk chunk : all) {
            float[] vector = embeddingService.fromCsv(chunk.getEmbedding());
            if (vector != null) {
                map.put(chunk.getId(), vector);
            }
        }
        this.chunks = all;
        this.vectors = map;
        this.bm25 = new Bm25Index(all);
        this.loadedAt = System.currentTimeMillis();
    }

    public List<RagHit> search(String query, int topK) {
        return search(query, topK, null);
    }

    public List<RagHit> search(String query, int topK, Long storeId) {
        if (query == null || query.trim().isEmpty()) {
            return Collections.emptyList();
        }
        ensureLoaded();
        if (chunks.isEmpty()) {
            return Collections.emptyList();
        }
        String expanded = expand(query);
        Set<Long> allowed = visibleChunks(storeId).stream()
                .map(AiKnowledgeChunk::getId)
                .collect(Collectors.toSet());

        Map<Long, Double> dense = new HashMap<>();
        Map<Long, Float> denseRaw = new HashMap<>();
        // P1：dense 召回交给 Spring AI VectorStore（当前 SimpleVectorStore）。
        // 若向量库未就绪，再回退到本地 cosine。
        List<Document> semantic = springAiVectorStore.search(expanded, 10);
        for (Document document : semantic) {
            try {
                Long id = Long.valueOf(document.getId());
                if (!allowed.contains(id)) continue;
                double score = document.getScore() == null ? 0d : document.getScore();
                dense.put(id, score);
                denseRaw.put(id, (float) score);
            } catch (Exception ignored) {
                // 非数字 id 跳过
            }
        }
        if (dense.isEmpty()) {
            EmbeddingService.Vector queryVector = embeddingService.embed(expanded);
            for (AiKnowledgeChunk chunk : chunks) {
                if (!allowed.contains(chunk.getId())) continue;
                float[] vector = vectors.get(chunk.getId());
                if (vector == null) {
                    continue;
                }
                double score = embeddingService.cosine(queryVector.getValues(), vector);
                dense.put(chunk.getId(), score);
                denseRaw.put(chunk.getId(), (float) score);
            }
        }
        List<Map.Entry<Long, Double>> denseRank = new ArrayList<>(dense.entrySet());
        denseRank.sort((a, b) -> Double.compare(b.getValue(), a.getValue()));
        int denseTop = Math.min(10, denseRank.size());

        List<Bm25Index.Score> sparseAll = bm25 == null ? Collections.emptyList() : bm25.score(expanded);
        List<Bm25Index.Score> sparseScores = new ArrayList<>();
        for (Bm25Index.Score score : sparseAll) {
            if (score.getScore() > 0d && allowed.contains(chunks.get(score.getIndex()).getId())) {
                sparseScores.add(score);
            }
        }
        int sparseTop = Math.min(10, sparseScores.size());

        Map<Long, Double> rrf = new HashMap<>();
        for (int i = 0; i < denseTop; i++) {
            Long id = denseRank.get(i).getKey();
            rrf.put(id, rrf.getOrDefault(id, 0d) + 1d / (RRF_K + i + 1));
        }
        for (int i = 0; i < sparseTop; i++) {
            Bm25Index.Score score = sparseScores.get(i);
            Long id = chunks.get(score.getIndex()).getId();
            rrf.put(id, rrf.getOrDefault(id, 0d) + 1d / (RRF_K + i + 1));
        }

        List<RagHit> hits = new ArrayList<>();
        for (AiKnowledgeChunk chunk : chunks) {
            Double fused = rrf.get(chunk.getId());
            if (fused == null) {
                continue;
            }
            hits.add(new RagHit(chunk,
                    denseRaw.getOrDefault(chunk.getId(), 0f),
                    sparseScore(chunk.getId(), sparseScores),
                    fused));
        }
        // 中文短 query 的 BM25 往往比英文语义向量更准：词法优势明显时以稀疏分为主排序。
        boolean lexicalDominant = sparseTop > 0
                && (sparseTop == 1 || sparseScores.get(0).getScore() >= 1.5d * sparseScores.get(1).getScore());
        if (lexicalDominant) {
            hits.sort(Comparator.comparingDouble(RagHit::getSparseScore).reversed()
                    .thenComparing(Comparator.comparingDouble(RagHit::getDenseScore).reversed()));
        } else {
            hits.sort(Comparator.comparingDouble(RagHit::getRrfScore).reversed());
        }
        rerank(query, hits);
        hits = ragReranker.rerank(query, hits);
        if (hits.size() > topK) {
            return new ArrayList<>(hits.subList(0, topK));
        }
        return hits;
    }

    private void rerank(String query, List<RagHit> hits) {
        List<String> terms = RagTokenizer.tokenize(query);
        if (terms.isEmpty() || hits.size() < 2) {
            return;
        }
        hits.sort((a, b) -> Double.compare(score(b, terms), score(a, terms)));
    }

    private double score(RagHit hit, List<String> terms) {
        String text = (hit.getChunk().getTitle() + " " + hit.getChunk().getContent()).toLowerCase();
        int overlap = 0;
        for (String term : terms) {
            if (term.length() >= 2 && text.contains(term)) {
                overlap++;
            }
        }
        return hit.getRrfScore() + overlap * 0.01d;
    }

    public Map<String, Object> stats() {
        ensureLoaded();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("chunks", chunks.size());
        result.put("embedded", vectors.size());
        result.put("model", modelOfFirst());
        result.put("dimension", dimension());
        result.put("loadedAt", loadedAt);
        result.put("cacheAgeMs", System.currentTimeMillis() - loadedAt);
        java.time.LocalDateTime now = java.time.LocalDateTime.now();
        int global = 0, merchant = 0, store = 0, expired = 0;
        for (AiKnowledgeChunk c : chunks) {
            if (!isActive(c, now)) {
                expired++;
                continue;
            }
            long m = c.getMerchantId() == null ? 0L : c.getMerchantId();
            long s = c.getStoreId() == null ? 0L : c.getStoreId();
            if (m == 0L && s == 0L) global++;
            else if (s == 0L) merchant++;
            else store++;
        }
        result.put("globalChunks", global);
        result.put("merchantChunks", merchant);
        result.put("storeChunks", store);
        result.put("expiredChunks", expired);
        result.put("vectorStore", springAiVectorStore.stats());
        return result;
    }

    /**
     * 按门店上下文返回可见知识块：全局 + 所属商户级 + 当前门店级，且处于有效期内。
     * 没有门店上下文（null/0）时只返回全局知识，防止商户/门店资料泄漏。
     */
    public List<AiKnowledgeChunk> visibleChunks(Long storeId) {
        ensureLoaded();
        long sid = storeId == null ? 0L : storeId;
        long mid = 0L;
        if (sid > 0L) {
            try {
                Store store = storeMapper.getById(sid);
                if (store != null && store.getMerchantId() != null) {
                    mid = store.getMerchantId();
                }
            } catch (Exception e) {
                log.warn("resolve merchant for store {} failed: {}", sid, e.getMessage());
            }
        }
        java.time.LocalDateTime now = java.time.LocalDateTime.now();
        List<AiKnowledgeChunk> result = new ArrayList<>();
        for (AiKnowledgeChunk c : chunks) {
            if (!isActive(c, now)) {
                continue;
            }
            long cm = c.getMerchantId() == null ? 0L : c.getMerchantId();
            long cs = c.getStoreId() == null ? 0L : c.getStoreId();
            if (cm == 0L && cs == 0L) {
                result.add(c);
            } else if (sid > 0L) {
                if (cs > 0L) {
                    if (cs == sid) {
                        result.add(c);
                    }
                } else if (cm > 0L && mid > 0L && cm == mid) {
                    result.add(c);
                }
            }
        }
        return result;
    }

    private boolean isActive(AiKnowledgeChunk c, java.time.LocalDateTime now) {
        return (c.getValidFrom() == null || !c.getValidFrom().isAfter(now))
                && (c.getValidTo() == null || !c.getValidTo().isBefore(now));
    }

    private double sparseScore(Long id, List<Bm25Index.Score> scores) {
        for (Bm25Index.Score score : scores) {
            if (Objects.equals(chunks.get(score.getIndex()).getId(), id)) {
                return score.getScore();
            }
        }
        return 0d;
    }

    private void ensureLoaded() {
        if (chunks.isEmpty() || System.currentTimeMillis() - loadedAt > 300_000L) {
            synchronized (this) {
                if (chunks.isEmpty() || System.currentTimeMillis() - loadedAt > 300_000L) {
                    load();
                }
            }
        }
    }

    private String modelOfFirst() {
        for (AiKnowledgeChunk chunk : chunks) {
            if (chunk.getEmbeddingModel() != null) {
                return chunk.getEmbeddingModel();
            }
        }
        return "none";
    }

    private int dimension() {
        for (float[] vector : vectors.values()) {
            return vector.length;
        }
        return 0;
    }

    /**
     * 轻量 query expansion：把口语同义词补进检索词，不额外调 LLM。
     */
    private String expand(String query) {
        String q = query;
        if (q.contains("运费") || q.contains("邮费")) {
            q += " 配送费";
        }
        if (q.contains("退钱")) {
            q += " 退款";
        }
        if (q.contains("开票")) {
            q += " 发票";
        }
        if (q.contains("券")) {
            q += " 团购券";
        }
        if (q.contains("拉肚子") || q.contains("不舒服") || q.contains("异物")) {
            q += " 食品安全 售后";
        }
        if (q.contains("迟到") || q.contains("超时")) {
            q += " 配送超时";
        }
        return q;
    }
}
