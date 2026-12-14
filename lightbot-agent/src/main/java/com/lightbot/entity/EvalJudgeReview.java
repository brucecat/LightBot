package com.lightbot.entity;

import com.baomidou.mybatisplus.annotation.*;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Judge 抽样人工复核记录（数据飞轮阶段二）。
 * 一条 case 至多一条复核，复核是更新而非新增（uk_judge_review_case 幂等）。
 */
@Data
@TableName("eval_judge_review")
@Schema(description = "Judge人工复核记录")
public class EvalJudgeReview {

    @TableId(type = IdType.ASSIGN_ID)
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    @TableField("case_result_id")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long caseResultId;

    @TableField("run_id")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long runId;

    @TableField("dataset_item_id")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long datasetItemId;

    @TableField("judge_score")
    private BigDecimal judgeScore;

    @TableField("human_score")
    private BigDecimal humanScore;

    /** CONFIRM / CORRECT / OVERRIDE */
    private String verdict;

    @TableField("reviewer_id")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long reviewerId;

    private String note;

    /** PENDING / REVIEWED */
    private String status;

    @TableField(value = "create_time", fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(value = "update_time", fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

    @TableLogic
    private Integer deleted;
}
