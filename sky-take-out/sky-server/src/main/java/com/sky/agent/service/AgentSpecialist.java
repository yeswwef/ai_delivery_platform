package com.sky.agent.service;

/**
 * P4.4 角色路由：同一个任务入口，按意图分配给不同“专家”。
 * 这里是确定性的专家路由，不是多个大模型实例。
 */
public final class AgentSpecialist {

    private AgentSpecialist() {
    }

    public static String of(String intent) {
        if (intent == null) {
            return "GENERAL";
        }
        switch (intent) {
            case "CANCEL_ORDER":
                return "ORDER_AGENT";
            case "URGE_ORDER":
                return "URGE_AGENT";
            case "REFUND":
                return "REFUND_AGENT";
            case "CREATE_ORDER":
                return "ORDER_AGENT";
            default:
                return "GENERAL";
        }
    }

    public static String label(String specialist) {
        if (specialist == null) {
            return "通用助手";
        }
        switch (specialist) {
            case "ORDER_AGENT":
                return "订单专家";
            case "URGE_AGENT":
                return "履约专家";
            case "REFUND_AGENT":
                return "售后专家";
            default:
                return "通用助手";
        }
    }
}
