package com.lightbot.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lightbot.common.BizException;
import com.lightbot.dto.LlmTraceSpanDTO;
import com.lightbot.entity.EvalBadCase;
import com.lightbot.entity.LlmTrace;
import com.lightbot.entity.MessageFeedback;
import com.lightbot.entity.ObsAnomalyEvent;
import com.lightbot.enums.ErrorCode;
import com.lightbot.mapper.EvalBadCaseMapper;
import com.lightbot.mapper.LlmTraceMapper;
import com.lightbot.mapper.ObsAnomalyEventMapper;
import com.lightbot.util.LlmTraceSemantics;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;

/**
 * 可观测主动监控服务：Flink 异常事件接入 + BadCase 回流闭环。
 *
 * <p>Flink 负责实时检测（超时/重试风暴/token 异常/质量异常）并把事件写入 obs_anomaly_event；
 * 本服务负责事件管理、去重、分级，以及质量类异常转 BadCase 沉淀黄金集。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ObsMonitorService {

    private final ObsAnomalyEventMapper anomalyMapper;
    private final EvalBadCaseMapper badCaseMapper;
    private final LlmTraceMapper traceMapper;
    private final ObjectMapper objectMapper;

    public Map<String, Object> listAnomalies(String status, String type, int pageNum, int pageSize) {
        LambdaQueryWrapper<ObsAnomalyEvent> w = new LambdaQueryWrapper<>();
        if (status != null && !status.isBlank()) w.eq(ObsAnomalyEvent::getStatus, status);
        if (type != null && !type.isBlank()) w.eq(ObsAnomalyEvent::getAnomalyType, type);
        w.orderByDesc(ObsAnomalyEvent::getCreateTime);
        Page<ObsAnomalyEvent> page = anomalyMapper.selectPage(new Page<>(pageNum, pageSize), w);
        return Map.of("records", page.getRecords(), "total", page.getTotal(),
                "pageNum", pageNum, "pageSize", pageSize);
    }

    public Map<String, Object> listBadCases(String status, int pageNum, int pageSize) {
        LambdaQueryWrapper<EvalBadCase> w = new LambdaQueryWrapper<>();
        if (status != null && !status.isBlank()) w.eq(EvalBadCase::getStatus, status);
        w.orderByDesc(EvalBadCase::getCreateTime);
        Page<EvalBadCase> page = badCaseMapper.selectPage(new Page<>(pageNum, pageSize), w);
        return Map.of("records", page.getRecords(), "total", page.getTotal(),
                "pageNum", pageNum, "pageSize", pageSize);
    }

    public Map<String, Object> overview() {
        Map<String, Object> result = new HashMap<>();
        result.put("openAnomalies", anomalyMapper.selectCount(
                new LambdaQueryWrapper<ObsAnomalyEvent>().eq(ObsAnomalyEvent::getStatus, "OPEN")));
        result.put("criticalAnomalies", anomalyMapper.selectCount(
                new LambdaQueryWrapper<ObsAnomalyEvent>().eq(ObsAnomalyEvent::getSeverity, "critical")
                        .eq(ObsAnomalyEvent::getStatus, "OPEN")));
        result.put("pendingBadCases", badCaseMapper.selectCount(
                new LambdaQueryWrapper<EvalBadCase>().eq(EvalBadCase::getStatus, "PENDING")));
        result.put("baseline", traceMapper.aggregateBaseline());
        return result;
    }

    /** Flink 侧写入异常事件（幂等：同 fingerprint 的 OPEN 事件不重复入池） */
    @Transactional
    public ObsAnomalyEvent ingest(Map<String, Object> payload) {
        String type = str(payload.get("anomalyType"));
        if (type.isBlank()) throw new BizException(ErrorCode.BAD_REQUEST);
        String fingerprint = str(payload.get("fingerprint"));
        if (fingerprint.isBlank()) {
            fingerprint = String.join(":", type, str(payload.get("traceId")),
                    str(payload.get("spanName")), str(payload.get("metricValue")));
        }
        Long dup = anomalyMapper.selectCount(new LambdaQueryWrapper<ObsAnomalyEvent>()
                .eq(ObsAnomalyEvent::getFingerprint, fingerprint)
                .eq(ObsAnomalyEvent::getStatus, "OPEN"));
        if (dup != null && dup > 0) {
            return anomalyMapper.selectOne(new LambdaQueryWrapper<ObsAnomalyEvent>()
                    .eq(ObsAnomalyEvent::getFingerprint, fingerprint)
                    .orderByDesc(ObsAnomalyEvent::getCreateTime).last("LIMIT 1"));
        }
        ObsAnomalyEvent e = new ObsAnomalyEvent();
        e.setAnomalyType(type);
        e.setSeverity(strOr(payload.get("severity"), "warning"));
        e.setSessionId(num(payload.get("sessionId")));
        e.setTraceId(num(payload.get("traceId")));
        e.setRequestId(str(payload.get("requestId")));
        e.setUserId(num(payload.get("userId")));
        e.setAgentId(num(payload.get("agentId")));
        e.setSpanName(str(payload.get("spanName")));
        e.setMetricValue(dec(payload.get("metricValue")));
        e.setBaselineValue(dec(payload.get("baselineValue")));
        e.setThresholdValue(dec(payload.get("thresholdValue")));
        e.setDetail(toJson(payload.get("detail")));
        e.setFingerprint(fingerprint);
        e.setStatus("OPEN");
        e.setSource(strOr(payload.get("source"), "FLINK"));
        anomalyMapper.insert(e);

        // 质量类异常自动沉淀 BadCase（工程类只告警，避免误报灌满 BadCase）
        if ("quality".equals(type)) {
            convertToBadCase(e.getId(), null, "可观测质量异常自动入池: " + str(payload.get("detail")));
        }
        return e;
    }

    @Transactional
    public void handle(Long anomalyId, String status) {
        ObsAnomalyEvent e = anomalyMapper.selectById(anomalyId);
        if (e == null) throw new BizException(ErrorCode.BAD_REQUEST);
        e.setStatus(status);
        e.setHandleTime(LocalDateTime.now());
        anomalyMapper.updateById(e);
    }

    /** 异常转 BadCase：带 traceID 快照回放，接回评测体系 */
    @Transactional
    public EvalBadCase convertToBadCase(Long anomalyId, String expectedOutput, String reason) {
        ObsAnomalyEvent a = anomalyMapper.selectById(anomalyId);
        if (a == null) throw new BizException(ErrorCode.BAD_REQUEST);
        if (a.getFingerprint() != null) {
            Long exists = badCaseMapper.selectCount(new LambdaQueryWrapper<EvalBadCase>()
                    .eq(EvalBadCase::getFingerprint, a.getFingerprint()));
            if (exists != null && exists > 0) {
                return badCaseMapper.selectOne(new LambdaQueryWrapper<EvalBadCase>()
                        .eq(EvalBadCase::getFingerprint, a.getFingerprint()).last("LIMIT 1"));
            }
        }
        LlmTrace trace = a.getTraceId() == null ? null : traceMapper.selectById(a.getTraceId());
        EvalBadCase bc = new EvalBadCase();
        bc.setSource("OBSERVABILITY");
        bc.setAnomalyId(a.getId());
        bc.setSessionId(a.getSessionId());
        bc.setTraceId(a.getTraceId());
        bc.setRequestId(a.getRequestId());
        bc.setUserId(a.getUserId());
        bc.setAgentId(a.getAgentId());
        bc.setExpectedOutput(expectedOutput);
        bc.setActualOutput(trace == null ? null : trace.getDisplayContent());
        bc.setInput(trace == null ? null : extractQuestion(trace.getSpans()));
        bc.setTrajectory(trace == null ? null : trace.getSpans());
        bc.setReason(reason);
        bc.setSeverity(a.getSeverity());
        bc.setStatus("PENDING");
        bc.setFingerprint(a.getFingerprint());
        bc.setTags(toJson(List.of(a.getAnomalyType())));
        badCaseMapper.insert(bc);

        a.setStatus("CONVERTED");
        a.setHandleTime(LocalDateTime.now());
        anomalyMapper.updateById(a);
        return bc;
    }

    /**
     * 用户反馈回流 BadCase（数据飞轮：反馈 → 评估）。
     * 幂等：同 feedbackId 的 BadCase 不重复入池。
     *
     * @param fb           反馈记录（显式 dislike 或隐式信号）
     * @param input        原始用户问题
     * @param actualOutput Agent 实际回答
     * @param trajectory    轨迹快照（llm_trace.spans）
     * @return 入池的 BadCase（重复时返回已存在记录）
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public EvalBadCase ingestFeedbackAsBadCase(MessageFeedback fb,
                                               String input, String actualOutput, String trajectory) {
        String fingerprint = "feedback:" + fb.getId();
        Long exists = badCaseMapper.selectCount(new LambdaQueryWrapper<EvalBadCase>()
                .eq(EvalBadCase::getFingerprint, fingerprint));
        if (exists != null && exists > 0) {
            return badCaseMapper.selectOne(new LambdaQueryWrapper<EvalBadCase>()
                    .eq(EvalBadCase::getFingerprint, fingerprint).last("LIMIT 1"));
        }
        EvalBadCase bc = new EvalBadCase();
        bc.setSource("FEEDBACK");
        bc.setSourceType("feedback");
        bc.setFeedbackId(fb.getId());
        bc.setUserId(fb.getUserId());
        bc.setAgentId(fb.getAgentId());
        bc.setSessionId(fb.getSessionId());
        bc.setTraceId(fb.getTraceId());
        bc.setRequestId(fb.getRequestId());
        bc.setInput(input);
        bc.setActualOutput(actualOutput);
        bc.setTrajectory(trajectory);
        bc.setReason(fb.getReason());
        bc.setSeverity("retry".equals(fb.getSignalType()) ? "warning" : "info");
        bc.setStatus("PENDING");
        bc.setFingerprint(fingerprint);
        bc.setTags(toJson(List.of(fb.getSignalType() == null ? "explicit" : fb.getSignalType())));
        badCaseMapper.insert(bc);
        return bc;
    }

    @Transactional
    public void updateBadCase(Long id, String status, String expectedOutput) {
        EvalBadCase bc = badCaseMapper.selectById(id);
        if (bc == null) throw new BizException(ErrorCode.BAD_REQUEST);
        if (status != null && !status.isBlank()) bc.setStatus(status);
        if (expectedOutput != null) bc.setExpectedOutput(expectedOutput);
        badCaseMapper.updateById(bc);
    }

    private String extractQuestion(String spansJson) {
        if (spansJson == null || spansJson.isBlank()) return null;
        try {
            List<LlmTraceSpanDTO> spans = objectMapper.readValue(spansJson,
                    objectMapper.getTypeFactory().constructCollectionType(List.class, LlmTraceSpanDTO.class));
            return LlmTraceSemantics.extractUserQuestion(spans);
        } catch (Exception e) {
            return null;
        }
    }

    private String toJson(Object v) {
        if (v == null) return null;
        try {
            if (v instanceof String s) {
                // 已经是合法 JSON 则原样写入，否则按 JSON 字符串编码（避免 JSONB 类型转换失败）
                try {
                    objectMapper.readTree(s);
                    return s;
                } catch (Exception ignored) {
                    return objectMapper.writeValueAsString(s);
                }
            }
            return objectMapper.writeValueAsString(v);
        } catch (Exception e) {
            try {
                return objectMapper.writeValueAsString(String.valueOf(v));
            } catch (Exception inner) {
                return "\"\"";
            }
        }
    }
    private static String str(Object v) { return v == null ? "" : String.valueOf(v); }
    private static String strOr(Object v, String def) { String s = str(v); return s.isBlank() ? def : s; }
    private static Long num(Object v) {
        if (v == null) return null;
        return v instanceof Number n ? n.longValue() : Long.valueOf(String.valueOf(v));
    }
    private static BigDecimal dec(Object v) {
        if (v == null) return null;
        return v instanceof BigDecimal b ? b : new BigDecimal(String.valueOf(v));
    }
}
