package com.lightbot.workflow;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lightbot.entity.LlmTrace;
import com.lightbot.service.AgentService;
import com.lightbot.service.AgentVersionService;
import com.lightbot.service.LlmTraceService;
import com.lightbot.service.MessageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * 编排页调试运行 trace 桥接的特征测试。
 */
class WorkflowTraceRecorderTest {

    private LlmTraceService traceService;
    private WorkflowTraceRecorder recorder;

    @BeforeEach
    void setUp() {
        traceService = Mockito.mock(LlmTraceService.class);
        recorder = new WorkflowTraceRecorder(traceService, new ObjectMapper(),
                Mockito.mock(MessageService.class), Mockito.mock(AgentService.class),
                Mockito.mock(AgentVersionService.class));
    }

    @Test
    void recordFromTestRun_shouldBuildWorkflowTraceWithRootSpan() {
        List<Map<String, Object>> events = List.of(
                Map.of("type", "workflow_node_complete", "nodeId", "start_1",
                        "nodeType", "start", "success", true, "durationMs", 5L, "stepIndex", 0),
                Map.of("type", "workflow_node_complete", "nodeId", "llm_1",
                        "nodeType", "llm", "success", true, "durationMs", 1200L, "stepIndex", 1));

        recorder.recordFromTestRun(213L, "run-abc", 42L, "问题", "报告", 1500L, events, false);

        ArgumentCaptor<LlmTrace> cap = ArgumentCaptor.forClass(LlmTrace.class);
        verify(traceService, times(1)).upsertWorkflowTrace(cap.capture());
        LlmTrace t = cap.getValue();
        assertEquals("run-abc", t.getRequestId());
        assertEquals("workflow", t.getTraceSource());
        assertEquals(213L, t.getAgentId());
        assertEquals(42L, t.getUserId());
        assertEquals("completed", t.getStatus());
        assertTrue(t.getSpans().contains("workflow_run"), "应有 root span");
        assertTrue(t.getSpans().contains("node:start"), "应有节点 span");
    }

    @Test
    void recordFromTestRun_withEmptyEvents_shouldStillBuildRootSpan() {
        recorder.recordFromTestRun(213L, "run-2", 42L, "q", "a", 10L, List.of(), false);
        verify(traceService, times(1)).upsertWorkflowTrace(any(LlmTrace.class));
    }
}
