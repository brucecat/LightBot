package com.lightbot.controller;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lightbot.common.Result;
import com.lightbot.dto.EvalAgentRunCreateDTO;
import com.lightbot.entity.EvalAgentCaseResult;
import com.lightbot.entity.EvalAgentRun;
import com.lightbot.service.EvalAgentRunService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * Agent / Skill 评测接口（与 RAG 评测完全独立）
 * <p>支持版本化运行、门禁、发布报告、版本前后对比与报告导出。</p>
 */
@Tag(name = "Agent评测", description = "Agent/Skill 评测运行、报告与版本对比")
@RestController
@RequestMapping("/api/eval/agent")
@RequiredArgsConstructor
public class EvalAgentController {

    private final EvalAgentRunService runService;

    @Operation(summary = "创建评测运行（异步执行）")
    @PostMapping("/runs")
    public Result<EvalAgentRun> create(@Valid @RequestBody EvalAgentRunCreateDTO request) {
        return Result.ok(runService.create(request, StpUtil.getLoginIdAsLong()));
    }

    @Operation(summary = "评测运行列表")
    @GetMapping("/runs")
    public Result<Page<EvalAgentRun>> list(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String keyword) {
        return Result.ok(runService.list(pageNum, pageSize, keyword, StpUtil.getLoginIdAsLong()));
    }

    @Operation(summary = "评测运行详情")
    @GetMapping("/runs/{id}")
    public Result<EvalAgentRun> detail(@PathVariable Long id) {
        return Result.ok(runService.getDetail(id));
    }

    @Operation(summary = "评测逐条明细（含轨迹）")
    @GetMapping("/runs/{id}/cases")
    public Result<List<EvalAgentCaseResult>> cases(@PathVariable Long id) {
        return Result.ok(runService.cases(id));
    }

    @Operation(summary = "上线报告（JSON）")
    @GetMapping("/runs/{id}/report")
    public Result<Map<String, Object>> report(@PathVariable Long id) {
        return Result.ok(runService.report(id));
    }

    @Operation(summary = "导出报告（md / json）")
    @GetMapping(value = "/runs/{id}/export", produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<String> export(@PathVariable Long id,
                                         @RequestParam(defaultValue = "md") String format) {
        String content = runService.exportReport(id, format);
        MediaType type = "json".equalsIgnoreCase(format)
                ? MediaType.APPLICATION_JSON : MediaType.TEXT_PLAIN;
        return ResponseEntity.ok().contentType(type).body(content);
    }

    @Operation(summary = "两个版本指标对比（灰度/前后对比）")
    @PostMapping("/runs/compare")
    public Result<Map<String, Object>> compare(@RequestParam Long baseId, @RequestParam Long targetId) {
        return Result.ok(runService.compare(baseId, targetId));
    }

    @Operation(summary = "停止评测运行")
    @PutMapping("/runs/{id}/stop")
    public Result<Void> stop(@PathVariable Long id) {
        runService.stop(id, StpUtil.getLoginIdAsLong());
        return Result.ok();
    }
}
