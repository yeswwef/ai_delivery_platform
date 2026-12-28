package com.sky.service.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sky.ai.LlmClient;
import com.sky.ai.util.AnswerSanitizer;
import com.sky.context.BaseContext;
import com.sky.dto.GoodsSalesDTO;
import com.sky.mapper.CopilotMapper;
import com.sky.mapper.ReportMapper;
import com.sky.service.MerchantCopilotService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 商家 AI 参谋实现：数字来自确定性 SQL，模型只负责把事实整理成建议。
 */
@Service
@Slf4j
public class MerchantCopilotServiceImpl implements MerchantCopilotService {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final double LOW_MARGIN_RATE = 30.0;
    private static final String SYSTEM_PROMPT =
            "你是餐饮门店经营分析助手。只能依据用户给出的事实数据写经营建议：" +
            "不得编造任何未提供的数字；输出 3 到 5 条简体中文短句，每条独立一行，不要标题、不要表格、不要 Markdown。";

    @Autowired
    private CopilotMapper copilotMapper;
    @Autowired
    private ReportMapper reportMapper;
    @Autowired
    private LlmClient llmClient;
    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private com.sky.service.DataScopeService dataScopeService;

    private List<Long> scopedStoreIds() {
        return dataScopeService.storeIds();
    }

    private int normDays(int days) {
        if (days <= 0) {
            return 7;
        }
        return Math.min(days, 90);
    }

    private double num(Object value) {
        if (value == null) {
            return 0.0;
        }
        if (value instanceof Number) {
            return ((Number) value).doubleValue();
        }
        try {
            return Double.parseDouble(String.valueOf(value));
        } catch (Exception e) {
            return 0.0;
        }
    }

    private long longNum(Object value) {
        return Math.round(num(value));
    }

    private double round(double value, int scale) {
        double factor = Math.pow(10, scale);
        return Math.round(value * factor) / factor;
    }

