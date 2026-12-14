package com.lightbot.util;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 分层评估指标聚合（数据飞轮阶段二）。
 * 把扁平 summary 聚合成五层结构：结果/过程/效率/风险/成本，每层给 score(0-1) 与 items。
 * 纯函数，无副作用，便于 TDD 与前端雷达图消费。
 */
public final class EvalLayeredMetrics {

    /** 1 token = ¥0.0001（100万 token=100元，与前端 cost.js 一致） */
    public static final double YUAN_PER_TOKEN = 0.0001;

    /** 越低越好的指标，归一化时反向：score = clamp(1 - v/baseline) */
    private static final Map<String, Double> LOWER_IS_BETTER_BASELINE = Map.of(
            "avg_latency_ms", 30000.0,
            "p95_latency_ms", 60000.0,
            "avg_total_tokens", 10000.0);

    private EvalLayeredMetrics() {}

    /**
     * @param summary          评测 summary（扁平指标 map）
     * @param judgeAgreement   Judge 人工复核一致性（可能 null）
     * @return 五层结构
     */
    public static Map<String, Object> build(Map<String, Object> summary, Map<String, Object> judgeAgreement) {
        Map<String, Object> s = summary == null ? Map.of() : summary;
        Map<String, Object> out = new LinkedHashMap<>();

        out.put("outcome", layer("结果层",
                List.of("task_success_rate", "pass_at_k", "intent_hit_rate"), s));
        out.put("process", layer("过程层",
                List.of("skill_hit_rate", "tool_selection_accuracy", "avg_steps"), s));
        out.put("efficiency", layer("效率层",
                List.of("avg_latency_ms", "p95_latency_ms"), s));

        // 风险层：judge_avg_score + 人工复核一致性
        // 关键：无复核（reviewed_count=0）时 agreement_rate=0 表示「无数据」而非「一致性差」，
        // 不能纳入评分（否则会把 judge=0.95 的风险层错误地拉到 0.2x），也不展示该项。
        Map<String, Object> riskItems = new LinkedHashMap<>();
        putIfPresent(riskItems, "judge_avg_score", s.get("judge_avg_score"));
        Double agreementRate = null;
        if (judgeAgreement != null) {
            Object reviewedCount = judgeAgreement.get("reviewed_count");
            int reviewed = reviewedCount instanceof Number n ? n.intValue() : 0;
            putIfPresent(riskItems, "reviewed_count", reviewedCount);
            if (reviewed > 0) {
                Object ar = judgeAgreement.get("agreement_rate");
                if (ar instanceof Number num) agreementRate = clamp01(num.doubleValue());
                putIfPresent(riskItems, "judge_agreement_rate", ar);
                putIfPresent(riskItems, "judge_avg_score_delta", judgeAgreement.get("avg_score_delta"));
            }
        }
        Map<String, Object> riskLayer = layerFromItems("风险层", riskItems);
        // 风险层得分 = judge_avg_score；有复核时与 agreement_rate 取均值（两者同等权重）。
        Object js = s.get("judge_avg_score");
        if (js instanceof Number jnum) {
            double judgeScore = clamp01(jnum.doubleValue());
            riskLayer.put("score", round(
                    agreementRate == null ? judgeScore : (judgeScore + agreementRate) / 2, 4));
        }
        out.put("risk", riskLayer);

        // 成本层：avg_total_tokens + 金额
        Map<String, Object> costItems = new LinkedHashMap<>();
        Object tokens = s.get("avg_total_tokens");
        putIfPresent(costItems, "avg_total_tokens", tokens);
        if (tokens instanceof Number num) {
            costItems.put("avg_cost_yuan", round(num.doubleValue() * YUAN_PER_TOKEN, 4));
        }
        out.put("cost", layerFromItems("成本层", costItems));
        return out;
    }

    private static Map<String, Object> layer(String name, List<String> keys, Map<String, Object> s) {
        Map<String, Object> items = new LinkedHashMap<>();
        for (String k : keys) putIfPresent(items, k, s.get(k));
        return layerFromItems(name, items);
    }

    private static Map<String, Object> layerFromItems(String name, Map<String, Object> items) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("name", name);
        out.put("score", layerScore(items));
        out.put("items", items);
        return out;
    }

    /** 层得分 = 各指标归一化分的均值（0-1）；无可用指标返回 null。 */
    @SuppressWarnings("unchecked")
    private static Double layerScore(Map<String, Object> items) {
        double sum = 0;
        int count = 0;
        for (Map.Entry<String, Object> e : items.entrySet()) {
            if (!(e.getValue() instanceof Number num)) continue;
            double v = num.doubleValue();
            Double baseline = LOWER_IS_BETTER_BASELINE.get(e.getKey());
            double norm = baseline == null
                    ? clamp01(v)                       // 比率类：本身 0-1
                    : clamp01(1.0 - v / baseline);     // 越低越好类
            sum += norm;
            count++;
        }
        return count == 0 ? null : round(sum / count, 4);
    }

    private static double clamp01(double v) {
        return Math.max(0.0, Math.min(1.0, v));
    }

    private static void putIfPresent(Map<String, Object> m, String k, Object v) {
        if (v != null) m.put(k, v);
    }

    private static double round(double v, int scale) {
        return BigDecimal.valueOf(v).setScale(scale, RoundingMode.HALF_UP).doubleValue();
    }
}
