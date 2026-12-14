import request from '../utils/request'

export function getAutoRuns(params) {
  return request.get('/eval/auto-runs', { params })
}

export function getLatestAutoRuns(limit = 10) {
  return request.get('/eval/auto-runs/latest', { params: { limit } })
}
