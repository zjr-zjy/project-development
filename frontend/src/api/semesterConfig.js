import request from '../utils/request'

// 学期配置(C-09):节次时间映射,管理仅管理员,详情向全部登录用户开放
export function listSemesterConfigs(params) {
  return request.get('/semester-configs', { params })
}

export function getSemesterConfig(semesterCode) {
  return request.get(`/semester-configs/${semesterCode}`)
}

export function createSemesterConfig(payload) {
  return request.post('/semester-configs', payload)
}

export function updateSemesterConfig(semesterCode, payload) {
  return request.put(`/semester-configs/${semesterCode}`, payload)
}

export function deleteSemesterConfig(semesterCode) {
  return request.delete(`/semester-configs/${semesterCode}`)
}
