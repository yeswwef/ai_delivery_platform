package com.sky.ai.rag;

import com.sky.ai.LlmClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 轻量 LLM rerank：让模型只做“候选排序”，不生成答案。
 * 不引入 cross-encoder 模型，复用现有 DeepSeek，失败时保持原顺序。
 */
@Component
public class RagReranker {

    @Autowired
    private LlmClient llmClient;

    public List<RagHit> rerank(String query, List<RagHit> hits) {
        if (!llmClient.enabled() || hits == null || hits.size() < 3) {
            return hits;
        }
        int limit = Math.min(6, hits.size());
        StringBuilder prompt = new StringBuilder();
        prompt.append("用户问题：").append(query).append("\n\n候选资料：\n");
        for (int i = 0; i < limit; i++) {
            RagHit hit = hits.get(i);
            String content = hit.getChunk().getContent();
            if (content != null && content.length() > 160) {
                content = content.substring(0, 160);
            }
            prompt.append("[").append(i + 1).append("] ")
                    .append(hit.getChunk().getTitle()).append("：")
                    .append(content).append("\n");
        }
        prompt.append("\n只输出最相关候选的编号，从高到低，逗号分隔，最多5个。不要解释。");
        String output = llmClient.chat(
                "你是检索结果重排器。只按资料对用户问题的帮助程度排序，不回答问题。",
                prompt.toString());
        if (output == null || output.trim().isEmpty()) {
            return hits;
        }
        Set<Integer> order = new LinkedHashSet<>();
        for (String token : output.replaceAll("[^0-9,，\\s]", " ").split("[,，\\s]+")) {
            if (token.isEmpty()) {
                continue;
            }
            try {
                int idx = Integer.parseInt(token) - 1;
                if (idx >= 0 && idx < limit) {
                    order.add(idx);
                }
            } catch (NumberFormatException ignored) {
            }
        }
        if (order.isEmpty()) {
            return hits;
        }
        List<RagHit> ranked = new ArrayList<>();
        for (Integer idx : order) {
            ranked.add(hits.get(idx));
        }
        for (int i = 0; i < hits.size(); i++) {
            if (!order.contains(i)) {
                ranked.add(hits.get(i));
            }
        }
        return ranked;
    }
}
