package com.lightbot.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.lightbot.common.BizException;
import com.lightbot.entity.EvalAgentCaseResult;
import com.lightbot.entity.EvalJudgeReview;
import com.lightbot.enums.ErrorCode;
import com.lightbot.mapper.EvalAgentCaseResultMapper;
import com.lightbot.mapper.EvalJudgeReviewMapper;
import com.lightbot.service.EvalJudgeReviewService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Judge 抽样人工复核服务实现（数据飞轮阶段二）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EvalJudgeReviewServiceImpl implements EvalJudgeReviewService {

    private final EvalJudgeReviewMapper reviewMapper;
    private final EvalAgentCaseResultMapper caseMapper;

    @Override
    public List<EvalJudgeReview> sample(Long runId, int limit) {
        List<EvalAgentCaseResult> cases = caseMapper.selectList(new LambdaQueryWrapper<EvalAgentCaseResult>()
                .eq(EvalAgentCaseResult::getRunId, runId));
        if (cases == null || cases.isEmpty()) {
            return List.of();
        }
        List<EvalAgentCaseResult> picked = EvalJudgeReviewService.selectSampleCases(cases, limit);
        List<EvalJudgeReview> existing = reviewMapper.selectList(new LambdaQueryWrapper<EvalJudgeReview>()
                .eq(EvalJudgeReview::getRunId, runId));
        Set<Long> existingCaseIds = new HashSet<>();
        if (existing != null) {
            existing.forEach(r -> existingCaseIds.add(r.getCaseResultId()));
        }

        List<EvalJudgeReview> queue = new ArrayList<>();
        if (existing != null) {
            queue.addAll(existing);
        }
        for (EvalAgentCaseResult c : picked) {
            if (existingCaseIds.contains(c.getId())) {
                continue; // case_result_id 幂等，不重复入队
            }
            EvalJudgeReview r = new EvalJudgeReview();
            r.setCaseResultId(c.getId());
            r.setRunId(runId);
            r.setJudgeScore(c.getJudgeScore());
            r.setStatus("PENDING");
            reviewMapper.insert(r);
            queue.add(r);
            existingCaseIds.add(c.getId());
        }
        log.info("[Judge复核] 抽样 runId={}, 候选={}, 入队={}, 队列={}",
                runId, cases.size(), queue.size() - (existing == null ? 0 : existing.size()), queue.size());
        return queue;
    }

    @Override
    public EvalJudgeReview submit(Long reviewId, String verdict, BigDecimal humanScore,
                                  String note, Long reviewerId) {
        if (verdict == null || !(List.of("CONFIRM", "CORRECT", "OVERRIDE").contains(verdict))) {
            throw new BizException(ErrorCode.BAD_REQUEST);
        }
        if ("CORRECT".equals(verdict) && humanScore == null) {
            throw new BizException(ErrorCode.BAD_REQUEST);
        }
        EvalJudgeReview r = reviewMapper.selectById(reviewId);
        if (r == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        r.setStatus("REVIEWED");
        r.setVerdict(verdict);
        r.setHumanScore(humanScore);
        r.setNote(note);
        r.setReviewerId(reviewerId);
        reviewMapper.updateById(r);
        log.info("[Judge复核] 提交 reviewId={}, verdict={}, reviewer={}", reviewId, verdict, reviewerId);
        return r;
    }

    @Override
    public Map<String, Object> agreement(Long runId) {
        List<EvalJudgeReview> reviews = reviewMapper.selectList(new LambdaQueryWrapper<EvalJudgeReview>()
                .eq(EvalJudgeReview::getRunId, runId));
        return EvalJudgeReviewService.computeAgreement(reviews);
    }
}
