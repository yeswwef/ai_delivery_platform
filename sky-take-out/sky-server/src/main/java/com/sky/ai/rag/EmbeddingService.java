package com.sky.ai.rag;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 轻量 embedding：优先 Ollama 的 mxbai-embed-large（1024 维），
 * Ollama 不可用时降级为本地 hashing 向量（512 维），保证 RAG 不中断。
 */
@Slf4j
@Component
public class EmbeddingService {

    @Value("${sky.ai.embedding.base-url:http://127.0.0.1:11434}")
    private String baseUrl;

    @Value("${sky.ai.embedding.model:mxbai-embed-large}")
    private String model;

    @Value("${sky.ai.embedding.enabled:true}")
    private boolean enabled;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final RestTemplate restTemplate;
    private volatile long ollamaDownUntil = 0L;
    private static final int HASH_DIM = 512;

    public EmbeddingService() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3000);
        factory.setReadTimeout(60000);
        this.restTemplate = new RestTemplate(factory);
    }

    public Vector embed(String text) {
        String input = text == null ? "" : text;
        if (enabled && System.currentTimeMillis() >= ollamaDownUntil) {
            try {
                Map<String, Object> body = new LinkedHashMap<>();
                body.put("model", model);
                body.put("prompt", input);
                HttpHeaders headers = new HttpHeaders();
                headers.setContentType(MediaType.APPLICATION_JSON);
                String json = restTemplate.postForObject(baseUrl + "/api/embeddings",
                        new HttpEntity<>(body, headers), String.class);
                JsonNode node = objectMapper.readTree(json);
                JsonNode arr = node.get("embedding");
                if (arr != null && arr.size() > 0) {
                    float[] values = new float[arr.size()];
                    for (int i = 0; i < arr.size(); i++) {
                        values[i] = (float) arr.get(i).asDouble();
                    }
                    return new Vector(model, values);
                }
            } catch (Exception e) {
                ollamaDownUntil = System.currentTimeMillis() + 60_000L;
                log.warn("Ollama embedding unavailable, fallback to hashing: {}", e.getMessage());
            }
        }
        return new Vector("hash-" + HASH_DIM, hash(input));
    }

    public double cosine(float[] a, float[] b) {
        if (a == null || b == null || a.length != b.length) {
            return 0d;
        }
        double dot = 0d, na = 0d, nb = 0d;
        for (int i = 0; i < a.length; i++) {
            dot += a[i] * b[i];
            na += a[i] * a[i];
            nb += b[i] * b[i];
        }
        if (na == 0d || nb == 0d) {
            return 0d;
        }
        return dot / (Math.sqrt(na) * Math.sqrt(nb));
    }

    public String toCsv(float[] vector) {
        if (vector == null) {
            return null;
        }
        StringBuilder sb = new StringBuilder(vector.length * 10);
        for (int i = 0; i < vector.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(vector[i]);
        }
        return sb.toString();
    }

    public float[] fromCsv(String csv) {
        if (csv == null || csv.trim().isEmpty()) {
            return null;
        }
        String[] parts = csv.split(",");
        float[] values = new float[parts.length];
        try {
            for (int i = 0; i < parts.length; i++) {
                values[i] = Float.parseFloat(parts[i].trim());
            }
            return values;
        } catch (Exception e) {
            return null;
        }
    }

    public String md5(String text) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] digest = md.digest((text == null ? "" : text).getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : digest) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    private float[] hash(String text) {
        float[] vec = new float[HASH_DIM];
        List<String> tokens = RagTokenizer.tokenize(text);
        Map<String, Integer> tf = new HashMap<>();
        for (String token : tokens) {
            tf.put(token, tf.getOrDefault(token, 0) + 1);
        }
        for (Map.Entry<String, Integer> entry : tf.entrySet()) {
            int idx = (entry.getKey().hashCode() & 0x7fffffff) % HASH_DIM;
            vec[idx] += entry.getValue();
        }
        double norm = 0d;
        for (float v : vec) {
            norm += v * v;
        }
        norm = Math.sqrt(norm);
        if (norm > 0d) {
            for (int i = 0; i < vec.length; i++) {
                vec[i] = (float) (vec[i] / norm);
            }
        }
        return vec;
    }

    public static class Vector {
        private final String model;
        private final float[] values;

        public Vector(String model, float[] values) {
            this.model = model;
            this.values = values;
        }

        public String getModel() {
            return model;
        }

        public float[] getValues() {
            return values;
        }
    }
}
