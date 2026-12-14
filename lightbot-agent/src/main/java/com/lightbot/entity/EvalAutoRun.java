package com.lightbot.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import com.lightbot.handler.JsonbTypeHandler;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import org.apache.ibatis.type.JdbcType;

import java.time.LocalDateTime;

/**
 * 发布触发的自动回归运行记录。
 * 记录触发源、基线对比、门禁决策，串起「优化→评估」的飞轮闭环。
 */
@Data
@TableName("eval_auto_run")
@Schema(description = "发布触发的自动回归运行记录")
public class EvalAutoRun {

    @TableId(type = IdType.ASSIGN_ID)
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    @TableField("trigger_type")
    @Schema(description = "触发源：agent/workflow/skill/prompt")
    private String triggerType;

    @TableField("target_id")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long targetId;

    @TableField("target_version")
    private Integer targetVersion;

    @TableField("dataset_id")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long datasetId;

    @TableField("dataset_version")
    private String datasetVersion;

    @TableField("run_id")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long runId;

    @TableField("baseline_run_id")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long baselineRunId;

    @Schema(description = "门禁决策：PASS/FAIL/REVIEW")
    private String decision;

    @TableField(value = "metrics", typeHandler = JsonbTypeHandler.class, jdbcType = JdbcType.OTHER)
    private String metrics;

    private String status;

    @TableField("error_info")
    private String errorInfo;

    @TableField(value = "create_time", fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(value = "update_time", fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
