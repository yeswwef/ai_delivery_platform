package com.sky.ai.router;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Step 5: 所有 Handler 的统一出口校验。
 * 只做可证明的检查：RAG 必须有依据、商品不能跨店、不能声称已执行写操作。
 * 另有软性问题（空答案、Markdown 泄漏、没引用工具数据）只记录不替换，用于线上发现“答非所问”。
 */
@Component
public class AnswerVerifier {

    public ChatResult verify(ChatContext context, RouteDecision decision, ChatResult result) {
        if (result == null) {
            return null;
        }
        List<String> issues = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        String route = decision == null ? result.getRoute() : decision.getRoute();
        if ("RAG".equalsIgnoreCase(route)
                && (result.getSources() == null || result.getSources().isEmpty())) {
            issues.add("RAG 回答没有引用依据");
        }
        if (result.getProducts() != null && context != null && context.getStoreId() != null) {
            for (Map<String, Object> product : result.getProducts()) {
                Object storeId = product.get("storeId");
                if (storeId != null && !String.valueOf(context.getStoreId()).equals(String.valueOf(storeId))) {
                    issues.add("商品不属于当前门店");
                    break;
                }
            }
        }
        if (claimsWrite(result.getAnswer())) {
            issues.add("回答声称已执行写操作");
        }

        String answer = result.getAnswer() == null ? "" : result.getAnswer().trim();
        if (answer.isEmpty()) {
            warnings.add("空答案");
        }
        if (answer.contains("##")) {
            warnings.add("答案含 Markdown 标题");
        }
        List<Map<String, Object>> products = result.getProducts();
        if (!answer.isEmpty() && products != null && !products.isEmpty()) {
            boolean mentioned = false;
            for (Map<String, Object> product : products) {
                Object name = product.get("name");
                if (name != null && answer.contains(String.valueOf(name))) {
                    mentioned = true;
                    break;
                }
            }
            if (!mentioned) {
                warnings.add("回答未引用返回的商品数据");
            }
            if (answer.contains("无法确认") || answer.contains("不确定") || answer.contains("暂时没想好")) {
                warnings.add("有商品数据却回答不确定");
            }
        }

        Map<String, Object> meta = result.getMeta() == null
                ? new LinkedHashMap<>() : new LinkedHashMap<>(result.getMeta());
        meta.put("verified", issues.isEmpty());
        if (!warnings.isEmpty()) {
            meta.put("verifyWarnings", warnings);
        }
        if (!issues.isEmpty()) {
            meta.put("verifyIssues", issues);
            result.setAnswer("这个结论我暂时无法可靠确认，建议转人工核实后再处理。");
            result.setSources(new ArrayList<>());
            result.setProducts(new ArrayList<>());
        }
        result.setMeta(meta);
        return result;
    }

    private boolean claimsWrite(String answer) {
        if (answer == null) {
            return false;
        }
        String a = answer.replace(" ", "");
        return a.matches(".*(已经|已)(帮|为|替)(你|您)(取消|退款|下单|催单|改地址).*");
    }
}
