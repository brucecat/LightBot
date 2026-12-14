import request from '../utils/request'

/** 数据飞轮阶段二：评估质量治理（Judge 人工复核 + 黄金集质量治理） */

/** Judge 抽样入复核队列（case_id 幂等） */
export function sampleJudgeReviews(runId, limit = 10) {
  return request.get('/eval/quality/judge/sample', { params: { runId, limit } })
}

/** 提交人工复核裁决 */
export function submitJudgeReview(id, data) {
  return request.post(`/eval/quality/judge/${id}/submit`, data)
}

/** Judge 一致性指标 */
export function getJudgeAgreement(runId) {
  return request.get('/eval/quality/judge/agreement', { params: { runId } })
}

/** 标注黄金集条目 */
export function annotateDatasetItem(itemId, data) {
  return request.post('/eval/quality/dataset/annotate', data, { params: { itemId } })
}

/** 黄金集覆盖度统计 */
export function getDatasetCoverage(datasetId) {
  return request.get('/eval/quality/dataset/coverage', { params: { datasetId } })
}

/** 黄金集重复检测 */
export function getDatasetDuplicates(datasetId) {
  return request.get('/eval/quality/dataset/duplicates', { params: { datasetId } })
}
