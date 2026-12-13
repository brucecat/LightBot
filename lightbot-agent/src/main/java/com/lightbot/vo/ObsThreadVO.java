package com.lightbot.vo;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 可观测会话线程（thread）摘要 —— 一条长对话 = 一个 thread。
 */
@Data
@Schema(description = "可观测会话线程摘要")
public class ObsThreadVO {

    @JsonSerialize(using = ToStringSerializer.class)
    @Schema(description = "会话ID（threadId）")
    private Long sessionId;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long userId;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long agentId;

    private String agentName;

    private Integer traceCount;

    private Long totalTokens;

    private Long totalDurationMs;

    private LocalDateTime firstTime;

    private LocalDateTime lastTime;

    /** 最近一次用户提问内容（从 user_message span 提取） */
    private String lastQuestion;
}
