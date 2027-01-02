package com.sky.agent.service;

import com.sky.agent.entity.AgentCollabRun;
import com.sky.agent.mapper.AgentCollabMapper;
import com.sky.ai.LlmClient;
import com.sky.ai.agent.SpringAiAgent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 多 Agent 重试/超时/降级回归测试（不访问真实 LLM 或数据库）。
 */
class MultiAgentServiceTest {

    @Mock
    private AgentCollabMapper mapper;
    @Mock
    private LlmClient llmClient;
    @Mock
    private SpringAiAgent springAiAgent;

    private MultiAgentService service;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        service = new MultiAgentService();
        ReflectionTestUtils.setField(service, "mapper", mapper);
        ReflectionTestUtils.setField(service, "llmClient", llmClient);
        ReflectionTestUtils.setField(service, "springAiAgent", springAiAgent);
        ReflectionTestUtils.setField(service, "specialistMaxAttempts", 2);
        ReflectionTestUtils.setField(service, "specialistTimeoutMs", 3000L);

        when(llmClient.enabled()).thenReturn(true);
        when(mapper.insert(any(AgentCollabRun.class))).thenAnswer(inv -> {
            AgentCollabRun run = inv.getArgument(0);
            run.setId(1L);
            return 1;
        });
        when(llmClient.chat(argThat(s -> s != null && s.contains("多智能体调度器")), anyString()))
                .thenReturn("{\"agents\":[\"ORDER\"]}");
        when(llmClient.chat(argThat(s -> s != null && s.contains("客服")), anyString()))
                .thenReturn("综合结论");
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> agents(Map<String, Object> out) {
        return (List<Map<String, Object>>) out.get("agents");
    }

    @Test
    void plannerRolesAlwaysCoverRequiredDomains() {
        java.util.List<String> roles = service.parseRoles(
                "{\"agents\":[\"ORDER\"]}",
                "查门店和菜品",
                java.util.List.of("STORE", "MENU"));
        assertTrue(roles.contains("ORDER"));
        assertTrue(roles.contains("STORE"));
        assertTrue(roles.contains("MENU"));
    }

    @Test
    void storeAndKnowledgeSpecialistsAreRecognized() {
        java.util.List<String> roles = service.parseRoles(
                "{\"agents\":[\"STORE\",\"KNOWLEDGE\"]}",
                "查门店和退款规则",
                java.util.List.of());
        assertEquals(java.util.List.of("STORE", "KNOWLEDGE"), roles);
    }

    @Test
    void successReturnsSucceededWithoutRetry() {
        when(springAiAgent.runWithPromptForRole(anyLong(), any(), anyLong(), anyString(), anyString(), anyString()))
                .thenReturn(new SpringAiAgent.Result("订单正常", null, new ArrayList<>(), null, null));

        Map<String, Object> out = service.collab(1L, 1L, "帮我看订单");

        assertEquals("SUCCEEDED", out.get("status"));
        assertEquals(Boolean.FALSE, out.get("degraded"));
        assertEquals(1, out.get("successCount"));
        assertEquals(0, out.get("failedCount"));
        assertEquals("综合结论", out.get("result"));
        List<Map<String, Object>> list = agents(out);
        assertEquals("ORDER", list.get(0).get("role"));
        assertEquals("SUCCESS", list.get(0).get("status"));
        assertEquals(1, list.get(0).get("attempts"));

        ArgumentCaptor<AgentCollabRun> captor = ArgumentCaptor.forClass(AgentCollabRun.class);
        verify(mapper).update(captor.capture());
        assertEquals("SUCCEEDED", captor.getValue().getStatus());
    }

