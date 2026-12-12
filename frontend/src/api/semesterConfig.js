import request from '../utils/request'

// 学期配置(C-09):节次时间映射,管理仅管理员,详情向全部登录用户开放
// 2026-12-12 拍板:节次映射可按学院差异化(collegeId 空=全局默认行),管理端点改按配置行 id
export function listSemesterConfigs(params) {
  return request.get('/semester-configs', { params })
}

export function getSemesterConfig(semesterCode, collegeId) {
  const params = collegeId ? { collegeId } : {}
  return request.get(`/semester-configs/${semesterCode}`, { params })
}

export function createSemesterConfig(payload) {
  return request.post('/semester-configs', payload)
}

export function updateSemesterConfigById(id, payload) {
  return request.put(`/semester-configs/id/${id}`, payload)
}

export function deleteSemesterConfigById(id) {
  return request.delete(`/semester-configs/id/${id}`)
}

// 兼容保留:按学期码操作全局默认行(既有调用方)
export function updateSemesterConfig(semesterCode, payload) {
  return request.put(`/semester-configs/${semesterCode}`, payload)
}

export function deleteSemesterConfig(semesterCode) {
  return request.delete(`/semester-configs/${semesterCode}`)
}
