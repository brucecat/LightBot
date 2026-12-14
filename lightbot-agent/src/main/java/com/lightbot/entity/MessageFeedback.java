package com.lightbot.entity;

import com.baomidou.mybatisplus.annotation.*;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import com.lightbot.handler.JsonbTypeHandler;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import org.apache.ibatis.type.JdbcType;

import java.time.LocalDateTime;

/**
 * 消息反馈表
 *
 * @author finch
 * @since 2026-06-26
 */
@Data
@TableName("message_feedback")
@Schema(description = "消息反馈表")
public class MessageFeedback {

    @TableId(type = IdType.ASSIGN_ID)
    @Schema(description = "主键ID")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    @TableField("message_id")
    @Schema(description = "消息ID")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long messageId;

    @TableField("user_id")
    @Schema(description = "用户ID")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long userId;

    @TableField("agent_id")
    @Schema(description = "所属Agent ID（反馈提交时快照）")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long agentId;

    @TableField("agent_version")
    @Schema(description = "Agent版本号（反馈提交时快照，0=草稿）")
    private Integer agentVersion;

    @TableField("rating")
    @Schema(description = "评分：like/dislike")
    private String rating;

    @TableField("reason")
    @Schema(description = "反馈原因（dislike时可选填写）")
    private String reason;

    @TableField("signal_type")
    @Schema(description = "信号类型：explicit/retry/interrupt/followup/adopt")
    private String signalType;

    @TableField("trace_id")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long traceId;

    @TableField("request_id")
    private String requestId;

    @TableField("session_id")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long sessionId;

    @TableField(value = "metadata", typeHandler = JsonbTypeHandler.class, jdbcType = JdbcType.OTHER)
    @Schema(description = "隐式信号上下文")
    private String metadata;

    @TableField(value = "create_time", fill = FieldFill.INSERT)
    @Schema(description = "创建时间")
    private LocalDateTime createTime;
}
