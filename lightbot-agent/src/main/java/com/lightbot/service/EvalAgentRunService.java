package com.lightbot.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lightbot.dto.EvalAgentRunCreateDTO;
import com.lightbot.entity.EvalAgentCaseResult;
import com.lightbot.entity.EvalAgentRun;
import com.lightbot.entity.Task;

import java.util.List;
import java.util.Map;

/**
 * Agent / Skill 评测服务
 */
public interface EvalAgentRunService {

    EvalAgentRun create(EvalAgentRunCreateDTO request, Long userId);

    void execute(Long runId, Task task);

    void stop(Long runId, Long userId);

    Page<EvalAgentRun> list(int pageNum, int pageSize, String keyword, Long userId);

    EvalAgentRun getDetail(Long runId);

    List<EvalAgentCaseResult> cases(Long runId);

    Map<String, Object> report(Long runId);

    Map<String, Object> compare(Long baseRunId, Long targetRunId);

    String exportReport(Long runId, String format);
}
