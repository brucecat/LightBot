-- Agent / Skill 评测体系（与 RAG 评测完全独立）
-- 2026-12-12

CREATE TABLE IF NOT EXISTS eval_agent_run (
    id              BIGINT       NOT NULL PRIMARY KEY,
    name            VARCHAR(100) NOT NULL,
    description     VARCHAR(500),
    eval_type       VARCHAR(20)  NOT NULL DEFAULT 'agent',   -- agent / skill
    agent_id        BIGINT       NOT NULL,
    agent_version   INT,                                      -- 被测已发布版本号，null=当前默认
    skill_id        BIGINT,                                   -- 被测 Skill（eval_type=skill 时必填）
    skill_slug      VARCHAR(64),
    skill_version   VARCHAR(32),
    dataset_id      BIGINT,
    dataset_version_id BIGINT,
    dataset_version VARCHAR(32),
    status          VARCHAR(20)  NOT NULL DEFAULT 'RUNNING',
    progress        INT          NOT NULL DEFAULT 0,
    config          JSONB,                                    -- trials / gates / judge 配置
    summary         JSONB,                                    -- 聚合指标
    report          JSONB,                                    -- 上线报告
    task_id         BIGINT,
    user_id         BIGINT,
    complete_time   TIMESTAMP,
    create_time     TIMESTAMP    NOT NULL DEFAULT now(),
    update_time     TIMESTAMP    NOT NULL DEFAULT now(),
    deleted         INT          NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_eval_agent_run_agent ON eval_agent_run(agent_id, create_time DESC);
CREATE INDEX IF NOT EXISTS idx_eval_agent_run_user ON eval_agent_run(user_id, create_time DESC);

CREATE TABLE IF NOT EXISTS eval_agent_case_result (
    id               BIGINT       NOT NULL PRIMARY KEY,
    run_id           BIGINT       NOT NULL,
    trial            INT          NOT NULL DEFAULT 1,
    input            TEXT,
    expected_output  TEXT,
    actual_output    TEXT,
    expected_skill   VARCHAR(64),
    actual_skills    JSONB,
    skill_hit        BOOLEAN,
    intent_hit       BOOLEAN,
    expected_tools   JSONB,
    actual_tools     JSONB,
    tool_accuracy    NUMERIC(6,4),
    trajectory       JSONB,
    step_count       INT,
    latency_ms       BIGINT,
    input_tokens     INT,
    output_tokens    INT,
    total_tokens     INT,
    judge_score      NUMERIC(6,4),
    judge_reason     TEXT,
    success          BOOLEAN,
    error_message    TEXT,
    create_time      TIMESTAMP    NOT NULL DEFAULT now(),
    update_time      TIMESTAMP    NOT NULL DEFAULT now(),
    deleted          INT          NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_eval_agent_case_run ON eval_agent_case_result(run_id, trial);
