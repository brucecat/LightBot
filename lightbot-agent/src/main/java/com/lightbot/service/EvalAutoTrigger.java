package com.lightbot.service;

import com.lightbot.entity.Agent;
import com.lightbot.entity.EvalAutoRun;
import com.lightbot.entity.EvalDatasetVersion;
import com.lightbot.enums.EvalDatasetVersionStatus;
import com.lightbot.mapper.EvalAutoRunMapper;
import com.lightbot.service.EvalAutoRunService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;

/**
 * 发布后自动回归触发器（数据飞轮闭环接线）。
 * 异步执行、失败不拦截发布。阶段一挂 Agent 对话型/工作流发布入口。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EvalAutoTrigger {

    private final EvalAutoRunService autoRunService;
    private final EvalDatasetService datasetService;
    private final EvalDatasetVersionService versionService;
    private final EvalAutoRunMapper autoRunMapper;
    private final AgentService agentService;

    /**
     * Agent 发布后触发。异步，异常内部吞掉不影响发布。
     */
    @Async
    public void onAgentPublished(Long agentId, Integer version, String triggerType) {
        try {
            EvalDatasetVersion activeVersion = findActiveDatasetVersion();
            if (activeVersion == null) {
                log.warn("[飞轮] 无已发布黄金集版本，跳过自动回归: agentId={}", agentId);
                return;
            }
            Agent agent = agentService.getById(agentId);
            Long userId = agent != null ? agent.getUserId() : null;
            EvalAutoRun auto = autoRunService.trigger(
                    triggerType == null ? "agent" : triggerType, agentId, version,
                    agentId, activeVersion.getDatasetId(), activeVersion.getId(),
                    userId, "自动回归-v" + version);
            attachBaseline(auto, triggerType == null ? "agent" : triggerType, agentId);
        } catch (Exception e) {
            log.warn("[飞轮] 自动回归触发失败（不影响发布）: agentId={}, err={}", agentId, e.getMessage());
        }
    }

    /** 找系统里最新的已发布黄金集版本 */
    private EvalDatasetVersion findActiveDatasetVersion() {
        List<EvalDatasetVersion> versions = versionService.list();
        return versions.stream()
                .filter(v -> v.getStatus() == EvalDatasetVersionStatus.PUBLISHED || "published".equalsIgnoreCase(String.valueOf(v.getStatus())))
                .max(Comparator.comparing(v -> v.getCreateTime() == null ? java.time.LocalDateTime.MIN : v.getCreateTime()))
                .orElse(null);
    }

    /** 关联同 target 上一次成功运行的 metrics 作为基线 */
    private void attachBaseline(EvalAutoRun auto, String triggerType, Long targetId) {
        try {
            List<EvalAutoRun> prev = autoRunMapper.selectList(
                    new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<EvalAutoRun>()
                            .eq(EvalAutoRun::getTriggerType, triggerType)
                            .eq(EvalAutoRun::getTargetId, targetId)
                            .eq(EvalAutoRun::getStatus, "completed")
                            .orderByDesc(EvalAutoRun::getCreateTime)
                            .last("LIMIT 1"));
            if (!prev.isEmpty()) {
                auto.setBaselineRunId(prev.get(0).getRunId());
                autoRunMapper.updateById(auto);
            }
        } catch (Exception e) {
            log.debug("[飞轮] 基线关联跳过: {}", e.getMessage());
        }
    }
}
