package com.lightbot.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.Map;

/**
 * 创建 Agent / Skill 评测运行
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
@Schema(description = "Agent评测运行创建请求")
public class EvalAgentRunCreateDTO {

    @NotNull(message = "名称不能为空")
    @Schema(description = "运行名称")
    private String name;

    @Schema(description = "描述")
    private String description;

    @Schema(description = "评测类型：agent / skill，默认 agent")
    private String evalType;

    @NotNull(message = "Agent ID 不能为空")
    @Schema(description = "被测 Agent ID")
    private Long agentId;

    @Schema(description = "被测 Agent 已发布版本号，空=当前默认")
    private Integer agentVersion;

    @Schema(description = "被测 Skill ID（skill 类型必填）")
    private Long skillId;

    @Schema(description = "数据集 ID")
    private Long datasetId;

    @NotNull(message = "数据集版本 ID 不能为空")
    @Schema(description = "数据集版本 ID（版本化保证可复现）")
    private Long datasetVersionId;

    @Schema(description = "数据集版本号")
    private String datasetVersion;

    @Schema(description = "评委评估器版本 ID（空则使用默认规则评委）")
    private Long judgeEvaluatorVersionId;

    @Schema(description = "评委模型提供商 ID")
    private Long judgeProviderId;

    @Schema(description = "评委模型 ID")
    private String judgeModelId;

    @Schema(description = "每条用例重复运行次数，用于 pass^k 与稳定性统计")
    private Integer trials = 1;

    @Schema(description = "门禁阈值，如 {\"task_success_rate\":0.8,\"skill_hit_rate\":0.9}")
    private Map<String, Object> gates;

    @Schema(description = "上线报告备注")
    private String releaseNote;
}