    @Test
    void specialistRetriesOnceThenSucceeds() {
        when(springAiAgent.runWithPromptForRole(anyLong(), any(), anyLong(), anyString(), anyString(), anyString()))
                .thenThrow(new RuntimeException("模型超时"))
                .thenReturn(new SpringAiAgent.Result("订单已恢复", null, new ArrayList<>(), null, null));

        Map<String, Object> out = service.collab(1L, 1L, "帮我看订单");

        assertEquals("SUCCEEDED", out.get("status"));
        assertEquals(Boolean.FALSE, out.get("degraded"));
        assertEquals(1, out.get("successCount"));
        Map<String, Object> agent = agents(out).get(0);
        assertEquals("SUCCESS", agent.get("status"));
        assertEquals(2, agent.get("attempts"));
        verify(springAiAgent, org.mockito.Mockito.times(2))
                .runWithPromptForRole(anyLong(), any(), anyLong(), anyString(), anyString(), anyString());
    }

    @Test
    void timeoutReturnsDegradedQuickly() throws Exception {
        ReflectionTestUtils.setField(service, "specialistTimeoutMs", 300L);
        when(springAiAgent.runWithPromptForRole(anyLong(), any(), anyLong(), anyString(), anyString(), anyString()))
                .thenAnswer(inv -> {
                    Thread.sleep(1500);
                    return new SpringAiAgent.Result("太慢了", null, new ArrayList<>(), null, null);
                });

        long start = System.nanoTime();
        Map<String, Object> out = service.collab(1L, 1L, "帮我看订单");
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;

        assertEquals("DEGRADED", out.get("status"));
        assertEquals(Boolean.TRUE, out.get("degraded"));
        assertEquals(0, out.get("successCount"));
        assertEquals(1, out.get("failedCount"));
        Map<String, Object> agent = agents(out).get(0);
        assertEquals("TIMEOUT", agent.get("status"));
        assertTrue(elapsedMs < 1500, "超时应按总时限快速返回，实际 " + elapsedMs + "ms");
        assertTrue(String.valueOf(out.get("result")).contains("暂时无法完成多专家分析"));
    }

    @Test
    void partialExpertFailureStillComposesAnswerButMarksDegraded() {
        when(llmClient.chat(argThat(s -> s != null && s.contains("多智能体调度器")), anyString()))
                .thenReturn("{\"agents\":[\"ORDER\",\"MENU\"]}");
        when(llmClient.chat(argThat(s -> s != null && s.contains("客服")), anyString()))
                .thenReturn("订单暂无法确认，菜单可正常推荐。");
        when(springAiAgent.runWithPromptForRole(anyLong(), any(), anyLong(), anyString(), anyString(), anyString()))
                .thenAnswer(inv -> {
                    String systemPrompt = inv.getArgument(4);
                    if (systemPrompt != null && systemPrompt.contains("订单专家")) {
                        throw new RuntimeException("订单专家故障");
                    }
                    return new SpringAiAgent.Result("菜单专家结论", null, new ArrayList<>(), null, null);
                });

        Map<String, Object> out = service.collab(1L, 1L, "订单和菜单都看下");

        assertEquals("DEGRADED", out.get("status"));
        assertEquals(Boolean.TRUE, out.get("degraded"));
        assertEquals(1, out.get("successCount"));
        assertEquals(1, out.get("failedCount"));
        assertEquals("订单暂无法确认，菜单可正常推荐。", out.get("result"));
        List<Map<String, Object>> list = agents(out);
        assertEquals(2, list.size());
        assertEquals("FAILED", list.get(0).get("status"));
        assertEquals(2, list.get(0).get("attempts"));
        assertEquals("SUCCESS", list.get(1).get("status"));
    }

    @Test
    void composerFailureFallsBackToFirstSuccessfulExpertAnswer() {
        when(llmClient.chat(argThat(s -> s != null && s.contains("客服")), anyString()))
                .thenThrow(new RuntimeException("composer down"));
        when(springAiAgent.runWithPromptForRole(anyLong(), any(), anyLong(), anyString(), anyString(), anyString()))
                .thenReturn(new SpringAiAgent.Result("订单在配送中。", null, new ArrayList<>(), null, null));

        Map<String, Object> out = service.collab(1L, 1L, "帮我看订单");

        assertEquals("DEGRADED", out.get("status"));
        assertEquals(Boolean.TRUE, out.get("degraded"));
        assertEquals("订单在配送中。", out.get("result"));
        assertEquals(1, out.get("successCount"));
    }
}
