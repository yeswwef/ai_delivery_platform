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

    /**
     * checkpoint 保存失败时是否继续执行（Phase 4 Step 5）。
     * 默认 false：中止当前图执行并回退 custom，避免“节点已执行但无法恢复却假装成功”。
     */
    private boolean continueOnCheckpointFail = false;

    /** 恢复扫描：RUNNING 状态超过该秒数未更新则视为超时/进程中断（默认 300 秒）。 */
    private int staleTimeoutSeconds = 300;

    /** 恢复扫描开关（Phase 4 Step 5，默认开启）。 */
    private boolean recoveryScanEnabled = true;

    /** 恢复扫描周期（毫秒，默认 60000）。 */
    private long recoveryScanIntervalMs = 60000L;

    /** 应用启动后首次恢复扫描延迟（毫秒，默认 15000）。 */
    private long recoveryScanInitialDelayMs = 15000L;

    /** 单次恢复扫描最多处理多少条 RUNNING 记录（默认 100，上限 500）。 */
    private int recoveryScanLimit = 100;
}
