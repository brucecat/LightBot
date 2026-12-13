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
 * Agent / Skill 评测运行记录
 */
@Data
@TableName("eval_agent_run")
@Schema(description = "Agent评测运行记录")
public class EvalAgentRun {

    @TableId(type = IdType.ASSIGN_ID)
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    @Schema(description = "运行名称")
    private String name;

    @Schema(description = "描述")
    private String description;

    @Schema(description = "评测类型：agent / skill")
    private String evalType;

    @TableField("agent_id")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long agentId;

    @TableField("agent_version")
    private Integer agentVersion;

    @TableField("skill_id")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long skillId;

    @TableField("skill_slug")
    private String skillSlug;

    @TableField("skill_version")
    private String skillVersion;

    @TableField("dataset_id")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long datasetId;

    @TableField("dataset_version_id")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long datasetVersionId;

    @TableField("dataset_version")
    private String datasetVersion;

    private String status;

    private Integer progress;

    @TableField(value = "config", typeHandler = JsonbTypeHandler.class, jdbcType = JdbcType.OTHER)
    private String config;

    @TableField(value = "summary", typeHandler = JsonbTypeHandler.class, jdbcType = JdbcType.OTHER)
    private String summary;

    @TableField(value = "report", typeHandler = JsonbTypeHandler.class, jdbcType = JdbcType.OTHER)
    private String report;

    @TableField("task_id")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long taskId;

    @TableField("user_id")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long userId;

    @TableField("complete_time")
    private LocalDateTime completeTime;

    @TableField(value = "create_time", fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(value = "update_time", fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

    @TableLogic
    private Integer deleted;
}
