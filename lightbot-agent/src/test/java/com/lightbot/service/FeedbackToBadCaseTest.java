package com.lightbot.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lightbot.entity.EvalBadCase;
import com.lightbot.entity.MessageFeedback;
import com.lightbot.entity.ObsAnomalyEvent;
import com.lightbot.mapper.EvalBadCaseMapper;
import com.lightbot.mapper.LlmTraceMapper;
import com.lightbot.mapper.ObsAnomalyEventMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * 反馈回流 BadCase 的特征测试：幂等、字段快照、来源标记。
 */
class FeedbackToBadCaseTest {

    private ObsAnomalyEventMapper anomalyMapper;
    private EvalBadCaseMapper badCaseMapper;
    private LlmTraceMapper traceMapper;
    private ObsMonitorService service;

    @BeforeEach
    void setUp() {
        anomalyMapper = Mockito.mock(ObsAnomalyEventMapper.class);
        badCaseMapper = Mockito.mock(EvalBadCaseMapper.class);
        traceMapper = Mockito.mock(LlmTraceMapper.class);
        service = new ObsMonitorService(anomalyMapper, badCaseMapper, traceMapper, new ObjectMapper());
    }

    private MessageFeedback feedback(long id, String signal, long userId) {
        MessageFeedback fb = new MessageFeedback();
        fb.setId(id);
        fb.setSignalType(signal);
        fb.setRating(signal);
        fb.setUserId(userId);
        fb.setReason("答案不准确");
        return fb;
    }

    @Test
    void ingest_dislike_shouldCreateBadCaseWithFeedbackSource() {
        when(badCaseMapper.selectCount(any())).thenReturn(0L);

        EvalBadCase bc = service.ingestFeedbackAsBadCase(
                feedback(5001L, "dislike", 42L),
                "原始问题", "错误回答", "[{\"name\":\"llm\"}]");

        assertNotNull(bc);
        assertEquals("feedback", bc.getSourceType());
        assertEquals("feedback:5001", bc.getFingerprint());
        assertEquals(5001L, bc.getFeedbackId());
        assertEquals("原始问题", bc.getInput());
        assertEquals("错误回答", bc.getActualOutput());
        ArgumentCaptor<EvalBadCase> cap = ArgumentCaptor.forClass(EvalBadCase.class);
        verify(badCaseMapper, times(1)).insert(cap.capture());
    }

    @Test
    void ingest_duplicateFeedback_shouldReturnExistingWithoutInsert() {
        EvalBadCase existing = new EvalBadCase();
        existing.setId(77L);
        existing.setFingerprint("feedback:5001");
        when(badCaseMapper.selectCount(any())).thenReturn(1L);
        when(badCaseMapper.selectOne(any())).thenReturn(existing);

        EvalBadCase bc = service.ingestFeedbackAsBadCase(
                feedback(5001L, "dislike", 42L), "q", "a", null);

        assertEquals(77L, bc.getId());
        verify(badCaseMapper, never()).insert(any(EvalBadCase.class));
    }
}
