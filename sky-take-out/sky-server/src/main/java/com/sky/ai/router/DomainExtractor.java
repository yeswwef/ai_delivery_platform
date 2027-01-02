package com.sky.ai.router;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Step4：确定性领域识别。
 * 只输出业务领域，不做槽位抽取；用于多领域 WORKFLOW 路由和专家角色覆盖。
 */
public final class DomainExtractor {

    private DomainExtractor() {
    }

    public static List<String> extract(String message) {
        if (message == null) {
            return new ArrayList<>();
        }
        String text = message.trim();
        if (text.isEmpty()) {
            return new ArrayList<>();
        }
        String lower = text.toLowerCase();
        Set<String> domains = new LinkedHashSet<>();

        // 票券政策（如“团购券怎么退款”）是一个 FAQ 领域，不应拆成券 + 售后两个领域。
        boolean couponPolicy = containsAny(lower, "券", "团购券", "优惠券", "满减")
                && containsAny(lower, "怎么退", "退款规则", "退款多久", "能退款吗", "可以退款吗", "能不能退", "怎么用", "叠加", "过期");
        if (couponPolicy) {
            domains.add("POLICY");
        } else {
            if (containsAny(lower, "订单", "催单", "催一下", "外卖单", "订单号", "订单状态")) {
                domains.add("ORDER");
            }
            if (containsAny(lower, "购物车", "加入购物车", "加购", "清空购物车")) {
                domains.add("CART");
            }
            boolean storeRecommend = containsAny(lower, "门店", "店面", "店铺")
                    && containsAny(lower, "推荐");
            if (containsAny(lower, "菜", "菜单", "套餐", "配餐", "口味", "不辣", "吃辣", "主食", "汤", "饮料")
                    || (!storeRecommend && containsAny(lower, "推荐"))) {
                domains.add("MENU");
            }
            if (containsAny(lower, "优惠券", "团购券", "满减", "券")) {
                domains.add("COUPON");
            }
        }

        // STORE 只识别“门店事实/列表/切换”，避免“当前门店有什么菜”被误判成多领域。
        if (containsAny(lower, "门店列表", "有哪些门店", "有哪些店", "哪些门店", "哪些店面",
                "别的门店", "别的店面", "其他门店", "其他店面", "附近门店", "附近店面",
                "门店信息", "店面信息", "门店地址", "店面地址", "门店电话", "门店营业",
                "营业时间", "配送费", "起送价", "起送", "配送范围", "门店推荐", "店面推荐",
                "推荐的店面", "推荐的店铺", "推荐门店", "推荐店面",
                "哪家店", "哪个店", "门店归属", "切到", "切换到", "换到", "换一家")) {
            domains.add("STORE");
        }
        // 配送费/起送价的计算口径属于政策领域；单独问“配送费是多少”也要能识别 POLICY。
        if (containsAny(lower, "配送费", "起送价", "起送", "配送范围")
                && containsAny(lower, "多少", "怎么", "如何", "计算", "规则", "标准", "吗")) {
            domains.add("POLICY");
        }

        if (containsAny(lower, "退款", "退货", "售后", "投诉", "食品安全", "异物", "少送", "漏送", "发票", "退钱")) {
            if (containsAny(lower, "怎么", "如何", "多久", "规则", "流程", "政策", "能退吗", "可以退吗", "时效")) {
                domains.add("POLICY");
            } else {
                domains.add("AFTER_SALE");
            }
        }
        if (containsAny(lower, "政策", "规则", "发票", "怎么开发票", "怎么支付", "如何支付", "优惠规则")) {
            domains.add("POLICY");
        }
        // 纯“单据政策”不当作 ORDER；例如“订单号在哪里看”“订单可以改地址吗”。
        if (containsAny(lower, "订单号在哪里看", "订单可以改地址吗", "订单可以改", "发票怎么开")) {
            domains.remove("ORDER");
            domains.add("POLICY");
        }
        return new ArrayList<>(domains);
    }

    /**
     * 领域 -> 必须参与的专家角色。保证多领域任务不会只由菜单/订单一个专家回答。
     */
    public static List<String> requiredRoles(List<String> domains) {
        Set<String> roles = new LinkedHashSet<>();
        if (domains != null) {
            for (String domain : domains) {
                if (domain == null) continue;
                switch (domain) {
                    case "ORDER":
                    case "CART":
                        roles.add("ORDER");
                        break;
                    case "MENU":
                        roles.add("MENU");
                        break;
                    case "STORE":
                        roles.add("STORE");
                        break;
                    case "COUPON":
                    case "POLICY":
                        roles.add("KNOWLEDGE");
                        break;
                    case "AFTER_SALE":
                        roles.add("REFUND");
                        break;
                    default:
                        break;
                }
            }
        }
        return new ArrayList<>(roles);
    }

    private static boolean containsAny(String text, String... words) {
        for (String word : words) {
            if (text.contains(word)) return true;
        }
        return false;
    }
}
