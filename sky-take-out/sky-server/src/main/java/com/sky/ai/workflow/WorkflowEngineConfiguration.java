package com.sky.ai.workflow;

import com.sky.agent.service.MultiAgentService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 工作流引擎选择：sky.ai.workflow.engine=custom（默认）或 graph。
 * <p>Phase 1 仅接入 custom；graph 在 Phase 3 实现，误配置时启动直接报明确错误。</p>
 */
@Configuration
public class WorkflowEngineConfiguration {

    @Bean
    @ConditionalOnProperty(prefix = "sky.ai.workflow", name = "engine",
            havingValue = "custom", matchIfMissing = true)
    public MultiAgentOrchestrator customMultiAgentOrchestrator(MultiAgentService multiAgentService) {
        return new CustomMultiAgentOrchestrator(multiAgentService);
    }

    @Bean
    @ConditionalOnProperty(prefix = "sky.ai.workflow", name = "engine", havingValue = "graph")
    public MultiAgentOrchestrator graphMultiAgentOrchestrator(WorkflowProperties properties) {
        throw new IllegalStateException(
                "sky.ai.workflow.engine=graph 尚未实现（将在 Phase 3 接入 Spring AI Alibaba Graph），当前请使用默认 engine=custom");
    }
}
