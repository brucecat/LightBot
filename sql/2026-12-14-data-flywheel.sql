-- 数据飞轮阶段一：反馈信号回流 + 自动回归闭环
-- 三处改动：message_feedback 扩隐式信号、eval_bad_case 扩回流目标、新建 eval_auto_run
-- 所有脚本可重复执行（IF NOT EXISTS / 先 DROP 再建索引）

-- 1. message_feedback：新增隐式信号字段
ALTER TABLE message_feedback ADD COLUMN IF NOT EXISTS signal_type VARCHAR(20) NOT NULL DEFAULT 'explicit';
COMMENT ON COLUMN message_feedback.signal_type IS '信号类型：explicit/retry/interrupt/followup/adopt';
ALTER TABLE message_feedback ADD COLUMN IF NOT EXISTS trace_id BIGINT;
ALTER TABLE message_feedback ADD COLUMN IF NOT EXISTS request_id VARCHAR(128);
ALTER TABLE message_feedback ADD COLUMN IF NOT EXISTS session_id BIGINT;
ALTER TABLE message_feedback ADD COLUMN IF NOT EXISTS metadata JSONB NOT NULL DEFAULT '{}'::jsonb;
COMMENT ON COLUMN message_feedback.metadata IS '隐式信号上下文（如追问间隔、停留时长）';

-- 唯一索引改为 (user, message, signal_type)：允许同一消息既有显式反馈又有隐式信号
DROP INDEX IF EXISTS uk_message_feedback_user_message;
CREATE UNIQUE INDEX IF NOT EXISTS uk_feedback_user_msg_signal ON message_feedback (user_id, message_id, signal_type);
CREATE INDEX IF NOT EXISTS idx_feedback_signal ON message_feedback (signal_type, create_time DESC);
CREATE INDEX IF NOT EXISTS idx_feedback_trace ON message_feedback (trace_id);

-- 2. eval_bad_case：新增反馈回流来源与黄金集回流目标
ALTER TABLE eval_bad_case ADD COLUMN IF NOT EXISTS feedback_id BIGINT;
ALTER TABLE eval_bad_case ADD COLUMN IF NOT EXISTS dataset_id BIGINT;
ALTER TABLE eval_bad_case ADD COLUMN IF NOT EXISTS dataset_item_id BIGINT;
ALTER TABLE eval_bad_case ADD COLUMN IF NOT EXISTS source_type VARCHAR(20) NOT NULL DEFAULT 'monitor';
COMMENT ON COLUMN eval_bad_case.source_type IS '来源：monitor（可观测异常）/ feedback（用户反馈回流）';
CREATE INDEX IF NOT EXISTS idx_bad_case_feedback ON eval_bad_case (feedback_id);

-- 3. eval_auto_run：发布触发的自动回归运行记录
CREATE TABLE IF NOT EXISTS eval_auto_run (
    id              BIGINT PRIMARY KEY,
    trigger_type    VARCHAR(20)  NOT NULL,   -- agent / workflow / skill / prompt
    target_id       BIGINT       NOT NULL,
    target_version  INT,
    dataset_id      BIGINT,
    dataset_version VARCHAR(64),
    run_id          BIGINT,                  -- 关联 eval_agent_run.id
    baseline_run_id BIGINT,
    decision        VARCHAR(20),             -- PASS / FAIL / REVIEW
    metrics         JSONB        NOT NULL DEFAULT '{}'::jsonb,
    status          VARCHAR(20)  NOT NULL DEFAULT 'pending', -- pending / running / completed / failed
    error_info      TEXT,
    create_time     TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time     TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_auto_run_target ON eval_auto_run (trigger_type, target_id, create_time DESC);
CREATE INDEX IF NOT EXISTS idx_auto_run_status ON eval_auto_run (status);
COMMENT ON TABLE eval_auto_run IS '发布触发的自动回归运行记录';
