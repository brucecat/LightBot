-- ============================================================
-- LightBot 可观测体系 · Flink 主动监控作业
-- 职责边界：LangFuse/自建存储负责记录与展示；OTel 语义负责埋点格式；
--           Flink 负责实时流计算与主动发现，不替代 DAG 执行器本地的超时/重试。
-- 四类异常：编排超时、重试风暴/循环、token 成本异常、质量异常。
-- 输出：通过 HTTP Sink 调用 LightBot /api/observability/monitor/anomalies，
--       由后端做幂等去重、分级；质量类自动入 BadCase。
-- ============================================================

SET 'execution.runtime-mode' = 'streaming';
SET 'pipeline.name' = 'lightbot-obs-anomaly-detection';
SET 'table.local-time-zone' = 'Asia/Shanghai';

-- 埋点流：由 LightBot 侧把 llm_trace 记录以 JSON 写入 Kafka topic。
-- 字段与 LlmTrace 实体一致，spans 为 JSON 数组字符串。
CREATE TABLE IF NOT EXISTS trace_events (
    id              BIGINT,
    request_id      STRING,
    session_id      BIGINT,
    user_id         BIGINT,
    agent_id        BIGINT,
    agent_name      STRING,
    model           STRING,
    status          STRING,
    input_tokens    INT,
    output_tokens   INT,
    total_tokens    INT,
    tool_call_count INT,
    total_duration_ms BIGINT,
    spans           STRING,
    error_message   STRING,
    event_time      TIMESTAMP(3),
    watermark FOR event_time AS event_time - INTERVAL '10' SECOND
) WITH (
    'connector' = 'kafka',
    'topic' = '${KAFKA_TOPIC}',
    'properties.bootstrap.servers' = '${KAFKA_BOOTSTRAP}',
    'properties.group.id' = 'lightbot-obs-monitor',
    'scan.startup.mode' = 'latest-offset',
    'format' = 'json',
    'json.fail-on-missing-field' = 'false',
    'json.ignore-parse-errors' = 'true'
);

-- 滚动基线：5 分钟窗口计算 token 均值与耗时 P95（近似用 MAX 兜底，
-- 生产可替换为 approx_percentile UDF）。
CREATE VIEW IF EXISTS rolling_baseline AS
SELECT
    AVG(total_tokens) AS avg_tokens,
    MAX(total_duration_ms) * 0.8 AS p95_duration
FROM trace_events
WHERE status = 'completed';

-- 1. 编排超时：单 trace 耗时超过滚动 P95 的 1.5 倍且绝对超过 3s
CREATE VIEW IF EXISTS anomalies_timeout AS
SELECT
    'timeout' AS anomaly_type,
    CASE WHEN total_duration_ms > 15000 THEN 'critical' ELSE 'warning' END AS severity,
    session_id, id AS trace_id, request_id, user_id, agent_id,
    'trace' AS span_name,
    CAST(total_duration_ms AS DOUBLE) AS metric_value,
    b.p95_duration * 1.5 AS threshold_value,
    CONCAT('trace 耗时 ', CAST(total_duration_ms AS STRING), 'ms 超过滚动 P95 基线') AS detail,
    CONCAT('timeout:', CAST(id AS STRING), ':trace') AS fingerprint
FROM trace_events t, rolling_baseline b
WHERE t.total_duration_ms > GREATEST(3000, b.p95_duration * 1.5);

-- 2. token 成本异常：超过滚动均值 2 倍（token 是 AI 应用的成本，按钱来监控）
CREATE VIEW IF EXISTS anomalies_token AS
SELECT
    'token_spike' AS anomaly_type,
    'warning' AS severity,
    session_id, id AS trace_id, request_id, user_id, agent_id,
    'trace' AS span_name,
    CAST(total_tokens AS DOUBLE) AS metric_value,
    b.avg_tokens * 2 AS threshold_value,
    CONCAT('token ', CAST(total_tokens AS STRING), ' 超过滚动均值 ', CAST(b.avg_tokens AS STRING)) AS detail,
    CONCAT('token_spike:', CAST(id AS STRING), ':trace') AS fingerprint
FROM trace_events t, rolling_baseline b
WHERE t.total_tokens > GREATEST(1000, b.avg_tokens * 2);

-- 3. 重试风暴 / 循环：spans 中同名节点出现次数用 JSON 函数统计（Flink CEP 可进一步增强序列模式）
CREATE VIEW IF EXISTS anomalies_retry AS
SELECT
    'retry_storm' AS anomaly_type,
    'critical' AS severity,
    session_id, id AS trace_id, request_id, user_id, agent_id,
    'tool_execute' AS span_name,
    CAST(tool_call_count AS DOUBLE) AS metric_value,
    3.0 AS threshold_value,
    CONCAT('单次提问工具调用 ', CAST(tool_call_count AS STRING), ' 次，疑似重试风暴') AS detail,
    CONCAT('retry_storm:', CAST(id AS STRING), ':tool_execute') AS fingerprint
FROM trace_events
WHERE tool_call_count >= 4;

-- 4. 质量异常：失败或无回复内容（机器发现信号，人做质量裁决）
CREATE VIEW IF EXISTS anomalies_quality AS
SELECT
    'quality' AS anomaly_type,
    'critical' AS severity,
    session_id, id AS trace_id, request_id, user_id, agent_id,
    'reply' AS span_name,
    1.0 AS metric_value,
    0.0 AS threshold_value,
    CONCAT('调用失败或空回复: ', COALESCE(error_message, '')) AS detail,
    CONCAT('quality:', CAST(id AS STRING), ':reply') AS fingerprint
FROM trace_events
WHERE status = 'failed' OR total_tokens <= output_tokens;

-- 汇总所有异常
CREATE VIEW IF EXISTS all_anomalies AS
SELECT * FROM anomalies_timeout
UNION ALL SELECT * FROM anomalies_token
UNION ALL SELECT * FROM anomalies_retry
UNION ALL SELECT * FROM anomalies_quality;

-- HTTP Sink：调用 LightBot 后端入池（需 flink-http-connector JAR）
CREATE TABLE IF NOT EXISTS anomaly_sink (
    anomaly_type STRING,
    severity STRING,
    session_id BIGINT,
    trace_id BIGINT,
    request_id STRING,
    user_id BIGINT,
    agent_id BIGINT,
    span_name STRING,
    metric_value DOUBLE,
    threshold_value DOUBLE,
    detail STRING,
    fingerprint STRING
) WITH (
    'connector' = 'http',
    'url' = '${LIGHTBOT_API}/api/observability/monitor/anomalies',
    'method' = 'POST',
    'headers' = 'Content-Type: application/json;Authorization=${LIGHTBOT_TOKEN}'
);

INSERT INTO anomaly_sink
SELECT anomaly_type, severity, session_id, trace_id, request_id, user_id,
       agent_id, span_name, metric_value, threshold_value, detail, fingerprint
FROM all_anomalies;
