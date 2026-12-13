package com.lightbot.controller;

import com.lightbot.common.Result;
import cn.dev33.satoken.stp.StpUtil;
import com.lightbot.vo.LlmTraceDetailVO;
import com.lightbot.vo.ObsThreadTimelineVO;
import com.lightbot.dto.LlmTraceRequestDTO;
import com.lightbot.service.LlmTraceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * LLM调用链追踪 Controller
 *
 * @author finch
 * @since 2026-05-23
 */
@Tag(name = "可观测性", description = "AI调用链追踪查询")
@RestController
@RequestMapping("/api/observability")
@RequiredArgsConstructor
public class LlmTraceController {

    private final LlmTraceService llmTraceService;

    /**
     * 分页查询调用链列表
     */
    @GetMapping("/traces")
    @Operation(summary = "调用链列表")
    public Result<Map<String, Object>> listTraces(LlmTraceRequestDTO request) {
        return Result.ok(llmTraceService.pageList(request));
    }

    /**
     * 查询调用链详情（spans解析为对象列表）
     */
    @GetMapping("/traces/{id}")
    @Operation(summary = "调用链详情")
    public Result<LlmTraceDetailVO> getTraceDetail(@PathVariable Long id) {
        return Result.ok(llmTraceService.getDetail(id));
    }

    /**
     * 汇总统计
     */
    @GetMapping("/overview")
    @Operation(summary = "调用链汇总统计")
    public Result<Map<String, Object>> getOverview(@RequestParam(required = false) String traceSource) {
        return Result.ok(llmTraceService.getOverview(traceSource));
    }

    /**
     * 批量删除调用链记录
     */
    @DeleteMapping("/traces")
    @Operation(summary = "批量删除调用链")
    public Result<Void> deleteTraces(@RequestBody List<Long> ids) {
        llmTraceService.deleteByIds(ids);
        return Result.ok();
    }

    @GetMapping("/threads")
    @Operation(summary = "会话线程列表（thread = 长对话）")
    public Result<Map<String, Object>> listThreads(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Long userId,
            @RequestParam(defaultValue = "false") boolean allUsers) {
        Long effectiveUserId = allUsers ? null : (userId != null ? userId : StpUtil.getLoginIdAsLong());
        return Result.ok(llmTraceService.listThreads(effectiveUserId, keyword, pageNum, pageSize));
    }

    @GetMapping("/threads/{sessionId}/timeline")
    @Operation(summary = "会话线程时序数据（thread → traces → spans）")
    public Result<ObsThreadTimelineVO> getThreadTimeline(@PathVariable Long sessionId) {
        return Result.ok(llmTraceService.getThreadTimeline(sessionId));
    }
}