    private Map<String, Object> head(int days, LocalDateTime begin, LocalDateTime end, List<Long> storeIds) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("days", days);
        out.put("begin", begin.format(TIME_FMT));
        out.put("end", end.format(TIME_FMT));
        out.put("storeScope", storeIds == null ? "ALL" : (storeIds.size() == 1 ? "STORE" : "MERCHANT"));
        out.put("storeId", storeIds != null && storeIds.size() == 1 ? storeIds.get(0) : null);
        out.put("storeIds", storeIds);
        return out;
    }

    private String storeLabel(List<Long> storeIds) {
        if (storeIds == null) {
            return "全部门店";
        }
        if (storeIds.size() == 1) {
            return "门店" + storeIds.get(0);
        }
        return "当前商户全部门店";
    }

    @Override
    public Map<String, Object> brief(int days) {
        int d = normDays(days);
        List<Long> storeIds = scopedStoreIds();
        LocalDateTime begin = LocalDate.now().minusDays(d - 1L).atStartOfDay();
        LocalDateTime end = LocalDateTime.now();

        Map<String, Object> summary = copilotMapper.orderSummary(storeIds, begin, end);
        long orderCount = longNum(value(summary, "orderCount"));
        long validOrderCount = longNum(value(summary, "validOrderCount"));
        double gmv = round(num(value(summary, "gmv")), 2);
        long cancelledCount = longNum(value(summary, "cancelledCount"));
        long waitingPayment = longNum(value(summary, "waitingPayment"));
        long waitingAccept = longNum(value(summary, "waitingAccept"));
        long accepted = longNum(value(summary, "accepted"));
        long delivering = longNum(value(summary, "delivering"));
        double completionRate = orderCount > 0 ? round(validOrderCount * 100.0 / orderCount, 1) : 0.0;
        double avgOrderAmount = validOrderCount > 0 ? round(gmv / validOrderCount, 2) : 0.0;

        Map<String, Object> metrics = new LinkedHashMap<>();
        metrics.put("orderCount", orderCount);
        metrics.put("validOrderCount", validOrderCount);
        metrics.put("gmv", gmv);
        metrics.put("cancelledCount", cancelledCount);
        metrics.put("waitingPayment", waitingPayment);
        metrics.put("waitingAccept", waitingAccept);
        metrics.put("accepted", accepted);
        metrics.put("delivering", delivering);
        metrics.put("completionRate", completionRate);
        metrics.put("avgOrderAmount", avgOrderAmount);

        List<GoodsSalesDTO> top = reportMapper.getSalesTop(begin, end, storeIds);
        List<Map<String, Object>> topDishes = new ArrayList<>();
        if (top != null) {
            for (GoodsSalesDTO g : top) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("name", g.getName());
                item.put("quantity", g.getNumber());
                topDishes.add(item);
            }
        }

        List<Map<String, Object>> dishRows = copilotMapper.dishSales(storeIds, begin, end);
        List<Map<String, Object>> dishes = new ArrayList<>();
        List<Map<String, Object>> slowDishes = new ArrayList<>();
        if (dishRows != null) {
            for (Map<String, Object> row : dishRows) {
                Map<String, Object> dish = normalizeDish(row);
                dishes.add(dish);
                if (num(dish.get("sales")) <= 0 && slowDishes.size() < 8) {
                    slowDishes.add(dish);
                }
            }
        }
        List<Map<String, Object>> lowMargin = lowMarginOf(dishes);
        String lowMarginNote = lowMarginNote(dishes, lowMargin);

        Map<String, Object> reviewStats = normalizedReviewStats(storeIds);
        Map<String, Object> out = head(d, begin, end, storeIds);
        out.put("metrics", metrics);
        out.put("topDishes", topDishes);
        out.put("slowDishes", slowDishes);
        out.put("lowMargin", lowMargin);
        out.put("lowMarginNote", lowMarginNote);
        out.put("reviews", reviewStats);

        List<String> fallback = new ArrayList<>();
        fallback.add(String.format("近%d天共%d单，有效订单%d单，GMV ¥%.2f，客单价 ¥%.2f，完成率 %.1f%%。",
                d, orderCount, validOrderCount, gmv, avgOrderAmount, completionRate));
        if (cancelledCount > 0) {
            fallback.add(String.format("已取消 %d 单，建议复盘取消原因（等待时长、售罄或配送）。", cancelledCount));
        }
        if (!topDishes.isEmpty()) {
            fallback.add("热销首选：" + joinTopDishes(topDishes, 3) + "。");
        }
        if (!slowDishes.isEmpty()) {
            fallback.add(String.format("有 %d 道在售菜品近%d天零销量，建议评估下架或做组合套餐。", slowDishes.size(), d));
        }
        if (!lowMargin.isEmpty()) {
            fallback.add("低毛利菜品（毛利率低于30%）：" + joinLowMargin(lowMargin, 5) + "，建议评估调价、改配方或下架。");
        } else if (!lowMarginNote.isEmpty()) {
            fallback.add(lowMarginNote);
        }
        fallback.add(reviewLine(reviewStats));

        String facts = String.format(
                "统计范围：近%d天（%s 至 %s），%s；订单总数=%d，有效订单(已完成)=%d，GMV=%.2f元，完成率=%.1f%%，客单价=%.2f元，" +
                        "已取消=%d，待付款=%d，待接单=%d，已接单=%d，派送中=%d；热销Top=%s；零销量在售菜品=%s；低毛利菜品(毛利率低于30%%)=%s；毛利说明=%s；评价=%s。",
                d, begin.format(TIME_FMT), end.format(TIME_FMT), storeLabel(storeIds),
                orderCount, validOrderCount, gmv, completionRate, avgOrderAmount,
                cancelledCount, waitingPayment, waitingAccept, accepted, delivering,
                joinTopDishes(topDishes, 5), namesOf(slowDishes), joinLowMargin(lowMargin, 8), lowMarginNote,
                joinReviewFacts(reviewStats));
        AdviceResult advice = advise(SYSTEM_PROMPT, facts, fallback);
        out.put("advices", advice.lines);
        out.put("llmUsed", advice.llmUsed);
        return out;
    }

    @Override
    public Map<String, Object> menuAdvice(int days) {
        int d = normDays(days);
        List<Long> storeIds = scopedStoreIds();
        LocalDateTime begin = LocalDate.now().minusDays(d - 1L).atStartOfDay();
        LocalDateTime end = LocalDateTime.now();

        Map<String, Object> dishCounts = copilotMapper.dishCounts(storeIds);
        Map<String, Object> setmealCounts = copilotMapper.setmealCounts(storeIds);
        long onSaleDish = longNum(value(dishCounts, "onSale"));
        long offSaleDish = longNum(value(dishCounts, "offSale"));
        long onSaleSetmeal = longNum(value(setmealCounts, "onSale"));
        long offSaleSetmeal = longNum(value(setmealCounts, "offSale"));

        List<Map<String, Object>> dishRows = copilotMapper.dishSales(storeIds, begin, end);
        List<Map<String, Object>> dishes = new ArrayList<>();
        if (dishRows != null) {
            for (Map<String, Object> row : dishRows) {
                dishes.add(normalizeDish(row));
            }
        }
        List<Map<String, Object>> lowMargin = lowMarginOf(dishes);
        String lowMarginNote = lowMarginNote(dishes, lowMargin);
        List<Map<String, Object>> sorted = new ArrayList<>(dishes);
        sorted.sort(Comparator.comparingDouble((Map<String, Object> m) -> num(m.get("sales"))).reversed());
        List<Map<String, Object>> topDishes = new ArrayList<>();
        for (Map<String, Object> m : sorted) {
            if (num(m.get("sales")) > 0 && topDishes.size() < 5) {
                topDishes.add(m);
            }
        }
        List<Map<String, Object>> slowDishes = new ArrayList<>();
        for (Map<String, Object> m : sorted) {
            if (num(m.get("sales")) <= 0 && slowDishes.size() < 8) {
                slowDishes.add(m);
            }
        }

        List<String> fallback = new ArrayList<>();
        fallback.add(String.format("菜品在售 %d 道、停售 %d 道；套餐在售 %d 个、停售 %d 个。",
                onSaleDish, offSaleDish, onSaleSetmeal, offSaleSetmeal));
        if (!topDishes.isEmpty()) {
            fallback.add("热销 Top：" + joinDishNames(topDishes, 3) + "。");
        }
        if (!slowDishes.isEmpty()) {
            fallback.add("近" + d + "天零销量菜品：" + joinDishNames(slowDishes, 5) + "，可评估下架、调价或与热销菜组合成套餐。");
        } else {
            fallback.add("在售菜品近" + d + "天均有成交，可考虑用热销菜做套餐提升客单价。");
        }
        if (!lowMargin.isEmpty()) {
            fallback.add("低毛利菜品（毛利率低于30%）：" + joinLowMargin(lowMargin, 5) + "，建议评估调价、改配方或下架。");
        } else {
            fallback.add(lowMarginNote);
        }

        String facts = String.format(
                "统计范围：近%d天（%s 至 %s），%s；菜品在售=%d、停售=%d，套餐在售=%d、停售=%d；热销Top=%s；零销量在售菜品=%s；低毛利菜品(毛利率低于30%%)=%s；毛利说明=%s；全部菜品=%s。",
                d, begin.format(TIME_FMT), end.format(TIME_FMT), storeLabel(storeIds),
                onSaleDish, offSaleDish, onSaleSetmeal, offSaleSetmeal,
                joinDishNames(topDishes, 5), joinDishNames(slowDishes, 8),
                joinLowMargin(lowMargin, 8), lowMarginNote, joinDishSales(dishes));
        AdviceResult advice = advise(SYSTEM_PROMPT, facts, fallback);

        Map<String, Object> out = head(d, begin, end, storeIds);
        out.put("dishCounts", toLongMap(dishCounts, "onSale", "offSale"));
        out.put("setmealCounts", toLongMap(setmealCounts, "onSale", "offSale"));
        out.put("dishes", dishes);
        out.put("topDishes", topDishes);
        out.put("slowDishes", slowDishes);
        out.put("lowMargin", lowMargin);
        out.put("lowMarginNote", lowMarginNote);
        out.put("advices", advice.lines);
        out.put("llmUsed", advice.llmUsed);
        return out;
    }

    @Override
    public Map<String, Object> reviewInsights() {
        List<Long> storeIds = scopedStoreIds();
        Map<String, Object> reviewStats = normalizedReviewStats(storeIds);
        long total = longNum(reviewStats.get("total"));
        long goodCount = longNum(reviewStats.get("goodCount"));
        long badCount = longNum(reviewStats.get("badCount"));
        double avgStar = num(reviewStats.get("avgStar"));

        List<String> tagRows = copilotMapper.badReviewTags(storeIds);
        Map<String, Integer> tagCounter = new HashMap<>();
        if (tagRows != null) {
            for (String json : tagRows) {
                if (json == null || json.trim().isEmpty()) {
                    continue;
                }
                try {
                    List<String> tags = objectMapper.readValue(json, new TypeReference<List<String>>() {});
                    for (String tag : tags) {
                        if (tag != null && !tag.trim().isEmpty()) {
                            tagCounter.merge(tag.trim(), 1, Integer::sum);
                        }
                    }
                } catch (Exception ignored) {
                    // 单条 tags_json 异常不影响整体统计
                }
            }
        }
        List<Map<String, Object>> badTags = new ArrayList<>();
        tagCounter.entrySet().stream()
                .sorted((a, b) -> Integer.compare(b.getValue(), a.getValue()))
                .limit(10)
                .forEach(e -> {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("tag", e.getKey());
                    item.put("count", e.getValue());
                    badTags.add(item);
                });

        List<Map<String, Object>> recentBad = new ArrayList<>();
        List<Map<String, Object>> recentRows = copilotMapper.recentBadReviews(storeIds);
        if (recentRows != null) {
            for (Map<String, Object> row : recentRows) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("id", row.get("id"));
                item.put("star", row.get("star"));
                item.put("content", row.get("content"));
                item.put("tagsJson", row.get("tagsJson"));
                item.put("createdAt", row.get("createdAt"));
                recentBad.add(item);
            }
        }

        List<String> fallback = new ArrayList<>();
        if (total == 0) {
            fallback.add("暂无已通过审核的评价数据。");
        } else {
            fallback.add(String.format("共 %d 条已通过评价，均分 %.2f，好评(4-5星) %d 条、差评(1-2星) %d 条。",
                    total, avgStar, goodCount, badCount));
            if (!badTags.isEmpty()) {
                fallback.add("差评集中在：" + joinBadTags(badTags, 3) + "，建议按高频问题逐项整改。");
            } else if (badCount > 0) {
                fallback.add("存在差评但未标注标签，建议逐条回访了解原因。");
            } else {
                fallback.add("暂无差评，建议继续保持出餐与包装质量。");
            }
        }

        String facts = String.format(
                "统计范围：%s；已通过评价总数=%d，平均分=%.2f，好评(4-5星)=%d，差评(1-2星)=%d；高频差评标签=%s；最近差评内容=%s。",
                storeLabel(storeIds), total, avgStar, goodCount, badCount,
                joinBadTags(badTags, 5), joinBadReviewSnippets(recentRows));
        AdviceResult advice = advise(SYSTEM_PROMPT, facts, fallback);

        Map<String, Object> out = head(7, LocalDateTime.now().minusDays(6).withHour(0).withMinute(0).withSecond(0).withNano(0), LocalDateTime.now(), storeIds);
        out.put("stats", reviewStats);
        out.put("badTags", badTags);
        out.put("recentBad", recentBad);
        out.put("advices", advice.lines);
        out.put("llmUsed", advice.llmUsed);
        return out;
    }

    @Override
    public Map<String, Object> campaignAdvice(int days) {
        int d = normDays(days);
        List<Long> storeIds = scopedStoreIds();
        LocalDateTime begin = LocalDate.now().minusDays(d - 1L).atStartOfDay();
        LocalDateTime end = LocalDateTime.now();

        Map<String, Object> summary = copilotMapper.orderSummary(storeIds, begin, end);
        long validOrderCount = longNum(value(summary, "validOrderCount"));
        double gmv = round(num(value(summary, "gmv")), 2);
        double avgOrderAmount = validOrderCount > 0 ? round(gmv / validOrderCount, 2) : 0.0;

        List<Map<String, Object>> templates = new ArrayList<>();
        List<Map<String, Object>> templateRows = copilotMapper.activeCouponTemplates(storeIds);
        if (templateRows != null) {
            for (Map<String, Object> row : templateRows) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("id", row.get("id"));
                item.put("name", row.get("name"));
                item.put("amount", num(row.get("amount")));
                item.put("minAmount", num(row.get("minAmount")));
                item.put("scope", row.get("scope"));
                item.put("storeId", row.get("storeId"));
                item.put("dailyLimit", row.get("dailyLimit"));
                item.put("validDays", row.get("validDays"));
                templates.add(item);
            }
        }

        List<String> fallback = new ArrayList<>();
        fallback.add(String.format("近%d天有效订单 %d 单，GMV ¥%.2f，客单价 ¥%.2f。",
                d, validOrderCount, gmv, avgOrderAmount));
        if (avgOrderAmount > 0) {
            long lowThreshold = Math.round(avgOrderAmount * 1.1);
            long highThreshold = Math.round(avgOrderAmount * 1.3);
            fallback.add(String.format("建议满减门槛参考客单价 1.1~1.3 倍（约 ¥%d~¥%d），并控制券面额占门槛的比例。",
                    lowThreshold, highThreshold));
        }
        if (templates.isEmpty()) {
            fallback.add("当前没有启用的优惠券模板，可先创建新客券或复购券。");
        } else {
            fallback.add("当前启用券模板 " + templates.size() + " 张：" + joinTemplates(templates, 4) + "。");
        }
        fallback.add("活动上线后按天复盘核销率与客单价，再调整门槛和面额。");

        String facts = String.format(
                "统计范围：近%d天（%s 至 %s），%s；有效订单=%d，GMV=%.2f元，客单价=%.2f元；启用券模板=%s。",
                d, begin.format(TIME_FMT), end.format(TIME_FMT), storeLabel(storeIds),
                validOrderCount, gmv, avgOrderAmount, joinTemplates(templates, 8));
        AdviceResult advice = advise(SYSTEM_PROMPT, facts, fallback);

        Map<String, Object> out = head(d, begin, end, storeIds);
        out.put("validOrderCount", validOrderCount);
        out.put("gmv", gmv);
        out.put("avgOrderAmount", avgOrderAmount);
        out.put("couponTemplates", templates);
        out.put("advices", advice.lines);
        out.put("llmUsed", advice.llmUsed);
        return out;
    }

    @Override
    public Map<String, Object> snapshot(int days) {
        int d = normDays(days);
        List<Long> storeIds = scopedStoreIds();
        LocalDateTime begin = LocalDate.now().minusDays(d - 1L).atStartOfDay();
        LocalDateTime end = LocalDateTime.now();
        Map<String, Object> out = head(d, begin, end, storeIds);

        Map<String, Object> summary = copilotMapper.orderSummary(storeIds, begin, end);
        long orderCount = longNum(value(summary, "orderCount"));
        long validOrderCount = longNum(value(summary, "validOrderCount"));
        double gmv = round(num(value(summary, "gmv")), 2);
        long cancelledCount = longNum(value(summary, "cancelledCount"));
        long waitingPayment = longNum(value(summary, "waitingPayment"));
        long waitingAccept = longNum(value(summary, "waitingAccept"));
        long accepted = longNum(value(summary, "accepted"));
        long delivering = longNum(value(summary, "delivering"));
        double completionRate = orderCount > 0 ? round(validOrderCount * 100.0 / orderCount, 1) : 0.0;
        double avgOrderAmount = validOrderCount > 0 ? round(gmv / validOrderCount, 2) : 0.0;

        Map<String, Object> metrics = new LinkedHashMap<>();
        metrics.put("orderCount", orderCount);
        metrics.put("validOrderCount", validOrderCount);
        metrics.put("gmv", gmv);
        metrics.put("cancelledCount", cancelledCount);
        metrics.put("waitingPayment", waitingPayment);
        metrics.put("waitingAccept", waitingAccept);
        metrics.put("accepted", accepted);
        metrics.put("delivering", delivering);
        metrics.put("completionRate", completionRate);
        metrics.put("avgOrderAmount", avgOrderAmount);
        out.put("orders", metrics);

        List<GoodsSalesDTO> top = reportMapper.getSalesTop(begin, end, storeIds);
        List<Map<String, Object>> topDishes = new ArrayList<>();
        if (top != null) {
            for (GoodsSalesDTO g : top) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("name", g.getName());
                item.put("quantity", g.getNumber());
                topDishes.add(item);
            }
        }
        out.put("topDishes", topDishes);

        List<Map<String, Object>> dishes = new ArrayList<>();
        List<Map<String, Object>> slowDishes = new ArrayList<>();
        List<Map<String, Object>> dishRows = copilotMapper.dishSales(storeIds, begin, end);
        if (dishRows != null) {
            for (Map<String, Object> row : dishRows) {
                dishes.add(normalizeDish(row));
            }
            List<Map<String, Object>> sorted = new ArrayList<>(dishes);
            sorted.sort(Comparator.comparingDouble((Map<String, Object> m) -> num(m.get("sales"))).reversed());
            for (Map<String, Object> m : sorted) {
                if (num(m.get("sales")) <= 0 && slowDishes.size() < 8) {
                    slowDishes.add(m);
                }
            }
        }
        List<Map<String, Object>> lowMargin = lowMarginOf(dishes);
        String lowMarginNote = lowMarginNote(dishes, lowMargin);
        out.put("dishes", dishes);
        out.put("slowDishes", slowDishes);
        out.put("lowMargin", lowMargin);
        out.put("lowMarginNote", lowMarginNote);
        out.put("dishCounts", toLongMap(copilotMapper.dishCounts(storeIds), "onSale", "offSale"));
        out.put("setmealCounts", toLongMap(copilotMapper.setmealCounts(storeIds), "onSale", "offSale"));

        Map<String, Object> reviewStats = normalizedReviewStats(storeIds);
        out.put("reviews", reviewStats);
        out.put("badTags", buildBadTags(storeIds));
        List<Map<String, Object>> recentBad = new ArrayList<>();
        List<Map<String, Object>> recentRows = copilotMapper.recentBadReviews(storeIds);
        if (recentRows != null) {
            for (Map<String, Object> row : recentRows) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("star", row.get("star"));
                item.put("content", row.get("content"));
                item.put("createdAt", row.get("createdAt"));
                recentBad.add(item);
            }
        }
        out.put("recentBad", recentBad);

        List<Map<String, Object>> templates = new ArrayList<>();
        List<Map<String, Object>> templateRows = copilotMapper.activeCouponTemplates(storeIds);
        if (templateRows != null) {
            for (Map<String, Object> row : templateRows) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("name", row.get("name"));
                item.put("amount", num(row.get("amount")));
                item.put("minAmount", num(row.get("minAmount")));
                item.put("scope", row.get("scope"));
                item.put("storeId", row.get("storeId"));
                item.put("dailyLimit", row.get("dailyLimit"));
                item.put("validDays", row.get("validDays"));
                templates.add(item);
            }
        }
        Map<String, Object> campaign = new LinkedHashMap<>();
        campaign.put("validOrderCount", validOrderCount);
        campaign.put("gmv", gmv);
        campaign.put("avgOrderAmount", avgOrderAmount);
        campaign.put("couponTemplates", templates);
        out.put("campaign", campaign);
        return out;
    }

    private List<Map<String, Object>> buildBadTags(List<Long> storeIds) {
        List<String> tagRows = copilotMapper.badReviewTags(storeIds);
        Map<String, Integer> tagCounter = new HashMap<>();
        if (tagRows != null) {
            for (String json : tagRows) {
                if (json == null || json.trim().isEmpty()) {
                    continue;
                }
                try {
                    List<String> tags = objectMapper.readValue(json, new TypeReference<List<String>>() {});
                    for (String tag : tags) {
                        if (tag != null && !tag.trim().isEmpty()) {
                            tagCounter.merge(tag.trim(), 1, Integer::sum);
                        }
                    }
                } catch (Exception ignored) {
                    // 单条 tags_json 异常不影响整体统计
                }
            }
        }
        List<Map<String, Object>> badTags = new ArrayList<>();
        tagCounter.entrySet().stream()
                .sorted((a, b) -> Integer.compare(b.getValue(), a.getValue()))
                .limit(10)
                .forEach(e -> {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("tag", e.getKey());
                    item.put("count", e.getValue());
                    badTags.add(item);
                });
        return badTags;
    }

    private Object value(Map<String, Object> map, String key) {
        return map == null ? null : map.get(key);
    }

    private Map<String, Object> normalizeDish(Map<String, Object> row) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", row.get("id"));
        item.put("name", row.get("name"));
        item.put("categoryId", row.get("categoryId"));
        item.put("categoryName", row.get("categoryName"));
        double price = round(num(row.get("price")), 2);
        Object costValue = row.get("costPrice");
        item.put("price", price);
        if (costValue == null) {
            item.put("costPrice", null);
            item.put("grossMargin", null);
            item.put("grossMarginRate", null);
        } else {
            double cost = round(num(costValue), 2);
            double grossMargin = round(price - cost, 2);
            double grossMarginRate = price > 0 ? round(grossMargin * 100.0 / price, 1) : 0.0;
            item.put("costPrice", cost);
            item.put("grossMargin", grossMargin);
            item.put("grossMarginRate", grossMarginRate);
        }
        item.put("status", row.get("status"));
        item.put("sales", longNum(row.get("sales")));
        return item;
    }

    private List<Map<String, Object>> lowMarginOf(List<Map<String, Object>> dishes) {
        List<Map<String, Object>> low = new ArrayList<>();
        for (Map<String, Object> dish : dishes) {
            Object rate = dish.get("grossMarginRate");
            if (rate != null && num(rate) < LOW_MARGIN_RATE) {
                low.add(dish);
            }
        }
        low.sort(Comparator.comparingDouble((Map<String, Object> m) -> num(m.get("grossMarginRate"))));
        if (low.size() > 10) {
            return new ArrayList<>(low.subList(0, 10));
        }
        return low;
    }

    private String lowMarginNote(List<Map<String, Object>> dishes, List<Map<String, Object>> lowMargin) {
        int total = dishes.size();
        if (total == 0) {
            return "暂无菜品数据，无法计算毛利。";
        }
        int maintained = 0;
        for (Map<String, Object> dish : dishes) {
            if (dish.get("costPrice") != null) {
                maintained++;
            }
        }
        if (maintained == 0) {
            return "菜品未维护成本字段，暂无法计算毛利与低毛利清单。";
        }
        if (lowMargin.isEmpty()) {
            return String.format("已维护成本 %d/%d 道菜品，毛利率均不低于30%%，暂无低毛利菜品。", maintained, total);
        }
        return String.format("已维护成本 %d/%d 道菜品，其中 %d 道毛利率低于30%%。", maintained, total, lowMargin.size());
    }

    private String joinLowMargin(List<Map<String, Object>> lowMargin, int limit) {
        List<String> parts = new ArrayList<>();
        for (int i = 0; i < lowMargin.size() && i < limit; i++) {
            Map<String, Object> d = lowMargin.get(i);
            parts.add(String.format("%s(售价¥%.2f/成本¥%.2f/毛利率%.1f%%)",
                    d.get("name"), num(d.get("price")), num(d.get("costPrice")), num(d.get("grossMarginRate"))));
        }
        return parts.isEmpty() ? "无" : String.join("、", parts);
    }

    private Map<String, Object> toLongMap(Map<String, Object> src, String k1, String k2) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put(k1, longNum(value(src, k1)));
        out.put(k2, longNum(value(src, k2)));
        return out;
    }

    private Map<String, Object> normalizedReviewStats(List<Long> storeIds) {
        Map<String, Object> raw = copilotMapper.reviewStats(storeIds);
        long total = longNum(value(raw, "total"));
        long goodCount = longNum(value(raw, "goodCount"));
        long badCount = longNum(value(raw, "badCount"));
        double avgStar = round(num(value(raw, "avgStar")), 2);
        double goodRate = total > 0 ? round(goodCount * 100.0 / total, 1) : 0.0;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("total", total);
        out.put("avgStar", avgStar);
        out.put("goodCount", goodCount);
        out.put("badCount", badCount);
        out.put("goodRate", goodRate);
        return out;
    }

    private String reviewLine(Map<String, Object> reviewStats) {
        long total = longNum(reviewStats.get("total"));
        if (total == 0) {
            return "暂无已通过评价数据。";
        }
        return String.format("评价 %d 条，均分 %.2f，好评 %d、差评 %d。",
                total, num(reviewStats.get("avgStar")),
                longNum(reviewStats.get("goodCount")), longNum(reviewStats.get("badCount")));
    }

    private String joinTopDishes(List<Map<String, Object>> top, int limit) {
        List<String> parts = new ArrayList<>();
        for (int i = 0; i < top.size() && i < limit; i++) {
            Map<String, Object> m = top.get(i);
            parts.add(m.get("name") + "×" + m.get("quantity"));
        }
        return parts.isEmpty() ? "无" : String.join("、", parts);
    }

    private String namesOf(List<Map<String, Object>> dishes) {
        List<String> names = new ArrayList<>();
        for (Map<String, Object> d : dishes) {
            names.add(String.valueOf(d.get("name")));
        }
        return names.isEmpty() ? "无" : String.join("、", names);
    }

    private String joinDishNames(List<Map<String, Object>> dishes, int limit) {
        List<String> names = new ArrayList<>();
        for (int i = 0; i < dishes.size() && i < limit; i++) {
            names.add(dishes.get(i).get("name") + "(" + dishes.get(i).get("sales") + "份)");
        }
        return names.isEmpty() ? "无" : String.join("、", names);
    }

    private String joinDishSales(List<Map<String, Object>> dishes) {
        List<String> parts = new ArrayList<>();
        for (int i = 0; i < dishes.size() && i < 15; i++) {
            Map<String, Object> d = dishes.get(i);
            parts.add(d.get("name") + ":" + d.get("sales"));
        }
        return parts.isEmpty() ? "无" : String.join("，", parts);
    }

    private String joinBadTags(List<Map<String, Object>> badTags, int limit) {
        List<String> parts = new ArrayList<>();
        for (int i = 0; i < badTags.size() && i < limit; i++) {
            parts.add(badTags.get(i).get("tag") + "×" + badTags.get(i).get("count"));
        }
        return parts.isEmpty() ? "无" : String.join("、", parts);
    }

    private String joinBadReviewSnippets(List<Map<String, Object>> recentBad) {
        if (recentBad == null) {
            return "无";
        }
        List<String> parts = new ArrayList<>();
        for (int i = 0; i < recentBad.size() && i < 5; i++) {
            Map<String, Object> r = recentBad.get(i);
            String content = r.get("content") == null ? "" : String.valueOf(r.get("content"));
            if (content.length() > 40) {
                content = content.substring(0, 40) + "…";
            }
            parts.add(r.get("star") + "星:" + content);
        }
        return parts.isEmpty() ? "无" : String.join("；", parts);
    }

    private String joinTemplates(List<Map<String, Object>> templates, int limit) {
        List<String> parts = new ArrayList<>();
        for (int i = 0; i < templates.size() && i < limit; i++) {
            Map<String, Object> t = templates.get(i);
            parts.add(String.format("%s(满%.0f减%.0f,范围%s)",
                    t.get("name"), num(t.get("minAmount")), num(t.get("amount")), t.get("scope")));
        }
        return parts.isEmpty() ? "无" : String.join("；", parts);
    }

    private String joinReviewFacts(Map<String, Object> reviewStats) {
        return String.format("总数=%d，均分=%.2f，好评=%d，差评=%d",
                longNum(reviewStats.get("total")), num(reviewStats.get("avgStar")),
                longNum(reviewStats.get("goodCount")), longNum(reviewStats.get("badCount")));
    }

    private AdviceResult advise(String system, String facts, List<String> fallback) {
        if (llmClient != null && llmClient.enabled()) {
            try {
                String raw = llmClient.chat(system, facts);
                if (raw != null && !raw.trim().isEmpty()) {
                    String clean = AnswerSanitizer.sanitize(raw);
                    List<String> lines = new ArrayList<>();
                    for (String line : clean.split("\\r?\\n")) {
                        String t = line.trim();
                        if (t.isEmpty()) {
                            continue;
                        }
                        t = t.replaceFirst("^[-*•]\\s*", "");
                        t = t.replaceFirst("^\\d+[.、)]\\s*", "");
                        t = t.trim();
                        if (t.isEmpty() || t.endsWith("：") || t.endsWith(":")) {
                            continue;
                        }
                        lines.add(t);
                        if (lines.size() >= 5) {
                            break;
                        }
                    }
                    if (!lines.isEmpty()) {
                        return new AdviceResult(lines, true);
                    }
                }
            } catch (Exception e) {
                log.warn("Copilot LLM 建议生成失败，回退模板: {}", e.getMessage());
            }
        }
        return new AdviceResult(new ArrayList<>(fallback), false);
    }

    private static class AdviceResult {
        private final List<String> lines;
        private final boolean llmUsed;

        private AdviceResult(List<String> lines, boolean llmUsed) {
            this.lines = lines;
            this.llmUsed = llmUsed;
        }
    }
}
