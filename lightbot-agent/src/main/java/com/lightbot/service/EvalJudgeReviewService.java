package com.lightbot.service;

import com.lightbot.entity.EvalAgentCaseResult;
import com.lightbot.entity.EvalJudgeReview;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * Judge 抽样人工复核服务（数据飞轮阶段二）。
 */
public interface EvalJudgeReviewService {

    /** 抽样入复核队列（case_result_id 幂等），返回本次队列（含历史 PENDING）。 */
    List<EvalJudgeReview> sample(Long runId, int limit);

    /** 提交人工裁决：verdict=CONFIRM/CORRECT/OVERRIDE，CORRECT 需 humanScore。 */
    EvalJudgeReview submit(Long reviewId, String verdict, BigDecimal humanScore,
                           String note, Long reviewerId);

    /** 一致性指标：agreement_rate / avg_score_delta / reviewed_count / pending_count。 */
    Map<String, Object> agreement(Long runId);

    /** 纯函数：低分优先 + 确定性补足的抽样选择。 */
    static List<EvalAgentCaseResult> selectSampleCases(List<EvalAgentCaseResult> cases, int limit) {
        if (cases == null || cases.isEmpty() || limit <= 0) {
            return List.of();
        }
        // 低分优先：judge_score 升序，null 视为 0（最可疑）；同分按 id 升序保证确定性。
        List<EvalAgentCaseResult> sorted = new java.util.ArrayList<>(cases);
        sorted.sort((a, b) -> {
            double sa = a.getJudgeScore() == null ? 0 : a.getJudgeScore().doubleValue();
            double sb = b.getJudgeScore() == null ? 0 : b.getJudgeScore().doubleValue();
            int c = Double.compare(sa, sb);
            if (c != 0) return c;
            long ia = a.getId() == null ? 0 : a.getId();
            long ib = b.getId() == null ? 0 : b.getId();
            return Long.compare(ia, ib);
        });
        return sorted.size() <= limit ? sorted : sorted.subList(0, limit);
    }

    /** 纯函数：一致性计算。CONFIRM 视为认可；avg_score_delta 用人工分与裁判分之差绝对值。 */
    static Map<String, Object> computeAgreement(List<EvalJudgeReview> reviews) {
        if (reviews == null || reviews.isEmpty()) {
            return Map.of("agreement_rate", 0.0, "avg_score_delta", 0.0,
                    "reviewed_count", 0, "pending_count", 0);
        }
        long reviewed = reviews.stream().filter(r -> "REVIEWED".equals(r.getStatus())).count();
        long pending = reviews.size() - reviewed;
        long confirmed = reviews.stream()
                .filter(r -> "REVIEWED".equals(r.getStatus()) && "CONFIRM".equals(r.getVerdict()))
                .count();
        double agreementRate = reviewed == 0 ? 0.0 : (double) confirmed / reviewed;
        double totalDelta = 0.0;
        int deltaCount = 0;
        for (EvalJudgeReview r : reviews) {
            if ("REVIEWED".equals(r.getStatus()) && r.getHumanScore() != null && r.getJudgeScore() != null) {
                totalDelta += Math.abs(r.getHumanScore().doubleValue() - r.getJudgeScore().doubleValue());
                deltaCount++;
            }
        }
        double avgDelta = deltaCount == 0 ? 0.0 : totalDelta / deltaCount;
        return Map.of(
                "agreement_rate", round4(agreementRate),
                "avg_score_delta", round4(avgDelta),
                "reviewed_count", (int) reviewed,
                "pending_count", (int) pending);
    }

    static double round4(double v) {
        return BigDecimal.valueOf(v).setScale(4, BigDecimal.ROUND_HALF_UP).doubleValue();
    }
}
