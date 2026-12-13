# eval-calc-assistant Skill v1.0.0 → v2.0.0 上线评测报告

生成时间：2026-12-13  
被测 Agent：Skill意图路由助手（ID `2131778978328711170`，版本 v3）  
被测 Skill：eval-calc-assistant（ID `2131781523386249218`）  
数据集：Agent/Skill 评测任务集-演示 v1.0（6 条：4 条计算类、2 条闲聊负例）  
归属账号：admin（ID `2131059598253907969`）  
RAG 评测：按需求未纳入本次范围

---

## 一、结论摘要

| 项目 | 结果 |
|---|---|
| v1.0.0 基线门禁 | **FAIL**（4 项门禁仅通过 1 项） |
| v2.0.0 更新后门禁 | **PASS**（4 项全部通过） |
| Skill 命中率 | 0.5000 → **1.0000**（+0.5000） |
| 任务成功率 | 0.5000 → **1.0000**（+0.5000） |
| 工具选择准确率 | 0.9167 → **1.0000**（+0.0833） |
| pass^k | 0.5000 → **1.0000** |
| 版本对比整体判定 | **REVIEW**：平均 Token +2062（约 +11%），是唯一回退项 |

建议：v2.0.0 可进入灰度；灰度期间重点观察单次调用 Token 成本，若成本敏感则在 Skill 提示词中进一步压缩步骤描述。

---

## 二、v1.0.0 基线（runId `2131786451907305473`）

| 指标 | 数值 |
|---|---|
| case_count | 6 |
| skill_hit_rate | 0.5000 |
| intent_hit_rate | 0.5000 |
| task_success_rate | 0.5000 |
| tool_selection_accuracy | 0.9167 |
| judge_avg_score | 0.8833 |
| pass_at_k | 0.5000 |
| avg_steps | 1.6667 |
| avg_latency_ms | 9121 |
| p95_latency_ms | 15607 |
| avg_total_tokens | 18529 |

**主要问题**：4 条计算类用例中只有 2 条命中 `eval-calc-assistant`，其余被内置的 `calculator-precise` 抢走意图；虽然裁判分不低（模型"口算"也给出了正确答案），但工作流未按预期执行，属于典型的"结果对、过程错"。

---

## 三、v2.0.0 更新后（runId `2131787090519396354`）

| 指标 | 数值 |
|---|---|
| case_count | 6 |
| skill_hit_rate | **1.0000** |
| intent_hit_rate | **1.0000** |
| task_success_rate | **1.0000** |
| tool_selection_accuracy | **1.0000** |
| judge_avg_score | 0.8917 |
| pass_at_k | **1.0000** |
| avg_steps | 2.1667 |
| avg_latency_ms | **6968** |
| p95_latency_ms | **10518** |
| avg_total_tokens | 20591 |

**v2 改动**：
- description 强化为「【数值计算优先】…不要使用其他计算类技能」；
- promptTemplate 明确触发条件、四步执行流程、百分比/折扣换算规则，并显式禁止改用 `calculator-precise`。

**效果**：4/4 计算用例均先 `read_skill('eval-calc-assistant')` 再调用 `calculator`，2/2 闲聊负例均未误触技能；延迟反而下降（提示词更明确，减少了模型反复犹豫的轮次）。

---

## 四、前后对比明细

| 指标 | v1.0.0 | v2.0.0 | Δ | 趋势 |
|---|---:|---:|---:|---|
| skill_hit_rate | 0.5000 | 1.0000 | +0.5000 | improved |
| intent_hit_rate | 0.5000 | 1.0000 | +0.5000 | improved |
| task_success_rate | 0.5000 | 1.0000 | +0.5000 | improved |
| tool_selection_accuracy | 0.9167 | 1.0000 | +0.0833 | improved |
| pass_at_k | 0.5000 | 1.0000 | +0.5000 | improved |
| judge_avg_score | 0.8833 | 0.8917 | +0.0084 | improved |
| avg_steps | 1.6667 | 2.1667 | +0.5 | improved（过程完整） |
| avg_latency_ms | 9121 | 6968 | -2153 | improved |
| p95_latency_ms | 15607 | 10518 | -5089 | improved |
| avg_total_tokens | 18529 | 20591 | +2062 | **regressed** |
| case_count | 6 | 6 | 0 | flat |
| trials | 1 | 1 | 0 | flat |

---

## 五、灰度与门禁

- 门禁阈值：`task_success_rate ≥ 0.7`、`skill_hit_rate ≥ 0.8`、`tool_selection_accuracy ≥ 0.8`、`judge_avg_score ≥ 0.7`。
- v2.0.0 报告结论 `PASS`，可进入灰度。
- 版本对比因 Token 回退给出 `REVIEW`，需人工确认成本可接受后放行。

---

## 六、本次评测体系能力清单

1. **版本化**：run 记录 agent 版本、skill 版本、数据集版本，支持可复现回放。
2. **双维度**：`evalType=agent|skill`，既可评整体 Agent，也可单独评某 Skill 在 Agent 内的表现。
3. **轨迹采集**：从 `llm_trace.spans` 提取 `tool_execute`，记录工具名、参数、耗时，计算步骤数与工具选择准确率。
4. **负例防护**：`expected_skill=none` 用例检验闲聊是否误触技能。
5. **pass^k**：多 trial 全部成功才算通过，度量稳定性。
6. **裁判打分**：LLM judge + 可配置评估器版本与评委模型，分数进入门禁。
7. **门禁**：阈值可配，输出 PASS/FAIL 与逐项明细。
8. **上线报告**：包含版本信息、核心指标、门禁、Skill 维度拆解、bad cases、改进建议。
9. **前后对比**：自动识别 improved/regressed，延迟/Token 类指标按"越低越好"判断。
10. **导出**：`format=md|json`。
11. **幂等**：Redis SETNX 锁，避免任务重复消费导致重复计费与重复明细。
12. **RAG 隔离**：Agent 评测与 RAG 评测使用独立表、独立 API，本轮未改动 RAG。

---

## 七、相关 API

```
POST /api/eval/agent/runs                      创建评测运行
GET  /api/eval/agent/runs                      运行列表
GET  /api/eval/agent/runs/{id}                 运行详情
GET  /api/eval/agent/runs/{id}/cases           用例明细（含轨迹）
GET  /api/eval/agent/runs/{id}/report          上线报告 JSON
GET  /api/eval/agent/runs/{id}/export?format=md|json   导出报告
POST /api/eval/agent/runs/compare?baseId=&targetId=    版本前后对比
PUT  /api/eval/agent/runs/{id}/stop            停止运行
```

---

## 八、备注

- 所有评测数据（Agent、Skill、数据集、run、case、trace、消息）均归属 admin，未创建任何常驻测试账号。
- 样本量仅 6 条，结论用于验证评测链路与演示门禁流程；正式上线前建议扩充能力集/回归集/红线集并完成 judge 校准（人机一致率 ≥ 85%）。
