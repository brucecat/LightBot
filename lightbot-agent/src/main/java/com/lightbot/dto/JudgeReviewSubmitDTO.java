package com.lightbot.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.math.BigDecimal;

/**
 * Judge 人工复核提交请求（数据飞轮阶段二）。
 */
@Data
@Schema(description = "Judge人工复核提交")
public class JudgeReviewSubmitDTO {

    @NotBlank(message = "verdict 不能为空")
    @Schema(description = "裁决：CONFIRM/CORRECT/OVERRIDE")
    private String verdict;

    @Schema(description = "人工修正分（CORRECT 时必填，0-1）")
    private BigDecimal humanScore;

    @Schema(description = "复核备注")
    private String note;
}
