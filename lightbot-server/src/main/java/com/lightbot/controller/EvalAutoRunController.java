package com.lightbot.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lightbot.common.Result;
import com.lightbot.entity.EvalAutoRun;
import com.lightbot.mapper.EvalAutoRunMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 发布触发的自动回归记录（数据飞轮闭环可见性）。
 */
@Tag(name = "自动回归", description = "发布触发的回归记录、门禁与基线对比")
@RestController
@RequestMapping("/api/eval/auto-runs")
@RequiredArgsConstructor
public class EvalAutoRunController {

    private final EvalAutoRunMapper mapper;

    @GetMapping
    @Operation(summary = "自动回归记录列表")
    public Result<Page<EvalAutoRun>> list(
            @RequestParam(required = false) String triggerType,
            @RequestParam(required = false) Long targetId,
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize) {
        LambdaQueryWrapper<EvalAutoRun> w = new LambdaQueryWrapper<>();
        w.eq(triggerType != null && !triggerType.isBlank(), EvalAutoRun::getTriggerType, triggerType);
        w.eq(targetId != null, EvalAutoRun::getTargetId, targetId);
        w.orderByDesc(EvalAutoRun::getCreateTime);
        return Result.ok(mapper.selectPage(new Page<>(pageNum, pageSize), w));
    }

    @GetMapping("/latest")
    @Operation(summary = "最近 N 条自动回归")
    public Result<List<EvalAutoRun>> latest(@RequestParam(defaultValue = "10") int limit) {
        return Result.ok(mapper.selectList(new LambdaQueryWrapper<EvalAutoRun>()
                .orderByDesc(EvalAutoRun::getCreateTime)
                .last("LIMIT " + Math.max(1, Math.min(limit, 100)))));
    }
}
