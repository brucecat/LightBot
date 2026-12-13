# Flink 主动监控部署

## 职责边界

- LightBot 自建 `llm_trace` / `obs_anomaly_event` / `eval_bad_case` 负责承载和展示（自建方案，不接 LangFuse）。
- Span 埋点遵循 thread → trace → span 语义，标准化字段见 `LlmTraceSemantics`。
- Flink 只做实时流计算与主动发现：编排超时、重试风暴/循环、token 异常、质量异常。
- DAG 里的本地重试/超时是执行器兜底；Flink 是全局观测者，看趋势和聚合，两者不冲突。

## 前置

1. Kafka topic 接收 trace 事件（JSON），字段名与 `LlmTrace` 实体一致，额外带 `event_time`。
2. Flink 集群安装 `flink-connector-kafka`（匹配 Flink 版本）、`flink-http-connector` JAR 到 `$FLINK_HOME/lib`。
3. 后端已执行 `sql/2026-12-13-observability-monitor.sql`。

## 部署

```bash
# 1. 替换 SQL 中的占位符
sed -e "s|\${KAFKA_BOOTSTRAP}|<your-kafka-bootstrap>|g" \
    -e "s|\${KAFKA_TOPIC}|lightbot-trace-events|g" \
    -e "s|\${LIGHTBOT_API}|http://127.0.0.1:8081|g" \
    -e "s|\${LIGHTBOT_TOKEN}|<admin token>|g" \
    obs-anomaly-detection.sql > /tmp/lightbot-obs.sql

# 2. 提交作业（SQL Client）
$FLINK_HOME/bin/sql-client.sh -f /tmp/lightbot-obs.sql

# 3. 验证
curl -H "Authorization: <token>" http://127.0.0.1:8081/api/observability/monitor/anomalies
```

## 兜底路径

未部署 Flink 或 Kafka 不可用时，后端 `ObsAnomalyDetector` 每 5 分钟直接扫描 `llm_trace`，
按同一套四类规则和 7 天滚动基线检测，结果 `source=LOCAL`，统一写入 `obs_anomaly_event`。
因此前端「主动监控 / BadCase」页在任何环境都能验证闭环。

## 防误报

- 分级：工程类异常（超时/重试/token）只告警不自动入 BadCase；质量类才自动入池。
- 去重：`fingerprint = 类型:traceId:span`，同指纹 OPEN 事件不重复写入。
- 采样与人工裁决：BadCase 需人工标注后才能进入黄金集，机器只发现信号不裁决质量。
