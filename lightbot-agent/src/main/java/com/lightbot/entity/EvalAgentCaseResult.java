package com.lightbot.entity;

import com.baomidou.mybatisplus.annotation.*;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import com.lightbot.handler.JsonbTypeHandler;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import org.apache.ibatis.type.JdbcType;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Agent 评测逐条结果（含轨迹与工具调用指标）
 */
@Data
@TableName("eval_agent_case_result")
@Schema(description = "Agent评测逐条结果")
public class EvalAgentCaseResult {

    @TableId(type = IdType.ASSIGN_ID)
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    @TableField("run_id")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long runId;

    private Integer trial;

    private String input;

    @TableField("expected_output")
    private String expectedOutput;

    @TableField("actual_output")
    private String actualOutput;

    @TableField("expected_skill")
    private String expectedSkill;

    @TableField(value = "actual_skills", typeHandler = JsonbTypeHandler.class, jdbcType = JdbcType.OTHER)
    private String actualSkills;

    @TableField("skill_hit")
    private Boolean skillHit;

    @TableField("intent_hit")
    private Boolean intentHit;

    @TableField(value = "expected_tools", typeHandler = JsonbTypeHandler.class, jdbcType = JdbcType.OTHER)
    private String expectedTools;

    @TableField(value = "actual_tools", typeHandler = JsonbTypeHandler.class, jdbcType = JdbcType.OTHER)
    private String actualTools;

    @TableField("tool_accuracy")
    private BigDecimal toolAccuracy;

    @TableField(value = "trajectory", typeHandler = JsonbTypeHandler.class, jdbcType = JdbcType.OTHER)
    private String trajectory;

    @TableField("step_count")
    private Integer stepCount;

    @TableField("latency_ms")
    private Long latencyMs;

    @TableField("input_tokens")
    private Integer inputTokens;

    @TableField("output_tokens")
    private Integer outputTokens;

    @TableField("total_tokens")
    private Integer totalTokens;

    @TableField("judge_score")
    private BigDecimal judgeScore;

    @TableField("judge_reason")
    private String judgeReason;

    private Boolean success;

    @TableField("error_message")
    private String errorMessage;

    @TableField(value = "create_time", fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(value = "update_time", fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

    @TableLogic
    private Integer deleted;
}
