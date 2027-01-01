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

    /** 工具权限守卫模式：audit=只记日志观察，enforce=真正拒绝越权调用。 */
    private String toolGuardMode = "audit";

    /** 状态图最大迭代次数（Plan→验证失败重试次数上限，默认 2）。 */
    private int maxIterations = 2;
}
