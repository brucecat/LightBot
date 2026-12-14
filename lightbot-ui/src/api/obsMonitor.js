import request from '../utils/request'

export function getAnomalies(params) {
  return request.get('/observability/monitor/anomalies', { params })
}

export function getBadCases(params) {
  return request.get('/observability/monitor/badcases', { params })
}

export function getMonitorOverview() {
  return request.get('/observability/monitor/overview')
}

export function ingestAnomaly(payload) {
  return request.post('/observability/monitor/anomalies', payload)
}

export function handleAnomaly(id, status) {
  return request.put(`/observability/monitor/anomalies/${id}/handle`, null, { params: { status } })
}

export function convertToBadCase(id, payload) {
  return request.post(`/observability/monitor/anomalies/${id}/badcase`, payload || {})
}

export function updateBadCase(id, payload) {
  return request.put(`/observability/monitor/badcases/${id}`, payload)
}

export function convertBadCaseToDataset(id, payload) {
  return request.post(`/observability/monitor/badcases/${id}/to-dataset`, payload)
}
