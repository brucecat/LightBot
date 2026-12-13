import request from '../utils/request'

/** Agent/Skill 评测运行列表（与 RAG 评测完全独立） */
export function getAgentEvalRuns(params) {
  return request.get('/eval/agent/runs', { params })
}

/** 评测运行详情 */
export function getAgentEvalRun(id) {
  return request.get(`/eval/agent/runs/${id}`)
}

/** 逐条用例明细（含轨迹、token、judge 分数） */
export function getAgentEvalCases(id) {
  return request.get(`/eval/agent/runs/${id}/cases`)
}

/** 上线报告 JSON */
export function getAgentEvalReport(id) {
  return request.get(`/eval/agent/runs/${id}/report`)
}

/** 创建评测运行（异步执行） */
export function createAgentEvalRun(data) {
  return request.post('/eval/agent/runs', data)
}

/** 停止评测运行 */
export function stopAgentEvalRun(id) {
  return request.put(`/eval/agent/runs/${id}/stop`)
}

/** 两个版本指标对比 */
export function compareAgentEvalRuns(baseId, targetId) {
  return request.post('/eval/agent/runs/compare', null, { params: { baseId, targetId } })
}

/**
 * 导出报告并触发浏览器下载。
 * 后端返回纯文本/JSON，这里用原生 fetch 避免 axios transformResponse 改写内容。
 */
export async function downloadAgentEvalReport(id, format = 'md') {
  const token = localStorage.getItem('token')
  const headers = {}
  if (token) headers.Authorization = token
  const res = await fetch(`/api/eval/agent/runs/${id}/export?format=${format}`, { headers })
  if (!res.ok) throw new Error(`导出失败：HTTP ${res.status}`)
  const blob = await res.blob()
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  const safeName = String(id)
  a.download = `agent-eval-report-${safeName}.${format === 'json' ? 'json' : 'md'}`
  document.body.appendChild(a)
  a.click()
  document.body.removeChild(a)
  URL.revokeObjectURL(url)
}
