-- 数据飞轮阶段二：评估质量治理（Judge 人工复核 + 黄金集质量治理）
-- 2026-12-14
-- 数据归属：admin（userId=2131059598253907969），不新建账号。

-- ① Judge 抽样人工复核记录：一条 case 至多一条复核（幂等），复核是更新而非新增
CREATE TABLE IF NOT EXISTS eval_judge_review (
    id              BIGINT       NOT NULL PRIMARY KEY,
    case_result_id  BIGINT       NOT NULL,             -- 关联 eval_agent_case_result.id
    run_id          BIGINT       NOT NULL,
    dataset_item_id BIGINT,                            -- 回溯黄金集条目（可选）
    judge_score     NUMERIC(6,4),                      -- 裁判原分快照
    human_score     NUMERIC(6,4),                      -- 人工修正分（CORRECT 时必填）
    verdict         VARCHAR(16),                       -- CONFIRM / CORRECT / OVERRIDE
    reviewer_id     BIGINT,
    note            TEXT,
    status          VARCHAR(16)  NOT NULL DEFAULT 'PENDING',  -- PENDING / REVIEWED
    create_time     TIMESTAMP    NOT NULL DEFAULT now(),
    update_time     TIMESTAMP    NOT NULL DEFAULT now(),
    deleted         INT          NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_judge_review_case
    ON eval_judge_review(case_result_id) WHERE deleted = 0;
CREATE INDEX IF NOT EXISTS idx_judge_review_run
    ON eval_judge_review(run_id, status);

-- ② 黄金集条目质量治理字段（向后兼容，全部有默认值）
ALTER TABLE eval_dataset_item
    ADD COLUMN IF NOT EXISTS difficulty   VARCHAR(16) NOT NULL DEFAULT 'MEDIUM',
    ADD COLUMN IF NOT EXISTS quality_tier VARCHAR(20) NOT NULL DEFAULT 'REGRESSION',
    ADD COLUMN IF NOT EXISTS tags         JSONB       NOT NULL DEFAULT '[]'::jsonb,
    ADD COLUMN IF NOT EXISTS fingerprint  VARCHAR(64),
    ADD COLUMN IF NOT EXISTS is_active    BOOLEAN     NOT NULL DEFAULT TRUE;
CREATE INDEX IF NOT EXISTS idx_dataset_item_fp
    ON eval_dataset_item (dataset_id, fingerprint);
