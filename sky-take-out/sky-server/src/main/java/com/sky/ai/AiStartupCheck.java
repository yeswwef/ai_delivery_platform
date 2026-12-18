package com.sky.ai;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * 启动自检：LLM 配置缺失时整条链路会静默降级成本地模板，
 * 线上表现就是"答非所问/答不上来"，排查成本极高。这里启动即打印一行结论。
 */
@Component
public class AiStartupCheck {

    private static final Logger log = LoggerFactory.getLogger(AiStartupCheck.class);

    @Value("${sky.ai.api-key:}")
    private String apiKey;

    @Value("${sky.ai.model:}")
    private String model;

    @Value("${sky.ai.base-url:}")
    private String baseUrl;

    @EventListener(ApplicationReadyEvent.class)
    public void check() {
        String key = apiKey == null ? "" : apiKey.trim();
        boolean missing = key.isEmpty()
                || key.length() < 16
                || key.contains("placeholder")
                || key.contains("not-configured")
                || key.startsWith("${");
        if (missing) {
            log.error("[AI] LLM 未启用：sky.ai.api-key={}（base-url={}, model={}）。"
                    + "AI 会降级为本地模板，表现为答非所问/答不上来。"
                    + "请先执行 setx DEEPSEEK_API_KEY <key> 再重启服务。", mask(key), baseUrl, model);
        } else {
            log.info("[AI] LLM 已就绪：base-url={}, model={}, key={}", baseUrl, model, mask(key));
        }
    }

    private static String mask(String key) {
        if (key == null || key.isEmpty()) {
            return "<empty>";
        }
        if (key.length() <= 10) {
            return "***";
        }
        return key.substring(0, 6) + "***" + key.substring(key.length() - 4);
    }
}
