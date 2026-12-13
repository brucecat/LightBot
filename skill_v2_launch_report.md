# Agent / Skill 上线评测报告

- 报告名称: Skill更新后 v2.0.0
- 运行ID: 2131787090519396354
- 生成时间: 2026-12-13T00:24:55.833760700
- 结论: **PASS**

## 版本信息

- agentId: 2131778978328711170
- skillSlug: eval-calc-assistant
- agentVersion: 3
- skillVersion: 2.0.0
- datasetVersion: v1.0

## 核心指标

| 指标 | 数值 |
|---|---|
| trials | 1 |
| avg_steps | 2.1667 |
| pass_at_k | 1.0 |
| case_count | 6 |
| gates_passed | true |
| avg_latency_ms | 6968 |
| p95_latency_ms | 10518 |
| skill_hit_rate | 1.0 |
| intent_hit_rate | 1.0 |
| judge_avg_score | 0.8917 |
| avg_total_tokens | 20591 |
| task_success_rate | 1.0 |
| tool_selection_accuracy | 1.0 |

## 门禁结果

| 指标 | 阈值 | 实际 | 通过 |
|---|---|---|---|
| skill_hit_rate | 0.8 | 1.0 | true |
| judge_avg_score | 0.7 | 0.8917 | true |
| task_success_rate | 0.7 | 1.0 | true |
| tool_selection_accuracy | 0.8 | 1.0 | true |

## Skill 维度

| Skill | 用例 | 命中率 | 成功率 | 平均Token |
|---|---|---|---|---|
| eval-calc-assistant | 4 | 1.0 | 1.0 | 26396.5 |
| none | 2 | 1.0 | 1.0 | 8982.0 |

## Bad cases


## 改进建议

- 各项指标达标，可进入灰度发布流程。
