package com.sky.poc.workflow;

import com.alibaba.cloud.ai.graph.CompileConfig;
import com.alibaba.cloud.ai.graph.CompiledGraph;
import com.alibaba.cloud.ai.graph.KeyStrategy;
import com.alibaba.cloud.ai.graph.KeyStrategyFactory;
import com.alibaba.cloud.ai.graph.KeyStrategyFactoryBuilder;
import com.alibaba.cloud.ai.graph.OverAllState;
import com.alibaba.cloud.ai.graph.RunnableConfig;
import com.alibaba.cloud.ai.graph.StateGraph;
import com.alibaba.cloud.ai.graph.state.StateSnapshot;
import com.alibaba.cloud.ai.graph.action.AsyncEdgeAction;
import com.alibaba.cloud.ai.graph.action.AsyncNodeAction;
import com.alibaba.cloud.ai.graph.checkpoint.config.SaverConfig;
import com.alibaba.cloud.ai.graph.checkpoint.savers.MemorySaver;
import com.alibaba.cloud.ai.graph.state.strategy.AppendStrategy;
import com.alibaba.cloud.ai.graph.state.strategy.ReplaceStrategy;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Phase 0 PoC only.
 * Checks the concrete API shape used by the planned workflow engine against
 * the application's Spring Boot 3.5.15 and Spring AI 1.1.8 dependency line.
 */
class WorkflowGraphPocTest {

    private static KeyStrategyFactory stateKeys() {
        return new KeyStrategyFactoryBuilder()
                .addStrategy("query", new ReplaceStrategy())
                .addStrategy("results", new AppendStrategy())
                .addStrategy("answer", new ReplaceStrategy())
                .addStrategy("needHuman", new ReplaceStrategy())
                .build();
    }

    private static StateGraph graph() throws Exception {
        StateGraph graph = new StateGraph(stateKeys())
                .addNode("plan", AsyncNodeAction.node_async(state -> Map.of("results", "PLAN")))
                .addNode("order", AsyncNodeAction.node_async(state -> Map.of(
                        "results", "ORDER:" + state.value("query").map(Object::toString).orElse(""))))
                .addNode("refund", AsyncNodeAction.node_async(state -> Map.of("results", "REFUND")));

        graph.addNode("compose", AsyncNodeAction.node_async(state -> {
            List<?> results = state.value("results", List.of());
            boolean needHuman = state.value("query").map(Object::toString).orElse("").contains("human");
            return Map.of(
                    "answer", "composed:" + results,
                    "needHuman", needHuman);
        }));
        graph.addNode("human", AsyncNodeAction.node_async(state -> Map.of("answer", "human-required")));
        graph.addNode("normal", AsyncNodeAction.node_async(state -> Map.of("answer", "normal-route")));

        graph.addEdge(StateGraph.START, "plan");
        graph.addEdge("plan", List.of("order", "refund"));
        graph.addEdge(List.of("order", "refund"), "compose");
        graph.addConditionalEdges(
                "compose",
                AsyncEdgeAction.edge_async(state -> Boolean.TRUE.equals(
                        state.value("needHuman", Boolean.FALSE)) ? "human" : "normal"),
                Map.of("human", "human", "normal", "normal"));
        graph.addEdge("human", StateGraph.END);
        graph.addEdge("normal", StateGraph.END);
        return graph;
    }

    @Test
    void parallelNodesAppendResultsAndConditionalEdgesRouteBothWays() throws Exception {
        CompiledGraph compiled = graph().compile();

        Optional<OverAllState> human = compiled.invoke(
                Map.of("query", "human: refund status"),
                RunnableConfig.builder().threadId("poc-human").build());
        assertTrue(human.isPresent());
        List<?> results = human.get().value("results", List.of());
        assertTrue(results.size() >= 3, "parallel nodes should all append into state: " + results);
        assertTrue(results.contains("PLAN"));
        assertTrue(results.stream().anyMatch(v -> String.valueOf(v).startsWith("ORDER:human")));
        assertTrue(results.contains("REFUND"));
        assertTrue("human-required".equals(human.get().value("answer").orElse("")));

        Optional<OverAllState> normal = compiled.invoke(
                Map.of("query", "normal question"),
                RunnableConfig.builder().threadId("poc-normal").build());
        assertTrue(normal.isPresent());
        assertTrue("normal-route".equals(normal.get().value("answer").orElse("")));
        assertNotNull(normal.get().data());
    }

    @Test
    void checkpointAndInterruptApiExistsAndGraphCompiles() throws Exception {
        // Phase 0 only checks that the planned compile/checkpoint APIs resolve on this dependency set.
        CompileConfig config = CompileConfig.builder()
                .recursionLimit(12)
                .interruptBefore("compose")
                .saverConfig(SaverConfig.builder()
                        .register(new MemorySaver())
                        .build())
                .build();
        CompiledGraph compiled = graph().compile(config);
        assertNotNull(compiled);
        org.junit.jupiter.api.Assertions.assertEquals(12, compiled.getMaxIterations());

        RunnableConfig runConfig = RunnableConfig.builder().threadId("poc-interrupt").build();
        Optional<OverAllState> paused = compiled.invoke(Map.of("query", "human: refund"), runConfig);
        System.out.println("INTERRUPT_PAUSED=" + paused.map(OverAllState::data).map(Object::toString).orElse("empty"));
        StateSnapshot snapshot = compiled.getState(runConfig);
        System.out.println("INTERRUPT_SNAPSHOT_NEXT=" + snapshot.next() + " STATE=" + snapshot.state().data());
        assertNotNull(snapshot);

        Optional<OverAllState> resumed = compiled.invoke(
                Map.of(),
                RunnableConfig.builder().threadId("poc-interrupt").resume().build());
        System.out.println("INTERRUPT_RESUMED=" + resumed.map(OverAllState::data).map(Object::toString).orElse("empty"));
        assertTrue(resumed.isPresent());
        assertTrue("human-required".equals(resumed.get().value("answer").orElse("")));
    }
}
