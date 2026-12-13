import request from '../utils/request'

export function getTraces(params) {
  return request.get('/observability/traces', { params })
}

export function getTraceDetail(id) {
  return request.get(`/observability/traces/${id}`)
}

export function getTraceOverview(traceSource) {
  return request.get('/observability/overview', { params: { traceSource } })
}

export function deleteTraces(ids) {
  return request.delete('/observability/traces', { data: ids })
}

/** 会话线程列表（thread = 一条长对话） */
export function getThreads(params) {
  return request.get('/observability/threads', { params })
}

/** 会话线程完整时序：thread → traces → spans */
export function getThreadTimeline(sessionId) {
  return request.get(`/observability/threads/${sessionId}/timeline`)
}
