package com.sky.ai.workflow;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 多 Agent 工作流引擎配置。
 *
 * <pre>
 * sky:
 *   ai:
 *     workflow:
 *       engine: custom   # custom | graph
 *       shadow: false    # Phase 7 影子模式开关
 * </pre>
 */
@Data
@Component
@ConfigurationProperties(prefix = "sky.ai.workflow")
public class WorkflowProperties {

    /** 当前引擎：custom=现有 MultiAgentService（默认），graph=SAA Graph（Phase 3 接入）。 */
    private String engine = "custom";

    /** 影子模式开关（Phase 7 使用；Phase 1 仅保留配置）。 */
    private boolean shadow = false;
}
