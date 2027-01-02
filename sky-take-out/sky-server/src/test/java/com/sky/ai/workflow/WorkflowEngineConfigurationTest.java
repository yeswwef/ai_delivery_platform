package com.sky.ai.workflow;

import com.sky.agent.service.MultiAgentService;
import com.sky.ai.LlmClient;
import com.sky.ai.router.AnswerVerifier;
import com.sky.ai.workflow.graph.GraphMultiAgentOrchestrator;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.MapPropertySource;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

/**
 * Phase 1：默认 custom 引擎的 Spring Bean 选择与显式 graph 的 fail-fast 校验。
 * 使用手动注册 mock 单例的方式，避免触发真实 MultiAgentService 的依赖注入。
 */
class WorkflowEngineConfigurationTest {

    private AnnotationConfigApplicationContext context(String engine) {
        AnnotationConfigApplicationContext ctx = new AnnotationConfigApplicationContext();
        ctx.getBeanFactory().registerSingleton("multiAgentService", mock(MultiAgentService.class));
        ctx.getBeanFactory().registerSingleton("llmClient", mock(LlmClient.class));
        ctx.getBeanFactory().registerSingleton("answerVerifier", mock(AnswerVerifier.class));
        ctx.getBeanFactory().registerSingleton("workflowRepository", mock(WorkflowRepository.class));
        ctx.register(TestPropertiesConfig.class, WorkflowEngineConfiguration.class);
        if (engine != null) {
            ctx.getEnvironment().getPropertySources().addFirst(
                    new MapPropertySource("test", Collections.singletonMap("sky.ai.workflow.engine", engine)));
        }
        return ctx;
    }

    @Test
    void defaultEngineCreatesCustomOrchestrator() {
        try (AnnotationConfigApplicationContext ctx = context(null)) {
            ctx.refresh();
            assertNotNull(ctx.getBean(MultiAgentOrchestrator.class));
            assertTrue(ctx.getBean(MultiAgentOrchestrator.class) instanceof CustomMultiAgentOrchestrator);
            assertEquals("custom", ctx.getBean(WorkflowProperties.class).getEngine());
        }
    }

    @Test
    void explicitCustomEngineCreatesCustomOrchestrator() {
        try (AnnotationConfigApplicationContext ctx = context("custom")) {
            ctx.refresh();
            assertTrue(ctx.getBean(MultiAgentOrchestrator.class) instanceof CustomMultiAgentOrchestrator);
        }
    }

    @Test
    void explicitGraphEngineCreatesGraphOrchestrator() {
        try (AnnotationConfigApplicationContext ctx = context("graph")) {
            ctx.refresh();
            MultiAgentOrchestrator orchestrator = ctx.getBean(MultiAgentOrchestrator.class);
            assertNotNull(orchestrator);
            assertTrue(orchestrator instanceof GraphMultiAgentOrchestrator);
            assertEquals("graph", ctx.getBean(WorkflowProperties.class).getEngine());
            assertEquals(2, ctx.getBean(WorkflowProperties.class).getMaxIterations());
        }
    }

    @Configuration
    @EnableConfigurationProperties(WorkflowProperties.class)
    static class TestPropertiesConfig {
    }
}
