-- 可观测体系：Flink 主动监控 + BadCase 闭环
-- 三层：可观测（llm_trace）→ 可调试（thread/trace/span 时序）→ 可监控（本文件）

CREATE TABLE IF NOT EXISTS obs_anomaly_event (
    id              BIGINT PRIMARY KEY,
    anomaly_type    VARCHAR(64)  NOT NULL,   -- timeout / retry_storm / token_spike / quality
    severity        VARCHAR(16)  NOT NULL,   -- info / warning / critical
    session_id      BIGINT,
    trace_id        BIGINT,
    request_id      VARCHAR(128),
    user_id         BIGINT,
    agent_id        BIGINT,
    span_name       VARCHAR(128),
    metric_value    NUMERIC(18, 4),
    baseline_value  NUMERIC(18, 4),
    threshold_value NUMERIC(18, 4),
    detail          JSONB,
    fingerprint     VARCHAR(128),            -- 去重指纹
    status          VARCHAR(16)  DEFAULT 'OPEN', -- OPEN / ACKED / CONVERTED / IGNORED
    source          VARCHAR(32)  DEFAULT 'FLINK', -- FLINK / LOCAL
    create_time     TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    handle_time     TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_obs_anomaly_type_time ON obs_anomaly_event (anomaly_type, create_time DESC);
CREATE INDEX IF NOT EXISTS idx_obs_anomaly_fingerprint ON obs_anomaly_event (fingerprint);
CREATE INDEX IF NOT EXISTS idx_obs_anomaly_status ON obs_anomaly_event (status);

CREATE TABLE IF NOT EXISTS eval_bad_case (
    id              BIGINT PRIMARY KEY,
    source          VARCHAR(32)  DEFAULT 'OBSERVABILITY', -- OBSERVABILITY / MANUAL
    anomaly_id      BIGINT,
    session_id      BIGINT,
    trace_id        BIGINT,
    request_id      VARCHAR(128),
    user_id         BIGINT,
    agent_id        BIGINT,
    input           TEXT,
    expected_output TEXT,
    actual_output   TEXT,
    trajectory      JSONB,
    reason          TEXT,
    severity        VARCHAR(16),
    status          VARCHAR(16)  DEFAULT 'PENDING', -- PENDING / LABELED / IN_DATASET / IGNORED
    fingerprint     VARCHAR(128),
    tags            JSONB,
    create_time     TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time     TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_bad_case_status ON eval_bad_case (status);
CREATE INDEX IF NOT EXISTS idx_bad_case_fingerprint ON eval_bad_case (fingerprint);
CREATE INDEX IF NOT EXISTS idx_bad_case_create ON eval_bad_case (create_time DESC);
