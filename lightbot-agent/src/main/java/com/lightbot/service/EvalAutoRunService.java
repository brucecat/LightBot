package com.lightbot.service;

import com.lightbot.dto.EvalAgentRunCreateDTO;
import com.lightbot.entity.EvalAgentRun;
import com.lightbot.entity.EvalAutoRun;
import com.lightbot.mapper.EvalAutoRunMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * 发布触发的自动回归服务（数据飞轮「优化→评估」闭环）。
 * 发布成功后异步触发回归；门禁决策基于指标阈值与基线退化。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EvalAutoRunService {

    private final EvalAutoRunMapper mapper;
    private final EvalAgentRunService runService;

    /** 触发一次自动回归：建评测运行（内部异步执行）+ 记录自动回归元数据 */
    public EvalAutoRun trigger(String triggerType, Long targetId, Integer version,
                               Long agentId, Long datasetId, Long datasetVersionId,
                               Long userId, String name) {
        EvalAgentRunCreateDTO req = new EvalAgentRunCreateDTO();
        req.setName(name);
        req.setDescription("发布触发的自动回归: " + triggerType + ":" + targetId + ":v" + version);
        req.setEvalType("agent");
        req.setAgentId(agentId);
        req.setAgentVersion(version);
        req.setDatasetId(datasetId);
        req.setDatasetVersionId(datasetVersionId);
        req.setReleaseNote("AUTO_REGRESSION");
        EvalAgentRun run = runService.create(req, userId);

        EvalAutoRun auto = new EvalAutoRun();
        auto.setTriggerType(triggerType);
        auto.setTargetId(targetId);
        auto.setTargetVersion(version);
        auto.setDatasetId(datasetId);
        auto.setRunId(run.getId());
        auto.setStatus("pending");
        mapper.insert(auto);
        log.info("[飞轮] 自动回归触发: type={}, target={}, v={}, runId={}", triggerType, targetId, version, run.getId());
        return auto;
    }

    /**
     * 门禁决策纯函数。
     * 1) 任一指标低于阈值 → FAIL；
     * 2) 指标达标但相较基线核心指标退化超过 0.1 → REVIEW；
     * 3) 否则 PASS。
     */
    public String evaluate(Map<String, Object> metrics, Map<String, Object> baseline,
                           Map<String, Object> gates) {
        if (metrics == null || metrics.isEmpty()) return "FAIL";
        if (gates != null) {
            for (Map.Entry<String, Object> gate : gates.entrySet()) {
                Object v = metrics.get(gate.getKey());
                if (v == null) return "FAIL";
                try {
                    if (Double.parseDouble(String.valueOf(v)) < Double.parseDouble(String.valueOf(gate.getValue()))) {
                        return "FAIL";
                    }
                } catch (NumberFormatException e) {
                    return "FAIL";
                }
            }
        }
        if (baseline != null && !baseline.isEmpty()) {
            String[] coreKeys = {"task_success_rate", "judge_avg_score", "skill_hit_rate"};
            for (String key : coreKeys) {
                Object cur = metrics.get(key);
                Object base = baseline.get(key);
                if (cur == null || base == null) continue;
                try {
                    double drop = Double.parseDouble(String.valueOf(base)) - Double.parseDouble(String.valueOf(cur));
                    if (drop > 0.1) return "REVIEW";
                } catch (NumberFormatException ignored) {
                    // 非数值指标跳过基线对比
                }
            }
        }
        return "PASS";
    }
}
