package com.lightbot.vo;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import com.lightbot.dto.LlmTraceSpanDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 会话线程完整时序数据：thread(traces[span])。
 */
@Data
@Schema(description = "会话线程完整时序数据")
public class ObsThreadTimelineVO {

    @JsonSerialize(using = ToStringSerializer.class)
    private Long sessionId;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long userId;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long agentId;

    private String agentName;

    private Integer traceCount;

    private Long totalTokens;

    private Long totalDurationMs;

    private Long threadStartMs;

    private Long threadEndMs;

    private LocalDateTime firstTime;

    private LocalDateTime lastTime;

    private List<Trace> traces;

    @Data
    @Schema(description = "线程中的一次提问 = 一个 trace")
    public static class Trace {
        @JsonSerialize(using = ToStringSerializer.class)
        private Long id;

        private String requestId;

        private LocalDateTime createTime;

        private String status;

        /** 用户本轮提问（从 user_message span 提取） */
        private String userQuestion;

        private Integer inputTokens;

        private Integer outputTokens;

        private Integer totalTokens;

        private Integer toolCallCount;

        private Long durationMs;

        private Long startMs;

        private Long endMs;

        private String errorMessage;

        /** 标准化 span 列表（含 semantic 字段） */
        private List<LlmTraceSpanDTO> spans;

        /** trace 级指标：tokenIn/tokenOut/finishReason/retryCount 汇总 */
        private Map<String, Object> metrics;
    }
}
