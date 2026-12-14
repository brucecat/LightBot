package com.lightbot.service;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.lightbot.common.BizException;
import com.lightbot.entity.EvalAgentCaseResult;
import com.lightbot.entity.EvalJudgeReview;
import com.lightbot.mapper.EvalAgentCaseResultMapper;
import com.lightbot.mapper.EvalJudgeReviewMapper;
import com.lightbot.service.impl.EvalJudgeReviewServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Judge 抽样人工复核特征测试（数据飞轮阶段二）。
 * 覆盖：纯函数抽样/一致性计算、sample 幂等、submit 校验与落库。
 */
class EvalJudgeReviewServiceTest {

    private EvalJudgeReviewMapper reviewMapper;
    private EvalAgentCaseResultMapper caseMapper;
    private EvalJudgeReviewService service;

    @BeforeEach
    void setUp() {
        reviewMapper = Mockito.mock(EvalJudgeReviewMapper.class);
        caseMapper = Mockito.mock(EvalAgentCaseResultMapper.class);
        service = new EvalJudgeReviewServiceImpl(reviewMapper, caseMapper);
    }

    private EvalAgentCaseResult caseResult(long id, Double score) {
        EvalAgentCaseResult c = new EvalAgentCaseResult();
        c.setId(id);
        c.setJudgeScore(score == null ? null : BigDecimal.valueOf(score));
        return c;
    }

    private EvalJudgeReview review(long caseId, String status, String verdict, Double judge, Double human) {
        EvalJudgeReview r = new EvalJudgeReview();
        r.setCaseResultId(caseId);
        r.setStatus(status);
        r.setVerdict(verdict);
        r.setJudgeScore(judge == null ? null : BigDecimal.valueOf(judge));
        r.setHumanScore(human == null ? null : BigDecimal.valueOf(human));
        return r;
    }

    // ---------- 纯函数：抽样选择 ----------

    @Test
    void selectSampleCases_lowScoreFirst() {
        List<EvalAgentCaseResult> cases = List.of(
                caseResult(1, 0.9), caseResult(2, 0.2), caseResult(3, 0.5));
        List<EvalAgentCaseResult> picked = EvalJudgeReviewService.selectSampleCases(cases, 2);
        assertEquals(2, picked.size());
        assertEquals(2L, picked.get(0).getId()); // 0.2 最低
        assertEquals(3L, picked.get(1).getId()); // 0.5 次之
    }

    @Test
    void selectSampleCases_nullScoreTreatedAsLowest() {
        List<EvalAgentCaseResult> cases = List.of(
                caseResult(1, 0.9), caseResult(2, null), caseResult(3, 0.5));
        List<EvalAgentCaseResult> picked = EvalJudgeReviewService.selectSampleCases(cases, 1);
        assertEquals(2L, picked.get(0).getId()); // null 视为 0，最可疑
    }

    @Test
    void selectSampleCases_limitBeyondSize_returnsAll() {
        List<EvalAgentCaseResult> cases = List.of(caseResult(1, 0.9), caseResult(2, 0.2));
        assertEquals(2, EvalJudgeReviewService.selectSampleCases(cases, 10).size());
    }

    // ---------- 纯函数：一致性计算 ----------

    @Test
    void computeAgreement_confirmRatioAndDelta() {
        List<EvalJudgeReview> reviews = List.of(
                review(1, "REVIEWED", "CONFIRM", 0.8, 0.8),
                review(2, "REVIEWED", "CORRECT", 0.9, 0.6),
                review(3, "REVIEWED", "OVERRIDE", 0.7, null),
                review(4, "PENDING", null, 0.3, null));
        Map<String, Object> m = EvalJudgeReviewService.computeAgreement(reviews);
        assertEquals(1.0 / 3, (Double) m.get("agreement_rate"), 0.0001);
        assertEquals(0.15, (Double) m.get("avg_score_delta"), 0.0001); // |0.8-0.8|=0, |0.9-0.6|=0.3 → 0.15
        assertEquals(3, m.get("reviewed_count"));
        assertEquals(1, m.get("pending_count"));
    }

    @Test
    void computeAgreement_empty_returnsZeros() {
        Map<String, Object> m = EvalJudgeReviewService.computeAgreement(List.of());
        assertEquals(0.0, (Double) m.get("agreement_rate"), 0.0001);
        assertEquals(0, m.get("reviewed_count"));
    }

    // ---------- sample 幂等 ----------

    @Test
    void sample_shouldSkipExistingCaseAndCreatePending() {
        when(caseMapper.selectList(any(Wrapper.class))).thenReturn(List.of(
                caseResult(1, 0.2), caseResult(2, 0.5), caseResult(3, 0.9)));
        // case 1 已有复核记录
        EvalJudgeReview existing = review(1, "PENDING", null, 0.2, null);
        when(reviewMapper.selectList(any(Wrapper.class))).thenReturn(List.of(existing));

        List<EvalJudgeReview> queue = service.sample(100L, 2);

        // 应选择 case 1(低分) 与 case 2；case1 已存在跳过，只新增 case2
        org.mockito.ArgumentCaptor<EvalJudgeReview> cap = org.mockito.ArgumentCaptor.forClass(EvalJudgeReview.class);
        verify(reviewMapper, times(1)).insert(cap.capture());
        EvalJudgeReview inserted = cap.getValue();
        assertEquals(2L, inserted.getCaseResultId());
        assertEquals("PENDING", inserted.getStatus());
        assertEquals(0.5, inserted.getJudgeScore().doubleValue(), 0.0001);
        assertEquals(2, queue.size()); // 返回队列含历史 PENDING(case1) + 新建(case2)
    }

    // ---------- submit 校验与落库 ----------

    @Test
    void submit_correctWithoutHumanScore_shouldThrow() {
        assertThrows(BizException.class, () -> service.submit(1L, "CORRECT", null, "note", 42L));
    }

    @Test
    void submit_confirm_shouldMarkReviewed() {
        EvalJudgeReview r = review(1, "PENDING", null, 0.5, null);
        r.setId(9L);
        when(reviewMapper.selectById(9L)).thenReturn(r);

        EvalJudgeReview out = service.submit(9L, "CONFIRM", null, "ok", 42L);

        assertEquals("REVIEWED", out.getStatus());
        assertEquals("CONFIRM", out.getVerdict());
        assertEquals(42L, out.getReviewerId());
        verify(reviewMapper, times(1)).updateById(any(EvalJudgeReview.class));
    }

    @Test
    void submit_correct_shouldStoreHumanScore() {
        EvalJudgeReview r = review(1, "PENDING", null, 0.5, null);
        r.setId(9L);
        when(reviewMapper.selectById(9L)).thenReturn(r);

        EvalJudgeReview out = service.submit(9L, "CORRECT", BigDecimal.valueOf(0.9), "raise", 42L);

        assertEquals("CORRECT", out.getVerdict());
        assertEquals(0.9, out.getHumanScore().doubleValue(), 0.0001);
    }
}
