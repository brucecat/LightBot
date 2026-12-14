package com.lightbot.util;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 分层评估聚合特征测试（数据飞轮阶段二）。
 */
class EvalLayeredMetricsTest {

    @Test
    void build_fiveLayersPresent() {
        Map<String, Object> out = EvalLayeredMetrics.build(Map.of(
                "task_success_rate", 0.9, "skill_hit_rate", 0.8,
                "avg_latency_ms", 3000L, "avg_total_tokens", 5000), null);
        assertEquals(5, out.size());
        for (String layer : new String[]{"outcome", "process", "efficiency", "risk", "cost"}) {
            assertTrue(out.containsKey(layer), "缺层: " + layer);
            assertNotNull(out.get(layer));
        }
    }

    @Test
    void outcomeScore_averageOfRates() {
        Map<String, Object> out = EvalLayeredMetrics.build(Map.of(
                "task_success_rate", 0.9, "pass_at_k", 0.7, "intent_hit_rate", 0.8), null);
        @SuppressWarnings("unchecked")
        Map<String, Object> outcome = (Map<String, Object>) out.get("outcome");
        assertEquals(0.8, (Double) outcome.get("score"), 0.0001); // (0.9+0.7+0.8)/3
    }

    @Test
    void efficiency_lowerIsBetterInverted() {
        Map<String, Object> out = EvalLayeredMetrics.build(Map.of("avg_latency_ms", 3000L), null);
        @SuppressWarnings("unchecked")
        Map<String, Object> eff = (Map<String, Object>) out.get("efficiency");
        // 1 - 3000/30000 = 0.9
        assertEquals(0.9, (Double) eff.get("score"), 0.0001);
    }

    @Test
    void cost_yuanConversion() {
        Map<String, Object> out = EvalLayeredMetrics.build(Map.of("avg_total_tokens", 10000), null);
        @SuppressWarnings("unchecked")
        Map<String, Object> cost = (Map<String, Object>) out.get("cost");
        @SuppressWarnings("unchecked")
        Map<String, Object> items = (Map<String, Object>) cost.get("items");
        assertEquals(1.0, (Double) items.get("avg_cost_yuan"), 0.0001); // 10000 * 0.0001 = 1元
    }

    @Test
    void risk_withAgreement_includesJudgeMetrics() {
        Map<String, Object> agreement = Map.of(
                "agreement_rate", 0.75, "avg_score_delta", 0.1, "reviewed_count", 4);
        Map<String, Object> out = EvalLayeredMetrics.build(Map.of("judge_avg_score", 0.8), agreement);
        @SuppressWarnings("unchecked")
        Map<String, Object> risk = (Map<String, Object>) out.get("risk");
        @SuppressWarnings("unchecked")
        Map<String, Object> items = (Map<String, Object>) risk.get("items");
        assertEquals(0.8, items.get("judge_avg_score"));
        assertEquals(0.75, items.get("judge_agreement_rate"));
        assertEquals(4, items.get("reviewed_count"));
    }

    @Test
    void risk_withoutAgreement_scoreFromJudgeOnly() {
        Map<String, Object> out = EvalLayeredMetrics.build(Map.of("judge_avg_score", 0.6), null);
        @SuppressWarnings("unchecked")
        Map<String, Object> risk = (Map<String, Object>) out.get("risk");
        assertEquals(0.6, (Double) risk.get("score"), 0.0001);
        assertNotNull(risk.get("score"));
    }

    @Test
    void risk_zeroReviewed_shouldNotPenalizeByZeroAgreement() {
        // 无复核（reviewed_count=0）时 agreement_rate=0 是"无数据"而非"一致性差"，
        // 不应把风险层从 0.95 拉低到 0.2375。
        Map<String, Object> agreement = Map.of(
                "agreement_rate", 0.0, "avg_score_delta", 0.0, "reviewed_count", 0);
        Map<String, Object> out = EvalLayeredMetrics.build(Map.of("judge_avg_score", 0.95), agreement);
        @SuppressWarnings("unchecked")
        Map<String, Object> risk = (Map<String, Object>) out.get("risk");
        assertEquals(0.95, (Double) risk.get("score"), 0.0001);
        @SuppressWarnings("unchecked")
        Map<String, Object> items = (Map<String, Object>) risk.get("items");
        assertFalse(items.containsKey("judge_agreement_rate"), "无复核时不应展示一致性率");
    }

    @Test
    void risk_withAgreement_scoreBlendsJudgeAndAgreement() {
        Map<String, Object> agreement = Map.of(
                "agreement_rate", 0.8, "avg_score_delta", 0.1, "reviewed_count", 5);
        Map<String, Object> out = EvalLayeredMetrics.build(Map.of("judge_avg_score", 0.9), agreement);
        @SuppressWarnings("unchecked")
        Map<String, Object> risk = (Map<String, Object>) out.get("risk");
        assertEquals(0.85, (Double) risk.get("score"), 0.0001); // (0.9+0.8)/2
    }

    @Test
    void build_emptySummary_noCrash() {
        Map<String, Object> out = EvalLayeredMetrics.build(Map.of(), null);
        assertEquals(5, out.size());
        @SuppressWarnings("unchecked")
        Map<String, Object> outcome = (Map<String, Object>) out.get("outcome");
        assertNull(outcome.get("score")); // 无指标 → score=null
    }
}
