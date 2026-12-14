package com.lightbot.service;

import com.lightbot.entity.EvalAgentRun;
import com.lightbot.entity.EvalAutoRun;
import com.lightbot.mapper.EvalAutoRunMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * 发布自动回归的特征测试：门禁决策、基线对比、触发记录。
 */
class EvalAutoRunServiceTest {

    private EvalAutoRunMapper mapper;
    private EvalAgentRunService runService;
    private EvalAutoRunService service;

    @BeforeEach
    void setUp() {
        mapper = Mockito.mock(EvalAutoRunMapper.class);
        runService = Mockito.mock(EvalAgentRunService.class);
        service = new EvalAutoRunService(mapper, runService);
    }

    @Test
    void evaluate_allGatesPass_shouldReturnPASS() {
        Map<String, Object> metrics = Map.of(
                "task_success_rate", 0.9,
                "skill_hit_rate", 0.85,
                "judge_avg_score", 0.8);
        Map<String, Object> gates = Map.of(
                "task_success_rate", 0.7,
                "skill_hit_rate", 0.7,
                "judge_avg_score", 0.75);
        assertEquals("PASS", service.evaluate(metrics, null, gates));
    }

    @Test
    void evaluate_gateFail_shouldReturnFAIL() {
        Map<String, Object> metrics = Map.of("task_success_rate", 0.5, "judge_avg_score", 0.8);
        Map<String, Object> gates = Map.of("task_success_rate", 0.7, "judge_avg_score", 0.75);
        assertEquals("FAIL", service.evaluate(metrics, null, gates));
    }

    @Test
    void evaluate_significantRegression_shouldReturnREVIEW() {
        Map<String, Object> metrics = Map.of("task_success_rate", 0.72, "judge_avg_score", 0.78);
        Map<String, Object> baseline = Map.of("task_success_rate", 0.95, "judge_avg_score", 0.9);
        Map<String, Object> gates = Map.of("task_success_rate", 0.7, "judge_avg_score", 0.75);
        assertEquals("REVIEW", service.evaluate(metrics, baseline, gates));
    }

    @Test
    void trigger_shouldCreateAutoRunRecord() {
        EvalAgentRun run = new EvalAgentRun();
        run.setId(555L);
        when(runService.create(any(), eq(42L))).thenReturn(run);

        EvalAutoRun auto = service.trigger("skill", 213L, 3, 999L, 888L,
                555L, 42L, "回归-发布v3");

        assertNotNull(auto);
        assertEquals("skill", auto.getTriggerType());
        assertEquals(213L, auto.getTargetId());
        assertEquals(3, auto.getTargetVersion());
        assertEquals(555L, auto.getRunId());
        assertEquals("pending", auto.getStatus());
        verify(mapper, times(1)).insert(any(EvalAutoRun.class));
    }
}
