package com.lightbot.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lightbot.common.BizException;
import com.lightbot.dto.ChatRequestDTO;
import com.lightbot.dto.EvalAgentRunCreateDTO;
import com.lightbot.dto.EvalScoreResultDTO;
import com.lightbot.entity.*;
import com.lightbot.enums.ErrorCode;
import com.lightbot.enums.TaskType;
import com.lightbot.mapper.EvalAgentCaseResultMapper;
import com.lightbot.mapper.EvalAgentRunMapper;
import com.lightbot.service.*;
import com.lightbot.util.EvalLayeredMetrics;
import com.lightbot.util.RedisUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.math.BigDecimal;
import java.time.Duration;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Agent / Skill 评测服务实现
 * <p>与 RAG 评测完全独立：以 Agent 对话为被测对象，从 llm_trace.spans 提取轨迹指标，
 * 支持版本快照、门禁、发布报告、版本前后对比与导出。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EvalAgentRunServiceImpl extends ServiceImpl<EvalAgentRunMapper, EvalAgentRun>
        implements EvalAgentRunService {

    private static final String DEFAULT_EVAL_TYPE = "agent";
    private static final String STATUS_RUNNING = "RUNNING";
    private static final String STATUS_COMPLETED = "COMPLETED";
    private static final String STATUS_FAILED = "FAILED";
    private static final String STATUS_STOPPED = "STOPPED";

    private static final String DEFAULT_JUDGE_PROMPT =
            "你是评测裁判。依据用户问题、参考答案、AI回答和工具轨迹评估回答质量。\n"
            + "评分：1.0 完全正确完整；0.8 核心正确；0.6 部分正确；0.4 少量正确；0.2 基本错误；0.0 错误或编造。\n"
            + "只返回JSON：{\"score\":0.85,\"reason\":\"简短理由\"}\n"
            + "用户问题：{{input}}\n参考答案：{{expected_output}}\nAI回答：{{actual_output}}\n"
            + "工具轨迹：{{trajectory}}\n技能命中：{{skill_hit}}";

    private static final Map<String, Double> DEFAULT_GATES = Map.of(
            "task_success_rate", 0.80,
            "skill_hit_rate", 0.90,
            "tool_selection_accuracy", 0.85,
            "judge_avg_score", 0.75
    );

    private static final Set<String> LOWER_IS_BETTER = Set.of(
            "avg_latency_ms", "p95_latency_ms", "avg_total_tokens");

    private final EvalAgentCaseResultMapper caseMapper;
    private final TaskService taskService;
    private final EvalDatasetService datasetService;
    private final EvalDatasetVersionService datasetVersionService;
    private final EvalDatasetItemService datasetItemService;
    private final EvalEvaluatorVersionService evaluatorVersionService;
    private final EvalChatService evalChatService;
    private final AgentService agentService;
    private final SkillService skillService;
    private final ChatService chatService;
    private final ChatSessionService chatSessionService;
    private final LlmTraceService llmTraceService;
    private final EvalJudgeReviewService judgeReviewService;
    private final RedisUtil redisUtil;
    private final ObjectMapper objectMapper;

    // ==================== 创建 / 列表 / 停止 ====================

    @Override
    public EvalAgentRun create(EvalAgentRunCreateDTO request, Long userId) {
        Agent agent = agentService.getById(request.getAgentId());
        if (agent == null) {
            throw new BizException(ErrorCode.AGENT_NOT_FOUND);
        }
        EvalDatasetVersion version = datasetVersionService.getById(request.getDatasetVersionId());
        if (version == null) {
            throw new BizException(ErrorCode.EVAL_DATASET_VERSION_NOT_FOUND);
        }

        String evalType = request.getEvalType() == null || request.getEvalType().isBlank()
                ? DEFAULT_EVAL_TYPE : request.getEvalType();
        if ("skill".equals(evalType) && request.getSkillId() == null) {
            throw new BizException(ErrorCode.BAD_REQUEST);
        }

        Map<String, Object> config = new LinkedHashMap<>();
        config.put("trials", request.getTrials() != null && request.getTrials() > 0 ? request.getTrials() : 1);
        config.put("gates", request.getGates() != null && !request.getGates().isEmpty()
                ? request.getGates() : DEFAULT_GATES);
        config.put("judgeEvaluatorVersionId", request.getJudgeEvaluatorVersionId());
        config.put("judgeProviderId", request.getJudgeProviderId());
        config.put("judgeModelId", request.getJudgeModelId());
        config.put("releaseNote", request.getReleaseNote());

        EvalAgentRun run = new EvalAgentRun();
        run.setName(request.getName());
        run.setDescription(request.getDescription());
        run.setEvalType(evalType);
        run.setAgentId(request.getAgentId());
        run.setAgentVersion(request.getAgentVersion());
        run.setSkillId(request.getSkillId());
        if (request.getSkillId() != null) {
            Skill skill = skillService.getById(request.getSkillId());
            if (skill != null) {
                run.setSkillSlug(skill.getSlug());
                run.setSkillVersion(skill.getVersion());
            }
        }
        run.setDatasetId(request.getDatasetId());
        run.setDatasetVersionId(request.getDatasetVersionId());
        run.setDatasetVersion(request.getDatasetVersion() != null
                ? request.getDatasetVersion() : version.getVersion());
        run.setStatus(STATUS_RUNNING);
        run.setProgress(0);
        run.setUserId(userId);
        try {
            run.setConfig(objectMapper.writeValueAsString(config));
        } catch (Exception e) {
            throw new BizException(ErrorCode.BAD_REQUEST);
        }
        save(run);

        Task task = taskService.createTask(TaskType.AGENT_EVALUATION,
                "Agent评测: " + request.getName(), userId, run.getId(),
                "{\"runId\":" + run.getId() + "}");
        run.setTaskId(task.getId());
        updateById(run);
        log.info("[Agent评测] 创建运行 runId={}, taskId={}, agent={}, skill={}",
                run.getId(), task.getId(), request.getAgentId(), run.getSkillSlug());
        return run;
    }

    @Override
    public void stop(Long runId, Long userId) {
        EvalAgentRun run = getById(runId);
        if (run == null || !STATUS_RUNNING.equals(run.getStatus())) {
            throw new BizException(ErrorCode.EVAL_EXPERIMENT_STATUS_INVALID);
        }
        if (run.getTaskId() != null) {
            taskService.requestCancel(run.getTaskId());
        }
    }

    @Override
    public Page<EvalAgentRun> list(int pageNum, int pageSize, String keyword, Long userId) {
        Page<EvalAgentRun> page = new Page<>(pageNum, pageSize);
        return baseMapper.selectPage(page, new LambdaQueryWrapper<EvalAgentRun>()
                .eq(userId != null, EvalAgentRun::getUserId, userId)
                .like(keyword != null && !keyword.isBlank(), EvalAgentRun::getName, keyword)
                .orderByDesc(EvalAgentRun::getCreateTime));
    }

    @Override
    public EvalAgentRun getDetail(Long runId) {
        return getById(runId);
    }

    // ==================== 执行 ====================

    @Override
    public void execute(Long runId, Task task) {
        EvalAgentRun run = getById(runId);
        if (run == null) {
            throw new BizException(ErrorCode.EVAL_EXPERIMENT_NOT_FOUND);
        }
        // 幂等保护：任务队列可能把同一任务投递给多个消费者，DB 计数存在竞态窗口，
        // 必须用 Redis 原子 SETNX 抢锁，避免重复调用模型、重复写 case 明细。
        String lockKey = "lightbot:eval:agent:run:" + runId;
        if (!redisUtil.setIfAbsent(lockKey, "1", 6 * 3600)) {
            log.warn("[Agent评测] 已有执行实例持有锁，跳过重复执行 runId={}", runId);
            return;
        }

        // 后台任务线程无 HTTP 登录态，显式切换为 run 的归属用户，
        // 使对话链路里的 userId 一致（trace / 消息 / 预算都归属 admin）。
        boolean saLoggedIn = false;
        try {
            cn.dev33.satoken.stp.StpUtil.login(run.getUserId());
            saLoggedIn = true;
        } catch (Exception e) {
            log.warn("[Agent评测] 切换评测用户身份失败: {}", e.getMessage());
        }

        try {
            Map<String, Object> config = objectMapper.readValue(run.getConfig(), new TypeReference<>() {});
            int trials = ((Number) config.getOrDefault("trials", 1)).intValue();
            Map<String, Object> gates = (Map<String, Object>) config.getOrDefault("gates", DEFAULT_GATES);

            EvalDatasetVersion version = datasetVersionService.getById(run.getDatasetVersionId());
            List<Long> itemIds = objectMapper.readValue(version.getDatasetItems(), new TypeReference<>() {});
            List<EvalDatasetItem> items = datasetItemService.listByIds(itemIds);
            if (items.isEmpty()) {
                throw new BizException(ErrorCode.EVAL_DATASET_EMPTY);
            }

            List<EvalAgentCaseResult> allCases = new ArrayList<>();
            int progressInterval = Math.max(1, Math.min(items.size() / 10, 5));
            for (int i = 0; i < items.size(); i++) {
                if (redisUtil.hasCancelSignal(task.getId())) {
                    run.setStatus(STATUS_STOPPED);
                    updateById(run);
                    return;
                }
                EvalDatasetItem item = items.get(i);
                JsonNode data = objectMapper.readTree(item.getDataContent());
                for (int trial = 1; trial <= trials; trial++) {
                    EvalAgentCaseResult result = runCase(run, config, data, trial);
                    allCases.add(result);
                    caseMapper.insert(result);
                }
                if ((i + 1) % progressInterval == 0 || i + 1 == items.size()) {
                    int progress = (int) ((i + 1) * 100.0 / items.size());
                    run.setProgress(progress);
                    updateById(run);
                    taskService.updateProgress(task.getId(), progress,
                            "Agent评测进度: " + (i + 1) + "/" + items.size());
                }
            }

            Map<String, Object> summary = summarize(allCases, gates);
            Map<String, Object> report = buildReport(run, allCases, summary, gates, config);
            run.setSummary(objectMapper.writeValueAsString(summary));
            run.setReport(objectMapper.writeValueAsString(report));
            run.setStatus(STATUS_COMPLETED);
            run.setProgress(100);
            run.setCompleteTime(LocalDateTime.now());
            updateById(run);
            taskService.updateProgress(task.getId(), 100, "Agent评测完成");
            log.info("[Agent评测] 完成 runId={}, cases={}, successRate={}",
                    runId, allCases.size(), summary.get("task_success_rate"));
        } catch (Exception e) {
            log.error("[Agent评测] 执行失败 runId={}", runId, e);
            redisUtil.delete(lockKey);
            run.setStatus(STATUS_FAILED);
            run.setDescription((run.getDescription() == null ? "" : run.getDescription())
                    + " [失败:" + e.getMessage() + "]");
            updateById(run);
            throw new RuntimeException("Agent评测失败: " + e.getMessage(), e);
        } finally {
            if (saLoggedIn) {
                try {
                    cn.dev33.satoken.stp.StpUtil.logout();
                } catch (Exception ignored) {
                }
            }
        }
    }

    /**
     * 单条用例：第一轮识别意图并读取 Skill，第二轮执行已激活 Skill 的依赖工具。
     * 这是 LightBot 懒激活机制的真实行为：依赖工具在下一轮才进入工具列表。
     */
    private EvalAgentCaseResult runCase(EvalAgentRun run, Map<String, Object> config,
                                        JsonNode data, int trial) {
        String input = data.has("input") ? data.get("input").asText() : data.toString();
        String expected = data.has("reference_output") ? data.get("reference_output").asText() : null;
        String expectedSkill = data.has("expected_skill") ? data.get("expected_skill").asText() : null;
        List<String> expectedTools = parseStringList(data.get("expected_tools"));

        EvalAgentCaseResult result = new EvalAgentCaseResult();
        result.setRunId(run.getId());
        result.setTrial(trial);
        result.setInput(input);
        result.setExpectedOutput(expected);
        result.setExpectedSkill(expectedSkill);
        result.setExpectedTools(json(expectedTools));

        long start = System.currentTimeMillis();
        StringBuilder actualOutput = new StringBuilder();
        List<Map<String, Object>> trajectory = new ArrayList<>();
        List<String> actualTools = new ArrayList<>();
        // 两轮对话会重复调用 read_skill，命中判定只看集合，去重避免报告里出现重复技能。
        Set<String> actualSkills = new LinkedHashSet<>();
        int totalTokens = 0, inputTokens = 0, outputTokens = 0;
        long latency = 0;
        String error = null;

        try {
            Long sessionId = chatSessionService.createSession(run.getUserId(), run.getAgentId()).getId();
            String message2 = "请继续执行上一步已读取技能的指令，输出最终结果。";
            List<String> messages = Arrays.asList(input, message2);

            for (String msg : messages) {
                ChatRequestDTO req = new ChatRequestDTO();
                req.setMessage(msg);
                req.setSessionId(sessionId);
                req.setAgentId(run.getAgentId());
                req.setConfigVersion(run.getAgentVersion());
                // 必须使用流式链路：TraceMiddleware 只在 chatStream 中挂载，
                // 同步 chat() 不落 llm_trace，轨迹与 token 指标会全部抓空。
                StringBuilder turn = new StringBuilder();
                Flux<String> stream = chatService.chatStream(req)
                        .filter(s -> s != null && !s.startsWith("[REQUEST_ID]")
                                && !s.startsWith("[STATUS]") && !s.startsWith("[DONE]")
                                && !s.startsWith("[METADATA]") && !s.startsWith(":heartbeat"));
                stream.doOnNext(turn::append).blockLast(Duration.ofSeconds(180));
                if (!turn.isEmpty()) {
                    actualOutput.append(turn).append("\n");
                }

                LlmTrace trace = llmTraceService.lambdaQuery()
                        .eq(LlmTrace::getSessionId, sessionId)
                        .orderByDesc(LlmTrace::getCreateTime)
                        .list().stream().findFirst().orElse(null);
                if (trace == null) {
                    continue;
                }
                latency += trace.getTotalDurationMs() == null ? 0 : trace.getTotalDurationMs();
                inputTokens += nvl(trace.getInputTokens());
                outputTokens += nvl(trace.getOutputTokens());
                totalTokens += nvl(trace.getTotalTokens());
                List<Map<String, Object>> spans = parseSpans(trace.getSpans());
                for (Map<String, Object> span : spans) {
                    if (!"tool_execute".equals(String.valueOf(span.get("name")))) {
                        continue;
                    }
                    Object attrsObj = span.get("attributes");
                    if (!(attrsObj instanceof Map<?, ?> attrs)) {
                        continue;
                    }
                    String toolName = String.valueOf(attrs.get("toolName"));
                    Object argsObj = attrs.get("args");
                    String args = String.valueOf(argsObj == null ? "" : argsObj);
                    actualTools.add(toolName);
                    Map<String, Object> step = new LinkedHashMap<>();
                    step.put("tool", toolName);
                    step.put("args", truncate(args, 500));
                    step.put("durationMs", span.get("durationMs"));
                    trajectory.add(step);
                    if ("read_skill".equals(toolName)) {
                        String slug = extractSlug(args);
                        if (slug != null) {
                            actualSkills.add(slug);
                        }
                    }
                }
            }
        } catch (Exception e) {
            error = e.getClass().getName() + ": " + e.getMessage();
            log.warn("[Agent评测] 用例执行异常 input={}, error={}", truncate(input, 60), error, e);
        }

        result.setActualTools(json(actualTools));
        result.setActualSkills(json(actualSkills));
        result.setTrajectory(json(trajectory));
        result.setStepCount(actualTools.size());
        result.setLatencyMs(latency > 0 ? latency : System.currentTimeMillis() - start);
        result.setInputTokens(inputTokens);
        result.setOutputTokens(outputTokens);
        result.setTotalTokens(totalTokens);
        result.setActualOutput(truncate(actualOutput.toString(), 12000));
        result.setErrorMessage(error);

        boolean skillHit;
        if (expectedSkill == null) {
            skillHit = true;
        } else if ("none".equalsIgnoreCase(expectedSkill)) {
            skillHit = actualSkills.isEmpty();
        } else {
            skillHit = actualSkills.contains(expectedSkill);
        }
        result.setSkillHit(skillHit);
        result.setIntentHit(skillHit);
        result.setToolAccuracy(calcToolAccuracy(expectedTools, actualTools));

        // 裁判打分
        try {
            EvalScoreResultDTO score = judge(run, config, input, expected,
                    result.getActualOutput(), trajectory, skillHit);
            result.setJudgeScore(score.getScore());
            result.setJudgeReason(truncate(score.getReason(), 1000));
        } catch (Exception e) {
            log.warn("[Agent评测] 裁判打分失败: {}", e.getMessage());
            result.setJudgeScore(BigDecimal.ZERO);
            result.setJudgeReason("裁判调用失败: " + e.getMessage());
        }
        double threshold = ((Number) DEFAULT_GATES.get("judge_avg_score")).doubleValue();
        // 任务成功 = 无执行异常 + 裁判分达标 + 意图/技能命中符合预期。
        // 仅看裁判分会把「答对了但没走技能工作流」误判为成功，掩盖 Skill 路由问题。
        result.setSuccess(error == null && skillHit && result.getJudgeScore() != null
                && result.getJudgeScore().doubleValue() >= threshold);
        return result;
    }

    private EvalScoreResultDTO judge(EvalAgentRun run, Map<String, Object> config, String input,
                                     String expected, String actual, List<Map<String, Object>> trajectory,
                                     boolean skillHit) {
        Object versionId = config.get("judgeEvaluatorVersionId");
        String prompt = DEFAULT_JUDGE_PROMPT;
        String modelConfig = buildJudgeModelConfig(config);
        if (versionId != null && !"null".equals(String.valueOf(versionId))) {
            EvalEvaluatorVersion version = evaluatorVersionService.getById(Long.valueOf(String.valueOf(versionId)));
            if (version != null) {
                prompt = version.getPrompt();
                if (version.getModelConfig() != null && version.getModelConfig().contains("providerId")) {
                    modelConfig = version.getModelConfig();
                }
            }
        }
        Map<String, String> vars = new LinkedHashMap<>();
        vars.put("input", truncate(input, 4000));
        vars.put("expected_output", expected == null ? "（无参考答案）" : truncate(expected, 4000));
        vars.put("actual_output", actual == null ? "" : truncate(actual, 6000));
        vars.put("trajectory", json(trajectory));
        vars.put("skill_hit", String.valueOf(skillHit));
        return evalChatService.callEvaluator(modelConfig, prompt, json(vars));
    }

    private String buildJudgeModelConfig(Map<String, Object> config) {
        Map<String, Object> m = new LinkedHashMap<>();
        Object pid = config.get("judgeProviderId");
        Object mid = config.get("judgeModelId");
        if (pid != null && !"null".equals(String.valueOf(pid))) {
            m.put("providerId", String.valueOf(pid));
        } else {
            m.put("providerId", "2131057607733714945");
        }
        m.put("modelId", mid != null && !"null".equals(String.valueOf(mid))
                ? String.valueOf(mid) : "qwen-flash");
        return json(m);
    }

    // ==================== 指标聚合 ====================

    private Map<String, Object> summarize(List<EvalAgentCaseResult> cases, Map<String, Object> gates) {
        int n = cases.size();
        Map<String, Object> s = new LinkedHashMap<>();
        if (n == 0) {
            return s;
        }
        long success = cases.stream().filter(c -> Boolean.TRUE.equals(c.getSuccess())).count();
        long skillHit = cases.stream().filter(c -> Boolean.TRUE.equals(c.getSkillHit())).count();
        long intentHit = cases.stream().filter(c -> Boolean.TRUE.equals(c.getIntentHit())).count();

        List<Double> toolAcc = cases.stream().map(EvalAgentCaseResult::getToolAccuracy)
                .filter(Objects::nonNull).map(BigDecimal::doubleValue).toList();
        List<Double> judgeScores = cases.stream().map(EvalAgentCaseResult::getJudgeScore)
                .filter(Objects::nonNull).map(BigDecimal::doubleValue).toList();
        List<Long> latencies = cases.stream().map(EvalAgentCaseResult::getLatencyMs)
                .filter(Objects::nonNull).sorted().toList();
        List<Integer> tokens = cases.stream().map(EvalAgentCaseResult::getTotalTokens)
                .filter(Objects::nonNull).toList();
        double avgSteps = cases.stream().mapToInt(c -> nvl(c.getStepCount())).average().orElse(0);

        s.put("case_count", n);
        s.put("task_success_rate", round((double) success / n));
        s.put("skill_hit_rate", round((double) skillHit / n));
        s.put("intent_hit_rate", round((double) intentHit / n));
        s.put("tool_selection_accuracy", round(toolAcc.stream().mapToDouble(Double::doubleValue).average().orElse(0)));
        s.put("judge_avg_score", round(judgeScores.stream().mapToDouble(Double::doubleValue).average().orElse(0)));
        s.put("avg_steps", round(avgSteps));
        s.put("avg_latency_ms", latencies.isEmpty() ? 0 : (long) latencies.stream().mapToLong(Long::longValue).average().orElse(0));
        s.put("p95_latency_ms", percentile(latencies, 0.95));
        s.put("avg_total_tokens", tokens.isEmpty() ? 0 : (long) tokens.stream().mapToInt(Integer::intValue).average().orElse(0));

        // pass^k：每个用例的多次 trial 全部成功才算通过
        Map<Long, List<EvalAgentCaseResult>> byInput = cases.stream()
                .collect(Collectors.groupingBy(c -> Long.valueOf(c.getInput().hashCode())));
        long passK = byInput.values().stream()
                .filter(list -> list.stream().allMatch(c -> Boolean.TRUE.equals(c.getSuccess()))).count();
        s.put("pass_at_k", round((double) passK / byInput.size()));
        s.put("trials", cases.stream().mapToInt(c -> nvl(c.getTrial())).max().orElse(1));

        // 门禁判定的汇总（明细在 report.gates）
        s.put("gates_passed", evaluateGates(s, gates).stream().allMatch(g -> (Boolean) g.get("passed")));
        return s;
    }

    private List<Map<String, Object>> evaluateGates(Map<String, Object> summary, Map<String, Object> gates) {
        List<Map<String, Object>> out = new ArrayList<>();
        gates.forEach((key, value) -> {
            double threshold = ((Number) value).doubleValue();
            Object actual = summary.get(key);
            double v = actual instanceof Number num ? num.doubleValue() : 0;
            boolean passed = LOWER_IS_BETTER.contains(key) ? v <= threshold : v >= threshold;
            Map<String, Object> g = new LinkedHashMap<>();
            g.put("metric", key);
            g.put("threshold", threshold);
            g.put("actual", actual);
            g.put("passed", passed);
            out.add(g);
        });
        return out;
    }

    // ==================== 报告 / 对比 / 导出 ====================

    private Map<String, Object> buildReport(EvalAgentRun run, List<EvalAgentCaseResult> cases,
                                            Map<String, Object> summary, Map<String, Object> gates,
                                            Map<String, Object> config) {
        Map<String, Object> report = new LinkedHashMap<>();
        report.put("reportType", "AGENT_SKILL_LAUNCH_REPORT");
        report.put("runId", run.getId());
        report.put("name", run.getName());
        report.put("evalType", run.getEvalType());
        report.put("generatedAt", LocalDateTime.now().toString());
        report.put("version", Map.of(
                "agentId", run.getAgentId(),
                "agentVersion", run.getAgentVersion() == null ? "当前默认" : run.getAgentVersion(),
                "skillSlug", run.getSkillSlug() == null ? "-" : run.getSkillSlug(),
                "skillVersion", run.getSkillVersion() == null ? "-" : run.getSkillVersion(),
                "datasetVersion", run.getDatasetVersion()));
        report.put("releaseNote", config.get("releaseNote"));
        report.put("summary", summary);
        // 分层评估看板（数据飞轮阶段二）：结果/过程/效率/风险/成本五层，
        // 风险层纳入 Judge 人工复核一致性（无复核时 agreement 全 0，不影响报告）。
        Map<String, Object> judgeAgreement = null;
        try {
            judgeAgreement = judgeReviewService.agreement(run.getId());
        } catch (Exception e) {
            log.warn("[Agent评测] 读取Judge一致性失败 runId={}: {}", run.getId(), e.getMessage());
        }
        report.put("layered_metrics", EvalLayeredMetrics.build(summary, judgeAgreement));
        List<Map<String, Object>> gateResults = evaluateGates(summary, gates);
        report.put("gates", gateResults);
        report.put("decision", gateResults.stream().allMatch(g -> (Boolean) g.get("passed")) ? "PASS" : "FAIL");

        // 按 Skill 分组
        Map<String, List<EvalAgentCaseResult>> grouped = cases.stream()
                .collect(Collectors.groupingBy(c -> c.getExpectedSkill() == null ? "(agent级)" : c.getExpectedSkill()));
        List<Map<String, Object>> breakdown = new ArrayList<>();
        grouped.forEach((skill, list) -> {
            long hit = list.stream().filter(c -> Boolean.TRUE.equals(c.getSkillHit())).count();
            long ok = list.stream().filter(c -> Boolean.TRUE.equals(c.getSuccess())).count();
            breakdown.add(Map.of(
                    "skill", skill,
                    "cases", list.size(),
                    "skillHitRate", round((double) hit / list.size()),
                    "successRate", round((double) ok / list.size()),
                    "avgTokens", list.stream().mapToInt(c -> nvl(c.getTotalTokens())).average().orElse(0)));
        });
        report.put("skillBreakdown", breakdown);

        List<Map<String, Object>> badCases = cases.stream()
                .filter(c -> !Boolean.TRUE.equals(c.getSuccess()))
                .limit(20)
                .map(c -> Map.<String, Object>of(
                        "input", truncate(c.getInput(), 300),
                        "actualOutput", truncate(c.getActualOutput(), 1000),
                        "judgeScore", c.getJudgeScore(),
                        "judgeReason", c.getJudgeReason() == null ? "" : truncate(c.getJudgeReason(), 400),
                        "skillHit", c.getSkillHit(),
                        "trajectory", c.getTrajectory() == null ? "[]" : truncate(c.getTrajectory(), 2000)))
                .toList();
        report.put("badCases", badCases);

        List<String> advice = new ArrayList<>();
        if (summary.get("skill_hit_rate") instanceof Double d && d < 0.9) {
            advice.add("技能命中率低于 0.9：检查 Skill 描述是否清晰、是否绑定 read_skill 工具。");
        }
        if (summary.get("tool_selection_accuracy") instanceof Double d && d < 0.85) {
            advice.add("工具选择准确率偏低：检查 Skill 依赖工具是否已在下一轮注入，或补充工具使用示例。");
        }
        if (summary.get("p95_latency_ms") instanceof Long l && l > 30000) {
            advice.add("P95 延迟超过 30s：考虑减少 Skill 提示词长度或使用更快的评委/被测模型。");
        }
        if (advice.isEmpty()) {
            advice.add("各项指标达标，可进入灰度发布流程。");
        }
        report.put("recommendations", advice);
        return report;
    }

    @Override
    public Map<String, Object> report(Long runId) {
        EvalAgentRun run = getById(runId);
        if (run == null) throw new BizException(ErrorCode.EVAL_EXPERIMENT_NOT_FOUND);
        if (run.getReport() == null) throw new BizException(ErrorCode.EVAL_EXPERIMENT_STATUS_INVALID);
        try {
            return objectMapper.readValue(run.getReport(), new TypeReference<>() {});
        } catch (Exception e) {
            throw new RuntimeException("报告解析失败", e);
        }
    }

    @Override
    public List<EvalAgentCaseResult> cases(Long runId) {
        return caseMapper.selectList(new LambdaQueryWrapper<EvalAgentCaseResult>()
                .eq(EvalAgentCaseResult::getRunId, runId)
                .orderByAsc(EvalAgentCaseResult::getId));
    }

    @Override
    public Map<String, Object> compare(Long baseRunId, Long targetRunId) {
        EvalAgentRun base = getById(baseRunId);
        EvalAgentRun target = getById(targetRunId);
        if (base == null || target == null) throw new BizException(ErrorCode.EVAL_EXPERIMENT_NOT_FOUND);
        Map<String, Object> a = parseMap(base.getSummary());
        Map<String, Object> b = parseMap(target.getSummary());
        List<Map<String, Object>> diffs = new ArrayList<>();
        for (Map.Entry<String, Object> e : b.entrySet()) {
            String key = e.getKey();
            if (!a.containsKey(key) || !(e.getValue() instanceof Number)) continue;
            double before = ((Number) a.get(key)).doubleValue();
            double after = ((Number) e.getValue()).doubleValue();
            double delta = round(after - before);
            String trend = Math.abs(delta) < 0.0001 ? "flat"
                    : (LOWER_IS_BETTER.contains(key) ? (delta < 0 ? "improved" : "regressed")
                    : (delta > 0 ? "improved" : "regressed"));
            diffs.add(Map.of("metric", key, "before", before, "after", after,
                    "delta", delta, "trend", trend));
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("baseRunId", baseRunId);
        out.put("baseName", base.getName());
        out.put("baseVersion", base.getAgentVersion());
        out.put("baseSkillVersion", base.getSkillVersion());
        out.put("targetRunId", targetRunId);
        out.put("targetName", target.getName());
        out.put("targetVersion", target.getAgentVersion());
        out.put("targetSkillVersion", target.getSkillVersion());
        out.put("diffs", diffs);
        long regressions = diffs.stream().filter(d -> "regressed".equals(d.get("trend"))).count();
        out.put("regressionCount", regressions);
        out.put("decision", regressions == 0 ? "PASS" : "REVIEW");
        return out;
    }

    @Override
    public String exportReport(Long runId, String format) {
        Map<String, Object> report = report(runId);
        if ("json".equalsIgnoreCase(format)) {
            try {
                return objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(report);
            } catch (Exception e) {
                throw new RuntimeException("导出JSON失败", e);
            }
        }
        StringBuilder md = new StringBuilder();
        md.append("# Agent / Skill 上线评测报告\n\n");
        md.append("- 报告名称: ").append(report.get("name")).append("\n");
        md.append("- 运行ID: ").append(report.get("runId")).append("\n");
        md.append("- 生成时间: ").append(report.get("generatedAt")).append("\n");
        md.append("- 结论: **").append(report.get("decision")).append("**\n\n");
        md.append("## 版本信息\n\n");
        ((Map<?, ?>) report.get("version")).forEach((k, v) -> md.append("- ").append(k).append(": ").append(v).append("\n"));
        md.append("\n## 核心指标\n\n| 指标 | 数值 |\n|---|---|\n");
        ((Map<?, ?>) report.get("summary")).forEach((k, v) -> md.append("| ").append(k).append(" | ").append(v).append(" |\n"));
        Object layered = report.get("layered_metrics");
        if (layered instanceof Map<?, ?> layers && !layers.isEmpty()) {
            md.append("\n## 分层评估\n\n| 层 | 得分 | 关键指标 |\n|---|---|---|\n");
            layers.forEach((name, layerObj) -> {
                if (!(layerObj instanceof Map<?, ?> layer)) return;
                Object score = layer.get("score");
                Object items = layer.get("items");
                md.append("| ").append(name).append(" | ")
                        .append(score == null ? "-" : score)
                        .append(" | ").append(items == null ? "-" : truncate(String.valueOf(items), 160))
                        .append(" |\n");
            });
        }
        md.append("\n## 门禁结果\n\n| 指标 | 阈值 | 实际 | 通过 |\n|---|---|---|---|\n");
        for (Object o : (List<?>) report.get("gates")) {
            Map<?, ?> g = (Map<?, ?>) o;
            md.append("| ").append(g.get("metric")).append(" | ").append(g.get("threshold"))
                    .append(" | ").append(g.get("actual")).append(" | ").append(g.get("passed")).append(" |\n");
        }
        md.append("\n## Skill 维度\n\n| Skill | 用例 | 命中率 | 成功率 | 平均Token |\n|---|---|---|---|---|\n");
        for (Object o : (List<?>) report.get("skillBreakdown")) {
            Map<?, ?> g = (Map<?, ?>) o;
            md.append("| ").append(g.get("skill")).append(" | ").append(g.get("cases"))
                    .append(" | ").append(g.get("skillHitRate")).append(" | ").append(g.get("successRate"))
                    .append(" | ").append(g.get("avgTokens")).append(" |\n");
        }
        md.append("\n## Bad cases\n\n");
        for (Object o : (List<?>) report.get("badCases")) {
            Map<?, ?> c = (Map<?, ?>) o;
            md.append("- 输入: ").append(c.get("input")).append("\n  - 输出: ")
                    .append(c.get("actualOutput")).append("\n  - 理由: ").append(c.get("judgeReason")).append("\n");
        }
        md.append("\n## 改进建议\n\n");
        for (Object o : (List<?>) report.get("recommendations")) {
            md.append("- ").append(o).append("\n");
        }
        return md.toString();
    }

    // ==================== 工具方法 ====================

    private Map<String, Object> parseMap(String json) {
        if (json == null) return Map.of();
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception e) {
            return Map.of();
        }
    }

    private List<Map<String, Object>> parseSpans(String json) {
        if (json == null) return List.of();
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception e) {
            return List.of();
        }
    }

    private List<String> parseStringList(JsonNode node) {
        if (node == null) return List.of();
        try {
            if (node.isArray()) {
                return objectMapper.readValue(node.toString(), new TypeReference<>() {});
            }
            if (node.isTextual()) {
                return objectMapper.readValue(node.asText(), new TypeReference<>() {});
            }
        } catch (Exception ignored) {
        }
        return List.of();
    }

    private String extractSlug(String args) {
        try {
            JsonNode node = objectMapper.readTree(args);
            if (node.has("slug")) return node.get("slug").asText();
        } catch (Exception ignored) {
        }
        return null;
    }

    private BigDecimal calcToolAccuracy(List<String> expected, List<String> actual) {
        if (expected.isEmpty()) return BigDecimal.ONE;
        long hit = expected.stream().filter(actual::contains).count();
        return BigDecimal.valueOf((double) hit / expected.size())
                .setScale(4, RoundingMode.HALF_UP);
    }

    private long percentile(List<Long> sorted, double p) {
        if (sorted.isEmpty()) return 0;
        int idx = Math.min(sorted.size() - 1, Math.max(0, (int) Math.ceil(sorted.size() * p) - 1));
        return sorted.get(idx);
    }

    private double round(double v) {
        return BigDecimal.valueOf(v).setScale(4, RoundingMode.HALF_UP).doubleValue();
    }

    private int nvl(Integer v) {
        return v == null ? 0 : v;
    }

    private String json(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            return "{}";
        }
    }

    private String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max) + "...";
    }
}
