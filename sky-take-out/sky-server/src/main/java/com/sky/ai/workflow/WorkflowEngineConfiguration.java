package com.sky.ai.workflow;

import com.sky.agent.service.MultiAgentService;
import com.sky.ai.LlmClient;
import com.sky.ai.router.AnswerVerifier;
import com.sky.ai.workflow.graph.GraphMultiAgentOrchestrator;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 工作流引擎选择：sky.ai.workflow.engine=custom（默认）或 graph。
 * <p>Phase 3 起 graph 引擎接入 Spring AI Alibaba Graph 状态图；custom 保持原实现。</p>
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
    public MultiAgentOrchestrator graphMultiAgentOrchestrator(MultiAgentService multiAgentService,
                                                              LlmClient llmClient,
                                                              AnswerVerifier answerVerifier,
                                                              WorkflowRepository workflowRepository,
                                                              WorkflowProperties properties) {
        return new GraphMultiAgentOrchestrator(multiAgentService, llmClient, answerVerifier,
                workflowRepository, properties);
    }
}
