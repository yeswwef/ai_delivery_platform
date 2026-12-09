package com.sky.ai.rag;

import com.sky.entity.AiKnowledgeChunk;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 轻量引用校验：回答是否能在检索到的知识块里找到依据。
 * 不是严格的 NLI/ entailment，只做关键词覆盖率检查，防止“检索到了 A，却用 B 回答”。
 */
public final class CitationValidator {

    private CitationValidator() {
    }

    public static boolean supports(String answer, List<AiKnowledgeChunk> chunks) {
        if (answer == null || answer.trim().isEmpty() || chunks == null || chunks.isEmpty()) {
            return false;
        }
        Set<String> answerTerms = terms(answer);
        if (answerTerms.size() < 2) {
            return false;
        }
        int hit = 0;
        for (AiKnowledgeChunk chunk : chunks) {
            Set<String> sourceTerms = terms((chunk.getTitle() == null ? "" : chunk.getTitle()) + " "
                    + (chunk.getContent() == null ? "" : chunk.getContent()));
            int overlap = 0;
            for (String term : answerTerms) {
                if (sourceTerms.contains(term)) {
                    overlap++;
                }
            }
            if (overlap >= 2) {
                hit++;
            }
        }
        return hit > 0;
    }

    private static Set<String> terms(String text) {
        Set<String> set = new HashSet<>();
        if (text == null) {
            return set;
        }
        String clean = text.replaceAll("[\\p{Punct}\\s]+", " ");
        for (String token : clean.split(" ")) {
            if (token.length() >= 2 && !"的".equals(token) && !"了".equals(token)) {
                set.add(token);
            }
        }
        // 中文按 2-gram 切，弥补没有分词器
        String han = text.replaceAll("[^\\u4e00-\\u9fa5]", "");
        for (int i = 0; i + 2 <= han.length(); i++) {
            set.add(han.substring(i, i + 2));
        }
        return set;
    }
}
