package com.lightbot.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.List;

/**
 * 黄金集条目标注请求（数据飞轮阶段二）。
 */
@Data
@Schema(description = "黄金集条目标注")
public class DatasetAnnotateDTO {

    @Schema(description = "难度：EASY/MEDIUM/HARD")
    private String difficulty;

    @Schema(description = "质量层：CORE/REGRESSION/REDLINE")
    private String qualityTier;

    @Schema(description = "标签列表")
    private List<String> tags;
}
