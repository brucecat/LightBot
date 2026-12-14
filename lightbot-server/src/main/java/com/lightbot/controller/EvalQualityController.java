package com.lightbot.controller;

import cn.dev33.satoken.stp.StpUtil;
import com.lightbot.common.Result;
import com.lightbot.dto.DatasetAnnotateDTO;
import com.lightbot.dto.JudgeReviewSubmitDTO;
import com.lightbot.entity.EvalJudgeReview;
import com.lightbot.service.EvalDatasetQualityService;
import com.lightbot.service.EvalJudgeReviewService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 评估质量治理接口（数据飞轮阶段二）：Judge 人工复核 + 黄金集质量治理。
 */
@Tag(name = "评估质量治理", description = "Judge抽样复核、一致性指标、黄金集标注与覆盖度")
@RestController
@RequestMapping("/api/eval/quality")
@RequiredArgsConstructor
public class EvalQualityController {

    private final EvalJudgeReviewService judgeReviewService;
    private final EvalDatasetQualityService datasetQualityService;

    @Operation(summary = "Judge 抽样入复核队列（case_id 幂等）")
    @GetMapping("/judge/sample")
    public Result<List<EvalJudgeReview>> sample(@RequestParam Long runId,
                                                @RequestParam(defaultValue = "10") int limit) {
        return Result.ok(judgeReviewService.sample(runId, limit));
    }

    @Operation(summary = "提交人工复核裁决")
    @PostMapping("/judge/{id}/submit")
    public Result<EvalJudgeReview> submit(@PathVariable Long id,
                                          @Valid @RequestBody JudgeReviewSubmitDTO body) {
        return Result.ok(judgeReviewService.submit(id, body.getVerdict(), body.getHumanScore(),
                body.getNote(), StpUtil.getLoginIdAsLong()));
    }

    @Operation(summary = "Judge 一致性指标")
    @GetMapping("/judge/agreement")
    public Result<Map<String, Object>> agreement(@RequestParam Long runId) {
        return Result.ok(judgeReviewService.agreement(runId));
    }

    @Operation(summary = "标注黄金集条目（难度/质量层/标签）")
    @PostMapping("/dataset/annotate")
    public Result<Object> annotate(@RequestParam Long itemId,
                                   @Valid @RequestBody DatasetAnnotateDTO body) {
        return Result.ok(datasetQualityService.annotate(itemId, body.getDifficulty(),
                body.getQualityTier(), body.getTags()));
    }

    @Operation(summary = "黄金集覆盖度统计")
    @GetMapping("/dataset/coverage")
    public Result<Map<String, Object>> coverage(@RequestParam Long datasetId) {
        return Result.ok(datasetQualityService.coverage(datasetId));
    }

    @Operation(summary = "黄金集重复检测")
    @GetMapping("/dataset/duplicates")
    public Result<List<Map<String, Object>>> duplicates(@RequestParam Long datasetId) {
        return Result.ok(datasetQualityService.duplicates(datasetId));
    }
}
