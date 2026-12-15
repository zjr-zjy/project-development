import request from '../utils/request'

export function listColleges() {
  return request.get('/colleges')
}

export function createCollege(payload) {
  return request.post('/colleges', payload)
}

export function updateCollege(id, payload) {
  return request.put(`/colleges/${id}`, payload)
}

export function deleteCollege(id) {
  return request.delete(`/colleges/${id}`)
}

export function listMajors(params) {
  return request.get('/majors', { params })
}

export function createMajor(payload) {
  return request.post('/majors', payload)
}

export function updateMajor(id, payload) {
  return request.put(`/majors/${id}`, payload)
}

export function deleteMajor(id) {
  return request.delete(`/majors/${id}`)
}

/** 学期主数据(FR-A2-B01):起止日期/教学周/停课周维护,学期码创建后不可改,isCurrent 置位自动唯一切换 */
export function listSemesters(params) {
  return request.get('/semesters', { params })
}

export function createSemester(payload) {
  return request.post('/semesters', payload)
}

export function updateSemester(id, payload) {
  return request.put(`/semesters/${id}`, payload)
}

export function deleteSemester(id) {
  return request.delete(`/semesters/${id}`)
}
