package com.lightbot.task;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lightbot.common.task.TaskCancelledException;
import com.lightbot.entity.Task;
import com.lightbot.service.EvalAgentRunService;
import com.lightbot.service.TaskService;
import com.lightbot.util.RedisUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Agent / Skill 评测任务执行器
 */
@Slf4j
@Component("agentEvaluationExecutor")
@RequiredArgsConstructor
public class AgentEvaluationExecutor implements TaskExecutor {

    private final EvalAgentRunService runService;
    private final TaskService taskService;
    private final RedisUtil redisUtil;
    private final ObjectMapper objectMapper;

    @Override
    public String execute(Task task) throws Exception {
        JsonNode payload = objectMapper.readTree(task.getPayload());
        Long runId = payload.get("runId").asLong();
        log.info("[Agent评测执行器] 开始 taskId={}, runId={}", task.getId(), runId);
        if (redisUtil.hasCancelSignal(task.getId())) {
            throw new TaskCancelledException();
        }
        runService.execute(runId, task);
        return "Agent评测完成, runId=" + runId;
    }
}
