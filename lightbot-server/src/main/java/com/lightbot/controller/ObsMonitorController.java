package com.lightbot.controller;

import com.lightbot.common.Result;
import com.lightbot.service.BadCaseToDatasetService;
import com.lightbot.service.ObsMonitorService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 可观测主动监控：Flink 异常事件与 BadCase 闭环。
 */
@Tag(name = "可观测主动监控", description = "Flink 异常事件接入、BadCase 回流与监控概览")
@RestController
@RequestMapping("/api/observability/monitor")
@RequiredArgsConstructor
public class ObsMonitorController {

    private final ObsMonitorService service;
    private final BadCaseToDatasetService badCaseToDatasetService;

    @GetMapping("/anomalies")
    @Operation(summary = "异常事件列表")
    public Result<Map<String, Object>> anomalies(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String type,
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize) {
        return Result.ok(service.listAnomalies(status, type, pageNum, pageSize));
    }

    @GetMapping("/badcases")
    @Operation(summary = "BadCase 列表")
    public Result<Map<String, Object>> badCases(
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize) {
        return Result.ok(service.listBadCases(status, pageNum, pageSize));
    }

    @GetMapping("/overview")
    @Operation(summary = "监控概览与滚动基线")
    public Result<Map<String, Object>> overview() {
        return Result.ok(service.overview());
    }

    @PostMapping("/anomalies")
    @Operation(summary = "Flink 写入异常事件（幂等）")
    public Result<Map<String, Object>> ingest(@RequestBody Map<String, Object> payload) {
        return Result.ok(Map.of("id", service.ingest(payload).getId()));
    }

    @PutMapping("/anomalies/{id}/handle")
    @Operation(summary = "处理异常事件（ACKED / IGNORED）")
    public Result<Void> handle(@PathVariable Long id, @RequestParam String status) {
        service.handle(id, status);
        return Result.ok();
    }

    @PostMapping("/anomalies/{id}/badcase")
    @Operation(summary = "异常转 BadCase（带 traceID 快照）")
    public Result<Map<String, Object>> convert(@PathVariable Long id,
                                               @RequestBody(required = false) Map<String, Object> body) {
        if (body == null) body = Map.of();
        Object expected = body.get("expectedOutput");
        Object reason = body.get("reason");
        return Result.ok(Map.of("id", service.convertToBadCase(id,
                expected == null ? null : String.valueOf(expected),
                reason == null ? null : String.valueOf(reason)).getId()));
    }

    @PostMapping("/badcases/{id}/to-dataset")
    @Operation(summary = "BadCase 转入黄金集（数据飞轮资产沉淀）")
    public Result<Map<String, Object>> toDataset(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Object datasetId = body.get("datasetId");
        Object expected = body.get("expectedOutput");
        if (datasetId == null) {
            return Result.fail(400, "datasetId 不能为空");
        }
        Long itemId = badCaseToDatasetService.convertBadCaseToDatasetItem(id,
                Long.valueOf(String.valueOf(datasetId)),
                expected == null ? null : String.valueOf(expected)).getId();
        return Result.ok(Map.of("itemId", itemId == null ? "" : itemId));
    }

    @PutMapping("/badcases/{id}")
    @Operation(summary = "更新 BadCase 标注状态")
    public Result<Void> updateBadCase(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Object status = body.get("status");
        Object expected = body.get("expectedOutput");
        service.updateBadCase(id, status == null ? null : String.valueOf(status),
                expected == null ? null : String.valueOf(expected));
        return Result.ok();
    }
}
