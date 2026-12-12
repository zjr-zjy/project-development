import request from '../utils/request'

/** 审计日志查询(2026-12-12 拍板补齐):仅管理员,只读分页 */
export function listAuditLogs(params) {
  return request.get('/audit-logs', { params })
}
