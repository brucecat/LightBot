package com.lightbot.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lightbot.dto.LlmTraceSpanDTO;
import com.lightbot.entity.LlmTrace;
import com.lightbot.mapper.LlmTraceMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.*;

/**
 * 可观测异常检测器（本地兜底 / Flink 等价逻辑）。
 *
 * <p>Flink 作业部署后，实时检测由 Flink 从 Kafka 埋点流完成；本检测器作为降级路径，
 * 直接从 llm_trace 表按滚动基线检测四类异常，统一走 ObsMonitorService.ingest 入池，
 * 保证前后端闭环在任何环境都能验证。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ObsAnomalyDetector {

    private final LlmTraceMapper traceMapper;
    private final ObsMonitorService monitorService;
    private final ObjectMapper objectMapper;

    @Scheduled(fixedDelay = 5 * 60 * 1000L, initialDelay = 90 * 1000L)
    public void detect() {
        try {
            Map<String, Object> baseline = traceMapper.aggregateBaseline();
            double avgTokens = ((Number) baseline.getOrDefault("avg_tokens", 0)).doubleValue();
            double p95Duration = ((Number) baseline.getOrDefault("p95_duration", 0)).doubleValue();
            if (avgTokens <= 0 || p95Duration <= 0) return;

            List<LlmTrace> recent = traceMapper.selectList(
                    new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<LlmTrace>()
                            .ge(LlmTrace::getCreateTime, LocalDateTime.now().minusMinutes(10)));
            int emitted = 0;
            for (LlmTrace t : recent) {
                long tokens = t.getTotalTokens() == null ? 0 : t.getTotalTokens();
                long duration = t.getTotalDurationMs() == null ? 0 : t.getTotalDurationMs();

                // 1. 编排超时：当前耗时 > P95 * 1.5 且绝对超过 3 秒
                if (duration > Math.max(3000, p95Duration * 1.5)) {
                    emitted += emit("timeout", "warning", t, "total_duration_ms", duration, p95Duration * 1.5, "trace 耗时超过滚动 P95 基线 1.5 倍");
                }
                // 2. token 成本异常：超过均值 2 倍
                if (tokens > Math.max(1000, avgTokens * 2)) {
                    emitted += emit("token_spike", "warning", t, "total_tokens", tokens, avgTokens * 2, "token 消耗超过滚动均值 2 倍");
                }
                // 3. 重试风暴 / 循环：同一 span 在同一 trace 出现 >= 4 次
                Map<String, Integer> spanCounts = countSpans(t.getSpans());
                for (Map.Entry<String, Integer> e : spanCounts.entrySet()) {
                    if (e.getValue() >= 4) {
                        emitted += emit("retry_storm", "critical", t, e.getKey(), e.getValue(), 3,
                                "节点 " + e.getKey() + " 在单次提问中重复 " + e.getValue() + " 次");
                    }
                }
                // 4. 质量异常：失败 或 completed 但无正文
                boolean emptyReply = t.getDisplayContent() == null || t.getDisplayContent().isBlank();
                if ("failed".equalsIgnoreCase(t.getStatus()) || emptyReply) {
                    emitted += emit("quality", "critical", t, "reply_empty", emptyReply ? 1 : 0, 0,
                            "回答为空或调用失败，进入 BadCase 待人工裁决");
                }
            }
            if (emitted > 0) log.info("[可观测监控] 本地检测产出异常事件 {} 条", emitted);
        } catch (Exception e) {
            log.warn("[可观测监控] 本地检测执行失败: {}", e.getMessage());
        }
    }

    private int emit(String type, String severity, LlmTrace t, String spanName,
                     double value, double threshold, String detail) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("anomalyType", type);
        payload.put("severity", severity);
        payload.put("sessionId", t.getSessionId());
        payload.put("traceId", t.getId());
        payload.put("requestId", t.getRequestId());
        payload.put("userId", t.getUserId());
        payload.put("agentId", t.getAgentId());
        payload.put("spanName", spanName);
        payload.put("metricValue", value);
        payload.put("thresholdValue", threshold);
        payload.put("detail", detail);
        payload.put("source", "LOCAL");
        payload.put("fingerprint", type + ":" + t.getId() + ":" + spanName);
        monitorService.ingest(payload);
        return 1;
    }

    private Map<String, Integer> countSpans(String spansJson) {
        Map<String, Integer> counts = new HashMap<>();
        if (spansJson == null || spansJson.isBlank()) return counts;
        try {
            List<LlmTraceSpanDTO> spans = objectMapper.readValue(spansJson, new TypeReference<>() {});
            for (LlmTraceSpanDTO s : spans) counts.merge(s.getName(), 1, Integer::sum);
        } catch (Exception ignored) {}
        return counts;
    }
}
