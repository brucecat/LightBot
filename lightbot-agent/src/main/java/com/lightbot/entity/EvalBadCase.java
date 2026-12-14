package com.lightbot.entity;

import com.baomidou.mybatisplus.annotation.*;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import com.lightbot.handler.JsonbTypeHandler;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import org.apache.ibatis.type.JdbcType;

import java.time.LocalDateTime;

@Data
@TableName("eval_bad_case")
@Schema(description = "BadCase（可观测异常回流，支撑评测黄金集）")
public class EvalBadCase {

    @TableId(type = IdType.ASSIGN_ID)
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    private String source;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long anomalyId;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long sessionId;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long traceId;

    private String requestId;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long userId;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long agentId;

    private String input;
    private String expectedOutput;
    private String actualOutput;

    @TableField(value = "trajectory", typeHandler = JsonbTypeHandler.class, jdbcType = JdbcType.OTHER)
    private String trajectory;

    private String reason;
    private String severity;
    private String status;
    private String fingerprint;

    @TableField(value = "tags", typeHandler = JsonbTypeHandler.class, jdbcType = JdbcType.OTHER)
    private String tags;

    @TableField("feedback_id")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long feedbackId;

    @TableField("dataset_id")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long datasetId;

    @TableField("dataset_item_id")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long datasetItemId;

    @TableField("source_type")
    private String sourceType;

    @TableField(value = "create_time", fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(value = "update_time", fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
