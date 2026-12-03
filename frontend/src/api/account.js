import request from '../utils/request'

export function listAccounts(params) {
  return request.get('/admin/users', { params })
}

export function createAccount(payload) {
  return request.post('/admin/users', payload)
}

export function updateAccountStatus(id, payload) {
  return request.patch(`/admin/users/${id}/status`, payload)
}

export function resetAccountPassword(id, payload) {
  return request.post(`/admin/users/${id}/reset-password`, payload)
}
