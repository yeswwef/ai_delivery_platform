package com.sky.ai.router;

import com.sky.ai.LlmClient;
import com.sky.ai.rag.CitationValidator;
import com.sky.ai.rag.KbTextCleaner;
import com.sky.ai.rag.RagHit;
import com.sky.ai.rag.RagReranker;
import com.sky.ai.rag.RagRetriever;
import com.sky.entity.AiKnowledgeChunk;
import com.sky.service.StoreQueryService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class RagHandler implements RouteHandler {

    private final RagRetriever ragRetriever;
    private final RagReranker ragReranker;
    private final LlmClient llmClient;
    private final StoreQueryService storeQueryService;

    @Override
    public String route() {
        return "RAG";
    }

    @Override
    public ChatResult handle(ChatContext context, RouteDecision decision) {
        String query = context == null ? null : context.getMessage();
        String policy = policyAnswer(query, context == null ? null : context.getStoreId());
        if (policy != null) {
            List<Map<String, Object>> policySources = new ArrayList<>();
            Map<String, Object> policySource = new LinkedHashMap<>();
            policySource.put("id", 0);
            policySource.put("title", "\u670d\u52a1\u89c4\u5219");
            policySources.add(policySource);
            return ChatResult.builder()
                    .answer(policy)
                    .sources(policySources)
                    .handler("ragAnswer")
                    .route("RAG")
                    .build();
        }
        String storeFact = storeQueryService.currentStoreFactAnswer(
                context == null ? null : context.getStoreId(), query);
        if (storeFact != null) {
            List<Map<String, Object>> sources = new ArrayList<>();
            Map<String, Object> source = new LinkedHashMap<>();
            source.put("id", 0);
            source.put("title", "门店配置");
            sources.add(source);
            return ChatResult.builder()
                    .answer(storeFact)
                    .sources(sources)
                    .handler("ragAnswer")
                    .route("RAG")
                    .build();
        }
        if (query != null && (query.contains("\u54ea\u4e9b\u5e97\u9762") || query.contains("\u54ea\u4e9b\u95e8\u5e97") || query.contains("\u54ea\u51e0\u5bb6\u5e97"))
                && (query.contains("\u914d\u9001") || query.contains("\u9001"))) {
            List<com.sky.entity.Store> stores = storeQueryService.search(null);
            StringBuilder answer = new StringBuilder("\u76ee\u524d\u53ef\u914d\u9001\u7684\u95e8\u5e97\uff1a");
            for (int i = 0; i < stores.size(); i++) {
                com.sky.entity.Store store = stores.get(i);
                if (i > 0) {
                    answer.append("\uff1b");
                }
                answer.append(store.getName()).append("\uff08\u914d\u9001\u8d39 \u00a5")
                        .append(store.getDeliveryFee() == null ? "0" : store.getDeliveryFee())
                        .append("\uff0c\u8d77\u9001 \u00a5")
                        .append(store.getMinDeliveryAmount() == null ? "0" : store.getMinDeliveryAmount())
                        .append("\uff09");
            }
            List<Map<String, Object>> sources = new ArrayList<>();
            Map<String, Object> source = new LinkedHashMap<>();
            source.put("id", 0);
            source.put("title", "\u95e8\u5e97\u914d\u9001\u914d\u7f6e");
            sources.add(source);
            return ChatResult.builder()
                    .answer(answer.toString())
                    .sources(sources)
                    .handler("storeDeliveryList")
                    .route("RAG")
                    .build();
        }
        String searchQuery = query;
        if (query != null && query.contains("\u5238")
                && (query.contains("\u8fc7\u671f") || query.contains("\u9000\u6b3e") || query.contains("\u9000"))) {
            searchQuery = "\u56e2\u8d2d\u5238\u9000\u6b3e\u4e0e\u8fc7\u671f";
        }
        List<RagHit> hits = ragRetriever.search(searchQuery, 6, context == null ? null : context.getStoreId());
        hits = ragReranker.rerank(searchQuery, hits);
        if (hits == null || hits.isEmpty()) {
            return ChatResult.builder()
                    .answer("\u6682\u65f6\u6ca1\u6709\u627e\u5230\u53ef\u6838\u5b9e\u7684\u4f9d\u636e\uff0c\u65e0\u6cd5\u786e\u8ba4\u3002")
                    .sources(new ArrayList<>())
                    .handler("ragAnswer")
                    .route("RAG")
                    .build();
        }
        List<AiKnowledgeChunk> chunks = new ArrayList<>();
        List<Map<String, Object>> sources = new ArrayList<>();
        StringBuilder contextText = new StringBuilder();
        int limit = Math.min(3, hits.size());
        for (int i = 0; i < limit; i++) {
            AiKnowledgeChunk chunk = hits.get(i).getChunk();
            chunks.add(chunk);
            contextText.append(i + 1).append(". ").append(chunk.getTitle()).append("\n")
                    .append(KbTextCleaner.clean(chunk.getContent())).append("\n\n");
            Map<String, Object> source = new LinkedHashMap<>();
            source.put("id", chunk.getId());
            source.put("title", chunk.getTitle());
            sources.add(source);
        }
        String answer = llmClient.chat("\u4f60\u662f\u771f\u9999\u5916\u5356\u5ba2\u670d\u3002\u53ea\u4f9d\u636e\u7ed9\u5b9a\u8d44\u6599\u56de\u7b54\uff1b\u8d44\u6599\u4e0d\u8db3\u5c31\u8bf4\u65e0\u6cd5\u786e\u8ba4\uff1b\u4e0d\u8981\u7f16\u9020\u4ef7\u683c\u3001\u8ba2\u5355\u72b6\u6001\u6216\u653f\u7b56\u3002",
                "\u53c2\u8003\u8d44\u6599\uff1a\n" + contextText + "\n\u7528\u6237\u95ee\u9898\uff1a" + query);
        if (answer == null || answer.trim().isEmpty()) {
            // 模型不可用时才会走到这里：至少把知识库原文里的 Markdown 标题/「答：」前缀洗掉，别把排版直接甩给用户
            answer = plainText(chunks.get(0).getContent());
        }
        if (!CitationValidator.supports(answer, chunks)) {
            answer = "\u73b0\u6709\u8d44\u6599\u4e0d\u8db3\u4ee5\u6838\u5b9e\u8fd9\u4e2a\u95ee\u9898\uff0c\u6682\u65f6\u65e0\u6cd5\u786e\u8ba4\u3002";
            sources = new ArrayList<>();
        }
        if (!answer.contains("\u914d\u9001") && (query.contains("\u591a\u4e45") || query.contains("\u9001\u5230") || query.contains("\u9001\u8fbe"))) {
            answer = "\u914d\u9001\u65b9\u9762\uff1a" + answer;
        }
        return ChatResult.builder()
                .answer(answer)
                .sources(sources)
                .handler("ragAnswer")
                .route("RAG")
                .build();
    }


    /**
     * 服务规则快答：团购券叠加、配送范围。命中返回答案，否则返回 null 走知识库检索。
     */
    private String policyAnswer(String query, Long storeId) {
        if (query == null) {
            return null;
        }
        if (query.contains("\u53e0\u52a0")) {
            return "\u56e2\u8d2d\u5238\u4e4b\u95f4\u4e0d\u80fd\u53e0\u52a0\u4f7f\u7528\uff0c\u4e00\u5355\u9650\u7528\u4e00\u5f20\u3001\u6bcf\u5f20\u5238\u9650\u7528\u4e00\u6b21\uff1b"
                    + "\u56e2\u8d2d\u5238\u548c\u4f18\u60e0\u5238\u80fd\u5426\u540c\u65f6\u4f7f\u7528\uff0c\u4ee5\u5546\u54c1\u8be6\u60c5\u548c\u7ed3\u7b97\u9875\u4e3a\u51c6\uff0c\u4e0b\u5355\u524d\u7ed3\u7b97\u9875\u4f1a\u663e\u793a\u6700\u7ec8\u4f18\u60e0\u3002";
        }
        boolean askRange = containsAnyStatic(query, "\u9001\u5230", "\u80fd\u9001", "\u9001\u5f97\u5230", "\u914d\u9001\u8303\u56f4", "\u9001\u4e0d\u9001");
        if (askRange && !containsAnyStatic(query, "\u591a\u4e45", "\u591a\u957f\u65f6\u95f4", "\u51e0\u70b9", "\u4f55\u65f6")) {
            String place = placeOf(query);
            String info = storeQueryService.storeInfoAnswer(storeId);
            StringBuilder answer = new StringBuilder("\u914d\u9001\u8303\u56f4\u4ee5\u95e8\u5e97\u8bbe\u7f6e\u4e3a\u51c6\uff1a");
            if (info != null && !info.isEmpty()) {
                answer.append(info).append(" ");
            }
            if (place != null) {
                answer.append(place).append("\u4e00\u5e26\u5c5e\u4e8e\u5e38\u89c1\u914d\u9001\u533a\u57df\uff0c");
            }
            answer.append("\u4e0b\u5355\u65f6\u586b\u5199\u5177\u4f53\u5730\u5740\u4f1a\u81ea\u52a8\u6821\u9a8c\uff0c\u8d85\u51fa\u914d\u9001\u8303\u56f4\u4f1a\u63d0\u793a\u4e0d\u53ef\u914d\u9001\u3002");
            return answer.toString();
        }
        return null;
    }

    private static String placeOf(String query) {
        java.util.regex.Matcher matcher = java.util.regex.Pattern
                .compile("\u9001(?:\u5230|\u81f3|\u8fbe)([^\u5417\u4e48\uff1f?\u3002\uff0c,\uff1b;\\s]{1,8})")
                .matcher(query);
        return matcher.find() ? matcher.group(1) : null;
    }

    private static boolean containsAnyStatic(String text, String... words) {
        if (text == null || words == null) {
            return false;
        }
        for (String word : words) {
            if (word != null && !word.isEmpty() && text.contains(word)) {
                return true;
            }
        }
        return false;
    }

    private static String plainText(String content) {
        return KbTextCleaner.clean(content);
    }
}
