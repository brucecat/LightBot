package com.lightbot.util;

import com.lightbot.dto.LlmTraceSpanDTO;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Span 语义标准化工具：对齐可观测体系中 nodeType / token / finishReason /
 * retryCount / currentContext / toolCalls / retrievedDocs 维度。
 *
 * <p>写入 trace 时调用一次，读取旧 trace 时再次调用以兼容历史数据。
 * 原始 attributes 不做修改，标准化结果放在 span.semantic。</p>
 */
public final class LlmTraceSemantics {

    private LlmTraceSemantics() {}

    public static void enrich(List<LlmTraceSpanDTO> spans) {
        if (spans == null) return;
        for (LlmTraceSpanDTO span : spans) {
            Map<String, Object> attrs = span.getAttributes() == null ? Map.of() : span.getAttributes();
            Map<String, Object> sem = new LinkedHashMap<>();
            String name = span.getName() == null ? "" : span.getName();

            String nodeType = switch (name) {
                case "llm_call" -> "LLM";
                case "tool_execute" -> "TOOL";
                case "user_message" -> "INPUT";
                case "messages_to_llm" -> "CONTEXT";
                case "ai_reasoning" -> "REASONING";
                case "session_resolve", "agent_load" -> "SYSTEM";
                default -> name.isEmpty() ? "OTHER" : name.toUpperCase();
            };
            sem.put("nodeType", nodeType);
            sem.put("nodeName", name);

            Object tokenIn = attrs.get("inputTokens");
            Object tokenOut = attrs.get("outputTokens");
            sem.put("tokenIn", tokenIn);
            sem.put("tokenOut", tokenOut);
            sem.put("tokenTotal", (tokenIn instanceof Number a ? a.longValue() : 0L)
                    + (tokenOut instanceof Number b ? b.longValue() : 0L));
            sem.put("finishReason", attrs.get("finishReason"));
            sem.put("retryCount", attrs.getOrDefault("retryCount", 0));

            if ("messages_to_llm".equals(name)) {
                Object messages = attrs.get("messages");
                sem.put("currentContext", messages instanceof List<?> list && list.size() > 30
                        ? list.subList(0, 30) : messages);
            }
            if ("tool_execute".equals(name)) {
                Map<String, Object> toolCall = new LinkedHashMap<>();
                toolCall.put("toolName", attrs.get("toolName"));
                toolCall.put("args", attrs.get("args"));
                toolCall.put("resultLength", attrs.get("resultLength"));
                sem.put("toolCalls", List.of(toolCall));
            }
            sem.put("retrievedDocs", attrs.get("retrievedDocs"));
            span.setSemantic(sem);
        }
    }

    /** 从 user_message span 提取用户本轮提问 */
    public static String extractUserQuestion(List<LlmTraceSpanDTO> spans) {
        if (spans == null) return null;
        return spans.stream()
                .filter(s -> "user_message".equals(s.getName()))
                .map(s -> s.getAttributes() == null ? null : s.getAttributes().get("content"))
                .filter(v -> v != null)
                .map(String::valueOf)
                .findFirst().orElse(null);
    }
}
