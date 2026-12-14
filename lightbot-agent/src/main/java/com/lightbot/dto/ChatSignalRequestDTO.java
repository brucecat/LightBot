package com.lightbot.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.Map;

/**
 * 隐式信号上报请求。
 * signalType: retry / interrupt / followup / adopt
 */
@Data
@Schema(description = "隐式信号上报请求")
public class ChatSignalRequestDTO {

    @NotNull(message = "messageId 不能为空")
    @Schema(description = "关联消息ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long messageId;

    @NotBlank(message = "signalType 不能为空")
    @Schema(description = "信号类型：retry/interrupt/followup/adopt", requiredMode = Schema.RequiredMode.REQUIRED)
    private String signalType;

    @Schema(description = "信号上下文（重试次数、停留时长等）")
    private Map<String, Object> metadata;
}
