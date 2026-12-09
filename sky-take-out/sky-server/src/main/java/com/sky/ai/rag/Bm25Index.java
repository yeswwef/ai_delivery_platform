package com.sky.ai.rag;

import com.sky.entity.AiKnowledgeChunk;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 极简 BM25：中文 unigram/bigram 词项，用于混合检索的稀疏路。
 */
public class Bm25Index {

    private static final double K1 = 1.5;
    private static final double B = 0.75;

    private final List<AiKnowledgeChunk> chunks;
    private final List<Map<String, Integer>> termFreqs = new ArrayList<>();
    private final Map<String, Integer> docFreq = new HashMap<>();
    private final List<Integer> docLengths = new ArrayList<>();
    private double avgDocLength = 1d;

    public Bm25Index(List<AiKnowledgeChunk> chunks) {
        this.chunks = chunks;
        int totalLength = 0;
        for (AiKnowledgeChunk chunk : chunks) {
            Map<String, Integer> tf = new HashMap<>();
            List<String> tokens = RagTokenizer.tokenize(chunk.getTitle() + " " + chunk.getContent()
                    + " " + (chunk.getKeywords() == null ? "" : chunk.getKeywords()));
            for (String token : tokens) {
                tf.put(token, tf.getOrDefault(token, 0) + 1);
            }
            termFreqs.add(tf);
            docLengths.add(tokens.size());
            totalLength += tokens.size();
            for (String term : tf.keySet()) {
                docFreq.put(term, docFreq.getOrDefault(term, 0) + 1);
            }
        }
        this.avgDocLength = chunks.isEmpty() ? 1d : (double) totalLength / chunks.size();
    }

    public List<Score> score(String query) {
        List<Score> result = new ArrayList<>();
        if (chunks.isEmpty()) {
            return result;
        }
        List<String> queryTokens = RagTokenizer.tokenize(query);
        int n = chunks.size();
        for (int i = 0; i < chunks.size(); i++) {
            Map<String, Integer> tf = termFreqs.get(i);
            double score = 0d;
            for (String term : queryTokens) {
                Integer freq = tf.get(term);
                if (freq == null) {
                    continue;
                }
                int df = docFreq.getOrDefault(term, 0);
                double idf = Math.log(1d + (n - df + 0.5d) / (df + 0.5d));
                double denom = freq + K1 * (1 - B + B * docLengths.get(i) / avgDocLength);
                score += idf * freq * (K1 + 1) / denom;
            }
            result.add(new Score(i, score));
        }
        result.sort((a, b) -> Double.compare(b.score, a.score));
        return result;
    }

    public AiKnowledgeChunk chunk(int index) {
        return chunks.get(index);
    }

    public static class Score {
        private final int index;
        private final double score;

        public Score(int index, double score) {
            this.index = index;
            this.score = score;
        }

        public int getIndex() {
            return index;
        }

        public double getScore() {
            return score;
        }
    }
}
